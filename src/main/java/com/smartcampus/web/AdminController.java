package com.smartcampus.web;

import com.smartcampus.audit.AuditService;
import com.smartcampus.auth.RoleAccessService;
import com.smartcampus.booking.BookingService;
import com.smartcampus.room.RoomService;
import com.smartcampus.notification.NotificationService;
import com.smartcampus.service.LoginService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/admin")
public class AdminController {

  private final JwtAuth jwtAuth;
  private final RoleAccessService roleAccess;
  private final LoginService loginService;
  private final RoomService roomService;
  private final BookingService bookingService;
  private final AuditService audit;
  private final NotificationService notifications;

  public AdminController(
      JwtAuth jwtAuth,
      RoleAccessService roleAccess,
      LoginService loginService,
      RoomService roomService,
      BookingService bookingService,
      AuditService audit,
      NotificationService notifications) {
    this.jwtAuth = jwtAuth;
    this.roleAccess = roleAccess;
    this.loginService = loginService;
    this.roomService = roomService;
    this.bookingService = bookingService;
    this.audit = audit;
    this.notifications = notifications;
  }

  @GetMapping("/rooms/catalog-export")
  public ResponseEntity<?> roomCatalogue(@RequestHeader(value="Authorization",required=false) String auth) {
    var c=jwtAuth.parseBearer(auth);
    if(c==null || !roleAccess.canAccess(c.role(),"rooms-manage")) return forbidden();
    audit.log("ROOM_EXPORT",c.email(),"Catalogue CSV");
    return ResponseEntity.ok(Map.of("rooms",roomService.listForRole(c.role(),false,null)));
  }

  @GetMapping("/export")
  public ResponseEntity<?> exportStats(@RequestHeader(value="Authorization",required=false) String auth) {
    var c = requireAdmin(auth);
    if (c == null) return forbidden();
    audit.log("STATS_EXPORT", c.email(), "CSV");
    return ResponseEntity.ok(bookingService.occupancyStats());
  }

  @PostMapping("/announcements")
  public ResponseEntity<?> announce(@RequestHeader(value="Authorization",required=false) String auth,
      @RequestBody Map<String,String> body) {
    var c = jwtAuth.parseBearer(auth);
    if (c == null || !roleAccess.canAccess(c.role(),"personnel") || loginService.isLocked(c.email())
        || !c.role().name().equals(loginService.findRole(c.email()))) return forbidden();
    String title = body.get("title"), message = body.get("message");
    if (title == null || title.isBlank() || title.length()>100 || message == null || message.isBlank() || message.length()>1000)
      return ResponseEntity.badRequest().body(Map.of("message","Titre ou contenu invalide."));
    var recipients = loginService.listUsersBrief();
    for (var user : recipients)
      delivery.event(user.get("email"), "Annonce · " + title.trim(), message.trim());
    audit.log("ANNOUNCEMENT", c.email(), "Destinataires : " + recipients.size());
    return ResponseEntity.ok(Map.of("message","Annonce publiée.", "count", recipients.size()));
  }

  @org.springframework.beans.factory.annotation.Autowired
  private com.smartcampus.notification.Delivery delivery;

  @GetMapping("/dashboard")
  public ResponseEntity<?> dashboard(@RequestHeader(value = "Authorization", required = false) String auth) {
    var claims = requireAdmin(auth);
    if (claims == null) {
      return forbidden();
    }
    audit.log("DASHBOARD_VIEW", claims.email(), "Vue globale");
    return ResponseEntity.ok(
        Map.of(
            "users", loginService.countUsers(),
            "rooms", roomService.countRooms(),
            "activeBookings", bookingService.countActive(),
            "auditEvents", audit.count(),
            "occupancy", bookingService.occupancyStats()));
  }

  @GetMapping("/audit")
  public ResponseEntity<?> auditLog(@RequestHeader(value = "Authorization", required = false) String auth) {
    var claims = requireAdmin(auth);
    if (claims == null) {
      return forbidden();
    }
    return ResponseEntity.ok(Map.of("events", audit.listRecent(50)));
  }

  @GetMapping("/users")
  public ResponseEntity<?> users(@RequestHeader(value = "Authorization", required = false) String auth) {
    var claims = requireAdmin(auth);
    if (claims == null) {
      return forbidden();
    }
    return ResponseEntity.ok(Map.of("users", loginService.listUsersBrief()));
  }

