package com.smartcampus.room;

import java.util.List;

/** Salle du campus (ROOM epic). */
public record Room(
    String id,
    String name,
    String building,
    int floor,
    int capacity,
    List<String> equipment,
    boolean available,
    String manager,
    String bookingRules,
    Integer minAdvanceHours) {

  // Persisted rooms and callers predating this policy have no configured deadline.
  public Room(String id, String name, String building, int floor, int capacity,
      List<String> equipment, boolean available, String manager, String bookingRules) {
    this(id, name, building, floor, capacity, equipment, available, manager, bookingRules, null);
  }

  public int advanceHours() { return minAdvanceHours == null ? 0 : minAdvanceHours; }
}