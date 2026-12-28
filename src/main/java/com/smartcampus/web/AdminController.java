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
import com.smartcampus.booking.StudentDirectory;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.RequestParam;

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

  @org.springframework.beans.factory.annotation.Autowired
  private StudentDirectory directory;

  private Map<String,String> details(Map<String,String> user) {
    var row=new java.util.HashMap<>(user);
    String email=user.get("email");
    row.put("bookingResponsibility", loginService.bookingResponsibility(email));
    var s=directory.students.get(email);
    var n=directory.names.get(email);
    if(s!=null) {
      row.put("first",s.first()); row.put("last",s.last());
      row.put("track",s.track()); row.put("year",String.valueOf(s.year()));
    } else if(n!=null) {
      row.put("first",n.first()); row.put("last",n.last());
    }
    return row;
  }

  private static String field(Map<String,String> body,String key) {
    return java.util.Objects.toString(body.get(key),"").strip();
  }

  private static boolean validName(String name) {
    return !name.isBlank() && name.length()<=60 && name.chars().noneMatch(Character::isISOControl);
  }

  private static ResponseEntity<?> problem(int code,String message) {
    return ResponseEntity.status(code).body(Map.of("message",message));
  }

  @Transactional
  @DeleteMapping("/users")
  public ResponseEntity<?> deleteUser(@RequestHeader(value="Authorization",required=false) String auth,
      @RequestParam("email") String address) {
    loginService.lockDirectory();
    var c=requireAdmin(auth);
    if(c==null) return forbidden();
    String email=address.trim().toLowerCase(java.util.Locale.ROOT);
    if(c.email().equalsIgnoreCase(email)) return problem(403,"Impossible de supprimer votre propre compte.");
    if(!loginService.userExists(email)) return problem(404,"Compte introuvable.");
    if(bookingService.hasCommitments(email))
      return problem(409,"Terminez ou annulez les réservations et les inscriptions en liste d’attente avant la suppression.");
    loginService.retire(email);
    directory.students.remove(email);
    directory.names.remove(email);
    audit.log("USER_DELETE",c.email(),email);
    return ResponseEntity.ok(Map.of("message","Compte supprimé. Historique conservé."));
  }

  @Transactional
  @PutMapping("/users")
  public ResponseEntity<?> editUser(@RequestHeader(value="Authorization",required=false) String auth,
      @RequestBody Map<String,String> body) {
    loginService.lockDirectory();
    bookingService.lockAuthorizationChanges();
    var c=requireAdmin(auth);
    if(c==null) return forbidden();
    String email=field(body,"email").toLowerCase(java.util.Locale.ROOT);
    String first=field(body,"first"),last=field(body,"last"),role=field(body,"role");
    String old=loginService.findRole(email);
    if(old==null) return problem(404,"Compte introuvable.");
    if(!validName(first)||!validName(last)) return problem(400,"Prénom et nom requis (60 caractères maximum).");
    if(!java.util.Set.of("ADMIN","PERSONNEL","PROFESSEUR","ETUDIANT").contains(role))
      return problem(400,"Rôle invalide.");
    String track=field(body,"track"), year=field(body,"year");
    String responsibility=field(body,"bookingResponsibility");
    if(body.containsKey("bookingResponsibility") && !responsibility.isEmpty() &&
        (!role.equals("ETUDIANT") || !LoginService.BOOKING_RESPONSIBILITIES.contains(responsibility)))
      return problem(400,"Responsabilité de réservation invalide.");
    if(role.equals("ETUDIANT") && (!java.util.Set.of("MGSI","GI","IID").contains(track)||!year.matches("[123]")))
      return problem(400,"Sélectionnez une filière et une année valides.");
    if(!old.equals(role)) {
      if(email.equalsIgnoreCase(c.email())) return problem(403,"Vous ne pouvez pas modifier votre propre rôle.");
      var result=loginService.assignRole(email,role);
      if(!result.success()) return problem(400,result.message());
      audit.log("ROLE_CHANGE",c.email(),email+" -> "+role);
      delivery.event(email,"Changement de rôle","Votre nouveau rôle est "+role+". Reconnectez-vous.");
    }
    directory.names.put(email,new StudentDirectory.Name(first,last));
    if(role.equals("ETUDIANT"))
      directory.students.put(email,new StudentDirectory.Student(first,last,track,Integer.parseInt(year)));
    else directory.students.remove(email);
    if(role.equals("ETUDIANT") && body.containsKey("bookingResponsibility"))
      updateBookingResponsibility(c.email(),email,responsibility);
    audit.log("USER_UPDATE",c.email(),email);
    return ResponseEntity.ok(Map.of("message","Fiche enregistrée."));
  }

  /** An administrator can grant/revoke a student's reservation responsibility independently of their profile. */
  @Transactional
  @PutMapping("/users/booking-authorization")
  public ResponseEntity<?> bookingAuthorization(@RequestHeader(value="Authorization",required=false) String auth,
      @RequestBody Map<String,String> body) {
    loginService.lockDirectory();
    bookingService.lockAuthorizationChanges();
    var c=requireAdmin(auth);
    if(c==null) return forbidden();
    String email=field(body,"email").toLowerCase(java.util.Locale.ROOT);
    String responsibility=field(body,"bookingResponsibility");
    if(!"ETUDIANT".equals(loginService.findRole(email))) return problem(400,"Compte étudiant requis.");
    if(!body.containsKey("bookingResponsibility") ||
        (!responsibility.isEmpty() && !LoginService.BOOKING_RESPONSIBILITIES.contains(responsibility)))
      return problem(400,"Responsabilité invalide.");
    updateBookingResponsibility(c.email(),email,responsibility);
    return ResponseEntity.ok(Map.of("message","Autorisation de réservation enregistrée."));
  }

  private void updateBookingResponsibility(String actor,String email,String responsibility) {
    if(responsibility.equals(loginService.bookingResponsibility(email))) return;
    loginService.setBookingResponsibility(email,responsibility);
    audit.log("BOOKING_AUTHORIZATION",actor,email+" -> "+(responsibility.isEmpty()?"REVOKED":responsibility));
    delivery.event(email,"Droit de réservation",
        responsibility.isEmpty()?"Votre droit de demander une réservation a été retiré. Vos créneaux confirmés restent valides."
        :"La scolarité vous a autorisé à demander des réservations en tant que responsable étudiant.");
  }

  @GetMapping("/users")
  public ResponseEntity<?> users(@RequestHeader(value = "Authorization", required = false) String auth) {
    var claims = requireAdmin(auth);
    if (claims == null) {
      return forbidden();
    }
    return ResponseEntity.ok(Map.of("users", loginService.listUsersBrief().stream().map(this::details).toList()));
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

  @Transactional
  @PostMapping("/users")
  public ResponseEntity<?> createUser(
      @RequestHeader(value = "Authorization", required = false) String auth, @RequestBody Map<String, String> body) {
    var claims = requireAdmin(auth);
    if (claims == null) {
      return forbidden();
    }
    loginService.lockDirectory();
    String first=field(body,"first"),last=field(body,"last");
    if((!first.isEmpty() || !last.isEmpty()) && (!validName(first)||!validName(last)))
      return problem(400,"Prénom et nom requis (60 caractères maximum).");
    LoginService.OperationResult result =
        loginService.createUserByAdmin(body.get("email"), body.get("password"), body.get("role"));
    if (!result.success()) {
      HttpStatus status =
          result.outcome() == LoginService.Outcome.CONFLICT ? HttpStatus.CONFLICT : HttpStatus.BAD_REQUEST;
      return ResponseEntity.status(status).body(Map.of("message", result.message()));
    }
    if(!first.isEmpty()) directory.names.put(field(body,"email").toLowerCase(java.util.Locale.ROOT),new StudentDirectory.Name(first,last));
    audit.log("USER_CREATE", claims.email(), body.get("email"));
    return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("message", result.message()));
  }

  @Transactional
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
    loginService.lockDirectory();
    bookingService.lockAuthorizationChanges();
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