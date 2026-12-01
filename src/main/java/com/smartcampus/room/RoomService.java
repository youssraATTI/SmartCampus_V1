package com.smartcampus.room;

import com.smartcampus.auth.UserRole;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class RoomService {

  private final Map<String, Room> rooms = new LinkedHashMap<>();

  public RoomService() {
    add(new Room("A-101", "Salle A101", "Batiment A", 1, 40,
        List.of("Videoprojecteur", "Tableau blanc"), true,
        "scolarite@ensa.ma", "Reservation scolarite 48h."));
    add(new Room("A-102", "Salle A102", "Batiment A", 1, 30,
        List.of("Tableau blanc"), false,
        "scolarite@ensa.ma", "Reservation scolarite 48h."));
    add(new Room("B-201", "Salle TP B201", "Batiment B", 2, 24,
        List.of("Postes informatiques", "Videoprojecteur"), true,
        "labo.info@ensa.ma", "Reservation enseignant TP."));
    add(new Room("AMPHI-1", "Amphitheatre 1", "Batiment principal", 0, 250,
        List.of("Sonorisation", "Videoprojecteur"), true,
        "direction@ensa.ma", "Sur demande ecrite."));
    add(new Room("LAB-INFO", "Labo informatique", "Batiment B", 1, 20,
        List.of("Postes informatiques"), true,
        "labo.info@ensa.ma", "Sur rendez-vous."));
  }

  private void add(Room room) {
    rooms.put(room.id().toUpperCase(Locale.ROOT), room);
  }

  public List<Map<String, Object>> listForRole(
      UserRole role, boolean availableOnly, String buildingFilter) {
    String building =
        buildingFilter == null || buildingFilter.isBlank()
            ? null
            : buildingFilter.trim().toLowerCase(Locale.ROOT);
    List<Map<String, Object>> result = new ArrayList<>();
    for (Room room : rooms.values()) {
      if (availableOnly && !room.available()) {
        continue;
      }
      if (building != null && !room.building().toLowerCase(Locale.ROOT).contains(building)) {
        continue;
      }
      result.add(viewFor(room, role));
    }
    return result;
  }

  public Map<String, Object> viewFor(Room room, UserRole role) {
    Map<String, Object> view = new LinkedHashMap<>();
    view.put("id", room.id());
    view.put("name", room.name());
    view.put("building", room.building());
    view.put("floor", room.floor());
    view.put("capacity", room.capacity());
    view.put("equipment", room.equipment());
    view.put("available", room.available());
    if (role != UserRole.ETUDIANT) {
      view.put("manager", room.manager());
      view.put("bookingRules", room.bookingRules());
    }
    return view;
  }
}