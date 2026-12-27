package com.smartcampus.booking;

import com.smartcampus.config.DemoCatalog;
import com.smartcampus.room.RoomService;
import com.smartcampus.service.LoginService;
import static com.smartcampus.auth.UserRole.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import org.junit.jupiter.api.Test;
import java.time.LocalDateTime;
import java.util.List;

class PlanningPolicyTest {
  private final RoomService rooms = new RoomService();
  private final BookingService bookings = new BookingService(rooms, mock(LoginService.class));
  private final String start = LocalDateTime.now().plusDays(7).toString();
  private final String end = LocalDateTime.parse(start).plusHours(2).toString();

  PlanningPolicyTest() {
    rooms.replaceAll(DemoCatalog.rooms());
  }

  @Test void requestsRequireReasonAndIndependentApproval() {
    for (var role : List.of(PROFESSEUR, ETUDIANT)) {
      String owner = "test@ensa.ma";
      assertFalse(bookings.create(owner,role,"A-105",start,end,false,null," ").success());
      var r = bookings.create(owner,role,"A-105",start,end,false,null,"Projet").data().get(0);
      assertEquals("PENDING",r.status());
      assertTrue(bookings.validate(r.id(),role,owner).forbidden());
      assertTrue(bookings.validate(r.id(),PROFESSEUR,"other@ensa.ma").forbidden());
      assertTrue(bookings.validate(r.id(),ADMIN,"admin@ensa.ma").success());
      var changed = bookings.edit(r.id(),owner,role,"A-105",start,end,"Présentation").data().get(0);
      assertEquals("PENDING",changed.status());
      assertEquals("Présentation",changed.reason());
      assertTrue(bookings.reject(r.id(),PERSONNEL,"staff@ensa.ma").success());
      assertFalse(bookings.hasOverlap("A-105",LocalDateTime.parse(start),LocalDateTime.parse(end),null));
    }
  }

  @Test void onlyApprovedLessonsReachTheirGroup() {
    var module = Programme.modules().get(0);
    var r = bookings.schedule(module,"TD","A-105",start,end,true).data().get(0);
    assertTrue(bookings.lessons(module.group(),"student@ensa.ma",ETUDIANT).isEmpty());
    assertTrue(bookings.validate(r.id(),PERSONNEL,"staff@ensa.ma").success());
    assertEquals(1,bookings.lessons(module.group(),"student@ensa.ma",ETUDIANT).size());
    assertTrue(bookings.lessons("OTHER","other@ensa.ma",ETUDIANT).isEmpty());
    assertTrue(bookings.schedule(module,"TD","C-012",start,end,false).conflict());
  }
}
