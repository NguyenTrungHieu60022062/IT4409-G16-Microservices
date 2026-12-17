package vn.it4409.g16.shipping.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.web.server.ResponseStatusException;

import vn.it4409.g16.shipping.model.NewShipment;
import vn.it4409.g16.shipping.model.Shipment;
import vn.it4409.g16.shipping.model.ShipmentStatus;
import vn.it4409.g16.shipping.repository.ShipmentRepository;

class ShipmentServiceTest {

    private final ShipmentRepository repo = mock(ShipmentRepository.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final ShipmentService service = new ShipmentService(repo, events);
    private final UUID orderId = UUID.randomUUID();

    @Test
    void ensureForOrderReturnsExistingShipmentWithoutInsert() {
        Shipment existing = shipment(UUID.randomUUID(), "WAITING_PICKUP");
        when(repo.findLatestByOrderId(orderId)).thenReturn(Optional.of(existing));

        assertEquals(existing, service.ensureForOrder(request()));

        verify(repo).lockOrder(orderId);
        verify(repo, never()).insert(any(), any(), any());
    }

    @Test
    void ensureForOrderCreatesTrimmedShipmentWithFirstEvent() {
        when(repo.findById(any())).thenAnswer(inv -> Optional.of(shipment(inv.getArgument(0), "WAITING_PICKUP")));

        service.ensureForOrder(request());

        verify(repo).insert(any(), argThat(code -> code.startsWith("SP-") && code.length() == 23),
                eq(new NewShipment(orderId, request().customerId(), "G16-Mart Express", "Nguyen Van A", "0912345678", "Ha Noi")));
        verify(repo).insertEvent(any(), eq(ShipmentStatus.WAITING_PICKUP), eq(null), anyString());
    }

    @Test
    void updateStatusFollowsLifecycleAndPublishesEvent() {
        UUID id = UUID.randomUUID();
        when(repo.findByIdForUpdate(id)).thenReturn(Optional.of(shipment(id, "OUT_FOR_DELIVERY")));
        when(repo.findById(id)).thenReturn(Optional.of(shipment(id, "DELIVERED")));

        assertEquals("DELIVERED", service.updateStatus(id, ShipmentStatus.DELIVERED, "Ha Noi", null).status());

        verify(repo).updateStatus(id, ShipmentStatus.DELIVERED);
        verify(repo).insertEvent(id, ShipmentStatus.DELIVERED, "Ha Noi", null);
        verify(events).publishEvent(new ShipmentStatusChanged(id, orderId, ShipmentStatus.DELIVERED, CUSTOMER, "SP-1", null));
    }

    @Test
    void updateStatusRejectsSkippingSteps() {
        UUID id = UUID.randomUUID();
        when(repo.findByIdForUpdate(id)).thenReturn(Optional.of(shipment(id, "WAITING_PICKUP")));

        ResponseStatusException e = assertThrows(ResponseStatusException.class,
                () -> service.updateStatus(id, ShipmentStatus.DELIVERED, null, null));

        assertEquals(409, e.getStatusCode().value());
        verify(repo, never()).updateStatus(any(), any());
        verify(events, never()).publishEvent(any());
    }

    @Test
    void missingShipmentIs404() {
        ResponseStatusException e = assertThrows(ResponseStatusException.class,
                () -> service.updateStatus(UUID.randomUUID(), ShipmentStatus.PICKED_UP, null, null));
        assertEquals(404, e.getStatusCode().value());
        assertThrows(ResponseStatusException.class, () -> service.track("SP-NONE"));
        assertThrows(ResponseStatusException.class, () -> service.getMine(UUID.randomUUID(), UUID.randomUUID()));
    }

    @Test
    void lifecycleRules() {
        assertEquals(true, ShipmentStatus.DELIVERY_FAILED.canTransitionTo(ShipmentStatus.OUT_FOR_DELIVERY));
        assertEquals(false, ShipmentStatus.DELIVERED.canTransitionTo(ShipmentStatus.RETURNED));
        assertEquals(false, ShipmentStatus.IN_TRANSIT.canTransitionTo(ShipmentStatus.PICKED_UP));
    }

    private NewShipment request() {
        return new NewShipment(orderId, CUSTOMER, " G16-Mart Express ", " Nguyen Van A ", "0912345678 ", " Ha Noi");
    }

    private static final UUID CUSTOMER = UUID.randomUUID();

    private Shipment shipment(UUID id, String status) {
        OffsetDateTime now = OffsetDateTime.now();
        return new Shipment(id, "SP-1", orderId, CUSTOMER, "G16-Mart Express", "Nguyen Van A", "0912345678", "Ha Noi",
                status, null, null, now, now);
    }
}
