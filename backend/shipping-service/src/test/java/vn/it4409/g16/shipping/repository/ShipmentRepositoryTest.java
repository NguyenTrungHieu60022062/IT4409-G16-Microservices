package vn.it4409.g16.shipping.repository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import vn.it4409.g16.shipping.EmbeddedDb;
import vn.it4409.g16.shipping.model.NewShipment;
import vn.it4409.g16.shipping.model.Shipment;
import vn.it4409.g16.shipping.model.ShipmentStatus;

/** Chạy SQL thật trên PostgreSQL embedded với schema Flyway. */
class ShipmentRepositoryTest {

    private final ShipmentRepository repo = new ShipmentRepository(new JdbcTemplate(EmbeddedDb.dataSource()));

    private Shipment create(UUID orderId, UUID customerId) {
        UUID id = UUID.randomUUID();
        String code = "SP-" + id.toString().substring(0, 8).toUpperCase();
        repo.insert(id, code, new NewShipment(orderId, customerId, "G16-Mart Express", "Nguyen Van A", "0912345678", "Ha Noi"));
        repo.insertEvent(id, ShipmentStatus.WAITING_PICKUP, null, "created");
        return repo.findById(id).orElseThrow();
    }

    @Test
    void insertAndFindByAllKeys() {
        UUID customer = UUID.randomUUID();
        Shipment s = create(UUID.randomUUID(), customer);

        assertEquals("WAITING_PICKUP", s.status());
        assertNotNull(s.createdAt());
        assertEquals(s, repo.findByTrackingCode(s.trackingCode()).orElseThrow());
        assertEquals(s, repo.findByIdAndCustomer(s.id(), customer).orElseThrow());
        assertTrue(repo.findByIdAndCustomer(s.id(), UUID.randomUUID()).isEmpty());
        assertEquals(List.of(s), repo.findByCustomer(customer, 10));
        assertTrue(repo.findAll(500).contains(s));
    }

    @Test
    void latestByOrderReturnsNewestShipment() {
        UUID orderId = UUID.randomUUID();
        create(orderId, UUID.randomUUID());
        Shipment newer = create(orderId, UUID.randomUUID());

        assertEquals(newer.id(), repo.findLatestByOrderId(orderId).orElseThrow().id());
        assertTrue(repo.findLatestByOrderId(UUID.randomUUID()).isEmpty());
    }

    @Test
    void updateStatusStampsShippedAndDeliveredTimes() {
        Shipment s = create(UUID.randomUUID(), UUID.randomUUID());

        repo.updateStatus(s.id(), ShipmentStatus.PICKED_UP);
        Shipment picked = repo.findByIdForUpdate(s.id()).orElseThrow();
        assertNotNull(picked.shippedAt());
        assertNull(picked.deliveredAt());

        repo.updateStatus(s.id(), ShipmentStatus.DELIVERED);
        repo.insertEvent(s.id(), ShipmentStatus.DELIVERED, "Ha Noi", "Giao thành công");
        Shipment delivered = repo.findById(s.id()).orElseThrow();
        assertEquals("DELIVERED", delivered.status());
        assertEquals(picked.shippedAt(), delivered.shippedAt());
        assertNotNull(delivered.deliveredAt());

        assertEquals(List.of("WAITING_PICKUP", "DELIVERED"),
                repo.findEvents(s.id()).stream().map(e -> e.status()).toList());
    }

    @Test
    void lockOrderRuns() {
        repo.lockOrder(UUID.randomUUID());
    }
}
