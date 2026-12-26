package com.smartcampus.web;

import com.smartcampus.service.PasswordResetService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class PasswordResetControllerIT {

  @Autowired com.smartcampus.service.LoginService users;
  @Autowired MockMvc mockMvc;
  @Autowired PasswordResetService passwordResetService;

  private void postJson(String url, String json, int expectedStatus) throws Exception {
    mockMvc
        .perform(post(url).contentType(MediaType.APPLICATION_JSON).content(json))
        .andExpect(status().is(expectedStatus));
  }

  @Test
  void forgotPassword_answersTheSameForUnknownEmail() throws Exception {
    postJson("/api/auth/forgot-password", "{\"email\":\"inconnu@ensa.ma\"}", 200);
    postJson("/api/auth/forgot-password", "{\"email\":\"samira.bennani@ensa.ma\"}", 200);
  }

  @Test
  void resetPassword_withInvalidToken_returns400() throws Exception {
    postJson(
        "/api/auth/reset-password", "{\"token\":\"bidon\",\"newPassword\":\"nouveaumdp123\"}", 400);
  }

  @Test
  void resetPassword_fullFlow_allowsLoginWithNewPassword() throws Exception {
    users.registerUser("it.reset@ensa.ma","ancienmdp123","ETUDIANT");
    String token = passwordResetService.requestReset("it.reset@ensa.ma").orElseThrow();

    postJson(
        "/api/auth/reset-password",
        "{\"token\":\"" + token + "\",\"newPassword\":\"nouveaumdp123\"}",
        200);

    postJson(
        "/api/auth/login", "{\"email\":\"it.reset@ensa.ma\",\"password\":\"nouveaumdp123\"}", 200);
    postJson(
        "/api/auth/login", "{\"email\":\"it.reset@ensa.ma\",\"password\":\"ancienmdp123\"}", 401);
  }
}

