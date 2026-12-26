package com.smartcampus.web;

import com.smartcampus.auth.JwtTokenService;
import com.smartcampus.auth.RoleAccessService;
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

import java.util.List;
import java.util.Map;

/** SC-40 liste + SC-42 fiche salle. */
@RestController
@RequestMapping("/api/rooms")
public class RoomController {

  private final RoomService roomService;
  private final JwtTokenService jwtTokenService;
  private final RoleAccessService roleAccessService;

  public RoomController(
      RoomService roomService, JwtTokenService jwtTokenService, RoleAccessService roleAccessService) {
    this.roomService = roomService;
    this.jwtTokenService = jwtTokenService;
    this.roleAccessService = roleAccessService;
  }

  @GetMapping
  public ResponseEntity<?> listRooms(
      @RequestHeader(value = "Authorization", required = false) String authHeader,
      @RequestParam(value = "availableOnly", defaultValue = "true") boolean availableOnly,
      @RequestParam(value = "building", required = false) String building,
      @RequestParam(value="minCapacity",defaultValue="0") int minCapacity,
      @RequestParam(value="equipment",defaultValue="") String equipment) {
    JwtTokenService.JwtClaims claims = parseBearer(authHeader);
    if (claims == null) {
      return error(HttpStatus.UNAUTHORIZED, "Connectez-vous pour consulter les salles.");
    }
    if (!roleAccessService.canAccess(claims.role(), "student")) {
      return error(HttpStatus.FORBIDDEN, "Acces refuse pour ce role.");
    }
    List<Map<String, Object>> rooms = roomService.listForRole(claims.role(), availableOnly, building);
    if(minCapacity<0 || equipment.length()>120) return error(HttpStatus.BAD_REQUEST,"Filtres invalides.");
    String term=fold(equipment);
    rooms=rooms.stream().filter(row->((Number)row.get("capacity")).intValue()>=minCapacity)
        .filter(row->term.isBlank() || fold(String.valueOf(row.get("equipment"))).contains(term)).toList();
    return ResponseEntity.ok(Map.of("rooms", rooms, "count", rooms.size()));
  }

  private static String fold(String s) {
    return java.text.Normalizer.normalize(s.trim(),java.text.Normalizer.Form.NFD)
        .replaceAll("\\p{M}","").toLowerCase(java.util.Locale.ROOT);
  }

  @GetMapping("/{id}")
  public ResponseEntity<?> getRoom(
      @PathVariable("id") String id,
      @RequestHeader(value = "Authorization", required = false) String authHeader) {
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
    return ResponseEntity.ok(roomService.viewFor(room, claims.role()));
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