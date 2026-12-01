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
    String bookingRules) {}