package com.smartcampus.service;

import com.smartcampus.auth.UserRole;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * Service de connexion (AUTH). Complété par SC-11 ; tests dans SC-14.
 */
public class LoginService {
    private static final org.springframework.security.crypto.password.PasswordEncoder HASH = new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder();

  private org.springframework.jdbc.core.JdbcTemplate sharedDb;

  @org.springframework.beans.factory.annotation.Autowired
  void configureStorage(org.springframework.jdbc.core.JdbcTemplate db,
      @org.springframework.beans.factory.annotation.Value("${campus.persistent:false}") boolean enabled) {
    if (!enabled) return;
    sharedDb = db;
    retired = new com.smartcampus.persistence.CampusMap<>(db, "retired-email", Boolean.class);
    bookingResponsibilities = new com.smartcampus.persistence.CampusMap<>(db, "booking-responsibility", String.class);
    users = new com.smartcampus.persistence.CampusMap<>(db, "account", UserAccount.class);
    failedAttempts = new com.smartcampus.persistence.CampusMap<>(db, "attempts", Integer.class);
  }


    /** Domaine institutionnel accepté pour la création de compte (SC-15). */
    public static final String INSTITUTIONAL_DOMAIN = "@ensa.ma";
    public static final int MIN_PASSWORD_LENGTH = 8;

    private static final Pattern INSTITUTIONAL_EMAIL =
            Pattern.compile("^[a-z0-9._%+-]+@ensa\\.ma$");

    private Map<String, Boolean> retired = new ConcurrentHashMap<>();
    private Map<String, String> bookingResponsibilities = new ConcurrentHashMap<>();
    public static final java.util.Set<String> BOOKING_RESPONSIBILITIES =
        java.util.Set.of("DELEGATE", "CLUB_LEADER", "EVENT_LEADER");

    public String bookingResponsibility(String email) {
        return "ETUDIANT".equals(findRole(email))
            ? bookingResponsibilities.getOrDefault(normalizeEmail(email), "") : "";
    }

    public boolean activeRole(String email, UserRole role) {
        return role != null && role.name().equals(findRole(email)) && !isLocked(email);
    }

    public boolean canRequestBooking(String email, UserRole role) {
        return activeRole(email, role) &&
            (role != UserRole.ETUDIANT || !bookingResponsibility(email).isEmpty());
    }

    /** Only the administrator workflow and first demo initialization grant this privilege. */
    public void setBookingResponsibility(String email, String responsibility) {
        if (!"ETUDIANT".equals(findRole(email))) throw new IllegalArgumentException("Compte étudiant requis.");
        if (responsibility == null || responsibility.isEmpty()) bookingResponsibilities.remove(normalizeEmail(email));
        else {
            if (!BOOKING_RESPONSIBILITIES.contains(responsibility)) throw new IllegalArgumentException("Responsabilité invalide.");
            bookingResponsibilities.put(normalizeEmail(email), responsibility);
        }
    }

    public void lockDirectory() {
        if (sharedDb != null) {
            sharedDb.execute("select pg_advisory_xact_lock(706)");
            sharedDb.execute("select pg_advisory_xact_lock(702)");
        }
    }

    public void retire(String email) {
        retired.put(email,true);
        users.remove(email);
        bookingResponsibilities.remove(normalizeEmail(email));
        failedAttempts.remove(email);
    }

    private Map<String, UserAccount> users = new ConcurrentHashMap<>();
    private Map<String, Integer> failedAttempts = new ConcurrentHashMap<>();
    private final int maxFailedAttempts;

    private static final String DUMMY_HASH = HASH.encode(java.util.UUID.randomUUID().toString());

    public LoginService() {
        this(3);
    }

    public LoginService(int maxFailedAttempts) {
        this.maxFailedAttempts = maxFailedAttempts;
    }

    public void clearAllAccounts() {
        users.clear();
        bookingResponsibilities.clear();
        failedAttempts.clear();
    }

