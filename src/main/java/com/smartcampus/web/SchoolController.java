package com.smartcampus.web;

import com.smartcampus.audit.AuditService;
import com.smartcampus.persistence.CampusMap;
import com.smartcampus.service.LoginService;
import com.smartcampus.service.PasswordResetService;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.util.*;
import com.smartcampus.booking.StudentDirectory;
import com.smartcampus.booking.StudentDirectory.Student;
import java.util.concurrent.ConcurrentHashMap;
import java.time.Instant;

@RestController
@RequestMapping("/api/school")
public class SchoolController {
  public record Ticket(String id, Student student, String contact, String problem, String status,
                       String address, String date) {}
  public record Decision(Student student, String email, boolean verified, boolean existing, boolean reject, String temporaryPassword) {}
  private final Map<String,Ticket> requests;
  private final Map<String,Student> directory;
  public record Proposal(String id,String owner,String action,String target,String group,String module,int semester,String type,String room,String start,String end,String reason,String status,String original) {}
  private final Map<String,Proposal> proposals;
  private final JwtAuth jwt;
  private final LoginService users;
  private final PasswordResetService resets;
  private final JdbcTemplate db;
  private final AuditService audit;
  private final com.smartcampus.booking.BookingService bookings;

  public SchoolController(JwtAuth jwt, LoginService users, PasswordResetService resets,
      StudentDirectory roster, JdbcTemplate jdbc, AuditService audit, com.smartcampus.booking.BookingService bookings,
      @Value("${campus.persistent:false}") boolean persistent) {
    this.jwt=jwt; this.users=users; this.resets=resets; this.audit=audit; this.bookings=bookings;
    db=persistent ? jdbc : null;
    requests=persistent ? new CampusMap<>(db,"school-request",Ticket.class) : new ConcurrentHashMap<>();
    directory=roster.students;
    proposals=persistent ? new CampusMap<>(db,"school-proposal",Proposal.class) : new ConcurrentHashMap<>();
  }

  @org.springframework.context.event.EventListener(org.springframework.boot.context.event.ApplicationReadyEvent.class)
  @Transactional
  public void initDemo() {
    lock();
    for(String email:List.of("salma.berrada@ensa.ma","yassine.amrani@ensa.ma"))
      if(!users.userExists(email)) users.createUserByAdmin(email,"Prof2026!","PROFESSEUR");
    if(users.userExists("samira.bennani@ensa.ma"))
      directory.putIfAbsent("samira.bennani@ensa.ma",new Student("Samira","Bennani","MGSI",3));
    bookings.seedTeachingWeeks();
  }

  private boolean admin(String auth) {
    var c=jwt.parseBearer(auth);
    return c!=null && c.role().name().equals("ADMIN") && "ADMIN".equals(users.findRole(c.email()))
        && !users.isLocked(c.email());
  }
  private static boolean valid(Student s) {
    return s!=null && s.track()!=null && Set.of("MGSI","GI","IID").contains(s.track())
        && s.year()>=1 && s.year()<=3 && text(s.first(),60) && text(s.last(),60);
  }
  private static boolean text(String value,int limit) {
    return value!=null && !value.isBlank() && value.length()<=limit;
  }
  private static ResponseEntity<?> error(int code,String message) {
    return ResponseEntity.status(code).body(Map.of("message",message));
  }
  private void lock() { if(db!=null) db.execute("select pg_advisory_xact_lock(706)"); }

  @PostMapping("/requests")
  @Transactional
  public synchronized ResponseEntity<?> submit(@RequestBody Ticket input) {
    if (!valid(input.student()) || !text(input.problem(),800) || !text(input.contact(),200)
        || !input.contact().matches("[^\\s@]+@[^\\s@]+[.][^\\s@]+")
        || input.contact().toLowerCase(Locale.ROOT).endsWith("@ensa.ma"))
      return error(400,"Vérifiez votre identité, votre filière et votre e-mail personnel.");
    lock();
    String id=UUID.randomUUID().toString().substring(0,13).toUpperCase(Locale.ROOT);
    requests.put(id,new Ticket(id,input.student(),input.contact(),input.problem(),"NEW","",Instant.now().toString()));
    return ResponseEntity.status(201).body(Map.of("reference",id));
  }

