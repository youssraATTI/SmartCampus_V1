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

  @org.springframework.beans.factory.annotation.Autowired
  private org.springframework.context.ApplicationEventPublisher events;
  @org.springframework.beans.factory.annotation.Autowired
  private com.smartcampus.notification.Delivery delivery;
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

  @PostMapping("/waitlist")
  public ResponseEntity<?> joinWaitlist(@RequestHeader(value="Authorization",required=false) String auth,
      @RequestBody CreateBooking body) {
    var c=jwtAuth.parseBearer(auth);
    if(c==null) return unauthorized();
    if(c.role()!=com.smartcampus.auth.UserRole.ETUDIANT || !bookingService.activeAccount(c.email(),c.role())) return forbidden();
    int status=bookingService.joinWaitlist(body.roomId(),body.start(),body.end(),c.email());
    String message=switch(status) {
      case 201 -> "Inscription enregistrée. Vous serez prévenu si le créneau se libère.";
      case 200 -> "Vous êtes déjà inscrit pour ce créneau.";
      case 409 -> "Le créneau est libre. Envoyez une demande de réservation.";
      case 403 -> "Seuls les étudiants responsables autorisés peuvent rejoindre la liste d’attente.";
      case 422 -> "Vous avez déjà une réservation sur ce créneau.";
      case 412 -> "Le délai minimum de réservation de cette salle n’est pas respecté.";
      default -> "Vérifiez la salle et les horaires.";
    };
    return ResponseEntity.status(status).body(Map.of("message",message));
  }

  @GetMapping("/eligibility")
  public ResponseEntity<?> eligibility(@RequestHeader(value="Authorization",required=false) String auth) {
    var c=jwtAuth.parseBearer(auth);
    if(c==null) return unauthorized();
    if(!bookingService.activeAccount(c.email(),c.role())) return forbidden();
    return ResponseEntity.ok(Map.of("canRequest",bookingService.canRequest(c.email(),c.role()),
        "bookingResponsibility",bookingService.responsibility(c.email())));
  }

  @GetMapping("/availability")
  public ResponseEntity<?> availability(@RequestHeader(value="Authorization",required=false) String auth,
      @RequestParam String roomId) {
    var c=jwtAuth.parseBearer(auth);
    if(c==null) return unauthorized();
    if(!bookingService.activeAccount(c.email(),c.role())) return forbidden();
    return ResponseEntity.ok(Map.of("slots",bookingService.availability(roomId)));
  }

  @GetMapping("/waitlist")
  public ResponseEntity<?> getWaitlist(@RequestHeader(value="Authorization",required=false) String auth) {
    var c=jwtAuth.parseBearer(auth);
    if(c==null) return unauthorized();
    if(c.role()!=com.smartcampus.auth.UserRole.ETUDIANT || !bookingService.activeAccount(c.email(),c.role())) return forbidden();
    return ResponseEntity.ok(Map.of("waitlist",bookingService.getWaitlist(c.email())));
  }

  @DeleteMapping("/waitlist/{id}")
  public ResponseEntity<?> leave(@RequestHeader(value="Authorization",required=false) String auth,
      @PathVariable("id") String id) {
    var c=jwtAuth.parseBearer(auth);
    if(c==null) return unauthorized();
    if(c.role()!=com.smartcampus.auth.UserRole.ETUDIANT || !bookingService.activeAccount(c.email(),c.role())) return forbidden();
    if(!bookingService.leaveWaitlist(id,c.email())) return ResponseEntity.status(404).body(Map.of("message","Inscription introuvable."));
    return ResponseEntity.ok(Map.of("message","Inscription retirée."));
  }

  @GetMapping
  public ResponseEntity<?> list(
      @RequestHeader(value = "Authorization", required = false) String auth,
      @RequestParam(value = "period", defaultValue = "all") String period) {
    var claims = jwtAuth.parseBearer(auth);
    if (claims == null) {
      return unauthorized();
    }
    if (!roleAccess.canAccess(claims.role(), "booking") || !bookingService.activeAccount(claims.email(),claims.role())) {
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

  @GetMapping("/courses")
  public ResponseEntity<?> courses(@RequestHeader(value="Authorization", required=false) String auth) {
    var c = jwtAuth.parseBearer(auth);
    if (c == null) return unauthorized();
    if (c.role() != com.smartcampus.auth.UserRole.PROFESSEUR) return forbidden();
    audit.log("COURSES_VIEW", c.email(), "Réservations confirmées");
    var sessions = bookingService.lessons("",c.email(),c.role());
    var now = java.time.LocalDateTime.now();
    long minutes = 0, upcoming = 0;
    for(var session:sessions) {
      var start=java.time.LocalDateTime.parse(session.get("start"));
      if(start.isAfter(now)) upcoming++;
      minutes+=java.time.Duration.between(start,java.time.LocalDateTime.parse(session.get("end"))).toMinutes();
    }
    return ResponseEntity.ok(Map.of("count",sessions.size(),"minutes",minutes,"upcoming",upcoming));
  }

  @org.springframework.web.bind.annotation.PutMapping("/{id}")
  public ResponseEntity<?> edit(@PathVariable("id") String id,
      @RequestHeader(value="Authorization", required=false) String auth, @RequestBody CreateBooking body) {
    var c = jwtAuth.parseBearer(auth);
    if (c == null) return unauthorized();
    if (!roleAccess.canAccess(c.role(), "booking")) return forbidden();
    var result = bookingService.edit(id, c.email(), c.role(), body.roomId(), body.start(), body.end(),body.reason());
    if (result.forbidden()) return ResponseEntity.status(403).body(Map.of("message",result.message()));
    if (!result.success()) return ResponseEntity.status(result.conflict() ? 409 : 400).body(Map.of("message",result.message()));
    var booking = result.data().get(0);
    events.publishEvent(new SchoolController.SessionChange(id,"Séance modifiée"));
    audit.log("BOOKING_EDIT", c.email(), id + " " + booking.start() + " - " + booking.end());
    notifications.notify(booking.userEmail(), "Réservation modifiée", booking.roomId() + " · " + booking.start()
        + ("PENDING".equals(booking.status()) ? " · En attente de validation" : ""));
    return ResponseEntity.ok(Map.of("booking", booking));
  }

  @PostMapping
  public ResponseEntity<?> create(
      @RequestHeader(value = "Authorization", required = false) String auth, @RequestBody CreateBooking body) {
    var claims = jwtAuth.parseBearer(auth);
    if (claims == null) {
      return unauthorized();
    }
    if (!roleAccess.canAccess(claims.role(), "booking") || !bookingService.activeAccount(claims.email(),claims.role())) {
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
            body.assigneeEmail(),body.reason());
    if (result.forbidden()) return ResponseEntity.status(403).body(Map.of("message",result.message()));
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
      return ResponseEntity.badRequest().body(Map.of("message", result.message()));
    }
    var cancelled=result.data().get(0);
    delivery.event(cancelled.userEmail(),"Réservation annulée","Salle "+cancelled.roomId()+" · "+
        cancelled.start().replace('T',' ')+" — Consultez votre historique dans Réservations.");
    events.publishEvent(new SchoolController.SessionChange(id,"Séance annulée"));
    audit.log("BOOKING_CANCEL", claims.email(), id);
    return ResponseEntity.ok(Map.of("message", "Reservation annulee."));
  }

  @org.springframework.transaction.annotation.Transactional
  @GetMapping("/review")
  public ResponseEntity<?> review(@RequestHeader(value="Authorization",required=false) String auth) {
    var c=jwtAuth.parseBearer(auth);
    if(c==null) return unauthorized();
    if(!roleAccess.canAccess(c.role(),"rooms-manage") || !bookingService.activeAccount(c.email(),c.role())) return forbidden();
    return ResponseEntity.ok(Map.of("bookings",bookingService.pendingForReview()));
  }

  @PostMapping("/{id}/validate")
  public ResponseEntity<?> validate(
      @RequestHeader(value = "Authorization", required = false) String auth, @PathVariable String id) {
    var claims = jwtAuth.parseBearer(auth);
    if (claims == null) {
      return unauthorized();
    }
    BookingService.Result result = bookingService.validate(id, claims.role(),claims.email());
    if (result.forbidden()) {
      return forbidden();
    }
    if (result.conflict()) {
      return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("message", result.message()));
    }
    if (!result.success()) {
      return ResponseEntity.badRequest().body(Map.of("message", result.message()));
    }
    var confirmed = result.data().get(0);
    delivery.event(confirmed.userEmail(), "Réservation confirmée",
        "Votre réservation de la salle " + confirmed.roomId() + " du " + confirmed.start().replace('T', ' ') + " est confirmée.");
    audit.log("BOOKING_VALIDATE", claims.email(), id);
    return ResponseEntity.ok(Map.of("message", "Reservation validee.", "booking", result.data().get(0)));
  }

  @PostMapping("/{id}/reject")
  public ResponseEntity<?> reject(@RequestHeader(value="Authorization",required=false) String auth,@PathVariable String id) {
    var c=jwtAuth.parseBearer(auth);
    if(c==null) return unauthorized();
    var result=bookingService.reject(id,c.role(),c.email());
    if(result.forbidden()) return forbidden();
    if(!result.success()) return ResponseEntity.badRequest().body(Map.of("message",result.message()));
    var r=result.data().get(0);
    delivery.event(r.userEmail(),"Réservation refusée","Salle "+r.roomId()+" · "+r.start().replace('T',' '));
    audit.log("BOOKING_REJECT",c.email(),id);
    return ResponseEntity.ok(Map.of("message","Demande refusée."));
  }

  private static ResponseEntity<Map<String, String>> unauthorized() {
    return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Authentification requise."));
  }

  private static ResponseEntity<Map<String, String>> forbidden() {
    return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("message", "Acces refuse."));
  }

  public record CreateBooking(String roomId, String start, String end, boolean recurring, String assigneeEmail,String reason) {}
}