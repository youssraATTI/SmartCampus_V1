package com.smartcampus.web;

import com.smartcampus.audit.AuditService;
import com.smartcampus.auth.RoleAccessService;
import com.smartcampus.booking.BookingService;
import com.smartcampus.notification.NotificationService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.smartcampus.booking.BookingService.HistoryFilter;

import java.util.Map;

@RestController
@RequestMapping("/api/bookings")
public class BookingController {

  private final BookingService bookingService;
  private final JwtAuth jwtAuth;
  private final RoleAccessService roleAccess;
  private final NotificationService notifications;
  private final AuditService audit;

  public BookingController(
      BookingService bookingService,
      JwtAuth jwtAuth,
      RoleAccessService roleAccess,
      NotificationService notifications,
      AuditService audit) {
    this.bookingService = bookingService;
    this.jwtAuth = jwtAuth;
    this.roleAccess = roleAccess;
    this.notifications = notifications;
    this.audit = audit;
  }

  @GetMapping
  public ResponseEntity<?> list(
      @RequestHeader(value = "Authorization", required = false) String auth,
      @RequestParam(value = "period", defaultValue = "all") String period) {
    var claims = jwtAuth.parseBearer(auth);
    if (claims == null) {
      return unauthorized();
    }
    if (!roleAccess.canAccess(claims.role(), "booking")) {
      return forbidden();
    }
    HistoryFilter filter = parseHistoryPeriod(period);
    return ResponseEntity.ok(
        Map.of("bookings", bookingService.listFor(claims.email(), claims.role(), filter), "period", filter.name()));
  }

  private static HistoryFilter parseHistoryPeriod(String period) {
    if (period == null) {
      return HistoryFilter.ALL;
    }
    return switch (period.trim().toLowerCase()) {
      case "upcoming", "a-venir", "avenir" -> HistoryFilter.UPCOMING;
      case "past", "passees", "passe" -> HistoryFilter.PAST;
      case "cancelled", "annulees", "annule" -> HistoryFilter.CANCELLED;
      default -> HistoryFilter.ALL;
    };
  }

  @PostMapping
  public ResponseEntity<?> create(
      @RequestHeader(value = "Authorization", required = false) String auth, @RequestBody CreateBooking body) {
    var claims = jwtAuth.parseBearer(auth);
    if (claims == null) {
      return unauthorized();
    }
    if (!roleAccess.canAccess(claims.role(), "booking")) {
      return forbidden();
    }
    BookingService.Result result =
        bookingService.create(
            claims.email(),
            claims.role(),
            body.roomId(),
            body.start(),
            body.end(),
            body.recurring(),
            body.assigneeEmail());
    if (result.conflict()) {
      audit.log("BOOKING_CONFLICT", claims.email(), body.roomId());
      return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("message", result.message()));
    }
    if (!result.success()) {
      return ResponseEntity.badRequest().body(Map.of("message", result.message()));
    }
    String notified =
        result.data().isEmpty() ? claims.email() : result.data().get(0).userEmail();
    notifications.notify(notified, "Reservation enregistree", "Salle " + body.roomId() + " " + body.start());
    notifications.notify(
        notified,
        "Rappel reservation",
        "Votre creneau en salle "
            + body.roomId()
            + " commence le "
            + body.start()
            + ". Presentez-vous a l'heure au batiment concerne.");
    audit.log("BOOKING_CREATE", claims.email(), body.roomId() + " pour " + notified);
    return ResponseEntity.status(HttpStatus.CREATED)
        .body(Map.of("message", "Reservation creee.", "bookings", result.data()));
  }

  @DeleteMapping("/{id}")
  public ResponseEntity<?> cancel(
      @RequestHeader(value = "Authorization", required = false) String auth, @PathVariable String id) {
    var claims = jwtAuth.parseBearer(auth);
    if (claims == null) {
      return unauthorized();
    }
    BookingService.Result result = bookingService.cancel(id, claims.email(), claims.role());
    if (result.forbidden()) {
      return forbidden();
    }
    if (!result.success()) {
      return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("message", result.message()));
    }
    notifications.notify(claims.email(), "Reservation annulee", "Id " + id);
    audit.log("BOOKING_CANCEL", claims.email(), id);
    return ResponseEntity.ok(Map.of("message", "Reservation annulee."));
  }

  @PostMapping("/{id}/validate")
  public ResponseEntity<?> validate(
      @RequestHeader(value = "Authorization", required = false) String auth, @PathVariable String id) {
    var claims = jwtAuth.parseBearer(auth);
    if (claims == null) {
      return unauthorized();
    }
    BookingService.Result result = bookingService.validate(id, claims.role());
    if (result.forbidden()) {
      return forbidden();
    }
    if (result.conflict()) {
      return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("message", result.message()));
    }
    if (!result.success()) {
      return ResponseEntity.badRequest().body(Map.of("message", result.message()));
    }
    audit.log("BOOKING_VALIDATE", claims.email(), id);
    return ResponseEntity.ok(Map.of("message", "Reservation validee.", "booking", result.data().get(0)));
  }

  private static ResponseEntity<Map<String, String>> unauthorized() {
    return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Authentification requise."));
  }

  private static ResponseEntity<Map<String, String>> forbidden() {
    return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("message", "Acces refuse."));
  }

  public record CreateBooking(String roomId, String start, String end, boolean recurring, String assigneeEmail) {}
}