package com.smartcampus.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * SC-17 : réinitialisation du mot de passe oublié.
 *
 * Le jeton est à usage unique et expire après un délai configurable.
 * Seule une empreinte est conservée pour validation. Aucun jeton dans les logs.
 */
@Service
public class PasswordResetService {

    @Autowired
    private com.smartcampus.notification.Delivery delivery;

    private org.springframework.jdbc.core.JdbcTemplate db;

    @Autowired
    void configureStorage(org.springframework.jdbc.core.JdbcTemplate jdbc,
            @Value("${campus.persistent:false}") boolean enabled) {
        if (enabled) db = jdbc;
    }

    private static String digest(String token) {
        try {
            byte[] bytes = token.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private final LoginService loginService;
    private final long ttlSeconds;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, ResetEntry> tokens = new ConcurrentHashMap<>();

    @Autowired
    public PasswordResetService(
            LoginService loginService,
            @Value("${smartcampus.auth.reset-token-ttl-seconds:900}") long ttlSeconds) {
        this(loginService, ttlSeconds, Clock.systemUTC());
    }

    PasswordResetService(LoginService loginService, long ttlSeconds, Clock clock) {
        this.loginService = loginService;
        this.ttlSeconds = ttlSeconds;
        this.clock = clock;
    }

    /**
     * Crée un jeton si le compte existe. Le résultat est vide pour un compte inconnu ;
     * l'appelant doit répondre de la même façon dans les deux cas.
     */
    @org.springframework.transaction.annotation.Transactional
    public synchronized Optional<String> requestReset(String email) {
        if (!loginService.userExists(email)) {
            return Optional.empty();
        }
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        String key = email.trim().toLowerCase(java.util.Locale.ROOT);
        Instant now = clock.instant();
        Instant expiry = now.plusSeconds(ttlSeconds);
        if (db != null) {
            db.update("delete from campus_reset where expires_at <= ?", now.getEpochSecond());
            db.update("insert into campus_reset(email,digest,expires_at) values (?,?,?) " +
                "on conflict(email) do update set digest=excluded.digest, expires_at=excluded.expires_at",
                key, digest(token), expiry.getEpochSecond());
        } else {
            tokens.values().removeIf(e -> e.email().equals(key) || !now.isBefore(e.expiresAt()));
            tokens.put(digest(token), new ResetEntry(key, expiry));
        }
        return Optional.of(token);
    }

    @org.springframework.transaction.annotation.Transactional
    public synchronized LoginService.OperationResult confirmReset(String token, String newPassword) {
        if (token == null || token.length() != 43) {
            return LoginService.OperationResult.invalid("Jeton invalide ou déjà utilisé.");
        }
        String hash = digest(token);
        ResetEntry entry = db == null ? tokens.get(hash) :
            db.query("select email,expires_at from campus_reset where digest=? for update",
                (rs,i) -> new ResetEntry(rs.getString(1), Instant.ofEpochSecond(rs.getLong(2))),
                hash).stream().findFirst().orElse(null);
        if (entry == null) {
            return LoginService.OperationResult.invalid("Jeton invalide ou déjà utilisé.");
        }
        if (!clock.instant().isBefore(entry.expiresAt())) {
            discard(hash);
            return LoginService.OperationResult.invalid("Jeton expiré.");
        }
        LoginService.OperationResult result = loginService.resetPassword(entry.email(), newPassword);
        if (result.success()) {
            discard(hash);
            if (delivery != null) delivery.event(entry.email(), "Mot de passe réinitialisé",
                "Votre mot de passe a été modifié. Si vous n’êtes pas à l’origine de cette action, contactez l’administration.");
        }
        return result;
    }

    private void discard(String hash) {
        if (db == null) tokens.remove(hash);
        else db.update("delete from campus_reset where digest=?", hash);
    }

    private record ResetEntry(String email, Instant expiresAt) {}
}
