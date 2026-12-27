package com.smartcampus.web;

import com.jayway.jsonpath.JsonPath;
import com.smartcampus.notification.NotificationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class SamiraSprint456Test {

  @Autowired MockMvc mockMvc;
  @Autowired NotificationService notifications;

  private String token(String email, String password) throws Exception {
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
  @DisplayName("SC-20 profil")
  void profileRead() throws Exception {
    String student = token("samira.bennani@ensa.ma", "Samira2026!");
    mockMvc
        .perform(get("/api/profile").header("Authorization", "Bearer " + student))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.email").value("samira.bennani@ensa.ma"));
  }

  @Test
  @DisplayName("SC-47 statut salle")
  void roomStatusPatch() throws Exception {
    String personnel = token("youssra.atti@ensa.ma", "Youssra2026!");
    mockMvc
        .perform(
            patch("/api/admin/rooms/D-TP3/status")
                .header("Authorization", "Bearer " + personnel)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"available\":false}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.available").value(false));
  }

  @Test
  @DisplayName("SC-50 occupation")
  void occupancyStats() throws Exception {
    String personnel = token("youssra.atti@ensa.ma", "Youssra2026!");
    mockMvc
        .perform(get("/api/admin/occupancy").header("Authorization", "Bearer " + personnel))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.byBuilding").exists())
        .andExpect(jsonPath("$.totalRooms").value(greaterThanOrEqualTo(6)));
  }

  @Test
  @DisplayName("SC-51 SC-57 SC-62")
  void bookingConflictAndReminder() throws Exception {
    String student = token("samira.bennani@ensa.ma", "Samira2026!");
    DateTimeFormatter fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
    LocalDateTime start = LocalDateTime.now().plusDays(10).withHour(19).withMinute(0).withSecond(0);
    LocalDateTime end = start.plusHours(2);
    String json =
        "{\"roomId\":\"A-105\",\"start\":\""
            + start.format(fmt)
            + "\",\"end\":\""
            + end.format(fmt)
            + "\",\"recurring\":false,\"reason\":\"Travail de groupe\"}";
    mockMvc
        .perform(
            post("/api/bookings")
                .header("Authorization", "Bearer " + student)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json))
        .andExpect(status().isCreated());
    mockMvc
        .perform(
            post("/api/bookings")
                .header("Authorization", "Bearer " + student)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.message").value("Cette salle est déjà réservée sur ce créneau. Choisissez un autre horaire ou une autre salle."));
    mockMvc
        .perform(get("/api/profile/notifications").header("Authorization", "Bearer " + student))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.items[*].subject", hasItem("Rappel reservation")));
  }

  @Test
  @DisplayName("SC-59 historique")
  void bookingHistory() throws Exception {
    String student = token("samira.bennani@ensa.ma", "Samira2026!");
    mockMvc
        .perform(get("/api/bookings?period=upcoming").header("Authorization", "Bearer " + student))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.period").value("UPCOMING"));
  }

  @Test
  @DisplayName("SC-65 SC-69 SC-72 SC-76")
  void adminLockAuditRole() throws Exception {
    String admin = token("admin@ensa.ma", "admin12345");
    String email = "test.lock.samira@ensa.ma";
    mockMvc
        .perform(
            post("/api/admin/users")
                .header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"email\":\""
                        + email
                        + "\",\"password\":\"TestLock2026\",\"role\":\"ETUDIANT\"}"))
        .andExpect(status().isCreated());
    mockMvc
        .perform(
            post("/api/admin/users/lock")
                .header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\"}"))
        .andExpect(status().isOk());
    assertTrue(
        notifications.forUser(email).stream()
            .anyMatch(n -> String.valueOf(n.get("subject")).contains("SC-65")));
    mockMvc
        .perform(get("/api/admin/audit").header("Authorization", "Bearer " + admin))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.events[?(@.type=='USER_LOCK')]").exists());
    mockMvc
        .perform(
            put("/api/admin/users/role")
                .header("Authorization", "Bearer " + admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"role\":\"PERSONNEL\"}"))
        .andExpect(status().isOk());
  }
}