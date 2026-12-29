package com.smartcampus.web;

import com.smartcampus.audit.AuditService;
import com.smartcampus.auth.RoleAccessService;
import com.smartcampus.booking.BookingService;
import com.smartcampus.room.Room;
import com.smartcampus.room.RoomService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/rooms")
public class RoomAdminController {

  private final RoomService roomService;
  private final JwtAuth jwtAuth;
  private final RoleAccessService roleAccess;
  private final AuditService audit;
  private final BookingService bookingService;

  public RoomAdminController(
      RoomService roomService, JwtAuth jwtAuth, RoleAccessService roleAccess, AuditService audit,
      BookingService bookingService) {
    this.roomService = roomService;
    this.jwtAuth = jwtAuth;
    this.roleAccess = roleAccess;
    this.audit = audit;
    this.bookingService = bookingService;
  }

  @PostMapping
  public ResponseEntity<?> create(
      @RequestHeader(value = "Authorization", required = false) String auth, @RequestBody RoomBody body) {
    return save(auth, body, "ROOM_CREATE");
  }

  @PutMapping("/{id}")
  public ResponseEntity<?> update(
      @RequestHeader(value = "Authorization", required = false) String auth,
      @PathVariable String id,
      @RequestBody RoomBody body) {
    if (!id.equalsIgnoreCase(body.id())) {
      return ResponseEntity.badRequest().body(Map.of("message", "Identifiant incoherent."));
    }
    return save(auth, body, "ROOM_UPDATE");
  }

  @PatchMapping("/{id}/status")
  public ResponseEntity<?> changeStatus(
      @RequestHeader(value = "Authorization", required = false) String auth,
      @PathVariable String id,
      @RequestBody Map<String, Boolean> body) {
    var claims = jwtAuth.parseBearer(auth);
    if (claims == null) {
      return unauthorized();
    }
    if (!roleAccess.canAccess(claims.role(), "rooms-manage")) {
      return forbidden();
    }
    Boolean available = body.get("available");
    if (available == null) {
      return ResponseEntity.badRequest().body(Map.of("message", "Champ available requis."));
    }
    RoomService.OperationResult result = roomService.setAvailability(id, available);
    if (!result.success()) {
      return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("message", result.message()));
    }
    audit.log(available ? "ROOM_OPEN" : "ROOM_CLOSE", claims.email(), id);
    return ResponseEntity.ok(Map.of("message", result.message(), "available", available));
  }

  @DeleteMapping("/{id}")
  public ResponseEntity<?> delete(
      @RequestHeader(value = "Authorization", required = false) String auth, @PathVariable String id) {
    var claims = jwtAuth.parseBearer(auth);
    if (claims == null) {
      return unauthorized();
    }
    if (!roleAccess.canAccess(claims.role(), "rooms-manage")) {
      return forbidden();
    }
    RoomService.OperationResult result = bookingService.deleteRoom(id);
    if (!result.success()) return failure(result);
    audit.log("ROOM_DELETE", claims.email(), id);
    return ResponseEntity.ok(Map.of("message", result.message()));
  }

  private ResponseEntity<?> save(String auth, RoomBody body, String auditType) {
    var claims = jwtAuth.parseBearer(auth);
    if (claims == null) {
      return unauthorized();
    }
    if (!roleAccess.canAccess(claims.role(), "rooms-manage")) {
      return forbidden();
    }
    Room room =
        new Room(
            body.id(),
            body.name(),
            body.building(),
            body.floor(),
            body.capacity(),
            body.equipment() == null ? List.of() : body.equipment(),
            body.available(),
            body.manager(),
            body.bookingRules(),
            body.minAdvanceHours());
    RoomService.OperationResult result = roomService.save(room, "ROOM_CREATE".equals(auditType));
    if (!result.success()) return failure(result);
    audit.log(auditType, claims.email(), body.id());
    return ResponseEntity.ok(Map.of("message", result.message()));
  }

  private static ResponseEntity<Map<String, String>> failure(RoomService.OperationResult result) {
    HttpStatus status = switch(result.outcome()) {
      case CONFLICT -> HttpStatus.CONFLICT;
      case NOT_FOUND -> HttpStatus.NOT_FOUND;
      default -> HttpStatus.BAD_REQUEST;
    };
    return ResponseEntity.status(status).body(Map.of("message", result.message()));
  }

  private static ResponseEntity<Map<String, String>> unauthorized() {
    return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Authentification requise."));
  }

  private static ResponseEntity<Map<String, String>> forbidden() {
    return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("message", "Acces reserve au personnel."));
  }

  public record RoomBody(
      String id,
      String name,
      String building,
      int floor,
      int capacity,
      List<String> equipment,
      boolean available,
      String manager,
      String bookingRules,
      Integer minAdvanceHours) {}
}