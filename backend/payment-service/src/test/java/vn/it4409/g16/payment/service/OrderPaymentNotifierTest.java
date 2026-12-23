package vn.it4409.g16.payment.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;

import vn.it4409.g16.payment.client.OrderClient;

class OrderPaymentNotifierTest {

    private final OrderClient client = mock(OrderClient.class);
    private final OrderPaymentNotifier notifier = new OrderPaymentNotifier(client);
    private final UUID orderId = UUID.randomUUID();

    private PaymentResult result(boolean success) {
        return new PaymentResult("payment:1:X", UUID.randomUUID(), orderId, UUID.randomUUID(), "PAY-1",
                new BigDecimal("1230000.00"), "BANK_CARD", success, null, false);
    }

    @Test
    void reportsPaidOrderAndSwallowsErrors() {
        when(client.isEnabled()).thenReturn(true);
        doThrow(new ResourceAccessException("down")).when(client).reportPaid(any());

        notifier.onPaymentResult(result(true));

        verify(client).reportPaid(orderId);
    }

    @Test
    void skipsFailedOrRefundingPaymentAndDisabledClient() {
        when(client.isEnabled()).thenReturn(true);
        notifier.onPaymentResult(result(false));
        notifier.onPaymentResult(new PaymentResult("payment:1:X", UUID.randomUUID(), orderId, UUID.randomUUID(),
                "PAY-1", new BigDecimal("1230000.00"), "BANK_CARD", true, null, true));
        when(client.isEnabled()).thenReturn(false);
        notifier.onPaymentResult(result(true));

        verify(client, never()).reportPaid(any());
    }
}
