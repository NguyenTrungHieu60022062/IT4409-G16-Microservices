package vn.it4409.g16.shipping.web;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController public class ShippingController {
 private final JdbcTemplate db; public ShippingController(JdbcTemplate db){this.db=db;}
 public enum Status{WAITING_PICKUP,PICKED_UP,IN_TRANSIT,OUT_FOR_DELIVERY,DELIVERED,DELIVERY_FAILED,RETURNED}
 public record CreateRequest(@NotNull UUID orderId,@NotNull UUID customerId,@NotBlank @Size(max=100) String carrier,@NotBlank @Size(max=150) String receiverName,@NotBlank @Size(max=30) String receiverPhone,@NotBlank String shippingAddress){}
 public record StatusRequest(@NotNull Status status,@Size(max=255) String location,@Size(max=2000) String description){}
 public record Shipment(UUID id,String trackingCode,UUID orderId,UUID customerId,String carrier,String receiverName,String receiverPhone,String shippingAddress,String status,OffsetDateTime shippedAt,OffsetDateTime deliveredAt,OffsetDateTime createdAt,OffsetDateTime updatedAt){}
 public record Event(String status,String location,String description,OffsetDateTime createdAt){}
 public record Tracking(String trackingCode,String status,List<Event> events){}
 private static final org.springframework.jdbc.core.RowMapper<Shipment> ROW=(r,n)->new Shipment(r.getObject("id",UUID.class),r.getString("tracking_code"),r.getObject("order_id",UUID.class),r.getObject("customer_id",UUID.class),r.getString("carrier"),r.getString("receiver_name"),r.getString("receiver_phone"),r.getString("shipping_address"),r.getString("status"),r.getObject("shipped_at",OffsetDateTime.class),r.getObject("delivered_at",OffsetDateTime.class),r.getObject("created_at",OffsetDateTime.class),r.getObject("updated_at",OffsetDateTime.class));
 private static final Map<Status,Set<Status>> NEXT=Map.of(Status.WAITING_PICKUP,Set.of(Status.PICKED_UP,Status.DELIVERY_FAILED,Status.RETURNED),Status.PICKED_UP,Set.of(Status.IN_TRANSIT,Status.DELIVERY_FAILED,Status.RETURNED),Status.IN_TRANSIT,Set.of(Status.OUT_FOR_DELIVERY,Status.DELIVERY_FAILED,Status.RETURNED),Status.OUT_FOR_DELIVERY,Set.of(Status.DELIVERED,Status.DELIVERY_FAILED,Status.RETURNED),Status.DELIVERY_FAILED,Set.of(Status.OUT_FOR_DELIVERY,Status.RETURNED),Status.DELIVERED,Set.of(),Status.RETURNED,Set.of());
 @GetMapping("/api/shipping/me") public List<Shipment> mine(@AuthenticationPrincipal Jwt jwt){return db.query("SELECT * FROM shipments WHERE customer_id=? ORDER BY created_at DESC LIMIT 200",ROW,subject(jwt));}
 @GetMapping("/api/admin/shipments") public List<Shipment> allShipments(){return db.query("SELECT * FROM shipments ORDER BY created_at DESC LIMIT 500",ROW);}
 @GetMapping("/api/shipping/me/{id}") public Shipment getMine(@AuthenticationPrincipal Jwt jwt,@PathVariable UUID id){return db.query("SELECT * FROM shipments WHERE id=? AND customer_id=?",ROW,id,subject(jwt)).stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));}
 @GetMapping("/api/shipping/track/{trackingCode}") public Tracking track(@PathVariable String trackingCode){Shipment s=findByCode(trackingCode);List<Event> events=db.query("SELECT status,location,description,created_at FROM shipment_events WHERE shipment_id=? ORDER BY created_at",(r,n)->new Event(r.getString("status"),r.getString("location"),r.getString("description"),r.getObject("created_at",OffsetDateTime.class)),s.id());return new Tracking(s.trackingCode(),s.status(),events);}
 @PostMapping("/api/admin/shipments") @ResponseStatus(HttpStatus.CREATED) @Transactional public Shipment create(@Valid @RequestBody CreateRequest q){UUID id=UUID.randomUUID();String code="SP-"+UUID.randomUUID().toString().replace("-","").substring(0,20).toUpperCase();db.update("INSERT INTO shipments(id,tracking_code,order_id,customer_id,carrier,receiver_name,receiver_phone,shipping_address) VALUES (?,?,?,?,?,?,?,?)",id,code,q.orderId(),q.customerId(),q.carrier().trim(),q.receiverName().trim(),q.receiverPhone().trim(),q.shippingAddress().trim());db.update("INSERT INTO shipment_events(shipment_id,status,description) VALUES (?,'WAITING_PICKUP','Shipment created')",id);return find(id);}
 @PatchMapping("/api/admin/shipments/{id}/status") @Transactional public Shipment updateStatus(@PathVariable UUID id,@Valid @RequestBody StatusRequest q){Shipment s=lock(id);Status current=Status.valueOf(s.status());if(!NEXT.get(current).contains(q.status()))throw new ResponseStatusException(HttpStatus.CONFLICT,"Invalid shipment status transition");db.update("UPDATE shipments SET status=?,shipped_at=CASE WHEN ?='PICKED_UP' THEN COALESCE(shipped_at,NOW()) ELSE shipped_at END,delivered_at=CASE WHEN ?='DELIVERED' THEN NOW() ELSE delivered_at END,updated_at=NOW() WHERE id=?",q.status().name(),q.status().name(),q.status().name(),id);db.update("INSERT INTO shipment_events(shipment_id,status,location,description) VALUES (?,?,?,?)",id,q.status().name(),q.location(),q.description());return find(id);}
 private Shipment lock(UUID id){return db.query("SELECT * FROM shipments WHERE id=? FOR UPDATE",ROW,id).stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));}
 private Shipment find(UUID id){return db.query("SELECT * FROM shipments WHERE id=?",ROW,id).stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));}
 private Shipment findByCode(String code){return db.query("SELECT * FROM shipments WHERE tracking_code=?",ROW,code).stream().findFirst().orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));}
 private static UUID subject(Jwt jwt){try{return UUID.fromString(jwt.getSubject());}catch(RuntimeException ex){throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,"Invalid subject");}}
}
