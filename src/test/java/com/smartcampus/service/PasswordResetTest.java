package com.smartcampus.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tests de SC-17 : réinitialisation du mot de passe oublié. */
class PasswordResetTest {

    private LoginService loginService;

    @BeforeEach
    void setUp() {
        loginService = new LoginService(3);
        loginService.registerUser("etudiant@ensa.ma", "motdepasse123", "ETUDIANT");
    }

    @Test
    void resetPassword_changesPasswordAndClearsFailedAttempts() {
        loginService.login("etudiant@ensa.ma", "faux");
        assertEquals(1, loginService.getFailedAttempts("etudiant@ensa.ma"));

        assertTrue(loginService.resetPassword("etudiant@ensa.ma", "nouveaumdp123").success());

        assertEquals(0, loginService.getFailedAttempts("etudiant@ensa.ma"));
        assertTrue(loginService.login("etudiant@ensa.ma", "nouveaumdp123").success());
        assertFalse(loginService.login("etudiant@ensa.ma", "motdepasse123").success());
    }

    @Test
    void requestReset_forUnknownEmail_returnsNoToken() {
        PasswordResetService service = new PasswordResetService(loginService, 900);

        assertTrue(service.requestReset("inconnu@ensa.ma").isEmpty());
    }

    @Test
    void confirmReset_withValidToken_worksOnlyOnce() {
        PasswordResetService service = new PasswordResetService(loginService, 900);
        String token = service.requestReset("etudiant@ensa.ma").orElseThrow();

        assertTrue(service.confirmReset(token, "nouveaumdp123").success());
        assertTrue(loginService.login("etudiant@ensa.ma", "nouveaumdp123").success());

        LoginService.OperationResult second = service.confirmReset(token, "encoreunautre1");
        assertEquals(LoginService.Outcome.INVALID, second.outcome());
    }

    @Test
    void confirmReset_withWeakPassword_keepsTokenUsable() {
        PasswordResetService service = new PasswordResetService(loginService, 900);
        String token = service.requestReset("etudiant@ensa.ma").orElseThrow();

        assertFalse(service.confirmReset(token, "court").success());
        assertTrue(service.confirmReset(token, "assezlongmdp1").success());
    }

    @Test
    void confirmReset_withExpiredToken_isRejected() {
        MutableClock clock = new MutableClock(Instant.parse("2026-11-29T10:00:00Z"));
        PasswordResetService service = new PasswordResetService(loginService, 900, clock);
        String token = service.requestReset("etudiant@ensa.ma").orElseThrow();

        clock.advanceSeconds(900);

        LoginService.OperationResult result = service.confirmReset(token, "nouveaumdp123");
        assertEquals(LoginService.Outcome.INVALID, result.outcome());
        assertTrue(loginService.login("etudiant@ensa.ma", "motdepasse123").success());
    }

    @Test
    void confirmReset_withUnknownToken_isRejected() {
        PasswordResetService service = new PasswordResetService(loginService, 900);

        assertEquals(
                LoginService.Outcome.INVALID,
                service.confirmReset("jeton-bidon", "nouveaumdp123").outcome());
    }

    @Test
    void newRequestInvalidatesPreviousCode() {
        PasswordResetService service = new PasswordResetService(loginService, 900);
        String first = service.requestReset("etudiant@ensa.ma").orElseThrow();
        String second = service.requestReset("etudiant@ensa.ma").orElseThrow();
        assertFalse(service.confirmReset(first, "nouveaumdp123").success());
        assertTrue(service.confirmReset(second, "nouveaumdp123").success());
    }

    /** Horloge contrôlable pour tester l'expiration sans attendre. */
    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant start) {
            this.now = start;
        }

        void advanceSeconds(long seconds) {
            now = now.plusSeconds(seconds);
        }

        @Override
        public java.time.ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
