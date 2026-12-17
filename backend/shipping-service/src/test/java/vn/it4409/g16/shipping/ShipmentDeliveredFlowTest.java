package vn.it4409.g16.shipping;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import vn.it4409.g16.shipping.client.OrderClient;
import vn.it4409.g16.shipping.model.NewShipment;
import vn.it4409.g16.shipping.model.Shipment;
import vn.it4409.g16.shipping.model.ShipmentStatus;
import vn.it4409.g16.shipping.service.ShipmentService;

/** Toàn bộ context + PostgreSQL embedded: giao xong thì báo order-service sau khi commit. */
@SpringBootTest(properties = {
        "shipping.jwks-uri=http://localhost:1/jwks.json",
        "shipping.internal-service-token=test-internal-token"})
class ShipmentDeliveredFlowTest {

    @DynamicPropertySource
    static void db(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", EmbeddedDb::jdbcUrl);
        r.add("spring.datasource.username", () -> "postgres");
        r.add("spring.datasource.password", () -> "postgres");
    }

    @Autowired ShipmentService service;
    @MockitoBean OrderClient orders;

    @Test
    void deliveringShipmentReportsToOrderServiceAfterCommit() {
        when(orders.isEnabled()).thenReturn(true);
        UUID orderId = UUID.randomUUID();
        Shipment s = service.ensureForOrder(new NewShipment(orderId, UUID.randomUUID(), "G16-Mart Express",
                "Nguyen Van A", "0912345678", "Ha Noi"));
        assertEquals(s.id(), service.ensureForOrder(new NewShipment(orderId, UUID.randomUUID(), "x", "y", "z", "w")).id());

        service.updateStatus(s.id(), ShipmentStatus.PICKED_UP, null, null);
        service.updateStatus(s.id(), ShipmentStatus.IN_TRANSIT, null, null);
        service.updateStatus(s.id(), ShipmentStatus.OUT_FOR_DELIVERY, null, null);
        Shipment delivered = service.updateStatus(s.id(), ShipmentStatus.DELIVERED, "Ha Noi", "OK");

        assertEquals("DELIVERED", delivered.status());
        verify(orders).reportShipmentStatus(orderId, "PICKED_UP");
        verify(orders).reportShipmentStatus(orderId, "DELIVERED");
        assertEquals(5, service.track(s.trackingCode()).events().size());
    }
}
