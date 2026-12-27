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
    store = new com.smartcampus.persistence.CampusMap<>(db, "booking", Reservation.class);
    
  }


  private final RoomService roomService;
  private final LoginService loginService;
  private Map<String, Reservation> store = new ConcurrentHashMap<>();

  public BookingService(RoomService roomService, LoginService loginService) {
    this.roomService = roomService;
    this.loginService = loginService;
  }

  public record Lesson(String group,String module,String teacher,String type) {}
  private Map<String,Lesson> timetable = new ConcurrentHashMap<>();

  public List<Map<String,String>> lessons(String group,String email,UserRole role) {
    List<Map<String,String>> out=new ArrayList<>();
    timetable.forEach((id,l)->{
      if(role==UserRole.ETUDIANT && !group.equals(l.group())) return;
      Reservation r=store.get(id);
      if(r==null || !"CONFIRMED".equals(r.status()) ||
          (role==UserRole.PROFESSEUR && !email.equalsIgnoreCase(r.userEmail()))) return;
      out.add(Map.of("id",id,"group",l.group(),"module",l.module(),"type",l.type(),
          "teacher",l.teacher(),"start",r.start(),"end",r.end(),"room",r.roomId()));
    });
    out.sort(java.util.Comparator.comparing(row->row.get("start")));
    return out;
  }

  public void requestReview(Reservation r) {
    if(!"PENDING".equals(r.status())) return;
    loginService.listUsersBrief().stream()
      .filter(u -> ("ADMIN".equals(u.get("role")) || "PERSONNEL".equals(u.get("role")))
          && !"true".equals(u.get("locked")) && !r.userEmail().equalsIgnoreCase(u.get("email")))
      .forEach(u -> inbox.notify(u.get("email"),"Demande à valider",r.roomId()+" · "+r.start()+" · "+r.reason()));
  }

  public Lesson lessonFor(String id) { return timetable.get(id); }

  private boolean busy(String group,String email,LocalDateTime from,LocalDateTime to,String exclude) {
    for(var r:store.values()) {
      if(r.id().equals(exclude) || r.closed()) continue;
      if(!from.isBefore(parse(r.end())) || !to.isAfter(parse(r.start()))) continue;
      Lesson l=timetable.get(r.id());
      if((r.userEmail().equalsIgnoreCase(email) || (l!=null && group.equals(l.group())))
          && from.isBefore(parse(r.end())) && to.isAfter(parse(r.start()))) return true;
    }
    return false;
  }

  @org.springframework.transaction.annotation.Transactional
  public synchronized Result schedule(Programme.Module module,String type,String room,String start,String end) {
    return schedule(module,type,room,start,end,false);
  }

  @org.springframework.transaction.annotation.Transactional
  public synchronized Result schedule(Programme.Module module,String type,String room,String start,String end,boolean proposal) {
    if(sharedDb!=null) sharedDb.execute("select pg_advisory_xact_lock(703)");
    var from=parse(start); var to=parse(end);
    if(from==null || to==null || !from.isAfter(LocalDateTime.now()) || !to.isAfter(from)
        || !from.toLocalDate().equals(to.toLocalDate()) || room==null ||
        !roomService.findById(room).map(x->x.available()).orElse(false))
      return Result.bad("Choisissez une salle ouverte et un créneau futur sur une même journée.");
    if(busy(module.group(),module.email(),from,to,"")) return Result.conflict("Promotion ou enseignant déjà occupé.");
    Result result=create(module.email(),proposal?UserRole.PROFESSEUR:UserRole.PERSONNEL,room,start,end,false,null,type+" · "+module.name()+" · "+module.group());
    if(result.success()) timetable.put(result.data().get(0).id(),new Lesson(module.group(),module.name(),module.teacher(),type));
    return result;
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

  @org.springframework.transaction.annotation.Transactional
  public synchronized int joinWaitlist(String room, String start, String end, String email) {
    lockSchedule();
    var from=parse(start); var to=parse(end);
    if(from==null || to==null || !from.isAfter(LocalDateTime.now()) || !to.isAfter(from)
        || !roomService.findById(room).map(r->r.available()).orElse(false)) return 400;
    String rid=room.toUpperCase(Locale.ROOT);
    if(!hasOverlap(rid,from,to,null)) return 409;
    for(var r:store.values()) {
      if(r.userEmail().equalsIgnoreCase(email) && r.roomId().equalsIgnoreCase(rid)
          && !r.closed() && from.isBefore(parse(r.end())) && to.isAfter(parse(r.start()))) return 422;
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
      inbox.notify(w.owner(),open?"Créneau libéré":"Salle indisponible",
          room+" · "+w.start().replace('T',' ')+" — "+(open?
          "Revenez dans Réservations pour faire votre demande. Ce créneau ne vous est pas réservé.":
          "La salle est fermée. Choisissez une autre salle."));
      waits.remove(w.id());
      audit.log("WAIT_NOTIFY",w.owner(),w.id());
    }
  }

  public void clearAll() {
    timetable.clear();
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
            Instant.now().toString());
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
    return create(actorEmail,role,roomId,start,end,recurring,assigneeEmail,null);
  }

  @org.springframework.transaction.annotation.Transactional
  public synchronized Result create(String actorEmail, UserRole role, String roomId, String start,
      String end, boolean recurring, String assigneeEmail, String reason) {
    if(invalidReason(reason)) return Result.bad("Motif obligatoire, 500 caractères maximum.");
    if (sharedDb != null) sharedDb.execute("select pg_advisory_xact_lock(703)");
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
    if (recurring && endDt.isAfter(startDt.plusWeeks(1))) return Result.bad("Les occurrences se chevauchent.");
    if (role != UserRole.PROFESSEUR && role != UserRole.PERSONNEL && recurring) {
      return Result.bad("Les professeurs et le personnel peuvent créer une réservation récurrente.");
    }
    String rid = roomId.toUpperCase(Locale.ROOT);
    if (hasOverlap(rid, startDt, endDt, null)) {
      return Result.conflict("Cette salle est déjà réservée sur ce créneau. Choisissez un autre horaire ou une autre salle.");
    }
    List<Reservation> created = new ArrayList<>();
    String status = bookingStatusFor(role, actorEmail, userEmail);
    int occurrences = recurring ? 4 : 1;
    for (int i = 1; i < occurrences; i++) {
      if (hasOverlap(rid, startDt.plusWeeks(i), endDt.plusWeeks(i), null)) {
        return Result.conflict("Conflit sur une occurrence recurrente (semaine +" + i + ").");
      }
    }
    created.add(save(userEmail, rid, startDt, endDt, recurring, status, reason.strip()));
    if (occurrences > 1) {
      for (int i = 1; i < occurrences; i++) {
        LocalDateTime rs = startDt.plusWeeks(i);
        LocalDateTime re = endDt.plusWeeks(i);
        created.add(save(userEmail, rid, rs, re, true, status, reason.strip()));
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
      String userEmail, String roomId, LocalDateTime start, LocalDateTime end, boolean recurring, String status, String reason) {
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
      if (!r.roomId().equalsIgnoreCase(roomId) || r.closed()) {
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

  public Optional<Reservation> findById(String id) {
    return Optional.ofNullable(store.get(id));
  }

  @org.springframework.transaction.annotation.Transactional
  public synchronized Result edit(String id, String actor, UserRole role, String roomId, String start, String end) {
    var old=store.get(id);
    return edit(id,actor,role,roomId,start,end,old==null?null:old.reason());
  }

  private boolean invalidReason(String reason) {
    return reason==null || reason.isBlank() || reason.length()>500;
  }

  @org.springframework.transaction.annotation.Transactional
  public synchronized Result edit(String id, String actor, UserRole role, String roomId, String start, String end, String reason) {
    if(invalidReason(reason)) return Result.bad("Motif obligatoire, 500 caractères maximum.");
    if (sharedDb != null) sharedDb.execute("select pg_advisory_xact_lock(703)");
    Reservation r = store.get(id);
    if (r == null) return Result.bad("Réservation introuvable.");
    if (!r.userEmail().equalsIgnoreCase(actor) && role != UserRole.ADMIN && role != UserRole.PERSONNEL)
      return Result.forbidden("Modification non autorisée.");
    LocalDateTime from = parse(start), to = parse(end), now = LocalDateTime.now();
    if (r.closed() || !parse(r.start()).isAfter(now))
      return Result.bad("Cette réservation est annulée ou déjà commencée.");
    if (from == null || to == null || !from.isAfter(now) || !to.isAfter(from))
      return Result.bad("Choisissez un créneau futur avec une fin après le début.");
    if (!r.roomId().equalsIgnoreCase(roomId) || !roomService.findById(r.roomId()).map(x -> x.available()).orElse(false))
      return Result.bad("La salle initiale doit être disponible.");
    Lesson lesson=timetable.get(id);
    if(lesson!=null && r.reason()!=null && !r.reason().equals(reason.strip())) return Result.bad("Le motif de la séance est lié au module.");
    if(lesson!=null && (!from.toLocalDate().equals(to.toLocalDate()) || busy(lesson.group(),r.userEmail(),from,to,id)))
      return Result.conflict("Promotion ou enseignant indisponible sur ce créneau.");
    if (hasOverlap(r.roomId(), from, to, id)) return Result.conflict("Ce créneau est déjà réservé.");
    String status = "PENDING";
    Reservation updated = new Reservation(id, r.roomId(), r.userEmail(), from.toString(), to.toString(),
        status, r.recurring(), r.createdAt(), reason.strip());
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
    if (sharedDb != null) sharedDb.execute("select pg_advisory_xact_lock(703)");
    Reservation r = store.get(id);
    if (r == null) {
      return Result.bad("Reservation introuvable.");
    }
    if (r.closed() || !parse(r.start()).isAfter(LocalDateTime.now()))
      return Result.bad("Cette réservation est déjà annulée ou commencée.");
    boolean owner = r.userEmail().equalsIgnoreCase(userEmail);
    if (!owner && role != UserRole.ADMIN && role != UserRole.PERSONNEL) {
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
    if (sharedDb != null) sharedDb.execute("select pg_advisory_xact_lock(703)");

    Reservation r = store.get(id);
    if (r == null) {
      return Result.bad("Reservation introuvable.");
    }
    if (!canReview(r,actor,role)) return Result.forbidden("Validation non autorisée.");
    if (!parse(r.start()).isAfter(LocalDateTime.now()) || !roomService.findById(r.roomId()).map(x->x.available()).orElse(false))
      return Result.bad("Créneau passé ou salle fermée.");
    if (!"PENDING".equals(r.status())) {
      return Result.bad("Seules les reservations en attente peuvent etre validees.");
    }
    LocalDateTime start = parse(r.start());
    LocalDateTime end = parse(r.end());
    if (start != null && end != null && hasOverlap(r.roomId(), start, end, id)) {
      return Result.conflict("Conflit detecte lors de la validation.");
    }
    var lesson=timetable.get(id);
    if(lesson!=null && busy(lesson.group(),r.userEmail(),start,end,id))
      return Result.conflict("Enseignant ou promotion indisponible.");
    Reservation updated =
        new Reservation(r.id(), r.roomId(), r.userEmail(), r.start(), r.end(), "CONFIRMED", r.recurring(), r.createdAt(),r.reason());
    store.put(id, updated);
    return Result.ok(List.of(updated));
  }

  @org.springframework.beans.factory.annotation.Autowired
  private StudentDirectory directory;

  private boolean canReview(Reservation r,String actor,UserRole role) {
    return !r.userEmail().equalsIgnoreCase(actor) && (role==UserRole.ADMIN || role==UserRole.PERSONNEL);
  }

  public List<Map<String,Object>> pendingForTeacher(String teacher) {
    return store.values().stream().filter(r -> "PENDING".equals(r.status()) &&
        parse(r.start()).isAfter(LocalDateTime.now()) && canReview(r,teacher,UserRole.PROFESSEUR))
        .map(r -> toView(r)).toList();
  }

  @org.springframework.transaction.annotation.Transactional
  public synchronized Result reject(String id,UserRole role,String actor) {
    lockSchedule();
    var r=store.get(id);
    if(r==null || !canReview(r,actor,role)) return Result.forbidden("Refus non autorisé.");
    if(!"PENDING".equals(r.status()) || !parse(r.start()).isAfter(LocalDateTime.now()))
      return Result.bad("Demande non disponible.");
    var rejected=new Reservation(id,r.roomId(),r.userEmail(),r.start(),r.end(),"REJECTED",r.recurring(),r.createdAt(),r.reason());
    store.put(id,rejected);
    releaseWaits(r.roomId());
    return Result.ok(List.of(rejected));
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
    var lessonIds=new java.util.HashSet<>(timetable.keySet());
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
      var row=toView(r);
      row.put("lesson",lessonIds.contains(r.id()));
      out.add(row);
    }
    out.sort((a, b) -> String.valueOf(b.get("start")).compareTo(String.valueOf(a.get("start"))));
    return out;
  }

  private static boolean matchesHistoryFilter(Reservation r, HistoryFilter filter, LocalDateTime now) {
    if (filter == HistoryFilter.CANCELLED) {
      return "CANCELLED".equals(r.status());
    }
    if (r.closed()) {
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

  public boolean hasCommitments(String email) {
    if (sharedDb != null) sharedDb.execute("select pg_advisory_xact_lock(703)");
    return store.values().stream().anyMatch(r -> r.userEmail().equalsIgnoreCase(email)
        && matchesHistoryFilter(r,HistoryFilter.UPCOMING,LocalDateTime.now())) || !getWaitlist(email).isEmpty();
  }

  public int countActive() {
    return (int) store.values().stream().filter(r -> !r.closed() && parse(r.end()).isAfter(LocalDateTime.now())).count();
  }

  /** SC-50 : statistiques d'occupation par salle et par batiment. */
  public Map<String, Object> occupancyStats() {
    Map<String, Long> byRoom = new LinkedHashMap<>();
    Map<String, Long> byBuilding = new LinkedHashMap<>();
    store.values().stream()
        .filter(r -> "CONFIRMED".equals(r.status()) && parse(r.end()).isAfter(LocalDateTime.now()))
        .forEach(
            r -> {
              byRoom.merge(r.roomId(), 1L, Long::sum);
              roomService
                  .findById(r.roomId())
                  .ifPresent(room -> byBuilding.merge(room.building(), 1L, Long::sum));
            });
    long roomsWithBooking = byRoom.size();
    int roomCount = roomService.countRooms();
    Map<String, Object> stats = new LinkedHashMap<>();
    stats.put("byRoom", byRoom);
    stats.put("byBuilding", byBuilding);
    stats.put("totalActiveBookings", countActive());
    stats.put("total", countActive());
    stats.put("roomsWithActiveBooking", roomsWithBooking);
    stats.put("totalRooms", roomCount);
    return stats;
  }

  private Map<String, Object> toView(Reservation r) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("id", r.id());
    m.put("roomId", r.roomId());
    m.put("userEmail", r.userEmail());
    m.put("start", r.start());
    m.put("end", r.end());
    m.put("status", r.status());

    m.put("reason",r.reason()==null?"":r.reason());
    m.put("recurring", r.recurring());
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
