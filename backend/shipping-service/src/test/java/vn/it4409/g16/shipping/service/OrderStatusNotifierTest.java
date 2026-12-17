package vn.it4409.g16.shipping.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;

import vn.it4409.g16.shipping.client.OrderClient;
import vn.it4409.g16.shipping.model.ShipmentStatus;

class OrderStatusNotifierTest {

    private final OrderClient client = mock(OrderClient.class);
    private final OrderStatusNotifier notifier = new OrderStatusNotifier(client);
    private final UUID orderId = UUID.randomUUID();

    @Test
    void reportsDeliveryAndSwallowsErrors() {
        when(client.isEnabled()).thenReturn(true);
        doThrow(new ResourceAccessException("down")).when(client).reportShipmentStatus(any(), any());

        notifier.onStatusChanged(new ShipmentStatusChanged(UUID.randomUUID(), orderId, ShipmentStatus.DELIVERED, null, null, null));

        verify(client).reportShipmentStatus(orderId, "DELIVERED");
    }

    @Test
    void skipsIrrelevantStatusesAndDisabledClient() {
        when(client.isEnabled()).thenReturn(true);
        notifier.onStatusChanged(new ShipmentStatusChanged(UUID.randomUUID(), orderId, ShipmentStatus.DELIVERY_FAILED, null, null, null));
        when(client.isEnabled()).thenReturn(false);
        notifier.onStatusChanged(new ShipmentStatusChanged(UUID.randomUUID(), orderId, ShipmentStatus.DELIVERED, null, null, null));

        verify(client, never()).reportShipmentStatus(any(), any());
    }
}
