package vn.it4409.g16.shipping.web;

import static vn.it4409.g16.shipping.web.ShippingController.ROW;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import vn.it4409.g16.shipping.web.ShippingController.Shipment;

/**
 * API nội bộ cho order-service (header X-Internal-Service-Token, xem SecurityConfig).
 * Tạo vận đơn theo orderId, idempotent: gọi lại trả về vận đơn đã có.
 */
@RestController
@RequestMapping("/internal/shipments")
public class InternalShippingController {
    private final JdbcTemplate db;
    public InternalShippingController(JdbcTemplate db) { this.db = db; }

    public record EnsureRequest(@NotNull UUID orderId, @NotNull UUID customerId, @NotBlank @Size(max = 100) String carrier,
                                @NotBlank @Size(max = 150) String receiverName, @NotBlank @Size(max = 30) String receiverPhone,
                                @NotBlank String shippingAddress) {}

    @PostMapping @Transactional
    public Shipment ensure(@Valid @RequestBody EnsureRequest q) {
        db.query("SELECT pg_advisory_xact_lock(hashtext(?))", rs -> null, "shipment-order:" + q.orderId());
        Shipment existing = latest(q.orderId());
        if (existing != null) return existing;
        UUID id = UUID.randomUUID();
        String code = "SP-" + UUID.randomUUID().toString().replace("-", "").substring(0, 20).toUpperCase();
        db.update("INSERT INTO shipments(id,tracking_code,order_id,customer_id,carrier,receiver_name,receiver_phone,shipping_address) VALUES (?,?,?,?,?,?,?,?)",
                id, code, q.orderId(), q.customerId(), q.carrier().trim(), q.receiverName().trim(), q.receiverPhone().trim(), q.shippingAddress().trim());
        db.update("INSERT INTO shipment_events(shipment_id,status,description) VALUES (?,'WAITING_PICKUP','Tạo tự động khi xác nhận đơn')", id);
        return db.query("SELECT * FROM shipments WHERE id=?", ROW, id).stream().findFirst().orElseThrow();
    }

    @GetMapping("/orders/{orderId}")
    public Shipment byOrder(@PathVariable UUID orderId) {
        Shipment s = latest(orderId);
        if (s == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return s;
    }

    private Shipment latest(UUID orderId) {
        return db.query("SELECT * FROM shipments WHERE order_id=? ORDER BY created_at DESC LIMIT 1", ROW, orderId).stream().findFirst().orElse(null);
    }
}
