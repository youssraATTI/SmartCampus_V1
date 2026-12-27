package com.smartcampus.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class RegistrationControllerIT {

  @Autowired MockMvc mockMvc;

  private void postJson(String url, String json, int expectedStatus) throws Exception {
    mockMvc
        .perform(post(url).contentType(MediaType.APPLICATION_JSON).content(json))
        .andExpect(status().is(expectedStatus));
  }

  @Autowired com.smartcampus.service.LoginService users;

  @Test void studentCannotSelfRegister() throws Exception {
    postJson("/api/auth/register", """
      {"email":"it.nouveau@ensa.ma","password":"motdepasse1"}
      """,403);
    org.junit.jupiter.api.Assertions.assertFalse(users.userExists("it.nouveau@ensa.ma"));
  }

  private void enrol(String address, int expected) throws Exception {
    String login = mockMvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
        .content("""
          {"email":"admin@ensa.ma","password":"admin12345"}
          """)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    String token = com.jayway.jsonpath.JsonPath.read(login,"$.token");
    mockMvc.perform(post("/api/school/requests/direct").header("Authorization","Bearer "+token)
        .contentType(MediaType.APPLICATION_JSON).content("""
          {"email":"%s","verified":true,"student":{"first":"Nora","last":"Essai","year":2,"track":"IID"}}
          """.formatted(address))).andExpect(status().is(expected));
  }

  @Test void personalAddressCannotBecomeCampusLogin() throws Exception {
    enrol("x@example.org",400);
  }

  @Test void adminCannotOverwriteExistingAccount() throws Exception {
    enrol("it.doublon@ensa.ma",200);
    enrol("it.doublon@ensa.ma",409);
    org.junit.jupiter.api.Assertions.assertEquals("ETUDIANT",users.findRole("it.doublon@ensa.ma"));
  }
}
