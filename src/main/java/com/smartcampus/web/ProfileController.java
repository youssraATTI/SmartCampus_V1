package com.smartcampus.web;

import com.smartcampus.notification.NotificationService;
import com.smartcampus.service.LoginService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/profile")
public class ProfileController {

  private final JwtAuth jwtAuth;
  private final LoginService loginService;
  private final NotificationService notifications;

  public ProfileController(JwtAuth jwtAuth, LoginService loginService, NotificationService notifications) {
    this.jwtAuth = jwtAuth;
    this.loginService = loginService;
    this.notifications = notifications;
  }

  @org.springframework.beans.factory.annotation.Autowired
  private com.smartcampus.notification.Delivery delivery;

  @PutMapping
  public ResponseEntity<?> savePreference(@RequestHeader(value="Authorization",required=false) String auth,
      @RequestBody Map<String,Boolean> body) {
    var claims=jwtAuth.parseBearer(auth);
    if(claims==null) return ResponseEntity.status(401).build();
    if(body.get("notificationsEnabled")==null) return ResponseEntity.badRequest().body(Map.of("message","Préférence requise."));
    delivery.setPreference(claims.email(),body.get("notificationsEnabled"));
    return ResponseEntity.ok(Map.of("message","Préférences enregistrées."));
  }

  @GetMapping
  public ResponseEntity<?> profile(@RequestHeader(value = "Authorization", required = false) String auth) {
    var claims = jwtAuth.parseBearer(auth);
    if (claims == null) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Authentification requise."));
    }
    return ResponseEntity.ok(
        Map.of(
            "email", claims.email(),
            "role", claims.role().name(),
            "notificationsEnabled", delivery.wantsMail(claims.email()),
            "mailConfigured", delivery.mailEnabled(),
            "locked", loginService.isLocked(claims.email()),
            "notifications", notifications.countForUser(claims.email())));
  }

  @PutMapping("/password")
  public ResponseEntity<?> password(
      @RequestHeader(value = "Authorization", required = false) String auth, @RequestBody PasswordBody body) {
    var claims = jwtAuth.parseBearer(auth);
    if (claims == null) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Authentification requise."));
    }
    LoginService.OperationResult result =
        loginService.changePassword(claims.email(), body.currentPassword(), body.newPassword());
    if (!result.success()) {
      return ResponseEntity.badRequest().body(Map.of("message", result.message()));
    }
    return ResponseEntity.ok(Map.of("message", result.message()));
  }

  @GetMapping("/notifications")
  public ResponseEntity<?> notifs(@RequestHeader(value = "Authorization", required = false) String auth) {
    var claims = jwtAuth.parseBearer(auth);
    if (claims == null) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Authentification requise."));
    }
    return ResponseEntity.ok(Map.of("items", notifications.forUser(claims.email())));
  }

  @org.springframework.web.bind.annotation.PostMapping("/notifications/read-all")
  public ResponseEntity<?> readAll(@RequestHeader(value="Authorization",required=false) String auth) {
    var c = jwtAuth.parseBearer(auth);
    if (c == null) return ResponseEntity.status(401).build();
    notifications.markRead(c.email());
    return ResponseEntity.ok(Map.of("message","Notifications marquées comme lues."));
  }

  public record PasswordBody(String currentPassword, String newPassword) {}
}