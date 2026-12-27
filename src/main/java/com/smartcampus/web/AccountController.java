package com.smartcampus.web;

import com.smartcampus.service.LoginService;
import com.smartcampus.service.PasswordResetService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** SC-15 (création de compte) et SC-17 (mot de passe oublié). */
@RestController
@RequestMapping("/api/auth")
public class AccountController {

  @org.springframework.beans.factory.annotation.Value("${campus.demo.mailbox:false}")
  private boolean demoMailbox;

  private final LoginService loginService;
  private final PasswordResetService passwordResetService;

  public AccountController(LoginService loginService, PasswordResetService passwordResetService) {
    this.loginService = loginService;
    this.passwordResetService = passwordResetService;
  }

  @PostMapping("/register")
  public ResponseEntity<?> register(@RequestBody RegisterRequest body) {
    return ResponseEntity.status(403).body(Map.of("message",
        "Les comptes sont attribués par la scolarité. Utilisez le formulaire de demande d’accès."));
  }

  @org.springframework.beans.factory.annotation.Autowired private JwtAuth jwt;
  @org.springframework.beans.factory.annotation.Autowired private com.smartcampus.audit.AuditService audit;
  @org.springframework.beans.factory.annotation.Autowired private com.smartcampus.notification.Delivery delivery;

  @PostMapping("/admin-reset")
  public ResponseEntity<?> adminReset(
      @org.springframework.web.bind.annotation.RequestHeader(value="Authorization", required=false) String auth,
      @RequestBody ForgotPasswordRequest body) {
    var c = jwt.parseBearer(auth);
    if (c == null || c.role() != com.smartcampus.auth.UserRole.ADMIN
        || !"ADMIN".equals(loginService.findRole(c.email())) || loginService.isLocked(c.email()))
      return ResponseEntity.status(403).body(Map.of("message", "Accès administrateur requis."));
    if (!loginService.userExists(body.email()))
      return ResponseEntity.badRequest().body(Map.of("message","Compte introuvable."));
    if (!demoMailbox && !delivery.mailEnabled())
      return ResponseEntity.status(503).body(Map.of("message","Aucun canal de remise configuré."));
    String outcome = issue(body.email());
    audit.log("ADMIN_RESET", c.email(), body.email());
    if (outcome == null) return ResponseEntity.status(503).body(Map.of("message","Code non remis. Vérifiez le canal configuré."));
    return ResponseEntity.ok(Map.of("message",outcome));
  }

  @PostMapping("/forgot-password")
  public ResponseEntity<?> forgotPassword(@RequestBody ForgotPasswordRequest body) {
    issue(body.email());
    return ResponseEntity.ok(Map.of("message", "Si cette adresse existe, un code valable 15 minutes a été généré. Vérifiez vos e-mails ou contactez le responsable du poste de démonstration."));
  }

  private String issue(String email) {
    var issued = passwordResetService.requestReset(email);
    if (issued.isEmpty()) return null;
    if (delivery.mailEnabled()) {
      return delivery.mail(email.trim(), "Réinitialisation SmartCampus",
          "Saisissez ce code dans SmartCampus sous Mot de passe oublié. Validité 15 minutes.\n" + issued.get())
          ? "Code envoyé par e-mail." : null;
    }
    // Local Compose demo only. No code in the HTTP response or application logs.
    if (demoMailbox && issued.isPresent()) {
      var dir = java.nio.file.Path.of("/dev/shm");
      try {
        var tmp = java.nio.file.Files.createTempFile(dir, "campus-", ".tmp",
            java.nio.file.attribute.PosixFilePermissions.asFileAttribute(
                java.nio.file.attribute.PosixFilePermissions.fromString("rw-------")));
        try {
          java.nio.file.Files.writeString(tmp, issued.get());
          java.nio.file.Files.move(tmp, dir.resolve("campus-reset"),
              java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } finally {
          java.nio.file.Files.deleteIfExists(tmp);
        }
      } catch (java.io.IOException e) {
        throw new IllegalStateException("Boîte de démonstration indisponible", e);
      }
    }
    return demoMailbox ? "Code disponible sur le poste de démonstration pendant 15 minutes. Aucun e-mail envoyé." : null;
  }

  @PostMapping("/reset-password")
  public ResponseEntity<?> resetPassword(@RequestBody ResetPasswordRequest body) {
    LoginService.OperationResult result =
        passwordResetService.confirmReset(body.token(), body.newPassword());
    if (!result.success()) {
      return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("message", result.message()));
    }
    return ResponseEntity.ok(Map.of("message", result.message()));
  }

  public record RegisterRequest(String email, String password) {}

  public record ForgotPasswordRequest(String email) {}

  public record ResetPasswordRequest(String token, String newPassword) {}
}
