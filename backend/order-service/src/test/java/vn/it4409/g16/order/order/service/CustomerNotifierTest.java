package vn.it4409.g16.order.order.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;

import vn.it4409.g16.order.order.client.NotificationClient;
import vn.it4409.g16.order.order.entity.OrderStatus;
import vn.it4409.g16.order.order.entity.PaymentMethod;

class CustomerNotifierTest {

    private final NotificationClient client = mock(NotificationClient.class);
    private final CustomerNotifier notifier = new CustomerNotifier(client);
    private final UUID orderId = UUID.randomUUID();
    private final UUID user = UUID.randomUUID();

    private OrderStatusChanged event(OrderStatus previous, OrderStatus status, PaymentMethod method) {
        return new OrderStatusChanged(orderId, "ORD20261217-ABC123", user, previous, status,
                new BigDecimal("230000.00"), method, "SP-1", "Đổi ý");
    }

    @Test
    void newOrderSendsConfirmationWithAmountAndPaymentHint() {
        when(client.isEnabled()).thenReturn(true);
        notifier.onOrderChanged(event(null, OrderStatus.PENDING, PaymentMethod.BANK_TRANSFER));
        verify(client).send(eq("order:" + orderId + ":CREATED"), eq(user), eq("ORDER_CONFIRMATION"),
                eq("Đặt hàng thành công"), any());

        CustomerNotifier.Message cod = CustomerNotifier.messageFor(event(null, OrderStatus.PENDING, PaymentMethod.COD));
        assertTrue(cod.content().contains("230.000 ₫"));
        assertTrue(!cod.content().contains("thanh toán"));
        assertTrue(CustomerNotifier.messageFor(event(null, OrderStatus.PENDING, PaymentMethod.E_WALLET))
                .content().contains("hoàn tất thanh toán"));
    }

    @Test
    void eachStatusHasItsOwnEventKeyAndType() {
        when(client.isEnabled()).thenReturn(true);
        notifier.onOrderChanged(event(OrderStatus.PENDING, OrderStatus.CONFIRMED, PaymentMethod.COD));
        notifier.onOrderChanged(event(OrderStatus.CONFIRMED, OrderStatus.SHIPPING, PaymentMethod.COD));
        notifier.onOrderChanged(event(OrderStatus.SHIPPING, OrderStatus.COMPLETED, PaymentMethod.COD));
        verify(client).send(eq("order:" + orderId + ":CONFIRMED"), eq(user), eq("ORDER_CONFIRMATION"), anyString(), anyString());
        verify(client).send(eq("order:" + orderId + ":SHIPPING"), eq(user), eq("SHIPPING_UPDATE"), anyString(), anyString());
        verify(client).send(eq("order:" + orderId + ":COMPLETED"), eq(user), eq("ORDER_UPDATE"), anyString(), anyString());

        assertEquals("Đơn ORD20261217-ABC123 đã bị hủy. Lý do: Đổi ý.",
                CustomerNotifier.messageFor(event(OrderStatus.PENDING, OrderStatus.CANCELLED, PaymentMethod.COD)).content());
        assertEquals("Đơn hàng đã hết hạn",
                CustomerNotifier.messageFor(event(OrderStatus.PENDING, OrderStatus.EXPIRED, PaymentMethod.COD)).title());
        assertNull(CustomerNotifier.messageFor(event(OrderStatus.PENDING, OrderStatus.PENDING, PaymentMethod.COD)));
    }

    @Test
    void disabledOrFailingNotificationServiceNeverBreaksOrders() {
        notifier.onOrderChanged(event(null, OrderStatus.PENDING, PaymentMethod.COD));
        verify(client, never()).send(any(), any(), any(), any(), any());

        when(client.isEnabled()).thenReturn(true);
        doThrow(new ResourceAccessException("down")).when(client).send(any(), any(), any(), any(), any());
        notifier.onOrderChanged(event(OrderStatus.PENDING, OrderStatus.CONFIRMED, PaymentMethod.COD));
    }
}
