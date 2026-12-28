package com.smartcampus.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class BookingPriorityIT {
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired com.smartcampus.service.LoginService users;
  private String testActor(String role) throws Exception {
    String email="priority."+UUID.randomUUID()+"@ensa.ma";
    String password=UUID.randomUUID().toString();
    users.registerUser(email,password,role);
    return login(email,password);
  }
  private String login(String email,String password) throws Exception {
    return "Bearer "+JsonPath.read(mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
        .content(json.writeValueAsString(Map.of("email",email,"password",password))))
        .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(),"$.token");
  }
  private String create(String token,String slot) throws Exception {
    return JsonPath.read(mvc.perform(post("/api/bookings").header("Authorization",token)
        .contentType(MediaType.APPLICATION_JSON).content(slot)).andExpect(status().isCreated())
        .andReturn().getResponse().getContentAsString(),"$.bookings[0].id");
  }
  private String slot(LocalDateTime start) throws Exception {
    return json.writeValueAsString(Map.of("roomId","AMPHI-A","start",start.toString(),
        "end",start.plusHours(1).toString(),"reason","Projet académique"));
  }
  @Test
  void authorizationPriorityAndReview() throws Exception {
    String admin=testActor("ADMIN");
    String staff=testActor("PERSONNEL");
    String prof=testActor("PROFESSEUR");
    String email="priority."+UUID.randomUUID().toString().substring(0,8)+"@ensa.ma";
    String password=UUID.randomUUID().toString();
    mvc.perform(post("/api/admin/users").header("Authorization",admin).contentType(MediaType.APPLICATION_JSON)
        .content(json.writeValueAsString(Map.of("email",email,"password",password,"role","ETUDIANT"))))
        .andExpect(status().isCreated());
    String student=login(email,password);
    String grant=json.writeValueAsString(Map.of("email",email,"bookingResponsibility","DELEGATE"));
    String revoke=json.writeValueAsString(Map.of("email",email,"bookingResponsibility",""));
    String first=slot(LocalDateTime.now().plusYears(5).withNano(0));
    mvc.perform(get("/api/bookings/eligibility").header("Authorization",student))
        .andExpect(status().isOk()).andExpect(jsonPath("$.canRequest").value(false));
    mvc.perform(post("/api/bookings").header("Authorization",student).contentType(MediaType.APPLICATION_JSON).content(first))
        .andExpect(status().isForbidden());
    mvc.perform(put("/api/admin/users/booking-authorization").header("Authorization",student)
        .contentType(MediaType.APPLICATION_JSON).content(grant)).andExpect(status().isForbidden());
    mvc.perform(put("/api/admin/users/booking-authorization").header("Authorization",staff)
        .contentType(MediaType.APPLICATION_JSON).content(grant)).andExpect(status().isForbidden());
    mvc.perform(put("/api/admin/users/booking-authorization").header("Authorization",admin)
        .contentType(MediaType.APPLICATION_JSON).content(grant)).andExpect(status().isOk());
    String studentId=create(student,first);
    String profId=create(prof,first);
    mvc.perform(post("/api/bookings/"+studentId+"/validate").header("Authorization",admin))
        .andExpect(status().isConflict());
    mvc.perform(post("/api/bookings/"+profId+"/validate").header("Authorization",prof))
        .andExpect(status().isForbidden());
    mvc.perform(post("/api/bookings/"+profId+"/validate").header("Authorization",staff))
        .andExpect(status().isOk());
    mvc.perform(get("/api/bookings?period=cancelled").header("Authorization",student))
        .andExpect(status().isOk()).andExpect(jsonPath("$.bookings[0].status").value("REJECTED"));
    mvc.perform(get("/api/profile/notifications").header("Authorization",student))
        .andExpect(jsonPath("$.items[?(@.subject == 'Demande refusée — priorité pédagogique')]").exists());
    String second=slot(LocalDateTime.now().plusYears(5).plusDays(3).withNano(0));
    String secondStudent=create(student,second);
    String secondProfessor=create(prof,second);
    mvc.perform(post("/api/bookings/"+secondProfessor+"/reject").header("Authorization",admin))
        .andExpect(status().isOk());
    mvc.perform(post("/api/bookings/"+secondStudent+"/validate").header("Authorization",admin))
        .andExpect(status().isOk());
    mvc.perform(post("/api/bookings").header("Authorization",prof).contentType(MediaType.APPLICATION_JSON).content(second))
        .andExpect(status().isConflict());
    String third=slot(LocalDateTime.now().plusYears(5).plusDays(6).withNano(0));
    String thirdStudent=create(student,third);
    mvc.perform(put("/api/admin/users/booking-authorization").header("Authorization",admin)
        .contentType(MediaType.APPLICATION_JSON).content(revoke)).andExpect(status().isOk());
    mvc.perform(put("/api/bookings/"+thirdStudent).header("Authorization",student)
        .contentType(MediaType.APPLICATION_JSON).content(third)).andExpect(status().isForbidden());
    mvc.perform(post("/api/bookings/"+thirdStudent+"/validate").header("Authorization",admin))
        .andExpect(status().isConflict());
    mvc.perform(delete("/api/bookings/"+thirdStudent).header("Authorization",student))
        .andExpect(status().isOk());
    mvc.perform(get("/api/bookings").header("Authorization",student)).andExpect(status().isOk())
        .andExpect(jsonPath("$.bookings[?(@.id=='"+secondStudent+"' && @.status=='CONFIRMED')]").exists());
  }
}
