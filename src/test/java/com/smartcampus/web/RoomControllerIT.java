package com.smartcampus.web;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class RoomControllerIT {

  @Autowired MockMvc mockMvc;

  private String tokenFor(String email, String password) throws Exception {
    String body =
        mockMvc
            .perform(
                post("/api/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
            .andReturn()
            .getResponse()
            .getContentAsString();
    return JsonPath.read(body, "$.token");
  }

  @Test
  void room_withoutToken_returns401() throws Exception {
    mockMvc
        .perform(get("/api/rooms/A-204"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.message").isNotEmpty());
  }

  @Test
  void room_asStudent_hidesStaffFields() throws Exception {
    String token = tokenFor("samira.bennani@ensa.ma", "Samira2026!");

    mockMvc
        .perform(get("/api/rooms/A-204").header("Authorization", "Bearer " + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.id").value("A-204"))
        .andExpect(jsonPath("$.capacity").value(45))
        .andExpect(jsonPath("$.manager").doesNotExist())
        .andExpect(jsonPath("$.bookingRules").doesNotExist());
  }

  @Test
  void room_asProfessor_showsStaffFields() throws Exception {
    String token = tokenFor("dr.elamine.hajji@ensa.ma", "Prof2026!");

    mockMvc
        .perform(get("/api/rooms/A-204").header("Authorization", "Bearer " + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.manager").value("scolarite@ensa.ma"))
        .andExpect(jsonPath("$.bookingRules").isNotEmpty());
  }

  @Test
  void room_unknownId_returns404WithMessage() throws Exception {
    String token = tokenFor("samira.bennani@ensa.ma", "Samira2026!");

    mockMvc
        .perform(get("/api/rooms/Z-999").header("Authorization", "Bearer " + token))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.message").value("Salle introuvable."));
  }

  @Test
  void room_invalidId_returns400WithMessage() throws Exception {
    String token = tokenFor("samira.bennani@ensa.ma", "Samira2026!");

    mockMvc
        .perform(get("/api/rooms/A_101").header("Authorization", "Bearer " + token))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.message").value("Identifiant de salle invalide."));
  }
}

