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

  private final RoomService roomService;
  private final LoginService loginService;
  private final Map<String, Reservation> store = new ConcurrentHashMap<>();

  public BookingService(RoomService roomService, LoginService loginService) {
    this.roomService = roomService;
    this.loginService = loginService;
  }

  public void clearAll() {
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

  public Result create(
      String actorEmail,
      UserRole role,
      String roomId,
      String start,
      String end,
      boolean recurring,
      String assigneeEmail) {
    String beneficiary = resolveBeneficiary(actorEmail, role, assigneeEmail);
    if (beneficiary == null) {
      if (role == UserRole.ADMIN) {
        return Result.bad("Indiquez l'e-mail de l'utilisateur concerne (@ensa.ma).");
      }
      return Result.bad("Utilisateur inconnu ou e-mail invalide.");
    }
    String userEmail = beneficiary;
    if (roomService.findById(roomId).isEmpty()) {
      return Result.bad("Salle introuvable.");
    }
    LocalDateTime startDt = parse(start);
    LocalDateTime endDt = parse(end);
    if (startDt == null || endDt == null) {
      return Result.bad("Dates invalides (format ISO local attendu).");
    }
    if (!endDt.isAfter(startDt)) {
      return Result.bad("La fin doit etre apres le debut.");
    }
    if (role == UserRole.ETUDIANT && recurring) {
      return Result.bad("La recurrence est reservee aux professeurs (SC-55).");
    }
    String rid = roomId.toUpperCase(Locale.ROOT);
    if (hasOverlap(rid, startDt, endDt, null)) {
      return Result.conflict("Conflit : la salle est deja reservee sur ce creneau (SC-57).");
    }
    List<Reservation> created = new ArrayList<>();
    String status = bookingStatusFor(role, actorEmail, userEmail);
    created.add(save(userEmail, rid, startDt, endDt, recurring, status));
    if (recurring && role == UserRole.PROFESSEUR) {
      for (int i = 1; i < 4; i++) {
        LocalDateTime rs = startDt.plusWeeks(i);
        LocalDateTime re = endDt.plusWeeks(i);
        if (hasOverlap(rid, rs, re, null)) {
          return Result.conflict("Conflit sur une occurrence recurrente (semaine +" + i + ").");
        }
        created.add(save(userEmail, rid, rs, re, true, status));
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
    if (actorRole == UserRole.ETUDIANT && beneficiaryEmail.equalsIgnoreCase(actorEmail)) {
      return "PENDING";
    }
    return "CONFIRMED";
  }

  private static String normalizeEmail(String email) {
    return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
  }

  private Reservation save(
      String userEmail, String roomId, LocalDateTime start, LocalDateTime end, boolean recurring, String status) {
    Reservation r =
        new Reservation(
            UUID.randomUUID().toString(),
            roomId,
            userEmail.toLowerCase(Locale.ROOT),
            start.toString(),
            end.toString(),
            status,
            recurring,
            Instant.now().toString());
    store.put(r.id(), r);
    return r;
  }

  public boolean hasOverlap(String roomId, LocalDateTime start, LocalDateTime end, String excludeId) {
    for (Reservation r : store.values()) {
      if (excludeId != null && excludeId.equals(r.id())) {
        continue;
      }
      if (!r.roomId().equalsIgnoreCase(roomId) || "CANCELLED".equals(r.status())) {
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

  public Result cancel(String id, String userEmail, UserRole role) {
    Reservation r = store.get(id);
    if (r == null) {
      return Result.bad("Reservation introuvable.");
    }
    boolean owner = r.userEmail().equalsIgnoreCase(userEmail);
    if (!owner && role != UserRole.ADMIN && role != UserRole.PERSONNEL) {
      return Result.forbidden("Annulation non autorisee.");
    }
    store.put(
        id,
        new Reservation(
            r.id(), r.roomId(), r.userEmail(), r.start(), r.end(), "CANCELLED", r.recurring(), r.createdAt()));
    return Result.ok(List.of(store.get(id)));
  }

  public Result validate(String id, UserRole role) {
    if (role != UserRole.ADMIN) {
      return Result.forbidden("Validation reservee a l'administration.");
    }
    Reservation r = store.get(id);
    if (r == null) {
      return Result.bad("Reservation introuvable.");
    }
    if (!"PENDING".equals(r.status())) {
      return Result.bad("Seules les reservations en attente peuvent etre validees.");
    }
    LocalDateTime start = parse(r.start());
    LocalDateTime end = parse(r.end());
    if (start != null && end != null && hasOverlap(r.roomId(), start, end, id)) {
      return Result.conflict("Conflit detecte lors de la validation.");
    }
    Reservation updated =
        new Reservation(r.id(), r.roomId(), r.userEmail(), r.start(), r.end(), "CONFIRMED", r.recurring(), r.createdAt());
    store.put(id, updated);
    return Result.ok(List.of(updated));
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
      out.add(toView(r));
    }
    out.sort((a, b) -> String.valueOf(b.get("start")).compareTo(String.valueOf(a.get("start"))));
    return out;
  }

  private static boolean matchesHistoryFilter(Reservation r, HistoryFilter filter, LocalDateTime now) {
    if (filter == HistoryFilter.CANCELLED) {
      return "CANCELLED".equals(r.status());
    }
    if ("CANCELLED".equals(r.status())) {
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

  public int countActive() {
    return (int) store.values().stream().filter(r -> !"CANCELLED".equals(r.status())).count();
  }

  /** SC-50 : statistiques d'occupation par salle et par batiment. */
  public Map<String, Object> occupancyStats() {
    Map<String, Long> byRoom = new LinkedHashMap<>();
    Map<String, Long> byBuilding = new LinkedHashMap<>();
    store.values().stream()
        .filter(r -> !"CANCELLED".equals(r.status()))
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

  private static Map<String, Object> toView(Reservation r) {
    Map<String, Object> m = new LinkedHashMap<>();
    m.put("id", r.id());
    m.put("roomId", r.roomId());
    m.put("userEmail", r.userEmail());
    m.put("start", r.start());
    m.put("end", r.end());
    m.put("status", r.status());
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