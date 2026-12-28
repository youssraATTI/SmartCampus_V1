package com.smartcampus.booking;

import com.smartcampus.auth.UserRole;
import com.smartcampus.config.DemoCatalog;
import com.smartcampus.room.RoomService;
import com.smartcampus.service.LoginService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** SC-57 detection des chevauchements. */
class BookingServiceTest {

  private BookingService bookingService;

  @BeforeEach
  void setUp() {
    RoomService rooms = new RoomService();
    rooms.replaceAll(DemoCatalog.rooms());
    LoginService login = new LoginService();
    login.registerUser("a@ensa.ma", java.util.UUID.randomUUID().toString(), "ETUDIANT");
    login.setBookingResponsibility("a@ensa.ma","DELEGATE");
    login.registerUser("prof@ensa.ma",java.util.UUID.randomUUID().toString(),"PROFESSEUR");
    bookingService = new BookingService(rooms, login);
  }

  @Test
  void professorCanCompeteButTwoProfessorsCannot() {
    BookingService.Result first =
        bookingService.create(
            "a@ensa.ma",
            UserRole.ETUDIANT,
            "A-204",
            java.time.LocalDate.now().plusDays(7) + "T10:00:00",
            java.time.LocalDate.now().plusDays(7) + "T12:00:00",
            false,
            null);
    assertTrue(first.success());

    BookingService.Result second =
        bookingService.create(
            "prof@ensa.ma",
            UserRole.PROFESSEUR,
            "A-204",
            java.time.LocalDate.now().plusDays(7) + "T11:00:00",
            java.time.LocalDate.now().plusDays(7) + "T13:00:00",
            false,
            null);
    assertTrue(second.success());
    var third=bookingService.create("prof@ensa.ma",UserRole.PROFESSEUR,"A-204",
        second.data().get(0).start(),second.data().get(0).end(),false,null);
    assertTrue(third.conflict());
  }

  @Test
  void historyFilterUpcomingAndPast() {
    bookingService.create(
        "a@ensa.ma",
        UserRole.ETUDIANT,
        "A-204",
        java.time.LocalDate.now().plusDays(7) + "T10:00:00",
        java.time.LocalDate.now().plusDays(7) + "T12:00:00",
        false,
        null);
    var yesterday = java.time.LocalDate.now().minusDays(1).atTime(10,0);
    assertFalse(bookingService.create("a@ensa.ma", UserRole.ETUDIANT,"A-105",
        yesterday.toString(), yesterday.plusHours(2).toString(),false,null).success());
    bookingService.seedDemo("a@ensa.ma","ETUDIANT","A-105",yesterday,yesterday.plusHours(2),false,"CONFIRMED");
    assertEquals(1, bookingService.listFor("a@ensa.ma", UserRole.ETUDIANT, BookingService.HistoryFilter.UPCOMING).size());
    assertEquals(1, bookingService.listFor("a@ensa.ma", UserRole.ETUDIANT, BookingService.HistoryFilter.PAST).size());
    assertEquals(2, bookingService.listFor("a@ensa.ma", UserRole.ETUDIANT, BookingService.HistoryFilter.ALL).size());
  }

  @Test
  void occupancyGroupsByBuilding() {
    bookingService.create(
        "prof@ensa.ma",
        UserRole.PROFESSEUR,
        "A-204",
        java.time.LocalDate.now().plusDays(7) + "T10:00:00",
        java.time.LocalDate.now().plusDays(7) + "T12:00:00",
        false,
        null);
    var stats = bookingService.occupancyStats();
    assertTrue(stats.containsKey("byBuilding"));
    assertTrue(((java.util.Map<?, ?>) stats.get("byBuilding")).size() >= 1);
  }

  @Test
  void occupancyUsesOpenWeekdayCapacityAndMergesIntervals() {
    var date=java.time.LocalDate.now();
    while(date.getDayOfWeek().getValue()>5) date=date.plusDays(1);
    var from=date.atTime(7,0);
    bookingService.seedDemo("a@ensa.ma","ETUDIANT","A-204",from,from.plusHours(3),false,"CONFIRMED");
    bookingService.seedDemo("a@ensa.ma","ETUDIANT","A-204",from.plusHours(2),from.plusHours(4),false,"CONFIRMED");
    bookingService.seedDemo("a@ensa.ma","ETUDIANT","A-204",from.plusHours(3),from.plusHours(5),false,"PENDING");
    bookingService.seedDemo("a@ensa.ma","ETUDIANT","A-204",from.plusHours(5),from.plusHours(6),false,"CANCELLED");
    bookingService.seedDemo("a@ensa.ma","ETUDIANT","A-204",from.plusHours(6),from.plusHours(7),false,"REJECTED");
    bookingService.seedDemo("a@ensa.ma","ETUDIANT","D-TP3",from,from.plusHours(3),false,"CONFIRMED");
    var stats=bookingService.occupancyStats();
    assertEquals(5,stats.get("openRooms"));
    assertEquals(250.0,stats.get("availableHours"));
    assertEquals(3.0,stats.get("occupiedHours"));
    assertEquals(1.0,stats.get("pendingHours"));
    assertEquals(246.0,stats.get("freeHours"));
    assertEquals(1.2,stats.get("occupancyRate"));
    var rows=(java.util.List<?>) stats.get("occupancyByRoom");
    assertEquals(5,rows.size());
    var room=rows.stream().map(x->(java.util.Map<?,?>)x).filter(x->"A-204".equals(x.get("roomId"))).findFirst().orElseThrow();
    assertEquals(3000L,room.get("capacityMinutes"));
    assertEquals(180L,room.get("confirmedMinutes"));
    assertEquals(60L,room.get("pendingMinutes"));
    assertEquals(2760L,room.get("freeMinutes"));
    var daily=(java.util.List<?>) stats.get("occupancyByDay");
    assertEquals(5,daily.size());
    assertEquals(180L,daily.stream().map(x->(java.util.Map<?,?>)x).mapToLong(x->((Number)x.get("confirmedMinutes")).longValue()).sum());
  }
}