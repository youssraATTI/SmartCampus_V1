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

  private String roomBody(String room, Integer hours) throws Exception {
    Map<String,Object> body = new java.util.LinkedHashMap<>(Map.of(
        "id",room,"name","Salle de test délais","building","Test","floor",0,
        "capacity",20,"equipment",java.util.List.of(),"available",true,
        "manager","scolarite@ensa.ma","bookingRules","Consignes"));
    if (hours != null) body.put("minAdvanceHours",hours);
    return json.writeValueAsString(body);
  }

  @Test
  void roomManagersSetDeadlineAndServerEnforcesItForEveryBookingRole() throws Exception {
    Actor admin=actor("ADMIN"), staff=actor("PERSONNEL"), student=actor("ETUDIANT"), prof=actor("PROFESSEUR");
    String room="RULE-"+UUID.randomUUID().toString().substring(0,8).toUpperCase(java.util.Locale.ROOT);
    String pendingId=null;
    try {
      mvc.perform(post("/api/admin/rooms").header("Authorization",admin.auth())
          .contentType(MediaType.APPLICATION_JSON).content(roomBody(room,12))).andExpect(status().isOk());
      mvc.perform(put("/api/admin/users/booking-authorization").header("Authorization",admin.auth())
          .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(
              Map.of("email",student.email(),"bookingResponsibility","DELEGATE")))).andExpect(status().isOk());
      mvc.perform(put("/api/admin/rooms/{id}",room).header("Authorization",student.auth())
          .contentType(MediaType.APPLICATION_JSON).content(roomBody(room,24))).andExpect(status().isForbidden());
      mvc.perform(put("/api/admin/rooms/{id}",room).header("Authorization",prof.auth())
          .contentType(MediaType.APPLICATION_JSON).content(roomBody(room,24))).andExpect(status().isForbidden());
      mvc.perform(put("/api/admin/rooms/{id}",room).header("Authorization",staff.auth())
          .contentType(MediaType.APPLICATION_JSON).content(roomBody(room,13))).andExpect(status().isBadRequest());

      for(int hours:new int[]{12,24,168}) {
        mvc.perform(put("/api/admin/rooms/{id}",room).header("Authorization",staff.auth())
            .contentType(MediaType.APPLICATION_JSON).content(roomBody(room,hours))).andExpect(status().isOk());
        var tooSoon=LocalDateTime.now().plusHours(hours).minusMinutes(10);
        var valid=LocalDateTime.now().plusHours(hours).plusMinutes(10);
        for(Actor requester:java.util.List.of(student,prof,staff)) {
          assertSlot(requester,room,tooSoon,tooSoon.plusHours(1),"LEAD_TIME",false);
          assertSlot(requester,room,valid,valid.plusHours(1),"FREE",true);
          mvc.perform(post("/api/bookings").header("Authorization",requester.auth())
              .contentType(MediaType.APPLICATION_JSON).content(slotBody(room,tooSoon,tooSoon.plusHours(1))))
              .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value(
                  org.hamcrest.Matchers.containsString(hours==168?"7 jours":hours+" h")));
        }
        mvc.perform(get("/api/rooms/{id}",room).header("Authorization",student.auth()))
            .andExpect(status().isOk()).andExpect(jsonPath("$.minAdvanceHours").value(hours));
        mvc.perform(get("/api/rooms").header("Authorization",prof.auth())
            .param("start",tooSoon.toString()).param("end",tooSoon.plusHours(1).toString())
            .param("availableOnly","true").param("building","Test"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.count").value(0));
        pendingId=makeBooking(prof,room,valid,valid.plusHours(1));
        mvc.perform(put("/api/bookings/{id}",pendingId).header("Authorization",prof.auth())
            .contentType(MediaType.APPLICATION_JSON).content(slotBody(room,tooSoon,tooSoon.plusHours(1))))
            .andExpect(status().isBadRequest());
        mvc.perform(delete("/api/bookings/{id}",pendingId).header("Authorization",prof.auth()))
            .andExpect(status().isOk());
        pendingId=null;
      }

      // A legacy update and closing/reopening must preserve the configured delay.
      mvc.perform(put("/api/admin/rooms/{id}",room).header("Authorization",admin.auth())
          .contentType(MediaType.APPLICATION_JSON).content(roomBody(room,null))).andExpect(status().isOk());
      for(boolean open:new boolean[]{false,true})
        mvc.perform(patch("/api/admin/rooms/{id}/status",room).header("Authorization",staff.auth())
            .contentType(MediaType.APPLICATION_JSON).content("{\"available\":"+open+"}")).andExpect(status().isOk());
      mvc.perform(get("/api/rooms/{id}",room).header("Authorization",student.auth()))
          .andExpect(status().isOk()).andExpect(jsonPath("$.minAdvanceHours").value(168));

      mvc.perform(put("/api/admin/rooms/{id}",room).header("Authorization",admin.auth())
          .contentType(MediaType.APPLICATION_JSON).content(roomBody(room,12))).andExpect(status().isOk());
      var soon=LocalDateTime.now().plusHours(13);
      pendingId=makeBooking(student,room,soon,soon.plusHours(1));
      mvc.perform(put("/api/admin/rooms/{id}",room).header("Authorization",staff.auth())
          .contentType(MediaType.APPLICATION_JSON).content(roomBody(room,168))).andExpect(status().isOk());
      assertSlot(prof,room,soon,soon.plusHours(1),"LEAD_TIME",false);
      mvc.perform(post("/api/bookings/waitlist").header("Authorization",student.auth())
          .contentType(MediaType.APPLICATION_JSON).content(slotBody(room,soon,soon.plusHours(1))))
          .andExpect(status().isPreconditionFailed());
      // An already-submitted request can be approved even after the delay is increased.
      mvc.perform(post("/api/bookings/{id}/validate",pendingId).header("Authorization",admin.auth()))
          .andExpect(status().isOk());
      mvc.perform(delete("/api/bookings/{id}",pendingId).header("Authorization",student.auth()))
          .andExpect(status().isOk());
      pendingId=null;
    } finally {
      if(pendingId!=null)
        mvc.perform(delete("/api/bookings/{id}",pendingId).header("Authorization",admin.auth()));
      mvc.perform(delete("/api/admin/rooms/{id}",room).header("Authorization",admin.auth()));
    }
  }

  @Test
  void staffAndAdminCanManageRoomsButCannotDeleteAnOccupiedRoom() throws Exception {
    Actor admin=actor("ADMIN"), staff=actor("PERSONNEL"), prof=actor("PROFESSEUR"), student=actor("ETUDIANT");
    String room="CRUD-"+UUID.randomUUID().toString().substring(0,8).toUpperCase(java.util.Locale.ROOT);
    String pendingId=null;
    try {
      mvc.perform(post("/api/admin/rooms").header("Authorization",staff.auth())
          .contentType(MediaType.APPLICATION_JSON).content(roomBody(room,12))).andExpect(status().isOk());
      mvc.perform(post("/api/admin/rooms").header("Authorization",admin.auth())
          .contentType(MediaType.APPLICATION_JSON).content(roomBody(room,24))).andExpect(status().isConflict());
      mvc.perform(get("/api/rooms/{id}",room).header("Authorization",student.auth()))
          .andExpect(status().isOk()).andExpect(jsonPath("$.minAdvanceHours").value(12));
      var changed=json.readTree(roomBody(room,24));
      ((com.fasterxml.jackson.databind.node.ObjectNode)changed).put("name","Salle modifiée").put("capacity",50);
      mvc.perform(put("/api/admin/rooms/{id}",room).header("Authorization",admin.auth())
          .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(changed))).andExpect(status().isOk());
      mvc.perform(get("/api/rooms/{id}",room).header("Authorization",staff.auth()))
          .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Salle modifiée"))
          .andExpect(jsonPath("$.capacity").value(50)).andExpect(jsonPath("$.minAdvanceHours").value(24));
      for(Actor requester:java.util.List.of(student,prof)) {
        mvc.perform(delete("/api/admin/rooms/{id}",room).header("Authorization",requester.auth()))
            .andExpect(status().isForbidden());
      }
      var start=LocalDateTime.now().plusDays(10);
      pendingId=makeBooking(prof,room,start,start.plusHours(1));
      mvc.perform(delete("/api/admin/rooms/{id}",room).header("Authorization",staff.auth()))
          .andExpect(status().isConflict());
      mvc.perform(post("/api/bookings/{id}/validate",pendingId).header("Authorization",admin.auth()))
          .andExpect(status().isOk());
      mvc.perform(delete("/api/admin/rooms/{id}",room).header("Authorization",admin.auth()))
          .andExpect(status().isConflict());
      mvc.perform(delete("/api/bookings/{id}",pendingId).header("Authorization",prof.auth()))
          .andExpect(status().isOk());
      pendingId=null;
      mvc.perform(delete("/api/admin/rooms/{id}",room).header("Authorization",staff.auth()))
          .andExpect(status().isOk());
      mvc.perform(get("/api/rooms/{id}",room).header("Authorization",student.auth()))
          .andExpect(status().isNotFound());
      mvc.perform(put("/api/admin/rooms/{id}",room).header("Authorization",admin.auth())
          .contentType(MediaType.APPLICATION_JSON).content(roomBody(room,24))).andExpect(status().isNotFound());
    } finally {
      if(pendingId!=null)
        mvc.perform(delete("/api/bookings/{id}",pendingId).header("Authorization",admin.auth()));
      mvc.perform(delete("/api/admin/rooms/{id}",room).header("Authorization",admin.auth()));
    }
  }
}
