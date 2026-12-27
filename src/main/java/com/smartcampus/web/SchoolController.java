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
  public record Decision(Student student, String email, boolean verified, boolean existing, boolean reject) {}
  private final Map<String,Ticket> requests;
  private final Map<String,Student> directory;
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
  }

  @org.springframework.context.event.EventListener(org.springframework.boot.context.event.ApplicationReadyEvent.class)
  @Transactional
  public void initDemo() {
    lock();
    for(String email:List.of("salma.berrada@ensa.ma","yassine.amrani@ensa.ma"))
      if(!users.userExists(email)) users.createUserByAdmin(email,"Prof2026!","PROFESSEUR");
    if(users.userExists("samira.bennani@ensa.ma"))
      directory.putIfAbsent("samira.bennani@ensa.ma",new Student("Samira","Bennani","MGSI",3));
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
    if(d.existing()) {
      if(!"ETUDIANT".equals(users.findRole(address))) return error(400,"Compte étudiant introuvable.");
      Student known=directory.get(address);
      if(known!=null && (!known.first().trim().equalsIgnoreCase(s.first().trim()) ||
          !known.last().trim().equalsIgnoreCase(s.last().trim())))
        return error(409,"Cette adresse est déjà attribuée à une autre identité.");
    } else {
      var result=users.createUserByAdmin(address,UUID.randomUUID().toString(),"ETUDIANT");
      if(!result.success()) return error(result.outcome()==LoginService.Outcome.INVALID?400:409,result.message());
    }
    directory.put(address,s);
    if(!direct) requests.put(id,new Ticket(id,s,"","","DONE",address,t.date()));
    audit.log(d.existing()?"STUDENT_LINK":"STUDENT_ENROL",agent,id+" "+address);
    String code=d.existing() ? "" : resets.requestReset(address).orElseThrow();
    return ResponseEntity.ok().cacheControl(org.springframework.http.CacheControl.noStore())
        .body(Map.of("email",address,"code",code));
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

  @PostMapping("/sessions")
  @Transactional
  public ResponseEntity<?> schedule(@RequestHeader(value="Authorization",required=false) String auth,
        @RequestBody Map<String,String> body) {
    var c=jwt.parseBearer(auth);
    if(c==null || users.isLocked(c.email()) || !c.role().name().equals(users.findRole(c.email())))
      return error(403,"Accès refusé.");
    var module=com.smartcampus.booking.Programme.modules().stream().filter(m->m.name().equals(body.get("module"))
        && m.group().equals(body.get("group")) && !m.email().isEmpty()).findFirst().orElse(null);
    if(module==null || !(c.role().name().equals("ADMIN") || c.role().name().equals("PERSONNEL") ||
       (c.role().name().equals("PROFESSEUR") && c.email().equals(module.email())))) return error(403,"Module non attribué.");
    String type=body.getOrDefault("type","");
    if(type==null || !Set.of("Cours","TD","TP","Rattrapage").contains(type)) return error(400,"Type non valide.");
    boolean proposal=c.role().name().equals("PROFESSEUR");
    var result=bookings.schedule(module,type,body.get("room"),body.get("start"),body.get("end"),proposal);
    if(!result.success()) return error(result.conflict()?409:400,result.message());
    if(proposal) {
      bookings.requestReview(result.data().get(0));
      audit.log("SESSION_PROPOSE",c.email(),result.data().get(0).id());
      return ResponseEntity.ok(Map.of("message","Proposition en attente. Suivi dans Mes réservations."));
    }
    inbox.notify(module.email(),"Nouvelle séance",module.name()+" · "+body.get("start")+" · "+body.get("room"));
    notifyGroup(new SessionChange(result.data().get(0).id(),"Nouvelle séance"));
    audit.log("SESSION_CREATE",c.email(),result.data().get(0).id());
    return ResponseEntity.ok(Map.of("message","Séance ajoutée au planning."));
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
