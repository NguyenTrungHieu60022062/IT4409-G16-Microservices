package vn.it4409.g16.order.order.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import vn.it4409.g16.order.order.client.PaymentClient;
import vn.it4409.g16.order.order.client.PaymentClient.PaymentView;
import vn.it4409.g16.order.web.ApiException;

class PaymentSyncJobTest {

    private final OrderService orders = mock(OrderService.class);
    private final PaymentClient payments = mock(PaymentClient.class);
    private final PaymentSyncJob job = new PaymentSyncJob(orders, payments);

    @Test
    void confirmsOnlyPaidOrdersAndSkipsFailures() {
        UUID broken = UUID.randomUUID();
        UUID paid = UUID.randomUUID();
        UUID unpaid = UUID.randomUUID();
        UUID missing = UUID.randomUUID();
        when(orders.findOrdersAwaitingPayment(0, 100)).thenReturn(List.of(broken, paid, unpaid, missing));
        when(payments.findPayment(broken)).thenThrow(
                ApiException.of(HttpStatus.SERVICE_UNAVAILABLE, "PAYMENT_SERVICE_UNAVAILABLE", "down"));
        when(payments.findPayment(paid)).thenReturn(Optional.of(view(paid, "SUCCESS")));
        when(payments.findPayment(unpaid)).thenReturn(Optional.of(view(unpaid, "PENDING")));
        when(payments.findPayment(missing)).thenReturn(Optional.empty());

        job.syncPayments();

        verify(orders).syncPaymentStatus(paid, "SUCCESS");
        verify(orders, never()).syncPaymentStatus(eq(broken), any());
        verify(orders, never()).syncPaymentStatus(eq(unpaid), any());
        verify(orders, never()).syncPaymentStatus(eq(missing), any());
        verify(orders, never()).findOrdersAwaitingPayment(1, 100);
    }

    private static PaymentView view(UUID orderId, String status) {
        return new PaymentView(UUID.randomUUID(), "G16-1", orderId, null, "BANK_CARD", status);
    }
}
