package com.smartcampus.room;

import com.smartcampus.auth.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RoomServiceTest {

  private RoomService roomService;

  @BeforeEach
  void setUp() {
    roomService = new RoomService();
  }

  @Test
  void listAvailable_onlyIncludesAvailableRooms() {
    List<Map<String, Object>> list = roomService.listForRole(UserRole.ETUDIANT, true, null);
    assertEquals(4, list.size());
    assertFalse(list.stream().anyMatch(m -> "A-102".equals(m.get("id"))));
  }

  @Test
  void list_filtersByBuilding() {
    List<Map<String, Object>> list = roomService.listForRole(UserRole.ETUDIANT, true, "Batiment B");
    assertEquals(2, list.size());
  }

  @Test
  void findById_withKnownId_returnsRoom() {
    Room room = roomService.findById("A-101").orElseThrow();
    assertEquals("Batiment A", room.building());
    assertEquals(40, room.capacity());
  }

  @Test
  void findById_isCaseInsensitive() {
    assertTrue(roomService.findById("amphi-1").isPresent());
  }

  @Test
  void isValidId_rejectsInvalidValues() {
    assertFalse(RoomService.isValidId(null));
    assertFalse(RoomService.isValidId("A 101"));
    assertTrue(RoomService.isValidId("A-101"));
  }

  @Test
  void viewFor_studentHidesManager() {
    Room room = roomService.findById("A-101").orElseThrow();
    Map<String, Object> view = roomService.viewFor(room, UserRole.ETUDIANT);
    assertFalse(view.containsKey("manager"));
  }

  @Test
  void viewFor_professorShowsManager() {
    Room room = roomService.findById("A-101").orElseThrow();
    Map<String, Object> view = roomService.viewFor(room, UserRole.PROFESSEUR);
    assertTrue(view.containsKey("manager"));
  }
}