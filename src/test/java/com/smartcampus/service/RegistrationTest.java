package com.smartcampus.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Tests de SC-15 : création de compte institutionnel. */
class RegistrationTest {

    private LoginService loginService;

    @BeforeEach
    void setUp() {
        loginService = new LoginService(3);
        loginService.registerUser("etudiant@ensa.ma", "motdepasse123", "ETUDIANT");
    }

    @Test
    void register_withInstitutionalEmail_createsAccountThatCanLogin() {
        LoginService.OperationResult result = loginService.register("nouveau@ensa.ma", "motdepasse1");

        assertTrue(result.success());
        assertTrue(loginService.login("nouveau@ensa.ma", "motdepasse1").success());
    }

    @Test
    void register_normalizesEmailCase() {
        assertTrue(loginService.register("  Nouveau@ENSA.ma ", "motdepasse1").success());
        assertTrue(loginService.userExists("nouveau@ensa.ma"));
    }

    @Test
    void register_withNonInstitutionalEmail_isRejected() {
        LoginService.OperationResult result = loginService.register("someone@gmail.com", "motdepasse1");

        assertEquals(LoginService.Outcome.INVALID, result.outcome());
        assertFalse(loginService.userExists("someone@gmail.com"));
    }

    @Test
    void register_withShortPassword_isRejected() {
        LoginService.OperationResult result = loginService.register("court@ensa.ma", "abc");

        assertEquals(LoginService.Outcome.INVALID, result.outcome());
        assertFalse(loginService.userExists("court@ensa.ma"));
    }

    @Test
    void register_withExistingEmail_returnsConflict() {
        LoginService.OperationResult result = loginService.register("etudiant@ensa.ma", "autremotdepasse");

        assertEquals(LoginService.Outcome.CONFLICT, result.outcome());
        assertTrue(loginService.login("etudiant@ensa.ma", "motdepasse123").success());
    }
}