    public String findRole(String email) {
        UserAccount account = users.get(normalizeEmail(email));
        return account == null ? null : account.role();
    }

    public int countUsers() {
        return users.size();
    }

    public java.util.List<Map<String, String>> listUsersBrief() {
        java.util.List<Map<String, String>> list = new java.util.ArrayList<>();
        users.forEach(
            (email, acc) ->
                list.add(
                    Map.of(
                        "email", email,
                        "role", acc.role(),
                        "locked", String.valueOf(isLocked(email)))));
        return list;
    }

    public boolean isLocked(String email) {
        return failedAttempts.getOrDefault(normalizeEmail(email), 0) >= maxFailedAttempts;
    }

  public void unlockAccount(String email) {
    failedAttempts.remove(normalizeEmail(email));
  }

  /** Blocage administratif (compte inactif temporairement). */
  public void lockAccount(String email) {
    String normalized = normalizeEmail(email);
    if (users.containsKey(normalized)) {
      failedAttempts.put(normalized, maxFailedAttempts);
    }
  }

  /** Creation de compte par l'administrateur (role au choix). */
  public OperationResult createUserByAdmin(String email, String password, String role) {
    String normalized = normalizeEmail(email);
    if (retired.containsKey(normalized)) return OperationResult.conflict("Cette adresse est réservée à un ancien compte.");
    if (!INSTITUTIONAL_EMAIL.matcher(normalized).matches()) {
      return OperationResult.invalid(
          "Seule une adresse e-mail institutionnelle (" + INSTITUTIONAL_DOMAIN + ") est acceptee.");
    }
    OperationResult passwordCheck = checkPasswordPolicy(password);
    if (!passwordCheck.success()) {
      return passwordCheck;
    }
    try {
      UserRole.fromString(role);
    } catch (Exception ex) {
      return OperationResult.invalid("Role invalide.");
    }
    if (users.putIfAbsent(normalized, new UserAccount(HASH.encode(password), UserRole.fromString(role).name())) != null) {
      return OperationResult.conflict("Un compte existe deja avec cet e-mail.");
    }
    return OperationResult.ok("Utilisateur cree.");
  }

    public OperationResult changePassword(String email, String currentPassword, String newPassword) {
        String normalized = normalizeEmail(email);
        UserAccount account = users.get(normalized);
        if (account == null) {
            return OperationResult.invalid("Compte introuvable.");
        }
        if (currentPassword == null || !HASH.matches(currentPassword, account.password())) {
            return OperationResult.invalid("Mot de passe actuel incorrect.");
        }
        OperationResult check = checkPasswordPolicy(newPassword);
        if (!check.success()) {
            return check;
        }
        users.put(normalized, new UserAccount(HASH.encode(newPassword), account.role()));
        return OperationResult.ok("Mot de passe modifie.");
    }

    public OperationResult assignRole(String email, String role) {
        String normalized = normalizeEmail(email);
        UserAccount account = users.get(normalized);
        if (account == null) {
            return OperationResult.invalid("Utilisateur introuvable.");
        }
        try {
            UserRole.fromString(role);
        } catch (Exception ex) {
            return OperationResult.invalid("Role invalide.");
        }
        String assigned = UserRole.fromString(role).name();
        if (!assigned.equals(account.role())) bookingResponsibilities.remove(normalized);
        users.put(normalized, new UserAccount(account.password(), assigned));
        return OperationResult.ok("Role mis a jour.");
    }

    public void registerUser(String email, String password) {
        registerUser(email, password, "ETUDIANT");
    }

    public void registerUser(String email, String password, String role) {
        users.put(normalizeEmail(email), new UserAccount(HASH.encode(password), role));
    }

