package com.smartcampus.web;
import com.smartcampus.room.RoomService;
import com.smartcampus.audit.AuditService;
import com.smartcampus.auth.RoleAccessService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.Map;
@RestController
@RequestMapping("/api/admin/equipment")
public class EquipmentController {
  private final RoomService rooms;
  private final JwtAuth jwt;
  private final AuditService audit;
  private final RoleAccessService roles;
  public EquipmentController(RoomService rooms,JwtAuth jwt,AuditService audit,RoleAccessService roles){
    this.rooms=rooms;this.jwt=jwt;this.audit=audit;this.roles=roles;
  }
  @GetMapping
  public ResponseEntity<?> list(@RequestHeader(value="Authorization",required=false) String auth){
    var c=jwt.parseBearer(auth);
    if(c==null || !roles.canAccess(c.role(),"rooms-manage")) return ResponseEntity.status(403).body(Map.of("message","Accès réservé au personnel et à l’administration."));
    return ResponseEntity.ok(Map.of("equipment",rooms.inventory()));
  }
  @PostMapping
  public ResponseEntity<?> create(@RequestHeader(value="Authorization",required=false) String auth,@RequestBody RoomService.Equipment input){
    return save(auth,null,input);
  }
  @PutMapping("/{id}")
  public ResponseEntity<?> edit(@RequestHeader(value="Authorization",required=false) String auth,@PathVariable String id,@RequestBody RoomService.Equipment input){
    return save(auth,id,input);
  }
  private ResponseEntity<?> save(String auth,String id,RoomService.Equipment input){
    var c=jwt.parseBearer(auth);
    if(c==null || !roles.canAccess(c.role(),"rooms-manage")) return ResponseEntity.status(403).body(Map.of("message","Accès réservé au personnel et à l’administration."));
    var item=rooms.saveEquipment(id,input);
    if(item==null) return ResponseEntity.badRequest().body(Map.of("message","Vérifiez le nom, la salle et l’état de l’équipement."));
    audit.log(id==null?"EQUIPMENT_CREATE":"EQUIPMENT_UPDATE",c.email(),item.id()+" "+item.name()+" "+item.roomId()+" "+item.status());
    return ResponseEntity.ok(Map.of("message","Équipement enregistré.","equipment",item));
  }
}
