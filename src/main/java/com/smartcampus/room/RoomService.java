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
    equipment = new com.smartcampus.persistence.CampusMap<>(db,"equipment",Equipment.class);
    initialized = new com.smartcampus.persistence.CampusMap<>(db,"equipment-room",String.class);
    sharedDb=db;
    
  }


  private static final Pattern ROOM_ID = Pattern.compile("^[A-Za-z0-9-]{1,20}$");

  private Map<String, Room> rooms = new LinkedHashMap<>();

  public RoomService() {}
  public record Equipment(String id,String name,String roomId,String status,String notes,String updatedAt) {}
  private Map<String,Equipment> equipment=new java.util.concurrent.ConcurrentHashMap<>();
  private Map<String,String> initialized=new java.util.concurrent.ConcurrentHashMap<>();
  private org.springframework.jdbc.core.JdbcTemplate sharedDb;

  private void lockInventory(){if(sharedDb!=null) sharedDb.execute("select pg_advisory_xact_lock(704)");}

  @org.springframework.context.event.EventListener(org.springframework.boot.context.event.ApplicationReadyEvent.class)
  @org.springframework.transaction.annotation.Transactional
  public synchronized void migrateEquipment(){
    lockInventory();
    for(var room:rooms.values()) initEquipment(room);
  }
  private void initEquipment(Room room){
    if(initialized.containsKey(room.id())) return;
    for(String name:room.equipment()){
      String id=java.util.UUID.randomUUID().toString();
      equipment.put(id,new Equipment(id,name,room.id(),"FUNCTIONAL","",java.time.Instant.now().toString()));
    }
    initialized.put(room.id(),"done");
  }
  public List<Equipment> inventory(){
    return equipment.values().stream().sorted(java.util.Comparator.comparing(Equipment::roomId).thenComparing(Equipment::name)).toList();
  }
  @org.springframework.transaction.annotation.Transactional
  public synchronized Equipment saveEquipment(String id,Equipment input){
    lockInventory();
    if(input==null || input.name()==null || input.name().isBlank() || input.name().length()>100 ||
       input.status()==null || !java.util.Set.of("FUNCTIONAL","BROKEN","MAINTENANCE","REPLACE","RETIRED").contains(input.status()) ||
       input.notes()!=null && input.notes().length()>500 ||
       findById(input.roomId()).isEmpty() || id!=null && !equipment.containsKey(id)) return null;
    String key=id==null?java.util.UUID.randomUUID().toString():id;
    var value=new Equipment(key,input.name().trim(),input.roomId().toUpperCase(Locale.ROOT),input.status(),
        input.notes()==null?"":input.notes().trim(),java.time.Instant.now().toString());
    equipment.put(key,value);
    return value;
  }
  public List<String> functionalEquipment(Room room){
    if(!initialized.containsKey(room.id())) return room.equipment();
    return equipment.values().stream().filter(e->e.roomId().equalsIgnoreCase(room.id()) && "FUNCTIONAL".equals(e.status()))
       .map(Equipment::name).distinct().sorted().toList();
  }

  public void replaceAll(List<Room> catalog) {
    rooms.clear();
    equipment.clear(); initialized.clear();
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
    view.put("equipment", functionalEquipment(room));
    view.put("available", room.available());
    view.put("minAdvanceHours", room.advanceHours());
    if (role != null && role != UserRole.ETUDIANT) {
      view.put("manager", room.manager());
      view.put("bookingRules", room.bookingRules()!=null && room.bookingRules().contains("validation prof") ? "Réservation : validation par le personnel ou l’administration." : room.bookingRules());
    }
    return view;
  }

  public int countRooms() {
    return rooms.size();
  }

  @org.springframework.transaction.annotation.Transactional
  public synchronized OperationResult upsert(Room room) {
    return saveRoom(room, null);
  }

  @org.springframework.transaction.annotation.Transactional
  public synchronized OperationResult save(Room room, boolean create) {
    return saveRoom(room, create);
  }

  private OperationResult saveRoom(Room room, Boolean create) {
    if (room==null || room.name()==null || room.name().isBlank() || room.name().length()>160 ||
        room.building()==null || room.building().isBlank() || room.building().length()>100 ||
        room.capacity()<1 || room.capacity()>10000 || room.equipment()==null ||
        room.equipment().stream().anyMatch(item->item==null || item.length()>100))
      return OperationResult.invalid("Vérifiez le nom, le bâtiment, les équipements et la capacité.");
    if (!isValidId(room.id())) {
      return OperationResult.invalid("Identifiant de salle invalide.");
    }
    if (room.minAdvanceHours() != null && !java.util.Set.of(0, 12, 24, 168).contains(room.minAdvanceHours()))
      return OperationResult.invalid("Choisissez un délai de 12 h, 24 h ou 7 jours.");
    lockRoomPolicy();
    lockInventory();
    boolean exists = findById(room.id()).isPresent();
    if (Boolean.TRUE.equals(create) && exists)
      return OperationResult.conflict("Une salle possède déjà cet identifiant. Utilisez Modifier.");
    if (Boolean.FALSE.equals(create) && !exists)
      return OperationResult.notFound("Salle introuvable.");
    // Older API clients omitting the field must not erase an existing rule.
    if (room.minAdvanceHours() == null) {
      int previous = findById(room.id()).map(Room::advanceHours).orElse(0);
      room = new Room(room.id(), room.name(), room.building(), room.floor(), room.capacity(),
          room.equipment(), room.available(), room.manager(), room.bookingRules(), previous);
    }
    add(room);
    if(sharedDb!=null || !initialized.isEmpty()) initEquipment(room);
    return OperationResult.ok("Salle enregistree.");
  }

  /** SC-47 : activer ou fermer une salle sans modifier les autres champs. */
  private void lockRoomPolicy() {
    if (sharedDb != null) sharedDb.execute("select pg_advisory_xact_lock(703)");
  }

  @org.springframework.transaction.annotation.Transactional
  public synchronized OperationResult setAvailability(String id, boolean available) {
    lockRoomPolicy();
    lockInventory();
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
            room.bookingRules(),
            room.minAdvanceHours()));
    return OperationResult.ok(available ? "Salle ouverte." : "Salle fermée.");
  }

  @org.springframework.transaction.annotation.Transactional
  public synchronized OperationResult delete(String id, java.util.function.Predicate<String> hasCommitments) {
    if (!isValidId(id)) {
      return OperationResult.invalid("Identifiant invalide.");
    }
    lockRoomPolicy();
    lockInventory();
    Room removed = findById(id).orElse(null);
    if (removed == null) return OperationResult.notFound("Salle introuvable.");
    if (hasCommitments.test(id))
      return OperationResult.conflict("Cette salle contient des cours, des réservations ou une liste d’attente à venir. Fermez-la plutôt, ou déplacez les engagements avant de la supprimer.");
    rooms.remove(id.toUpperCase(Locale.ROOT));
    for(var item:new ArrayList<>(equipment.values())) if(item.roomId().equalsIgnoreCase(id))
      equipment.put(item.id(),new Equipment(item.id(),item.name(),item.roomId(),"RETIRED","Salle supprimée",java.time.Instant.now().toString()));
    initialized.remove(removed.id());
    return OperationResult.ok("Salle supprimee.");
  }

  public enum OpOutcome {
    OK,
    INVALID,
    CONFLICT,
    NOT_FOUND
  }

  public record OperationResult(OpOutcome outcome, String message) {
    public static OperationResult ok(String message) {
      return new OperationResult(OpOutcome.OK, message);
    }

    public static OperationResult invalid(String message) {
      return new OperationResult(OpOutcome.INVALID, message);
    }

    public static OperationResult conflict(String message) {
      return new OperationResult(OpOutcome.CONFLICT, message);
    }

    public static OperationResult notFound(String message) {
      return new OperationResult(OpOutcome.NOT_FOUND, message);
    }

    public boolean success() {
      return outcome == OpOutcome.OK;
    }
  }
}
