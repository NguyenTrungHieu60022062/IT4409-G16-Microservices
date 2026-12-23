package vn.it4409.g16.shipping.repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import vn.it4409.g16.shipping.model.NewShipment;
import vn.it4409.g16.shipping.model.Shipment;
import vn.it4409.g16.shipping.model.ShipmentEvent;
import vn.it4409.g16.shipping.model.ShipmentStatus;

/** Toàn bộ SQL của bảng shipments / shipment_events. */
@Repository
public class ShipmentRepository {

    static final RowMapper<Shipment> SHIPMENT = (r, n) -> new Shipment(
            r.getObject("id", UUID.class), r.getString("tracking_code"), r.getObject("order_id", UUID.class),
            r.getObject("customer_id", UUID.class), r.getString("carrier"), r.getString("receiver_name"),
            r.getString("receiver_phone"), r.getString("shipping_address"), r.getString("status"),
            r.getObject("shipped_at", OffsetDateTime.class), r.getObject("delivered_at", OffsetDateTime.class),
            r.getObject("created_at", OffsetDateTime.class), r.getObject("updated_at", OffsetDateTime.class));

    static final RowMapper<ShipmentEvent> EVENT = (r, n) -> new ShipmentEvent(
            r.getString("status"), r.getString("location"), r.getString("description"),
            r.getObject("created_at", OffsetDateTime.class));

    private final JdbcTemplate db;

    public ShipmentRepository(JdbcTemplate db) {
        this.db = db;
    }

    public void insert(UUID id, String trackingCode, NewShipment s) {
        db.update("INSERT INTO shipments(id,tracking_code,order_id,customer_id,carrier,receiver_name,receiver_phone,shipping_address) "
                        + "VALUES (?,?,?,?,?,?,?,?)",
                id, trackingCode, s.orderId(), s.customerId(), s.carrier(), s.receiverName(), s.receiverPhone(),
                s.shippingAddress());
    }

    public void insertEvent(UUID shipmentId, ShipmentStatus status, String location, String description) {
        db.update("INSERT INTO shipment_events(shipment_id,status,location,description) VALUES (?,?,?,?)",
                shipmentId, status.name(), location, description);
    }

    /** Đổi trạng thái, đồng thời ghi shipped_at (lần đầu lấy hàng) và delivered_at. */
    public void updateStatus(UUID id, ShipmentStatus status) {
        db.update("UPDATE shipments SET status=?,"
                        + "shipped_at=CASE WHEN ?='PICKED_UP' THEN COALESCE(shipped_at,NOW()) ELSE shipped_at END,"
                        + "delivered_at=CASE WHEN ?='DELIVERED' THEN NOW() ELSE delivered_at END,"
                        + "updated_at=NOW() WHERE id=?",
                status.name(), status.name(), status.name(), id);
    }

    public Optional<Shipment> findById(UUID id) {
        return first(db.query("SELECT * FROM shipments WHERE id=?", SHIPMENT, id));
    }

    /** Khoá dòng đơn giao hàng đến hết transaction. */
    public Optional<Shipment> findByIdForUpdate(UUID id) {
        return first(db.query("SELECT * FROM shipments WHERE id=? FOR UPDATE", SHIPMENT, id));
    }

    public Optional<Shipment> findByIdAndCustomer(UUID id, UUID customerId) {
        return first(db.query("SELECT * FROM shipments WHERE id=? AND customer_id=?", SHIPMENT, id, customerId));
    }

    public Optional<Shipment> findByTrackingCode(String trackingCode) {
        return first(db.query("SELECT * FROM shipments WHERE tracking_code=?", SHIPMENT, trackingCode));
    }

    public Optional<Shipment> findLatestByOrderId(UUID orderId) {
        return first(db.query("SELECT * FROM shipments WHERE order_id=? ORDER BY created_at DESC LIMIT 1", SHIPMENT, orderId));
    }

    public List<Shipment> findByCustomer(UUID customerId, int limit) {
        return db.query("SELECT * FROM shipments WHERE customer_id=? ORDER BY created_at DESC LIMIT ?", SHIPMENT, customerId, limit);
    }

    public List<Shipment> findAll(int limit) {
        return db.query("SELECT * FROM shipments ORDER BY created_at DESC LIMIT ?", SHIPMENT, limit);
    }

    public List<ShipmentEvent> findEvents(UUID shipmentId) {
        return db.query("SELECT status,location,description,created_at FROM shipment_events WHERE shipment_id=? ORDER BY created_at",
                EVENT, shipmentId);
    }

    /** Khoá theo orderId (advisory lock) để hai lời gọi song song không tạo hai đơn giao hàng cho một đơn. */
    public void lockOrder(UUID orderId) {
        db.query("SELECT pg_advisory_xact_lock(hashtext(?))", rs -> null, "shipment-order:" + orderId);
    }

    private static <T> Optional<T> first(List<T> rows) {
        return rows.stream().findFirst();
    }
}
