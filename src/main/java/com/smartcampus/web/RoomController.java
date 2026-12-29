package com.smartcampus.web;

import com.smartcampus.auth.JwtTokenService;
import com.smartcampus.auth.RoleAccessService;
import com.smartcampus.auth.UserRole;
import com.smartcampus.booking.BookingService;
import com.smartcampus.room.Room;
import com.smartcampus.room.RoomService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** SC-40 liste + SC-42 fiche salle. */
@RestController
@RequestMapping("/api/rooms")
public class RoomController {

  private final RoomService roomService;
  private final JwtTokenService jwtTokenService;
  private final RoleAccessService roleAccessService;
  private final BookingService bookingService;

  public RoomController(
      RoomService roomService, JwtTokenService jwtTokenService, RoleAccessService roleAccessService,
      BookingService bookingService) {
    this.roomService = roomService;
    this.jwtTokenService = jwtTokenService;
    this.roleAccessService = roleAccessService;
    this.bookingService = bookingService;
  }

  @GetMapping
  public ResponseEntity<?> listRooms(
      @RequestHeader(value = "Authorization", required = false) String authHeader,
      @RequestParam(value = "availableOnly", defaultValue = "true") boolean availableOnly,
      @RequestParam(value = "building", required = false) String building,
      @RequestParam(value="minCapacity",defaultValue="0") int minCapacity,
      @RequestParam(value="equipment",defaultValue="") String equipment,
      @RequestParam(value="start",required=false) String start,
      @RequestParam(value="end",required=false) String end) {
    JwtTokenService.JwtClaims claims = parseBearer(authHeader);
    if (claims == null) {
      return error(HttpStatus.UNAUTHORIZED, "Connectez-vous pour consulter les salles.");
    }
    if (!roleAccessService.canAccess(claims.role(), "student")) {
      return error(HttpStatus.FORBIDDEN, "Acces refuse pour ce role.");
    }
    if(minCapacity<0 || equipment.length()>120) return error(HttpStatus.BAD_REQUEST,"Filtres invalides.");
    Slot slot;
    try { slot = parseSlot(start, end); }
    catch (IllegalArgumentException ex) { return error(HttpStatus.BAD_REQUEST, ex.getMessage()); }
    if (slot != null && !bookingService.activeAccount(claims.email(), claims.role()))
      return error(HttpStatus.FORBIDDEN, "Compte non autorisé.");
    List<Map<String, Object>> rooms = roomService.listForRole(claims.role(), availableOnly, building);
    String term=fold(equipment);
    rooms=rooms.stream().filter(row->((Number)row.get("capacity")).intValue()>=minCapacity)
        .filter(row->term.isBlank() || fold(String.valueOf(row.get("equipment"))).contains(term)).toList();
    if (slot != null) {
      rooms = rooms.stream().map(row -> withSlot(row, slot, claims.role()))
          .filter(row -> !availableOnly || Boolean.TRUE.equals(row.get("slotAvailable"))).toList();
    }
    return ResponseEntity.ok(Map.of("rooms", rooms, "count", rooms.size()));
  }

  private record Slot(LocalDateTime start, LocalDateTime end) {}

  private static Slot parseSlot(String start, String end) {
    if (start == null && end == null) return null;
    if (start == null || end == null)
      throw new IllegalArgumentException("Indiquez le début et la fin du créneau.");
    try {
      LocalDateTime from = LocalDateTime.parse(start), to = LocalDateTime.parse(end);
      if (!to.isAfter(from) || !from.isAfter(LocalDateTime.now()))
        throw new IllegalArgumentException("Choisissez un créneau futur avec une fin après le début.");
      return new Slot(from, to);
    } catch (DateTimeParseException ex) {
      throw new IllegalArgumentException("Dates invalides (format ISO local attendu).");
    }
  }

  private Map<String,Object> withSlot(Map<String,Object> row, Slot slot, UserRole role) {
    var status = bookingService.slotStatus(String.valueOf(row.get("id")), slot.start(), slot.end(), role);
    var view = new LinkedHashMap<>(row);
    view.put("slotStatus", status.name());
    view.put("slotAvailable", status.requestable());
    return view;
  }

  private static String fold(String s) {
    return java.text.Normalizer.normalize(s.trim(),java.text.Normalizer.Form.NFD)
        .replaceAll("\\p{M}","").toLowerCase(java.util.Locale.ROOT);
  }

  @GetMapping("/{id}")
  public ResponseEntity<?> getRoom(
      @PathVariable("id") String id,
      @RequestHeader(value = "Authorization", required = false) String authHeader,
      @RequestParam(value="start",required=false) String start,
      @RequestParam(value="end",required=false) String end) {
    JwtTokenService.JwtClaims claims = parseBearer(authHeader);
    if (claims == null) {
      return error(HttpStatus.UNAUTHORIZED, "Connectez-vous pour consulter la fiche d'une salle.");
    }
    if (!roleAccessService.canAccess(claims.role(), "student")) {
      return error(HttpStatus.FORBIDDEN, "Acces refuse pour ce role.");
    }
    if (!RoomService.isValidId(id)) {
      return error(HttpStatus.BAD_REQUEST, "Identifiant de salle invalide.");
    }
    Room room = roomService.findById(id).orElse(null);
    if (room == null) {
      return error(HttpStatus.NOT_FOUND, "Salle introuvable.");
    }
    Slot slot;
    try { slot = parseSlot(start, end); }
    catch (IllegalArgumentException ex) { return error(HttpStatus.BAD_REQUEST, ex.getMessage()); }
    if (slot != null && !bookingService.activeAccount(claims.email(), claims.role()))
      return error(HttpStatus.FORBIDDEN, "Compte non autorisé.");
    var view = roomService.viewFor(room, claims.role());
    return ResponseEntity.ok(slot == null ? view : withSlot(view, slot, claims.role()));
  }

  private static ResponseEntity<Map<String, String>> error(HttpStatus status, String message) {
    return ResponseEntity.status(status).body(Map.of("message", message));
  }

  private JwtTokenService.JwtClaims parseBearer(String authHeader) {
    if (authHeader == null || !authHeader.startsWith("Bearer ")) {
      return null;
    }
    try {
      return jwtTokenService.validate(authHeader.substring("Bearer ".length()).trim());
    } catch (Exception ex) {
      return null;
    }
  }
}