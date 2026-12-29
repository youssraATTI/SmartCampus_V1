package com.smartcampus.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jayway.jsonpath.JsonPath;
import com.smartcampus.booking.BookingService;
import com.smartcampus.booking.Programme;
import com.smartcampus.service.LoginService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class RoomAvailabilityIT {
  @Autowired MockMvc mvc;
  @Autowired ObjectMapper json;
  @Autowired LoginService users;
  @Autowired BookingService bookings;

  private record Actor(String email, String auth) {}
  private Actor actor(String role) throws Exception {
    String email = "availability." + UUID.randomUUID() + "@ensa.ma";
    String password = UUID.randomUUID().toString();
    users.registerUser(email, password, role);
    String response = mvc.perform(post("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
        .content(json.writeValueAsString(Map.of("email", email, "password", password))))
        .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    return new Actor(email, "Bearer " + JsonPath.read(response, "$.token"));
  }
  private String slotBody(String room, LocalDateTime start, LocalDateTime end) throws Exception {
    return json.writeValueAsString(Map.of("roomId",room,"start",start.toString(),"end",end.toString(),"reason","Disponibilité de salle"));
  }
  private String makeBooking(Actor actor, String room, LocalDateTime start, LocalDateTime end) throws Exception {
    String response = mvc.perform(post("/api/bookings").header("Authorization",actor.auth())
        .contentType(MediaType.APPLICATION_JSON).content(slotBody(room,start,end)))
        .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
    return JsonPath.read(response,"$.bookings[0].id");
  }
  private void assertSlot(Actor actor, String room, LocalDateTime start, LocalDateTime end,
      String expectedStatus, boolean requestable) throws Exception {
    mvc.perform(get("/api/rooms/{id}",room).header("Authorization",actor.auth())
        .param("start",start.toString()).param("end",end.toString()))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.slotStatus").value(expectedStatus))
        .andExpect(jsonPath("$.slotAvailable").value(requestable));
  }

  @Test
  void filtersWholeIntervalAndPreservesPriorityAuthorizationAndWaitlist() throws Exception {
    Actor admin=actor("ADMIN"), student=actor("ETUDIANT"), prof=actor("PROFESSEUR"), otherProf=actor("PROFESSEUR");
    LocalDateTime from=LocalDateTime.now().plusYears(7).withHour(10).withMinute(0).withSecond(0).withNano(0);
    LocalDateTime to=from.plusHours(2);
    assertSlot(student,"AMPHI-A",from,to,"FREE",true);
    assertSlot(student,"D-TP3",from,to,"CLOSED",false);
    // Viewing available rooms does not grant the right to make requests.
    mvc.perform(post("/api/bookings").header("Authorization",student.auth()).contentType(MediaType.APPLICATION_JSON)
        .content(slotBody("AMPHI-A",from,to))).andExpect(status().isForbidden());
    mvc.perform(put("/api/admin/users/booking-authorization").header("Authorization",admin.auth())
        .contentType(MediaType.APPLICATION_JSON)
        .content(json.writeValueAsString(Map.of("email",student.email(),"bookingResponsibility","DELEGATE"))))
        .andExpect(status().isOk());

    String studentId=makeBooking(student,"AMPHI-A",from,to);
    assertSlot(student,"AMPHI-A",from.plusMinutes(30),to.plusMinutes(60),"PENDING",false);
    assertSlot(prof,"AMPHI-A",from,to,"PRIORITY",true);
    // Touching endpoints do not overlap.
    assertSlot(student,"AMPHI-A",from.minusHours(1),from,"FREE",true);
    assertSlot(student,"AMPHI-A",to,to.plusHours(1),"FREE",true);

    mvc.perform(get("/api/rooms").header("Authorization",student.auth())
        .param("start",from.toString()).param("end",to.toString()).param("availableOnly","true"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rooms[?(@.id == 'AMPHI-A')]").isEmpty())
        .andExpect(jsonPath("$.rooms[?(@.id == 'D-TP3')]").isEmpty());
    mvc.perform(get("/api/rooms").header("Authorization",prof.auth())
        .param("start",from.toString()).param("end",to.toString()).param("availableOnly","true"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rooms[?(@.id == 'AMPHI-A' && @.slotStatus == 'PRIORITY')]").isNotEmpty());
    mvc.perform(get("/api/rooms").header("Authorization",student.auth())
        .param("start",from.toString()).param("end",to.toString()).param("availableOnly","false"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rooms[?(@.id == 'AMPHI-A' && @.slotStatus == 'PENDING')]").isNotEmpty())
        .andExpect(jsonPath("$.rooms[?(@.id == 'D-TP3' && @.slotStatus == 'CLOSED')]").isNotEmpty());

    String profId=makeBooking(prof,"AMPHI-A",from,to);
    assertSlot(otherProf,"AMPHI-A",from,to,"PENDING",false);
    mvc.perform(post("/api/bookings/"+studentId+"/validate").header("Authorization",admin.auth()))
        .andExpect(status().isConflict());
    mvc.perform(post("/api/bookings/"+profId+"/validate").header("Authorization",admin.auth()))
        .andExpect(status().isOk());
    assertSlot(prof,"AMPHI-A",from,to,"RESERVED",false);
    mvc.perform(post("/api/bookings").header("Authorization",otherProf.auth()).contentType(MediaType.APPLICATION_JSON)
        .content(slotBody("AMPHI-A",from,to))).andExpect(status().isConflict());
    mvc.perform(post("/api/bookings/waitlist").header("Authorization",student.auth())
        .contentType(MediaType.APPLICATION_JSON).content(slotBody("AMPHI-A",from,to))).andExpect(status().isCreated());
    mvc.perform(delete("/api/bookings/"+profId).header("Authorization",prof.auth())).andExpect(status().isOk());
    assertSlot(prof,"AMPHI-A",from,to,"FREE",true);
  }

  @Test
  void scheduledCourseBlocksEvenProfessorsAndInvalidRangesAreRejected() throws Exception {
    Actor prof=actor("PROFESSEUR"), student=actor("ETUDIANT");
    LocalDateTime from=LocalDateTime.now().plusYears(8).withHour(10).withMinute(0).withSecond(0).withNano(0);
    LocalDateTime to=from.plusHours(2);
    var module=Programme.modules().stream().filter(m -> !m.email().isBlank()).findFirst().orElseThrow();
    assertTrue(bookings.schedule(module,"Cours","A-105",from.toString(),to.toString()).success());
    assertSlot(prof,"A-105",from,to,"COURSE",false);
    assertSlot(student,"A-105",from,to,"COURSE",false);
    mvc.perform(get("/api/rooms").header("Authorization",prof.auth())
        .param("start",from.toString()).param("end",to.toString()).param("building","Batiment A")
        .param("availableOnly","true"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.rooms[?(@.id == 'A-105')]").isEmpty());
    mvc.perform(get("/api/rooms").header("Authorization",prof.auth()).param("start",from.toString()))
        .andExpect(status().isBadRequest());
    mvc.perform(get("/api/rooms/A-105").header("Authorization",prof.auth())
        .param("start","invalid").param("end",to.toString())).andExpect(status().isBadRequest());
    mvc.perform(get("/api/rooms").header("Authorization",prof.auth())
        .param("start",to.toString()).param("end",from.toString())).andExpect(status().isBadRequest());
    mvc.perform(get("/api/rooms").header("Authorization",prof.auth())
        .param("start",LocalDateTime.now().minusDays(1).toString()).param("end",to.toString())).andExpect(status().isBadRequest());
    mvc.perform(get("/api/rooms").param("start",from.toString()).param("end",to.toString())).andExpect(status().isUnauthorized());
  }
}
