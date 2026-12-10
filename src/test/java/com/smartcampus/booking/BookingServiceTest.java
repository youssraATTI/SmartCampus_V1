package com.smartcampus.booking;

import com.smartcampus.auth.UserRole;
import com.smartcampus.config.DemoCatalog;
import com.smartcampus.room.RoomService;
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
    bookingService = new BookingService(rooms);
  }

  @Test
  void detectsOverlapOnSameRoom() {
    BookingService.Result first =
        bookingService.create(
            "etudiant@ensa.ma",
            UserRole.ETUDIANT,
            "A-204",
            "2026-12-10T10:00:00",
            "2026-12-10T12:00:00",
            false);
    assertTrue(first.success());

    BookingService.Result second =
        bookingService.create(
            "prof@ensa.ma",
            UserRole.PROFESSEUR,
            "A-204",
            "2026-12-10T11:00:00",
            "2026-12-10T13:00:00",
            false);
    assertFalse(second.success());
    assertTrue(second.conflict());
  }

  @Test
  void historyFilterUpcomingAndPast() {
    bookingService.create(
        "a@ensa.ma",
        UserRole.ETUDIANT,
        "A-204",
        "2030-01-01T10:00:00",
        "2030-01-01T12:00:00",
        false);
    bookingService.create(
        "a@ensa.ma",
        UserRole.ETUDIANT,
        "A-105",
        "2020-01-01T10:00:00",
        "2020-01-01T12:00:00",
        false);
    assertEquals(1, bookingService.listFor("a@ensa.ma", UserRole.ETUDIANT, BookingService.HistoryFilter.UPCOMING).size());
    assertEquals(1, bookingService.listFor("a@ensa.ma", UserRole.ETUDIANT, BookingService.HistoryFilter.PAST).size());
    assertEquals(2, bookingService.listFor("a@ensa.ma", UserRole.ETUDIANT, BookingService.HistoryFilter.ALL).size());
  }

  @Test
  void occupancyGroupsByBuilding() {
    bookingService.create(
        "a@ensa.ma",
        UserRole.PROFESSEUR,
        "A-204",
        "2030-06-01T10:00:00",
        "2030-06-01T12:00:00",
        false);
    var stats = bookingService.occupancyStats();
    assertTrue(stats.containsKey("byBuilding"));
    assertTrue(((java.util.Map<?, ?>) stats.get("byBuilding")).size() >= 1);
  }
}