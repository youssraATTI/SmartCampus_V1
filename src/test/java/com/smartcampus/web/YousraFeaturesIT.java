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
class YousraFeaturesIT {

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
  void permissionsAndDocumentation() throws Exception {
    String student = "Bearer " + token("samira.bennani@ensa.ma", "Samira2026!");
    String admin = "Bearer " + token("admin@ensa.ma", "admin12345");
    for (String path : new String[]{"/api/admin/export","/api/admin/dashboard","/api/bookings/courses"})
      mockMvc.perform(get(path).header("Authorization",student)).andExpect(status().isForbidden());
    for (String path : new String[]{"/api/admin/announcements","/api/auth/admin-reset"})
      mockMvc.perform(post(path).header("Authorization",student).contentType(MediaType.APPLICATION_JSON)
          .content("{}")).andExpect(status().isForbidden());
    mockMvc.perform(get("/api/admin/export").header("Authorization",admin))
        .andExpect(status().isOk()).andExpect(jsonPath("$.byRoom").exists());
    mockMvc.perform(put("/api/admin/users/role").header("Authorization",admin)
        .contentType(MediaType.APPLICATION_JSON).content("""
        {"email":"admin@ensa.ma","role":"ADMIN"}
        """)).andExpect(status().isBadRequest());
    mockMvc.perform(post("/api/admin/announcements").header("Authorization",admin)
        .contentType(MediaType.APPLICATION_JSON).content("""
        {"title":"Campus","message":"Bibliothèque ouverte"}
        """)).andExpect(status().isOk());
    assertTrue(notifications.forUser("samira.bennani@ensa.ma").stream()
        .anyMatch(n -> n.get("subject").equals("Annonce · Campus")));
    mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
        .andExpect(jsonPath("$.paths['/api/bookings/{id}'].put").exists());
  }

  @Autowired com.smartcampus.booking.BookingService bookings;
  @Test
  void editsAreScopedAndChecked() {
    var professor = com.smartcampus.auth.UserRole.PROFESSEUR;
    var start = LocalDateTime.now().plusYears(3).withNano(0);
    String user = "dr.elamine.hajji@ensa.ma";
    var r = bookings.create(user, professor, "B-LAB1",start.toString(),start.plusHours(1).toString(),false,null);
    assertTrue(r.success(),r.message());
    String id = r.data().get(0).id();
    String end = start.plusHours(2).toString();
    assertTrue(bookings.edit(id,"other@ensa.ma",professor,"B-LAB1",start.toString(),end).forbidden());
    assertTrue(!bookings.edit(id,user,professor,"B-LAB1",start.minusYears(5).toString(),end).success());
    assertTrue(bookings.edit(id,user,professor,"B-LAB1",start.toString(),end).success());
    assertTrue(bookings.findById(id).orElseThrow().end().equals(end));
    org.junit.jupiter.api.Assertions.assertEquals("PENDING",bookings.findById(id).orElseThrow().status());
    assertTrue(bookings.validate(id,professor,user).forbidden());
  }
}