  /** Annuaire campus pour affectation de réservation (admin + personnel). */
  @GetMapping("/directory")
  public ResponseEntity<?> campusDirectory(
      @RequestHeader(value = "Authorization", required = false) String auth) {
    var claims = jwtAuth.parseBearer(auth);
    if (claims == null) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Authentification requise."));
    }
    if (!roleAccess.canAccess(claims.role(), "admin")
        && !roleAccess.canAccess(claims.role(), "personnel")) {
      return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("message", "Acces refuse."));
    }
    return ResponseEntity.ok(Map.of("users", loginService.listUsersBrief()));
  }

  @PostMapping("/users/unlock")
  public ResponseEntity<?> unlock(
      @RequestHeader(value = "Authorization", required = false) String auth, @RequestBody Map<String, String> body) {
    var claims = requireAdmin(auth);
    if (claims == null) {
      return forbidden();
    }
    String email = body.get("email");
    if (email == null || !loginService.userExists(email))
      return ResponseEntity.badRequest().body(Map.of("message", "Compte introuvable."));
    loginService.unlockAccount(email);
    notifications.notify(email, "Accès rétabli", "Votre compte a été débloqué par un administrateur.");
    audit.log("USER_UNLOCK", claims.email(), email);
    return ResponseEntity.ok(Map.of("message", "Compte debloque."));
  }

  @PostMapping("/users/lock")
  public ResponseEntity<?> lock(
      @RequestHeader(value = "Authorization", required = false) String auth, @RequestBody Map<String, String> body) {
    var claims = requireAdmin(auth);
    if (claims == null) {
      return forbidden();
    }
    String email = body.get("email");
    if (email == null || email.isBlank()) {
      return ResponseEntity.badRequest().body(Map.of("message", "E-mail requis."));
    }
    if (!loginService.userExists(email)) {
      return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("message", "Utilisateur introuvable."));
    }
    if (claims.email().equalsIgnoreCase(email.trim())) return forbidden();
    loginService.lockAccount(email);
    audit.log("USER_LOCK", claims.email(), email);
    notifications.notify(
        email.toLowerCase().trim(),
        "Compte verrouille (SC-65)",
        "Votre compte a ete desactive par un administrateur. Demandez un deblocage via le support campus.");
    return ResponseEntity.ok(Map.of("message", "Compte desactive (bloque)."));
  }

  @PostMapping("/users")
  public ResponseEntity<?> createUser(
      @RequestHeader(value = "Authorization", required = false) String auth, @RequestBody Map<String, String> body) {
    var claims = requireAdmin(auth);
    if (claims == null) {
      return forbidden();
    }
    LoginService.OperationResult result =
        loginService.createUserByAdmin(body.get("email"), body.get("password"), body.get("role"));
    if (!result.success()) {
      HttpStatus status =
          result.outcome() == LoginService.Outcome.CONFLICT ? HttpStatus.CONFLICT : HttpStatus.BAD_REQUEST;
      return ResponseEntity.status(status).body(Map.of("message", result.message()));
    }
    audit.log("USER_CREATE", claims.email(), body.get("email"));
    return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("message", result.message()));
  }

  @PutMapping("/users/role")
  public ResponseEntity<?> role(
      @RequestHeader(value = "Authorization", required = false) String auth, @RequestBody Map<String, String> body) {
    var claims = requireAdmin(auth);
    if (claims == null) {
      return forbidden();
    }
    String email = body.get("email");
    if (email != null && claims.email().equalsIgnoreCase(email.trim()))
      return ResponseEntity.badRequest().body(Map.of("message", "Vous ne pouvez pas modifier votre propre rôle."));
    LoginService.OperationResult result = loginService.assignRole(email, body.get("role"));
    if (!result.success()) {
      return ResponseEntity.badRequest().body(Map.of("message", result.message()));
    }
    audit.log("ROLE_CHANGE", claims.email(), email + " -> " + body.get("role"));
    delivery.event(email.trim(), "Changement de rôle", "Votre nouveau rôle est " + loginService.findRole(email)
        + ". Reconnectez-vous pour accéder à votre nouvel espace.");
    return ResponseEntity.ok(Map.of("message", result.message()));
  }

  @GetMapping("/occupancy")
  public ResponseEntity<?> occupancy(@RequestHeader(value = "Authorization", required = false) String auth) {
    var claims = jwtAuth.parseBearer(auth);
    if (claims == null) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Authentification requise."));
    }
    if (!roleAccess.canAccess(claims.role(), "personnel") && !roleAccess.canAccess(claims.role(), "admin")) {
      return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("message", "Acces refuse."));
    }
    return ResponseEntity.ok(bookingService.occupancyStats());
  }

  private com.smartcampus.auth.JwtTokenService.JwtClaims requireAdmin(String auth) {
    var claims = jwtAuth.parseBearer(auth);
    if (claims == null || !roleAccess.canAccess(claims.role(), "admin")
        || loginService.isLocked(claims.email()) || !"ADMIN".equals(loginService.findRole(claims.email()))) {
      return null;
    }
    return claims;
  }

  private static ResponseEntity<Map<String, String>> forbidden() {
    return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("message", "Acces admin requis."));
  }
}