    @org.springframework.transaction.annotation.Transactional
    public LoginResult login(String email, String password) {
        if (sharedDb != null) sharedDb.execute("select pg_advisory_xact_lock(702)");
        if (email == null || email.isBlank()) {
            return LoginResult.failure("L'e-mail est obligatoire.", false);
        }
        if (password == null || password.isBlank()) {
            return LoginResult.failure("Le mot de passe est obligatoire.", false);
        }

        String normalized = normalizeEmail(email);
        if (isLocked(normalized)) {
            return LoginResult.failure("Compte temporairement bloque apres plusieurs tentatives.", false);
        }

        UserAccount account = users.get(normalized);
        boolean matches=HASH.matches(password,account==null?DUMMY_HASH:account.password());
        if (account != null && matches) {
            failedAttempts.remove(normalized);
            return LoginResult.ok(account.role());
        }

        int attempts = failedAttempts.merge(normalized, 1, Integer::sum);
        if (attempts >= maxFailedAttempts) {
            return LoginResult.failure(
                "Compte temporairement bloque apres plusieurs tentatives.", true);
        }
        return LoginResult.failure("E-mail ou mot de passe incorrect.", false);
    }

    /** SC-15 : création d'un compte avec une adresse e-mail institutionnelle. */
    public OperationResult register(String email, String password) {
        String normalized = normalizeEmail(email);
        if (normalized.isEmpty()) {
            return OperationResult.invalid("L'e-mail est obligatoire.");
        }
        if (retired.containsKey(normalized)) return OperationResult.conflict("Cette adresse est réservée à un ancien compte.");
    if (!INSTITUTIONAL_EMAIL.matcher(normalized).matches()) {
            return OperationResult.invalid(
                    "Seule une adresse e-mail institutionnelle (" + INSTITUTIONAL_DOMAIN + ") est acceptée.");
        }
        OperationResult passwordCheck = checkPasswordPolicy(password);
        if (!passwordCheck.success()) {
            return passwordCheck;
        }
        UserAccount created = users.putIfAbsent(normalized, new UserAccount(HASH.encode(password), "ETUDIANT"));
        if (created != null) {
            return OperationResult.conflict("Un compte existe déjà avec cet e-mail.");
        }
        return OperationResult.ok("Compte créé avec succès.");
    }

    public boolean userExists(String email) {
        return users.containsKey(normalizeEmail(email));
    }

    /** SC-17 : définit un nouveau mot de passe (appelé après validation du jeton de réinitialisation). */
    public OperationResult resetPassword(String email, String newPassword) {
        String normalized = normalizeEmail(email);
        UserAccount account = users.get(normalized);
        if (account == null) {
            return OperationResult.invalid("Compte introuvable.");
        }
        OperationResult passwordCheck = checkPasswordPolicy(newPassword);
        if (!passwordCheck.success()) {
            return passwordCheck;
        }
        users.put(normalized, new UserAccount(HASH.encode(newPassword), account.role()));
        failedAttempts.remove(normalized);
        return OperationResult.ok("Mot de passe mis à jour.");
    }

    private static OperationResult checkPasswordPolicy(String password) {
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            return OperationResult.invalid(
                    "Le mot de passe doit contenir au moins " + MIN_PASSWORD_LENGTH + " caractères.");
        }
        return OperationResult.ok(null);
    }

    private static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    public int getFailedAttempts(String email) {
        return failedAttempts.getOrDefault(email, 0);
    }

    public record UserAccount(String password, String role) {}

    public record LoginResult(boolean success, String message, String role, boolean newlyLocked) {
        public static LoginResult ok(String role) {
            return new LoginResult(true, null, role, false);
        }

        public static LoginResult failure(String message, boolean newlyLocked) {
            return new LoginResult(false, message, null, newlyLocked);
        }
    }

    public enum Outcome { OK, INVALID, CONFLICT }

    public record OperationResult(Outcome outcome, String message) {
        public static OperationResult ok(String message) {
            return new OperationResult(Outcome.OK, message);
        }

        public static OperationResult invalid(String message) {
            return new OperationResult(Outcome.INVALID, message);
        }

        public static OperationResult conflict(String message) {
            return new OperationResult(Outcome.CONFLICT, message);
        }

        public boolean success() {
            return outcome == Outcome.OK;
        }
    }
}

