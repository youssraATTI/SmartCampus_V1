package com.smartcampus.booking;

import com.smartcampus.auth.UserRole;
import com.smartcampus.room.RoomService;
import com.smartcampus.service.LoginService;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class BookingService {

  private org.springframework.jdbc.core.JdbcTemplate sharedDb;

  @org.springframework.beans.factory.annotation.Autowired
  void configureStorage(org.springframework.jdbc.core.JdbcTemplate db,
      @org.springframework.beans.factory.annotation.Value("${campus.persistent:false}") boolean enabled) {
    if (!enabled) return;
    sharedDb = db;
    waits = new com.smartcampus.persistence.CampusMap<>(db,"booking-wait",Wait.class);
    timetable = new com.smartcampus.persistence.CampusMap<>(db,"school-session",Lesson.class);
    seededWeeks = new com.smartcampus.persistence.CampusMap<>(db,"school-seeded-week",String.class);
    store = new com.smartcampus.persistence.CampusMap<>(db, "booking", Reservation.class);
    
  }


  private final RoomService roomService;
  private final LoginService loginService;
  private Map<String, Reservation> store = new ConcurrentHashMap<>();

  public BookingService(RoomService roomService, LoginService loginService) {
    this.roomService = roomService;
    this.loginService = loginService;
  }

  public record Lesson(String group,String module,String teacher,String type,int semester) {}
  private Map<String,Lesson> timetable = new ConcurrentHashMap<>();
  private Map<String,String> seededWeeks = new ConcurrentHashMap<>();

  /** Initialise four teaching weeks per semester, preserving all existing decisions and reservations. */
  @org.springframework.transaction.annotation.Transactional
  public synchronized void seedTeachingWeeks() {
    lockSchedule();
    var today=java.time.LocalDate.now();
    var nextMonday=today.with(java.time.temporal.TemporalAdjusters.next(java.time.DayOfWeek.MONDAY));
    var existing=new ArrayList<>(store.values());
    var known=new java.util.HashMap<>(timetable);
    var catalog=roomService.listForRole(UserRole.ADMIN,true,null).stream()
        .map(r->String.valueOf(r.get("id"))).sorted().toList();
    if(catalog.isEmpty()) return;
    for(int parity=0;parity<2;parity++){
      var termStart=java.time.LocalDate.of(today.getYear(),parity==1?9:2,1);
      var termEnd=termStart.plusMonths(5);
      if(today.isAfter(termEnd.minusWeeks(4))) termStart=termStart.plusYears(1);
      // January belongs to the previous year's autumn semester.
      if(parity==1 && today.getMonthValue()==1 && today.getDayOfMonth()<5) termStart=termStart.minusYears(1);
      var first=termStart.with(java.time.temporal.TemporalAdjusters.nextOrSame(java.time.DayOfWeek.MONDAY));
      if(nextMonday.isAfter(first)) first=nextMonday;
      for(int w=0;w<4;w++){
        var monday=first.plusWeeks(w);
        String key=parity+":"+monday;
        if(seededWeeks.containsKey(key)) continue;
        final int semesterParity=parity;
        for(String track:List.of("MGSI","GI","IID")){
          var modules=Programme.modules().stream().filter(m->m.group().startsWith(track) && m.semester()%2==semesterParity && !m.email().isBlank()).toList();
          var preferred=switch(track){case "MGSI"->"A-105";case "GI"->"C-012";default->"B-LAB1";};
          var rooms=new ArrayList<>(catalog); if(rooms.remove(preferred)) rooms.add(0,preferred);
          int cursor=0;
          for(var module:modules){
            boolean placed=false;
            for(int offset=0;offset<30 && !placed;offset++){
              int n=(cursor+offset)%30;
              var from=monday.plusDays(n%5).atTime(8,0).plusMinutes(90L*(n/5)+(n/5>=3?30:0));
              var to=from.plusMinutes(90);
              if(!from.isAfter(LocalDateTime.now())) continue;
              for(String room:rooms){
                boolean conflict=existing.stream().filter(BookingService::active).anyMatch(r->{
                  if(!from.isBefore(parse(r.end()))||!to.isAfter(parse(r.start()))) return false;
                  var l=known.get(r.id());
                  return r.roomId().equalsIgnoreCase(room)||r.userEmail().equalsIgnoreCase(module.email())||(l!=null&&l.group().equals(module.group()));
                });
                if(conflict) continue;
                var r=save(module.email(),room,from,to,false,"CONFIRMED","Séance : "+module.name());
                var l=new Lesson(module.group(),module.name(),module.teacher(),module.name().toLowerCase(Locale.ROOT).contains("devops")?"TP":"Cours",module.semester());
                timetable.put(r.id(),l); known.put(r.id(),l); existing.add(r);
                cursor=(n+1)%30; placed=true; break;
              }
            }
          }
        }
        seededWeeks.put(key,"done");
      }
    }
  }

  public List<Map<String,String>> lessons(String group,String email,UserRole role) {
    List<Map<String,String>> out=new ArrayList<>();
    var reservationSnapshot=new java.util.HashMap<>(store);
    timetable.forEach((id,l)->{
      if(role==UserRole.ETUDIANT && !group.equals(l.group())) return;
      Reservation r=reservationSnapshot.get(id);
      if(r==null || !"CONFIRMED".equals(r.status()) ||
          (role==UserRole.PROFESSEUR && !email.equalsIgnoreCase(r.userEmail()))) return;
      out.add(Map.of("id",id,"group",l.group(),"module",l.module(),"type",l.type(),
          "teacher",l.teacher(),"start",r.start(),"end",r.end(),"room",r.roomId(),"semester",String.valueOf(l.semester()>0?l.semester():Programme.modules().stream().filter(m->m.group().equals(l.group()) && m.name().equals(l.module())).mapToInt(Programme.Module::semester).findFirst().orElse(1))));
    });
    out.sort(java.util.Comparator.comparing(row->row.get("start")));
    return out;
  }

  public Lesson lessonFor(String id) { return timetable.get(id); }

  private boolean busy(String group,String email,LocalDateTime from,LocalDateTime to,String exclude) {
    var teaching=new java.util.HashMap<>(timetable);
    for(var r:store.values()) {
      if(r.id().equals(exclude) || !active(r)) continue;
      Lesson l=teaching.get(r.id());
      if((r.userEmail().equalsIgnoreCase(email) || (l!=null && group.equals(l.group())))
          && from.isBefore(parse(r.end())) && to.isAfter(parse(r.start()))) return true;
    }
    return false;
  }

  @org.springframework.transaction.annotation.Transactional
  public synchronized Result schedule(Programme.Module module,String type,String room,String start,String end) {
    if(sharedDb!=null) sharedDb.execute("select pg_advisory_xact_lock(703)");
    var from=parse(start); var to=parse(end);
    if(from==null || to==null || !from.isAfter(LocalDateTime.now()) || !to.isAfter(from)
        || !from.toLocalDate().equals(to.toLocalDate()) || room==null ||
        !roomService.findById(room).map(x->x.available()).orElse(false))
      return Result.bad("Choisissez une salle ouverte et un créneau futur sur une même journée.");
    if(busy(module.group(),module.email(),from,to,"")) return Result.conflict("Promotion ou enseignant déjà occupé.");
    if(hasOverlap(room,from,to,null)) return Result.conflict("Salle déjà occupée.");
    Reservation r=save(module.email(),room.toUpperCase(Locale.ROOT),from,to,false,"CONFIRMED","Séance : "+module.name());
    timetable.put(r.id(),new Lesson(module.group(),module.name(),module.teacher(),type,module.semester()));
    return Result.ok(List.of(r));
  }

  // SC-30 / SC-58, based on Fané's PR #50. Only expose a user's own requests.
  public record Wait(String id,String roomId,String start,String end,String owner) {}
  private Map<String,Wait> waits = new ConcurrentHashMap<>();
  @org.springframework.beans.factory.annotation.Autowired
  private com.smartcampus.notification.NotificationService inbox;
  @org.springframework.beans.factory.annotation.Autowired
  private com.smartcampus.audit.AuditService audit;

  private void lockSchedule() {
    if(sharedDb!=null) sharedDb.execute("select pg_advisory_xact_lock(703)");
  }

  /** Serialize administrator privilege changes with reservation decisions in PostgreSQL. */
  public void lockAuthorizationChanges() { lockSchedule(); }

  @org.springframework.transaction.annotation.Transactional
  public synchronized int joinWaitlist(String room, String start, String end, String email) {
    lockSchedule();
    if(!loginService.canRequestBooking(email,UserRole.ETUDIANT)) return 403;
    var from=parse(start); var to=parse(end);
    if(from==null || to==null || !from.isAfter(LocalDateTime.now()) || !to.isAfter(from)
        || !roomService.findById(room).map(r->r.available()).orElse(false)) return 400;
    if (advanceError(room, from, LocalDateTime.now()) != null) return 412;
    String rid=room.toUpperCase(Locale.ROOT);
    if(!hasOverlap(rid,from,to,null)) return 409;
    for(var r:store.values()) {
      if(r.userEmail().equalsIgnoreCase(email) && r.roomId().equalsIgnoreCase(rid)
          && active(r) && from.isBefore(parse(r.end())) && to.isAfter(parse(r.start()))) return 422;
    }
    for(var w:waits.values()) {
      if(w.owner().equalsIgnoreCase(email) && w.roomId().equals(rid)
          && w.start().equals(from.toString()) && w.end().equals(to.toString())) return 200;
    }
    String id=UUID.randomUUID().toString();
    waits.put(id,new Wait(id,rid,from.toString(),to.toString(),email));
    audit.log("WAIT_JOIN",email,id+" "+rid);
    inbox.notify(email,"Liste d’attente",rid+" · "+from.toString().replace('T',' ')+" — Vous serez prévenu si le créneau se libère.");
    return 201;
  }

  public List<Map<String,String>> getWaitlist(String owner) {
    return waits.values().stream().filter(w->w.owner().equalsIgnoreCase(owner) && parse(w.start()).isAfter(LocalDateTime.now()))
        .sorted(java.util.Comparator.comparing(Wait::start))
        .map(w->Map.of("id",w.id(),"roomId",w.roomId(),"start",w.start(),"end",w.end())).toList();
  }

  @org.springframework.transaction.annotation.Transactional
  public synchronized boolean leaveWaitlist(String id,String email) {
    lockSchedule();
    Wait w=waits.get(id);
    if(w==null || !w.owner().equalsIgnoreCase(email)) return false;
    waits.remove(id);
    audit.log("WAIT_LEAVE",email,id);
    return true;
  }

  private void releaseWaits(String room) {
    var now=LocalDateTime.now();
    for(var w:new ArrayList<>(waits.values())) {
      if(!parse(w.start()).isAfter(now)) { waits.remove(w.id()); continue; }
      if(!w.roomId().equalsIgnoreCase(room) || hasOverlap(room,parse(w.start()),parse(w.end()),null)) continue;
      boolean open=roomService.findById(room).map(r->r.available()).orElse(false);
      String deadline = advanceError(room, parse(w.start()), now);
      boolean requestable = open && deadline == null;
      inbox.notify(w.owner(),requestable?"Créneau libéré":"Créneau non réservable",
          room+" · "+w.start().replace('T',' ')+" — "+(!open?
          "La salle est fermée. Choisissez une autre salle.":deadline != null ? deadline :
          "Revenez dans Réservations pour faire votre demande. Ce créneau ne vous est pas réservé."));
      waits.remove(w.id());
      audit.log("WAIT_NOTIFY",w.owner(),w.id());
    }
  }

  public void clearAll() {
    timetable.clear();
    seededWeeks.clear();
    waits.clear();
    store.clear();
  }

  /** Reservation initiale pour la demonstration (bootstrap). */
  public void seedDemo(
      String userEmail,
      String roleName,
      String roomId,
      LocalDateTime start,
      LocalDateTime end,
      boolean recurring,
      String status) {
    if (roomService.findById(roomId).isEmpty()) {
      return;
    }
    String id = UUID.randomUUID().toString();
    Reservation r =
        new Reservation(
            id,
            roomId.toUpperCase(Locale.ROOT),
            userEmail.toLowerCase(Locale.ROOT),
            start.toString(),
            end.toString(),
            status,
            recurring,
            Instant.now().toString(),"");
    store.put(id, r);
  }

  @org.springframework.transaction.annotation.Transactional
  public synchronized Result create(
      String actorEmail,
      UserRole role,
      String roomId,
      String start,
      String end,
      boolean recurring,
      String assigneeEmail) {
    return create(actorEmail,role,roomId,start,end,recurring,assigneeEmail,"Réservation");
  }

  @org.springframework.transaction.annotation.Transactional
  public synchronized Result create(String actorEmail, UserRole role, String roomId, String start,
      String end, boolean recurring, String assigneeEmail, String reason) {
    lockSchedule();
    if (!loginService.canRequestBooking(actorEmail,role)) return Result.forbidden("Réservation réservée aux étudiants responsables autorisés et aux comptes actifs.");
    if (!validReason(reason)) return Result.bad("Indiquez un motif de réservation (1 à 500 caractères).");
    String beneficiary = resolveBeneficiary(actorEmail, role, assigneeEmail);
    if (beneficiary == null) {
      if (role == UserRole.ADMIN) {
        return Result.bad("Indiquez l'e-mail de l'utilisateur concerne (@ensa.ma).");
      }
      return Result.bad("Utilisateur inconnu ou e-mail invalide.");
    }
    String userEmail = beneficiary;
    if (!roomService.findById(roomId).map(room -> room.available()).orElse(false)) {
      return Result.bad("Salle introuvable ou fermée.");
    }
    LocalDateTime startDt = parse(start);
    LocalDateTime endDt = parse(end);
    if (startDt == null || endDt == null) {
      return Result.bad("Dates invalides (format ISO local attendu).");
    }
    if (!endDt.isAfter(startDt)) {
      return Result.bad("La fin doit etre apres le debut.");
    }
    if (!startDt.isAfter(LocalDateTime.now())) return Result.bad("Choisissez un créneau futur.");
    String advance = advanceError(roomId, startDt, LocalDateTime.now());
    if (advance != null) return Result.bad(advance);
    if (recurring && endDt.isAfter(startDt.plusWeeks(1))) return Result.bad("Les occurrences se chevauchent.");
    if (role != UserRole.PROFESSEUR && role != UserRole.PERSONNEL && recurring) {
      return Result.bad("Les professeurs et le personnel peuvent créer une réservation récurrente.");
    }
    String rid = roomId.toUpperCase(Locale.ROOT);
    if (blocksRequest(rid, startDt, endDt, null, role==UserRole.PROFESSEUR)) {
      return Result.conflict("Cette salle est déjà réservée sur ce créneau. Choisissez un autre horaire ou une autre salle.");
    }
    List<Reservation> created = new ArrayList<>();
    String status = bookingStatusFor(role, actorEmail, userEmail);
    int occurrences = recurring ? 4 : 1;
    for (int i = 1; i < occurrences; i++) {
      if (blocksRequest(rid, startDt.plusWeeks(i), endDt.plusWeeks(i), null, role==UserRole.PROFESSEUR)) {
        return Result.conflict("Conflit sur une occurrence recurrente (semaine +" + i + ").");
      }
    }
    created.add(save(userEmail, rid, startDt, endDt, recurring, status,reason.trim()));
    if (occurrences > 1) {
      for (int i = 1; i < occurrences; i++) {
        LocalDateTime rs = startDt.plusWeeks(i);
        LocalDateTime re = endDt.plusWeeks(i);
        created.add(save(userEmail, rid, rs, re, true, status,reason.trim()));
      }
    }
    return Result.ok(created);
  }

  private String resolveBeneficiary(String actorEmail, UserRole role, String assigneeEmail) {
    String actor = normalizeEmail(actorEmail);
    if (role == UserRole.ADMIN) {
      if (assigneeEmail == null || assigneeEmail.isBlank()) {
        return null;
      }
      String target = normalizeEmail(assigneeEmail);
      if (!loginService.userExists(target)) {
        return null;
      }
      return target;
    }
    if (role == UserRole.PERSONNEL && assigneeEmail != null && !assigneeEmail.isBlank()) {
      String target = normalizeEmail(assigneeEmail);
      if (!loginService.userExists(target)) {
        return null;
      }
      return target;
    }
    return actor;
  }

  private static String bookingStatusFor(UserRole actorRole, String actorEmail, String beneficiaryEmail) {
    if (actorRole == UserRole.ETUDIANT || actorRole == UserRole.PROFESSEUR) {
      return "PENDING";
    }
    return "CONFIRMED";
  }

  private static String normalizeEmail(String email) {
    return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
  }

  private Reservation save(
      String userEmail, String roomId, LocalDateTime start, LocalDateTime end, boolean recurring, String status,String reason) {
    Reservation r =
        new Reservation(
            UUID.randomUUID().toString(),
            roomId,
            userEmail.toLowerCase(Locale.ROOT),
            start.toString(),
            end.toString(),
            status,
            recurring,
            Instant.now().toString(),reason);
    store.put(r.id(), r);
    return r;
  }

  public boolean hasOverlap(String roomId, LocalDateTime start, LocalDateTime end, String excludeId) {
    for (Reservation r : store.values()) {
      if (excludeId != null && excludeId.equals(r.id())) {
        continue;
      }
      if (!r.roomId().equalsIgnoreCase(roomId) || !active(r)) {
        continue;
      }
      LocalDateTime rs = parse(r.start());
      LocalDateTime re = parse(r.end());
      if (rs == null || re == null) {
        continue;
      }
      if (start.isBefore(re) && end.isAfter(rs)) {
        return true;
      }
    }
    return false;
  }

  private List<Reservation> overlaps(String roomId, LocalDateTime start, LocalDateTime end, String excludeId) {
    return store.values().stream().filter(r -> !r.id().equals(excludeId) && active(r)
        && r.roomId().equalsIgnoreCase(roomId) && parse(r.start())!=null && parse(r.end())!=null
        && start.isBefore(parse(r.end())) && end.isAfter(parse(r.start()))).toList();
  }

  private boolean pendingStudent(Reservation r) {
    return "PENDING".equals(r.status()) && "ETUDIANT".equals(loginService.findRole(r.userEmail()));
  }

  private boolean priorityProfessor(Reservation r) {
    return "PENDING".equals(r.status()) && "PROFESSEUR".equals(loginService.findRole(r.userEmail()));
  }

  private boolean blocksRequest(String room,LocalDateTime start,LocalDateTime end,String exclude,boolean professor) {
    return overlaps(room,start,end,exclude).stream().anyMatch(r -> !professor || !pendingStudent(r));
  }

  public enum SlotStatus {
    FREE, PRIORITY, PENDING, RESERVED, COURSE, CLOSED, LEAD_TIME;

    public boolean requestable() { return this == FREE || this == PRIORITY; }
  }

  /** A minimum lead time applies at submission, not later at approval. */
  private String advanceError(String roomId, LocalDateTime start, LocalDateTime now) {
    int hours = roomService.findById(roomId).map(com.smartcampus.room.Room::advanceHours).orElse(0);
    if (hours == 0 || !start.isBefore(now.plusHours(hours))) return null;
    return "Cette salle doit être réservée au moins " + (hours == 168 ? "7 jours" : hours + " h")
        + " à l’avance. Choisissez un créneau ultérieur.";
  }

  /** Availability of a specific interval, without exposing the identity of other requesters. */
  public SlotStatus slotStatus(String room, LocalDateTime start, LocalDateTime end, UserRole role) {
    if (!roomService.findById(room).map(r -> r.available()).orElse(false)) return SlotStatus.CLOSED;
    if (advanceError(room, start, LocalDateTime.now()) != null) return SlotStatus.LEAD_TIME;
    var conflicts = overlaps(room, start, end, null);
    if (conflicts.isEmpty()) return SlotStatus.FREE;
    if (conflicts.stream().anyMatch(r -> "CONFIRMED".equals(r.status()) && timetable.containsKey(r.id())))
      return SlotStatus.COURSE;
    if (conflicts.stream().anyMatch(r -> "CONFIRMED".equals(r.status()))) return SlotStatus.RESERVED;
    // Identical exception to blocksRequest: a professor may compete only with pending student requests.
    if (role == UserRole.PROFESSEUR && conflicts.stream().allMatch(this::pendingStudent))
      return SlotStatus.PRIORITY;
    return SlotStatus.PENDING;
  }

  public List<Map<String,String>> availability(String room) {
    var now=LocalDateTime.now();
    return store.values().stream().filter(r -> active(r) && r.roomId().equalsIgnoreCase(room)
        && parse(r.end()).isAfter(now)).sorted(java.util.Comparator.comparing(Reservation::start))
        .limit(40).map(r -> Map.of("start",r.start(),"end",r.end(),"status",r.status())).toList();
  }

  public boolean canRequest(String email,UserRole role) { return loginService.canRequestBooking(email,role); }
  public boolean activeAccount(String email,UserRole role) { return loginService.activeRole(email,role); }
  public String responsibility(String email) { return loginService.bookingResponsibility(email); }

  public Optional<Reservation> findById(String id) {
    return Optional.ofNullable(store.get(id));
  }

  @org.springframework.transaction.annotation.Transactional
  public synchronized Result edit(String id, String actor, UserRole role, String roomId, String start, String end) {
    var previous=store.get(id);
    return edit(id,actor,role,roomId,start,end,previous==null?"":previous.reason().isBlank()?"Réservation":previous.reason());
  }

  @org.springframework.transaction.annotation.Transactional
  public synchronized Result edit(String id, String actor, UserRole role, String roomId, String start, String end,String reason) {
    lockSchedule();
    if (!loginService.canRequestBooking(actor,role) && !activeManager(actor,role)) return Result.forbidden("Vous n’êtes pas autorisé à modifier une réservation.");
    if (!validReason(reason)) return Result.bad("Indiquez un motif de réservation (1 à 500 caractères).");
    Reservation r = store.get(id);
    if (r == null) return Result.bad("Réservation introuvable.");
    if ((timetable.containsKey(id) || !r.userEmail().equalsIgnoreCase(actor)) && !manager(role))
      return Result.forbidden("Modification non autorisée.");
    LocalDateTime from = parse(start), to = parse(end), now = LocalDateTime.now();
    if (!active(r) || !parse(r.start()).isAfter(now))
      return Result.bad("Cette réservation est annulée ou déjà commencée.");
    if (from == null || to == null || !from.isAfter(now) || !to.isAfter(from))
      return Result.bad("Choisissez un créneau futur avec une fin après le début.");
    if (!roomService.findById(roomId).map(x -> x.available()).orElse(false))
      return Result.bad("La salle doit être disponible.");
    Lesson lesson=timetable.get(id);
    if (lesson == null && (!r.roomId().equalsIgnoreCase(roomId) || !parse(r.start()).equals(from) || !parse(r.end()).equals(to))) {
      String advance = advanceError(roomId, from, now);
      if (advance != null) return Result.bad(advance);
    }
    if(lesson!=null && (!from.toLocalDate().equals(to.toLocalDate()) || busy(lesson.group(),r.userEmail(),from,to,id)))
      return Result.conflict("Promotion ou enseignant indisponible sur ce créneau.");
    String status = manager(role) ? r.status() : "PENDING";
    boolean professor = "PENDING".equals(status) && "PROFESSEUR".equals(loginService.findRole(r.userEmail()));
    if (blocksRequest(roomId, from, to, id, professor)) return Result.conflict("Ce créneau est déjà réservé.");
    Reservation updated = new Reservation(id, roomId.toUpperCase(Locale.ROOT), r.userEmail(), from.toString(), to.toString(),
        status, r.recurring(), r.createdAt(),reason.trim());
    store.put(id, updated);
    releaseWaits(r.roomId());
    return Result.ok(List.of(updated));
  }

  public Map<String, Object> courseStats(String email) {
    long minutes = 0;
    int count = 0, upcoming = 0;
    var now = LocalDateTime.now();
    for (Reservation r : store.values()) {
      if (!r.userEmail().equalsIgnoreCase(email) || !"CONFIRMED".equals(r.status())) continue;
      count++;
      if (parse(r.start()).isAfter(now)) upcoming++;
      minutes += java.time.Duration.between(parse(r.start()), parse(r.end())).toMinutes();
    }
    return Map.of("count", count, "upcoming", upcoming, "minutes", minutes);
  }

  @org.springframework.transaction.annotation.Transactional
  public synchronized Result cancel(String id, String userEmail, UserRole role) {
    lockSchedule();
    if(!loginService.activeRole(userEmail,role) && !activeManager(userEmail,role)) return Result.forbidden("Compte non autorisé.");
    Reservation r = store.get(id);
    if (r == null) {
      return Result.bad("Reservation introuvable.");
    }
    if (!active(r) || !parse(r.start()).isAfter(LocalDateTime.now()))
      return Result.bad("Cette réservation est déjà annulée ou commencée.");
    boolean owner = r.userEmail().equalsIgnoreCase(userEmail);
    if ((!owner || timetable.containsKey(id)) && !manager(role)) {
      return Result.forbidden("Annulation non autorisee.");
    }
    store.put(
        id,
        new Reservation(
            r.id(), r.roomId(), r.userEmail(), r.start(), r.end(), "CANCELLED", r.recurring(), r.createdAt(),r.reason()));
    releaseWaits(r.roomId());
    return Result.ok(List.of(store.get(id)));
  }

  @org.springframework.transaction.annotation.Transactional
  public synchronized Result validate(String id, UserRole role, String actor) {
    lockSchedule();
    if(!manager(role) || !loginService.activeRole(actor,role)) return Result.forbidden("Validation non autorisée.");

    Reservation r = store.get(id);
    if (r == null) {
      return Result.bad("Reservation introuvable.");
    }
    if (!parse(r.start()).isAfter(LocalDateTime.now()) || !roomService.findById(r.roomId()).map(x->x.available()).orElse(false))
      return Result.bad("Créneau passé ou salle fermée.");
    if (!canReview(r,actor,role)) return Result.forbidden("Validation non autorisée.");
    if (!"PENDING".equals(r.status())) {
      return Result.bad("Seules les reservations en attente peuvent etre validees.");
    }
    LocalDateTime start = parse(r.start());
    LocalDateTime end = parse(r.end());
    String beneficiaryRole=loginService.findRole(r.userEmail());
    if(beneficiaryRole==null || !loginService.canRequestBooking(r.userEmail(),UserRole.fromString(beneficiaryRole)))
      return Result.conflict("Le demandeur n’est plus autorisé. Refusez la demande ou rétablissez son droit.");
    boolean professor=priorityProfessor(r);
    var conflicts=overlaps(r.roomId(),start,end,id);
    if(conflicts.stream().anyMatch(other -> !professor || !pendingStudent(other)))
      return Result.conflict(conflicts.stream().anyMatch(this::priorityProfessor)
          ? "Une demande de professeur est prioritaire sur ce créneau. Traitez-la d’abord."
          : "Conflit détecté lors de la validation.");
    Reservation updated =
        new Reservation(r.id(), r.roomId(), r.userEmail(), r.start(), r.end(), "CONFIRMED", r.recurring(), r.createdAt(),r.reason());
    store.put(id, updated);
    // Only overlapping, still-pending student requests are displaced; confirmed bookings are never overridden.
    for(var other:conflicts) {
      store.put(other.id(),new Reservation(other.id(),other.roomId(),other.userEmail(),other.start(),other.end(),
          "REJECTED",other.recurring(),other.createdAt(),other.reason()));
      inbox.notify(other.userEmail(),"Demande refusée — priorité pédagogique",
          "Salle "+other.roomId()+" · "+other.start().replace('T',' ')+" : une demande prioritaire d’un professeur a été confirmée.");
      audit.log("BOOKING_PRIORITY_REJECT",actor,other.id()+" -> "+id);
    }
    if(!conflicts.isEmpty()) releaseWaits(r.roomId());
    return Result.ok(List.of(updated));
  }

  @org.springframework.beans.factory.annotation.Autowired
  private StudentDirectory directory;

  // The school workflow passes PERSONNEL for both administrator and personnel.
  // Both have identical edit/cancel permissions, but the real account must still be an active manager.
  private boolean activeManager(String email,UserRole suppliedRole) {
    return manager(suppliedRole) &&
        (loginService.activeRole(email,UserRole.ADMIN) || loginService.activeRole(email,UserRole.PERSONNEL));
  }
  private static boolean manager(UserRole role) { return role==UserRole.ADMIN || role==UserRole.PERSONNEL; }
  private static boolean active(Reservation r) { return !"CANCELLED".equals(r.status()) && !"REJECTED".equals(r.status()); }
  private static boolean validReason(String reason) { return reason!=null && !reason.isBlank() && reason.length()<=500; }
  private boolean canReview(Reservation r,String actor,UserRole role) {
    return manager(role);
  }

  @org.springframework.transaction.annotation.Transactional
  public synchronized Result reject(String id,UserRole role,String actor) {
    lockSchedule();
    if(!manager(role) || !loginService.activeRole(actor,role)) return Result.forbidden("Refus non autorisé.");
    Reservation r=store.get(id);
    if(r==null || !"PENDING".equals(r.status()) || !parse(r.start()).isAfter(LocalDateTime.now()))
      return Result.bad("Seules les demandes futures en attente peuvent être refusées.");
    Reservation updated=new Reservation(r.id(),r.roomId(),r.userEmail(),r.start(),r.end(),"REJECTED",r.recurring(),r.createdAt(),r.reason());
    store.put(id,updated); releaseWaits(r.roomId());
    return Result.ok(List.of(updated));
  }

  public List<Map<String,Object>> pendingForReview() {
    return store.values().stream().filter(r -> "PENDING".equals(r.status()) &&
        parse(r.start()).isAfter(LocalDateTime.now())).sorted(java.util.Comparator.comparing(this::priorityProfessor).reversed().thenComparing(Reservation::start)).map(this::toView).toList();
  }

  public enum HistoryFilter {
    ALL,
    UPCOMING,
    PAST,
    CANCELLED
  }

  public List<Map<String, Object>> listFor(String userEmail, UserRole role) {
    return listFor(userEmail, role, HistoryFilter.ALL);
  }

  /** SC-59 : historique filtre (a venir, passees, annulees). */
  public List<Map<String, Object>> listFor(String userEmail, UserRole role, HistoryFilter filter) {
    HistoryFilter period = filter == null ? HistoryFilter.ALL : filter;
    LocalDateTime now = LocalDateTime.now();
    List<Map<String, Object>> out = new ArrayList<>();
    var teachingIds=new java.util.HashSet<>(timetable.keySet());
    for (Reservation r : store.values()) {
      if (role == UserRole.ETUDIANT && !r.userEmail().equalsIgnoreCase(userEmail)) {
        continue;
      }
      if (role == UserRole.PROFESSEUR && !r.userEmail().equalsIgnoreCase(userEmail)) {
        continue;
      }
      if (!matchesHistoryFilter(r, period, now)) {
        continue;
      }
      if(teachingIds.contains(r.id())) continue;
      out.add(toView(r));
    }
    out.sort((a, b) -> String.valueOf(b.get("start")).compareTo(String.valueOf(a.get("start"))));
    return out;
  }

  private static boolean matchesHistoryFilter(Reservation r, HistoryFilter filter, LocalDateTime now) {
    if (filter == HistoryFilter.CANCELLED) {
      return !active(r);
    }
    if (!active(r)) {
      return filter == HistoryFilter.ALL;
    }
    LocalDateTime end = parse(r.end());
    if (end == null) {
      return filter == HistoryFilter.ALL;
    }
    boolean upcoming = end.isAfter(now);
    return switch (filter) {
      case UPCOMING -> upcoming;
      case PAST -> !upcoming;
      default -> true;
    };
  }

  /** Deletion is serialized with reservation writes; the room service also holds the database lock. */
  public synchronized RoomService.OperationResult deleteRoom(String roomId) {
    return roomService.delete(roomId, id -> {
      var now = LocalDateTime.now();
      return store.values().stream().anyMatch(r -> r.roomId().equalsIgnoreCase(id)
              && active(r) && parse(r.end()).isAfter(now))
          || waits.values().stream().anyMatch(w -> w.roomId().equalsIgnoreCase(id)
              && parse(w.start()).isAfter(now));
    });
  }

  public boolean hasCommitments(String email) {
    if (sharedDb != null) sharedDb.execute("select pg_advisory_xact_lock(703)");
    return store.values().stream().anyMatch(r -> r.userEmail().equalsIgnoreCase(email)
        && matchesHistoryFilter(r,HistoryFilter.UPCOMING,LocalDateTime.now())) || !getWaitlist(email).isEmpty();
  }

  public int countActive() {
    var teachingIds=new java.util.HashSet<>(timetable.keySet());
    return (int) store.values().stream().filter(r -> active(r) && !teachingIds.contains(r.id())).count();
  }

  /** SC-50 : statistiques d'occupation par salle et par batiment. */
  public Map<String, Object> occupancyStats() {
    Map<String, Long> byRoom = new LinkedHashMap<>();
    var teachingIds=new java.util.HashSet<>(timetable.keySet());
    Map<String, Long> byBuilding = new LinkedHashMap<>();
    var snapshot = new ArrayList<>(store.values());
    snapshot.stream()
        .filter(r -> active(r) && !teachingIds.contains(r.id()))
        .forEach(r -> {
          byRoom.merge(r.roomId(), 1L, Long::sum);
          roomService.findById(r.roomId())
              .ifPresent(room -> byBuilding.merge(room.building(), 1L, Long::sum));
        });
    long total = byRoom.values().stream().mapToLong(Long::longValue).sum();
    Map<String, Object> stats = new LinkedHashMap<>();
    stats.put("byRoom", byRoom);
    stats.put("byBuilding", byBuilding);
    stats.put("totalActiveBookings", total);
    stats.put("total", total);
    stats.put("roomsWithActiveBooking", byRoom.size());
    stats.put("totalRooms", roomService.countRooms());

    var today=java.time.LocalDate.now();
    var open=roomService.listForRole(UserRole.ADMIN,true,null);
    var confirmed=snapshot.stream().filter(r->"CONFIRMED".equals(r.status())).toList();
    var blocked=snapshot.stream().filter(r->"CONFIRMED".equals(r.status()) || "PENDING".equals(r.status())).toList();
    Map<String,long[]> roomTotals=new LinkedHashMap<>();
    List<Map<String,Object>> dayRows=new ArrayList<>(), roomRows=new ArrayList<>();
    long[] totalMinutes=new long[3]; // capacity, confirmed, pending-only
    for (var room:open) roomTotals.put(String.valueOf(room.get("id")),new long[3]);
    for(int day=0;day<7;day++){
      var date=today.plusDays(day);
      if(date.getDayOfWeek().getValue()>5) continue;
      var from=date.atTime(8,0); var to=date.atTime(18,0);
      long[] daily=new long[3];
      for(var room:open){
        String id=String.valueOf(room.get("id"));
        long occupied=unionMinutes(confirmed,id,from,to);
        long pending=unionMinutes(blocked,id,from,to)-occupied;
        long[] minutes={600,occupied,pending};
        for(int i=0;i<3;i++){
          roomTotals.get(id)[i]+=minutes[i];
          daily[i]+=minutes[i];
          totalMinutes[i]+=minutes[i];
        }
      }
      var row=occupancyRow(daily);
      row.put("date",date.toString());
      dayRows.add(row);
    }
    for(var room:open){
      String id=String.valueOf(room.get("id"));
      var row=occupancyRow(roomTotals.get(id));
      row.put("roomId",id);
      row.put("building",room.get("building"));
      roomRows.add(row);
    }
    stats.put("occupancyRate",occupancyRate(totalMinutes[1],totalMinutes[0]));
    stats.put("occupiedHours",totalMinutes[1]/60.0);
    stats.put("availableHours",totalMinutes[0]/60.0);
    stats.put("pendingHours",totalMinutes[2]/60.0);
    stats.put("freeHours",(totalMinutes[0]-totalMinutes[1]-totalMinutes[2])/60.0);
    stats.put("openRooms",open.size());
    stats.put("occupancyByRoom",roomRows);
    stats.put("occupancyByDay",dayRows);
    stats.put("periodStart",today.toString()); stats.put("periodEnd",today.plusDays(6).toString());
    return stats;
  }

  private static double occupancyRate(long occupied,long capacity) {
    return capacity==0?0:Math.round(1000.0*occupied/capacity)/10.0;
  }

  private static Map<String,Object> occupancyRow(long[] minutes) {
    Map<String,Object> row=new LinkedHashMap<>();
    row.put("capacityMinutes",minutes[0]);
    row.put("confirmedMinutes",minutes[1]);
    row.put("pendingMinutes",minutes[2]);
    row.put("freeMinutes",minutes[0]-minutes[1]-minutes[2]);
    row.put("occupancyRate",occupancyRate(minutes[1],minutes[0]));
    return row;
  }

  private record TimeSpan(LocalDateTime start,LocalDateTime end) {}

  /** Merge intersecting intervals so that a room-minute is never counted twice. */
  private static long unionMinutes(List<Reservation> reservations,String room,LocalDateTime from,LocalDateTime to) {
    List<TimeSpan> spans=new ArrayList<>();
    for(var r:reservations){
      if(!room.equals(r.roomId())) continue;
      var a=parse(r.start()); var b=parse(r.end());
      if(a==null || b==null) continue;
      var start=a.isAfter(from)?a:from; var end=b.isBefore(to)?b:to;
      if(start.isBefore(end)) spans.add(new TimeSpan(start,end));
    }
    spans.sort(java.util.Comparator.comparing(TimeSpan::start));
    long seconds=0;
    LocalDateTime start=null,end=null;
    for(var span:spans){
      if(start==null || span.start().isAfter(end)){
        if(start!=null) seconds+=java.time.Duration.between(start,end).getSeconds();
        start=span.start(); end=span.end();
      }else if(span.end().isAfter(end)) end=span.end();
    }
    if(start!=null) seconds+=java.time.Duration.between(start,end).getSeconds();
    return seconds/60;
  }

  private Map<String, Object> toView(Reservation r) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("id", r.id());
    m.put("roomId", r.roomId());
    m.put("userEmail", r.userEmail());
    m.put("start", r.start());
    m.put("end", r.end());
    m.put("status", r.status());
    m.put("recurring", r.recurring());
    m.put("reason",r.reason());
    String role=loginService.findRole(r.userEmail());
    m.put("requesterRole",role==null?"":role);
    m.put("bookingResponsibility",loginService.bookingResponsibility(r.userEmail()));
    m.put("priority",priorityProfessor(r));
    m.put("priorityConflict",pendingStudent(r) && overlaps(r.roomId(),parse(r.start()),parse(r.end()),r.id())
        .stream().anyMatch(this::priorityProfessor));
    m.put("requesterAuthorized",role!=null && loginService.canRequestBooking(r.userEmail(),UserRole.fromString(role)));
    return m;
  }

  private static LocalDateTime parse(String value) {
    if (value == null || value.isBlank()) {
      return null;
    }
    try {
      return LocalDateTime.parse(value.trim());
    } catch (DateTimeParseException ex) {
      return null;
    }
  }

  public record Result(boolean success, boolean conflict, boolean forbidden, String message, List<Reservation> data) {
    static Result ok(List<Reservation> data) {
      return new Result(true, false, false, null, data);
    }

    static Result bad(String msg) {
      return new Result(false, false, false, msg, List.of());
    }

    static Result conflict(String msg) {
      return new Result(false, true, false, msg, List.of());
    }

    static Result forbidden(String msg) {
      return new Result(false, false, true, msg, List.of());
    }
  }
}
