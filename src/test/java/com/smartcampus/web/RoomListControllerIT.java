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
class RoomListControllerIT {

  @Autowired MockMvc mockMvc;

  private String loginToken(String email, String password) throws Exception {
    String body =
        mockMvc
            .perform(
                post("/api/auth/login")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\":\"" + email + "\",\"password\":\"" + password + "\"}"))
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return JsonPath.read(body, "$.token");
  }

  @Test
  void listRooms_withoutToken_returns401() throws Exception {
    mockMvc.perform(get("/api/rooms")).andExpect(status().isUnauthorized());
  }

  @Test
  void listRooms_asStudent_returnsAvailableRooms() throws Exception {
    String token = loginToken("samira.bennani@ensa.ma", "Samira2026!");
    mockMvc
        .perform(get("/api/rooms").header("Authorization", "Bearer " + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.count").value(5))
        .andExpect(jsonPath("$.rooms[0].id").exists())
        .andExpect(jsonPath("$.rooms[0].manager").doesNotExist());
  }

  @Test
  void listRooms_buildingFilter() throws Exception {
    String token = loginToken("dr.elamine.hajji@ensa.ma", "Prof2026!");
    mockMvc
        .perform(get("/api/rooms").param("building", "Batiment A").header("Authorization", "Bearer " + token))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.count").value(2));
  }
}
