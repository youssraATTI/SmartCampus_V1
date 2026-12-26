package com.smartcampus.web;

import com.smartcampus.audit.AuditService;
import com.smartcampus.auth.JwtTokenService;
import com.smartcampus.auth.RoleAccessService;
import com.smartcampus.auth.UserRole;
import com.smartcampus.notification.NotificationService;
import com.smartcampus.service.LoginService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api")
public class AuthController {

  private final LoginService loginService;
  private final JwtTokenService jwtTokenService;
  private final RoleAccessService roleAccessService;
  private final AuditService audit;
  private final NotificationService notifications;

  public AuthController(
      LoginService loginService,
      JwtTokenService jwtTokenService,
      RoleAccessService roleAccessService,
      AuditService audit,
      NotificationService notifications) {
    this.loginService = loginService;
    this.jwtTokenService = jwtTokenService;
    this.roleAccessService = roleAccessService;
    this.audit = audit;
    this.notifications = notifications;
  }

  @PostMapping("/auth/login")
  public ResponseEntity<?> login(@RequestBody LoginRequest body) {
    LoginService.LoginResult result = loginService.login(body.email(), body.password());
    if (!result.success()) {
      String email = body.email() == null ? "" : body.email().trim().toLowerCase();
      audit.log("AUTH_FAIL", email, result.message());
      if (result.newlyLocked() && loginService.userExists(email)) {
        audit.log("SECURITY_ACCOUNT_LOCKED", email, "max failed login attempts (SC-76)");
        if (loginService.userExists(email)) {
          notifications.notify(
              email,
              "Compte verrouille (SC-65)",
              "Votre compte est temporairement bloque apres plusieurs tentatives. Contactez l'administration campus.");
        }
      }
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "E-mail ou mot de passe incorrect. Après trois échecs, contactez la scolarité."));
    }
    audit.log("AUTH_SUCCESS", body.email(), "login OK");
    UserRole role = UserRole.fromString(result.role());
    String token = jwtTokenService.generate(body.email().trim().toLowerCase(java.util.Locale.ROOT), role);
    return ResponseEntity.ok(Map.of("token", token, "role", role.name()));
  }

  @GetMapping("/student/home")
  public ResponseEntity<?> studentHome(@RequestHeader(value = "Authorization", required = false) String auth) {
    return protectedResource(auth, "student", "Espace etudiant");
  }

  @GetMapping("/professor/courses")
  public ResponseEntity<?> professorCourses(@RequestHeader(value = "Authorization", required = false) String auth) {
    return protectedResource(auth, "professor", "Cours professeur");
  }

  @GetMapping("/admin/access-check")
  public ResponseEntity<?> adminAccessCheck(@RequestHeader(value = "Authorization", required = false) String auth) {
    return protectedResource(auth, "admin", "Acces administrateur (SC-18)");
  }

  private ResponseEntity<?> protectedResource(String authHeader, String resource, String label) {
    JwtTokenService.JwtClaims claims = parseBearer(authHeader);
    if (claims == null) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Token manquant ou invalide."));
    }
    if (!roleAccessService.canAccess(claims.role(), resource)) {
      return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("message", "Acces refuse pour ce role."));
    }
    return ResponseEntity.ok(Map.of("resource", resource, "label", label, "role", claims.role().name()));
  }

  private JwtTokenService.JwtClaims parseBearer(String authHeader) {
    if (authHeader == null || !authHeader.startsWith("Bearer ")) {
      return null;
    }
    String token = authHeader.substring("Bearer ".length()).trim();
    try {
      return jwtTokenService.validate(token);
    } catch (Exception ex) {
      return null;
    }
  }

  public record LoginRequest(String email, String password) {}
}