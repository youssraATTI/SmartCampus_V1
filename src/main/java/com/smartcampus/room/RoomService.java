package com.smartcampus.room;

import com.smartcampus.auth.UserRole;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/** SC-40 liste + SC-42 fiche detaillee. */
@Service
public class RoomService {


  @org.springframework.beans.factory.annotation.Autowired
  void configureStorage(org.springframework.jdbc.core.JdbcTemplate db,
      @org.springframework.beans.factory.annotation.Value("${campus.persistent:false}") boolean enabled) {
    if (!enabled) return;
    rooms = new com.smartcampus.persistence.CampusMap<>(db, "room", Room.class);
    
  }


  private static final Pattern ROOM_ID = Pattern.compile("^[A-Za-z0-9-]{1,20}$");

  private Map<String, Room> rooms = new LinkedHashMap<>();

  public RoomService() {}

  public void replaceAll(List<Room> catalog) {
    rooms.clear();
    if (catalog != null) {
      catalog.forEach(this::add);
    }
  }

  private void add(Room room) {
    rooms.put(room.id().toUpperCase(Locale.ROOT), room);
  }

  public static boolean isValidId(String id) {
    return id != null && ROOM_ID.matcher(id).matches();
  }

  public Optional<Room> findById(String id) {
    if (!isValidId(id)) {
      return Optional.empty();
    }
    return Optional.ofNullable(rooms.get(id.toUpperCase(Locale.ROOT)));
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
    if (role != null && role != UserRole.ETUDIANT) {
      view.put("manager", room.manager());
      view.put("bookingRules", room.bookingRules());
    }
    return view;
  }

  public int countRooms() {
    return rooms.size();
  }

  public OperationResult upsert(Room room) {
    if (room==null || room.name()==null || room.name().isBlank() || room.name().length()>160 ||
        room.building()==null || room.building().isBlank() || room.building().length()>100 ||
        room.capacity()<1 || room.capacity()>10000 || room.equipment()==null ||
        room.equipment().stream().anyMatch(item->item==null || item.length()>100))
      return OperationResult.invalid("Vérifiez le nom, le bâtiment, les équipements et la capacité.");
    if (!isValidId(room.id())) {
      return OperationResult.invalid("Identifiant de salle invalide.");
    }
    add(room);
    return OperationResult.ok("Salle enregistree.");
  }

  /** SC-47 : activer ou fermer une salle sans modifier les autres champs. */
  public OperationResult setAvailability(String id, boolean available) {
    Optional<Room> opt = findById(id);
    if (opt.isEmpty()) {
      return OperationResult.invalid("Salle introuvable.");
    }
    Room room = opt.get();
    add(
        new Room(
            room.id(),
            room.name(),
            room.building(),
            room.floor(),
            room.capacity(),
            room.equipment(),
            available,
            room.manager(),
            room.bookingRules()));
    return OperationResult.ok(available ? "Salle activee (SC-47)." : "Salle fermee (SC-47).");
  }

  public OperationResult delete(String id) {
    if (!isValidId(id)) {
      return OperationResult.invalid("Identifiant invalide.");
    }
    Room removed = rooms.remove(id.toUpperCase(Locale.ROOT));
    if (removed == null) {
      return OperationResult.invalid("Salle introuvable.");
    }
    return OperationResult.ok("Salle supprimee.");
  }

  public enum OpOutcome {
    OK,
    INVALID
  }

  public record OperationResult(OpOutcome outcome, String message) {
    public static OperationResult ok(String message) {
      return new OperationResult(OpOutcome.OK, message);
    }

    public static OperationResult invalid(String message) {
      return new OperationResult(OpOutcome.INVALID, message);
    }

    public boolean success() {
      return outcome == OpOutcome.OK;
    }
  }
}
