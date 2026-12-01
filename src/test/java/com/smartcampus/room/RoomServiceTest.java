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
    assertTrue(list.stream().allMatch(m -> Boolean.TRUE.equals(m.get("available"))));
    assertFalse(list.stream().anyMatch(m -> "A-102".equals(m.get("id"))));
    assertEquals(4, list.size());
  }

  @Test
  void list_filtersByBuilding() {
    List<Map<String, Object>> list = roomService.listForRole(UserRole.ETUDIANT, true, "Batiment B");
    assertEquals(2, list.size());
  }

  @Test
  void viewFor_studentHidesManager() {
    List<Map<String, Object>> list = roomService.listForRole(UserRole.ETUDIANT, true, null);
    assertFalse(list.get(0).containsKey("manager"));
  }

  @Test
  void viewFor_professorShowsManager() {
    List<Map<String, Object>> list = roomService.listForRole(UserRole.PROFESSEUR, true, null);
    assertTrue(list.get(0).containsKey("manager"));
  }
}