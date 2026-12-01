package com.smartcampus.web;

import com.smartcampus.auth.JwtTokenService;
import com.smartcampus.auth.RoleAccessService;
import com.smartcampus.room.RoomService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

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
      @RequestParam(value = "building", required = false) String building) {
    JwtTokenService.JwtClaims claims = parseBearer(authHeader);
    if (claims == null) {
      return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
          .body(Map.of("message", "Connectez-vous pour consulter les salles."));
    }
    if (!roleAccessService.canAccess(claims.role(), "student")) {
      return ResponseEntity.status(HttpStatus.FORBIDDEN)
          .body(Map.of("message", "Acces refuse pour ce role."));
    }
    List<Map<String, Object>> rooms = roomService.listForRole(claims.role(), availableOnly, building);
    return ResponseEntity.ok(Map.of("rooms", rooms, "count", rooms.size()));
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