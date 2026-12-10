package com.smartcampus.room;

import com.smartcampus.config.DemoCatalog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoomServiceTest {

  private RoomService roomService;

  @BeforeEach
  void setUp() {
    roomService = new RoomService();
    roomService.replaceAll(DemoCatalog.rooms());
  }

  @Test
  void setAvailabilityClosesRoom() {
    var result = roomService.setAvailability("D-TP3", false);
    assertTrue(result.success());
    assertFalse(roomService.findById("D-TP3").orElseThrow().available());
  }

  @Test
  void upsertUpdatesEquipment() {
    Room existing = roomService.findById("A-204").orElseThrow();
    roomService.upsert(
        new Room(
            existing.id(),
            existing.name(),
            existing.building(),
            existing.floor(),
            existing.capacity(),
            List.of("Videoprojecteur", "Micro sans fil"),
            true,
            existing.manager(),
            existing.bookingRules()));
    assertEquals(2, roomService.findById("A-204").orElseThrow().equipment().size());
  }
}