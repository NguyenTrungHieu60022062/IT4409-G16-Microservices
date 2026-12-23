package vn.it4409.g16.shipping.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;

import vn.it4409.g16.shipping.client.NotificationClient;
import vn.it4409.g16.shipping.model.ShipmentStatus;

class CustomerNotifierTest {

    private final NotificationClient client = mock(NotificationClient.class);
    private final CustomerNotifier notifier = new CustomerNotifier(client);
    private final UUID shipmentId = UUID.randomUUID();
    private final UUID customer = UUID.randomUUID();

    private ShipmentStatusChanged event(ShipmentStatus status, String description) {
        return new ShipmentStatusChanged(shipmentId, UUID.randomUUID(), status, customer, "SP-1", description);
    }

    @Test
    void notifiesCustomerOfDeliveryProblemsAndUpcomingDelivery() {
        when(client.isEnabled()).thenReturn(true);
        notifier.onStatusChanged(event(ShipmentStatus.DELIVERY_FAILED, "Khách không nghe máy"));

        verify(client).send(argThat(k -> k.startsWith("shipment:" + shipmentId + ":DELIVERY_FAILED:")), eq(customer),
                eq("SHIPPING_UPDATE"), eq("Giao hàng không thành công"),
                eq("Đơn giao hàng SP-1 chưa giao được (Khách không nghe máy). Đơn vị vận chuyển sẽ liên hệ để giao lại."));
        assertEquals("Đơn hàng sắp được giao", CustomerNotifier.messageFor(event(ShipmentStatus.OUT_FOR_DELIVERY, null)).title());
        assertEquals("Đơn hàng bị hoàn trả", CustomerNotifier.messageFor(event(ShipmentStatus.RETURNED, " ")).title());
    }

    @Test
    void statusesReportedByOrderServiceAreSkipped() {
        when(client.isEnabled()).thenReturn(true);
        notifier.onStatusChanged(event(ShipmentStatus.PICKED_UP, null));
        notifier.onStatusChanged(event(ShipmentStatus.DELIVERED, null));
        assertNull(CustomerNotifier.messageFor(event(ShipmentStatus.IN_TRANSIT, null)));
        verify(client, never()).send(any(), any(), any(), any(), any());
    }

    @Test
    void errorsAreSwallowed() {
        when(client.isEnabled()).thenReturn(true);
        doThrow(new ResourceAccessException("down")).when(client).send(any(), any(), any(), any(), any());
        notifier.onStatusChanged(event(ShipmentStatus.RETURNED, null));
    }
}
