package com.smartcampus.web;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class DemoStudentAdminIT {

  @Autowired MockMvc mockMvc;

  private static String adminToken;
  private static String studentToken;

  private String login(String email, String password) throws Exception {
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
  @Order(1)
  @DisplayName("Etudiant connexion et accueil")
  void studentLoginAndHome() throws Exception {
    studentToken = login("samira.bennani@ensa.ma", "Samira2026!");
    mockMvc
        .perform(get("/api/student/home").header("Authorization", "Bearer " + studentToken))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.label").value("Espace etudiant"));
  }

  @Test
  @Order(2)
  @DisplayName("Etudiant salles et B-LAB1")
  void studentRooms() throws Exception {
    if (studentToken == null) studentToken = login("samira.bennani@ensa.ma", "Samira2026!");
    mockMvc
        .perform(
            get("/api/rooms?availableOnly=true&building=Batiment B")
                .header("Authorization", "Bearer " + studentToken))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rooms.length()").value(greaterThanOrEqualTo(1)));
    mockMvc
        .perform(get("/api/rooms/B-LAB1").header("Authorization", "Bearer " + studentToken))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value("Laboratoire reseaux et cybersecurite"))
        .andExpect(jsonPath("$.manager").doesNotExist());
  }

  @Test
  @Order(3)
  @DisplayName("Etudiant reservation AMPHI-A")
  void studentBooking() throws Exception {
    if (studentToken == null) studentToken = login("samira.bennani@ensa.ma", "Samira2026!");
    LocalDateTime start = LocalDateTime.now().plusDays(2).withHour(14).withMinute(0).withSecond(0);
    LocalDateTime end = start.plusHours(2);
    DateTimeFormatter fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss");
    String json =
        "{\"roomId\":\"AMPHI-A\",\"start\":\""
            + start.format(fmt)
            + "\",\"end\":\""
            + end.format(fmt)
            + "\",\"recurring\":false,\"reason\":\"Travail de groupe\"}";
    mockMvc
        .perform(
            post("/api/bookings")
                .header("Authorization", "Bearer " + studentToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json))
        .andExpect(status().isCreated());
    mockMvc
        .perform(get("/api/bookings").header("Authorization", "Bearer " + studentToken))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.bookings[?(@.roomId=='AMPHI-A')]").exists());
  }

  @Test
  @Order(4)
  @DisplayName("Etudiant profil et admin refuse")
  void studentProfileAndNoAdmin() throws Exception {
    if (studentToken == null) studentToken = login("samira.bennani@ensa.ma", "Samira2026!");
    mockMvc
        .perform(get("/api/profile").header("Authorization", "Bearer " + studentToken))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.email").value("samira.bennani@ensa.ma"));
    mockMvc
        .perform(get("/api/admin/dashboard").header("Authorization", "Bearer " + studentToken))
        .andExpect(status().isForbidden());
  }

  @Test
  @Order(5)
  @DisplayName("Admin dashboard")
  void adminDashboard() throws Exception {
    adminToken = login("admin@ensa.ma", "admin12345");
    mockMvc
        .perform(get("/api/admin/dashboard").header("Authorization", "Bearer " + adminToken))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.users").value(greaterThanOrEqualTo(4)));
  }

  @Test
  @Order(6)
  @DisplayName("Admin CRUD salle C-401")
  void adminRoomCrud() throws Exception {
    if (adminToken == null) adminToken = login("admin@ensa.ma", "admin12345");
    String create =
        "{\"id\":\"C-401\",\"name\":\"Salle Genie civil C401\",\"building\":\"Batiment C\",\"floor\":4,"
            + "\"capacity\":42,\"equipment\":[\"Videoprojecteur\"],\"available\":true,"
            + "\"manager\":\"hassan.ouazzani@ensa.ma\",\"bookingRules\":\"TP 2h\"}";
    mockMvc
        .perform(
            post("/api/admin/rooms")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(create))
        .andExpect(status().isOk());
    String update =
        "{\"id\":\"C-401\",\"name\":\"Salle Genie civil C401 ENSA\",\"building\":\"Batiment C\",\"floor\":4,"
            + "\"capacity\":45,\"equipment\":[\"Videoprojecteur\",\"Climatisation\"],\"available\":true,"
            + "\"manager\":\"hassan.ouazzani@ensa.ma\",\"bookingRules\":\"TP 2h\"}";
    mockMvc
        .perform(
            put("/api/admin/rooms/C-401")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(update))
        .andExpect(status().isOk());
    mockMvc
        .perform(delete("/api/admin/rooms/C-401").header("Authorization", "Bearer " + adminToken))
        .andExpect(status().isOk());
  }

  @Test
  @Order(7)
  @DisplayName("Admin utilisateur ilyas.elfassi@ensa.ma")
  void adminUserLifecycle() throws Exception {
    if (adminToken == null) adminToken = login("admin@ensa.ma", "admin12345");
    String email = "ilyas.elfassi@ensa.ma";
    mockMvc
        .perform(
            post("/api/admin/users")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    "{\"email\":\""
                        + email
                        + "\",\"password\":\"IlyasEnsa2026\",\"role\":\"ETUDIANT\"}"))
        .andExpect(status().isCreated());
    login(email, "IlyasEnsa2026");
    mockMvc
        .perform(
            post("/api/admin/users/lock")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\"}"))
        .andExpect(status().isOk());
    mockMvc
        .perform(
            post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"password\":\"IlyasEnsa2026\"}"))
        .andExpect(status().isUnauthorized());
    mockMvc
        .perform(
            post("/api/admin/users/unlock")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\"}"))
        .andExpect(status().isOk());
    mockMvc
        .perform(
            put("/api/admin/users/role")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"role\":\"PERSONNEL\"}"))
        .andExpect(status().isOk());
  }
}