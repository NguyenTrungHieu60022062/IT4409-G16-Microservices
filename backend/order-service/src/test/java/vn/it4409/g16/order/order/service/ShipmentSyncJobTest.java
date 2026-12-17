package vn.it4409.g16.order.order.service;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import vn.it4409.g16.order.order.client.ShippingClient;
import vn.it4409.g16.order.order.client.ShippingClient.ShipmentView;
import vn.it4409.g16.order.web.ApiException;

class ShipmentSyncJobTest {

    private final OrderService orders = mock(OrderService.class);
    private final ShippingClient shipping = mock(ShippingClient.class);
    private final ShipmentSyncJob job = new ShipmentSyncJob(orders, shipping);

    @Test
    void pushesShipmentStatusIntoOrdersAndSkipsFailures() {
        UUID delivered = UUID.randomUUID();
        UUID noShipment = UUID.randomUUID();
        UUID broken = UUID.randomUUID();
        when(orders.findOrdersAwaitingDelivery(0, 100)).thenReturn(List.of(broken, delivered, noShipment));
        when(shipping.findShipment(broken)).thenThrow(
                ApiException.of(HttpStatus.SERVICE_UNAVAILABLE, "SHIPPING_SERVICE_UNAVAILABLE", "down"));
        when(shipping.findShipment(delivered)).thenReturn(
                Optional.of(new ShipmentView(UUID.randomUUID(), "SP-1", delivered, "DELIVERED")));
        when(shipping.findShipment(noShipment)).thenReturn(Optional.empty());

        job.syncShipments();

        verify(orders).syncShipmentStatus(delivered, "DELIVERED");
        verify(orders, never()).syncShipmentStatus(noShipment, "DELIVERED");
        verify(orders, never()).findOrdersAwaitingDelivery(1, 100);
    }

    @Test
    void stopsWhenOrderLookupFails() {
        when(orders.findOrdersAwaitingDelivery(anyInt(), anyInt())).thenThrow(new IllegalStateException("db down"));
        job.syncShipments();
        verify(shipping, never()).findShipment(org.mockito.ArgumentMatchers.any());
    }
}