  @GetMapping("/requests")
  public ResponseEntity<?> requests(@RequestHeader(value="Authorization",required=false) String auth) {
    if(!admin(auth)) return error(403,"Administration uniquement.");
    return ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore())
        .body(Map.of("requests",requests.values().stream().sorted(Comparator.comparing(Ticket::date).reversed()).toList()));
  }

  @PostMapping("/requests/{id}")
  @Transactional
  public synchronized ResponseEntity<?> resolve(@RequestHeader(value="Authorization",required=false) String auth,
        @PathVariable("id") String id, @RequestBody Decision d) {
    if(!admin(auth)) return error(403,"Administration uniquement.");
    lock();
    var agent=jwt.parseBearer(auth).email();
    Ticket t=requests.get(id);
    boolean direct="direct".equals(id);
    if(!direct && (t==null || !"NEW".equals(t.status()))) return error(409,"Dossier déjà traité ou inconnu.");
    if(d.reject() && !direct) {
      requests.put(id,new Ticket(id,t.student(),"","","REJECTED","",t.date()));
      audit.log("ACCESS_REJECT",agent,id);
      return ResponseEntity.ok(Map.of("message","Demande refusée."));
    }
    Student s=direct ? d.student() : t.student();
    if(!d.verified() || !valid(s) || !text(d.email(),120)) return error(400,"Vérifiez le dossier au guichet.");
    String address=d.email().trim().toLowerCase(Locale.ROOT);
    String initialPassword=d.temporaryPassword();
    boolean initialPasswordSet=initialPassword!=null && !initialPassword.isEmpty();
    if(initialPasswordSet && (!direct || d.existing()))
      return error(400,"Le mot de passe provisoire est réservé à la création directe d’un nouveau compte.");
    if(initialPasswordSet && (initialPassword.isBlank() || initialPassword.length()<LoginService.MIN_PASSWORD_LENGTH
        || initialPassword.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>72))
      return error(400,"Le mot de passe provisoire doit comporter au moins 8 caractères et au maximum 72 octets.");
    if(d.existing()) {
      if(!"ETUDIANT".equals(users.findRole(address))) return error(400,"Compte étudiant introuvable.");
      Student known=directory.get(address);
      if(known!=null && (!known.first().trim().equalsIgnoreCase(s.first().trim()) ||
          !known.last().trim().equalsIgnoreCase(s.last().trim())))
        return error(409,"Cette adresse est déjà attribuée à une autre identité.");
    } else {
      var result=users.createUserByAdmin(address,initialPasswordSet?initialPassword:UUID.randomUUID().toString(),"ETUDIANT");
      if(!result.success()) return error(result.outcome()==LoginService.Outcome.INVALID?400:409,result.message());
    }
    directory.put(address,s);
    if(!direct) requests.put(id,new Ticket(id,s,"","","DONE",address,t.date()));
    audit.log(d.existing()?"STUDENT_LINK":"STUDENT_ENROL",agent,id+" "+address);
    String code=d.existing() || initialPasswordSet ? "" : resets.requestReset(address).orElseThrow();
    return ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore())
        .body(Map.of("email",address,"code",code,"temporaryPasswordSet",initialPasswordSet));
  }

  public record SessionChange(String id,String action) {}
  @org.springframework.beans.factory.annotation.Autowired
  private com.smartcampus.notification.NotificationService inbox;

  @org.springframework.context.event.EventListener
  public void notifyGroup(SessionChange change) {
    var lesson=bookings.lessonFor(change.id());
    var slot=bookings.findById(change.id()).orElse(null);
    if(lesson==null || slot==null) return;
    String message=lesson.type()+" de "+lesson.module()+" · "+slot.roomId()+" · "
        +slot.start().replace("T"," ")+" · "+lesson.teacher();
    directory.forEach((address,student)->{
      if((student.track()+student.year()).equals(lesson.group()) && "ETUDIANT".equals(users.findRole(address)))
        inbox.notify(address,change.action(),message);
    });
  }

  private boolean staff(com.smartcampus.auth.UserRole role) {
    return role==com.smartcampus.auth.UserRole.ADMIN || role==com.smartcampus.auth.UserRole.PERSONNEL;
  }

  @PostMapping("/sessions")
  @Transactional
  public synchronized ResponseEntity<?> schedule(@RequestHeader(value="Authorization",required=false) String auth,
        @RequestBody Map<String,String> body) {
    var c=jwt.parseBearer(auth);
    if(c==null || !(staff(c.role()) || c.role().name().equals("PROFESSEUR"))) return error(403,"Accès refusé.");
    lock();
    String action=body.getOrDefault("action","ADD"), target=body.getOrDefault("target","");
    if(!Set.of("ADD","MOVE","CANCEL").contains(action)) return error(400,"Action invalide.");
    var lesson=action.equals("ADD")?null:bookings.lessonFor(target);
    var slot=action.equals("ADD")?null:bookings.findById(target).orElse(null);
    if(!action.equals("ADD") && (lesson==null || slot==null || !"CONFIRMED".equals(slot.status()) ||
         !java.time.LocalDateTime.parse(slot.start()).isAfter(java.time.LocalDateTime.now()))) return error(409,"Séance déjà commencée ou indisponible.");
    String group=lesson==null?body.get("group"):lesson.group();
    String name=lesson==null?body.get("module"):lesson.module();
    String semester=lesson==null?body.get("semester"):String.valueOf(lesson.semester());
    var module=com.smartcampus.booking.Programme.modules().stream().filter(m->m.name().equals(name)
        && m.group().equals(group) && !m.email().isEmpty() &&
        (semester==null || semester.equals("0") || String.valueOf(m.semester()).equals(semester))).findFirst().orElse(null);
    if(module==null || (!staff(c.role()) && !c.email().equals(module.email()))) return error(403,"Module non attribué.");
    String type=lesson==null?body.getOrDefault("type",""):lesson.type();
    if(!Set.of("Cours","TD","TP").contains(type)) return error(400,"Type non valide.");
    String reason=body.getOrDefault("reason","");
    if(!staff(c.role()) && !text(reason,500)) return error(400,"Indiquez le motif de la demande.");
    String room=action.equals("CANCEL")?slot.roomId():body.get("room"),
           start=action.equals("CANCEL")?slot.start():body.get("start"),
           end=action.equals("CANCEL")?slot.end():body.get("end");
    try {
      var a=java.time.LocalDateTime.parse(start); var z=java.time.LocalDateTime.parse(end);
      if(!a.isAfter(java.time.LocalDateTime.now()) || !z.isAfter(a) || !a.toLocalDate().equals(z.toLocalDate()))
        return error(400,"Choisissez une séance future sur une même journée.");
    }catch(Exception e){return error(400,"Horaires invalides.");}
    if(!action.equals("CANCEL") && !text(room,20)) return error(400,"Choisissez une salle.");
    var p=new Proposal(UUID.randomUUID().toString(),c.email(),action,target,module.group(),module.name(),module.semester(),type,room,start,end,reason,"PENDING",slot==null?"":slot.roomId()+"|"+slot.start()+"|"+slot.end());
    if(staff(c.role())) return apply(p,c.email());
    proposals.put(p.id(),p);
    audit.log("SESSION_REQUEST",c.email(),p.id());
    users.listUsersBrief().stream().filter(u->Set.of("ADMIN","PERSONNEL").contains(u.get("role")))
        .forEach(u->inbox.notify(u.get("email"),"Demande de planning",p.module()+" · "+p.group()+" · "+p.action()));
    return ResponseEntity.ok(Map.of("message","Demande transmise au personnel. Le planning reste inchangé.","id",p.id()));
  }

  private ResponseEntity<?> apply(Proposal p,String agent) {
    var module=com.smartcampus.booking.Programme.modules().stream().filter(m->m.group().equals(p.group()) && m.name().equals(p.module()) && m.semester()==p.semester()).findFirst().orElse(null);
    if(module==null) return error(400,"Module inconnu.");
    com.smartcampus.booking.BookingService.Result result;
    if(p.action().equals("ADD")) result=bookings.schedule(module,p.type(),p.room(),p.start(),p.end());
    else {
      var old=bookings.findById(p.target()).orElse(null);
      if(old==null || bookings.lessonFor(p.target())==null || !old.userEmail().equals(module.email()) || !"CONFIRMED".equals(old.status()))
        return error(409,"Séance indisponible.");
      if(p.original()!=null && !p.original().equals(old.roomId()+"|"+old.start()+"|"+old.end())) return error(409,"Le créneau a changé depuis cette demande. Demandez une nouvelle proposition.");
      result=p.action().equals("MOVE")?
        bookings.edit(p.target(),agent,com.smartcampus.auth.UserRole.PERSONNEL,p.room(),p.start(),p.end(),"Séance : "+p.module()):
        bookings.cancel(p.target(),agent,com.smartcampus.auth.UserRole.PERSONNEL);
    }
    if(!result.success()) return error(result.conflict()?409:400,result.message());
    var id=result.data().get(0).id();
    String label=switch(p.action()){case "MOVE"->"Séance modifiée";case "CANCEL"->"Séance annulée";default->"Nouvelle séance";};
    notifyGroup(new SessionChange(id,label));
    if(!agent.equals(module.email())) inbox.notify(module.email(),label,p.module()+" · "+p.room()+" · "+p.start());
    audit.log("SESSION_"+p.action(),agent,id);
    return ResponseEntity.ok(Map.of("message",label+".","id",id));
  }

  @GetMapping("/proposals")
  public ResponseEntity<?> proposals(@RequestHeader(value="Authorization",required=false) String auth) {
    var c=jwt.parseBearer(auth);
    if(c==null || !(staff(c.role()) || c.role().name().equals("PROFESSEUR"))) return error(403,"Accès refusé.");
    return ResponseEntity.ok(Map.of("proposals",proposals.values().stream()
        .filter(p->staff(c.role()) || p.owner().equals(c.email())).toList()));
  }

  @PostMapping("/proposals/{id}")
  @Transactional
  public synchronized ResponseEntity<?> decide(@RequestHeader(value="Authorization",required=false) String auth,
      @PathVariable String id,@RequestBody Map<String,Boolean> body) {
    var c=jwt.parseBearer(auth);
    if(c==null || !staff(c.role())) return error(403,"Validation réservée au personnel.");
    lock();
    var p=proposals.get(id);
    if(p==null || !"PENDING".equals(p.status())) return error(409,"Demande déjà traitée.");
    boolean approve=Boolean.TRUE.equals(body.get("approve"));
    if(approve){
      var result=apply(p,c.email()); if(!result.getStatusCode().is2xxSuccessful()) return result;
    }
    proposals.put(id,new Proposal(p.id(),p.owner(),p.action(),p.target(),p.group(),p.module(),p.semester(),p.type(),p.room(),p.start(),p.end(),p.reason(),approve?"CONFIRMED":"REJECTED",p.original()));
    inbox.notify(p.owner(),approve?"Demande de planning acceptée":"Demande de planning refusée",p.module()+" · "+p.start());
    audit.log(approve?"SESSION_APPROVE":"SESSION_REJECT",c.email(),id);
    return ResponseEntity.ok(Map.of("message",approve?"Demande acceptée.":"Demande refusée."));
  }

  @GetMapping("/me")
  public ResponseEntity<?> me(@RequestHeader(value="Authorization",required=false) String auth) {
    var c=jwt.parseBearer(auth);
    if(c==null || users.isLocked(c.email()) || !c.role().name().equals(users.findRole(c.email())))
      return error(403,"Session invalide.");
    Student s=directory.get(c.email());

    if(c.role().name().equals("ETUDIANT") && s==null)
      return error(409,"Demandez à la scolarité de rattacher votre compte à votre filière.");
    String group=c.role().name().equals("ETUDIANT") ? s.track()+s.year() : "";
    return ResponseEntity.ok(Map.of("group",group,"modules",com.smartcampus.booking.Programme.modules().stream().filter(m->group.isEmpty() || m.group().equals(group)).filter(m->!c.role().name().equals("PROFESSEUR") || m.email().equals(c.email())).toList(),"sessions",bookings.lessons(group,c.email(),c.role())));
  }
}
