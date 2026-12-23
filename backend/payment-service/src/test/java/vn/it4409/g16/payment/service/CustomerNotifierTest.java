package vn.it4409.g16.payment.service;

import static org.mockito.ArgumentMatchers.any;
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

import vn.it4409.g16.payment.client.NotificationClient;

class CustomerNotifierTest {

    private final NotificationClient client = mock(NotificationClient.class);
    private final CustomerNotifier notifier = new CustomerNotifier(client);
    private final UUID customer = UUID.randomUUID();

    private PaymentResult result(boolean success, String detail) {
        return new PaymentResult("payment:1:X", UUID.randomUUID(), UUID.randomUUID(), customer, "PAY-1",
                new BigDecimal("1230000.00"), "BANK_CARD", success, detail, false);
    }

    @Test
    void successAndFailureMessages() {
        when(client.isEnabled()).thenReturn(true);
        notifier.onPaymentResult(result(true, null));
        notifier.onPaymentResult(result(false, "Khách hàng đã hủy giao dịch"));

        verify(client).send("payment:1:X", customer, "PAYMENT_SUCCESS", "Thanh toán thành công",
                "Giao dịch PAY-1 số tiền 1.230.000 ₫ đã được thanh toán. Đơn hàng sẽ sớm được xác nhận.");
        verify(client).send(eq("payment:1:X"), eq(customer), eq("PAYMENT_FAILED"), eq("Thanh toán chưa thành công"),
                eq("Giao dịch PAY-1 số tiền 1.230.000 ₫ chưa thanh toán được (Khách hàng đã hủy giao dịch)."
                        + " Bạn có thể thử thanh toán lại trong mục Đơn hàng."));
    }

    @Test
    void latePaymentTellsCustomerAboutRefund() {
        when(client.isEnabled()).thenReturn(true);
        notifier.onPaymentResult(new PaymentResult("payment:1:X", UUID.randomUUID(), UUID.randomUUID(), customer,
                "PAY-1", new BigDecimal("1230000.00"), "BANK_CARD", true, null, true));

        verify(client).send("payment:1:X", customer, "PAYMENT_SUCCESS", "Đã nhận tiền, đang chờ hoàn lại",
                "Giao dịch PAY-1 số tiền 1.230.000 ₫ được thanh toán khi đơn hàng đã bị hủy hoặc hết hạn."
                        + " Chúng tôi đã tạo yêu cầu hoàn lại toàn bộ số tiền này cho bạn.");
    }

    @Test
    void disabledOrFailingServiceIsIgnored() {
        notifier.onPaymentResult(result(true, null));
        verify(client, never()).send(any(), any(), any(), any(), any());

        when(client.isEnabled()).thenReturn(true);
        doThrow(new ResourceAccessException("down")).when(client).send(any(), any(), any(), any(), any());
        notifier.onPaymentResult(result(true, null));
    }
}
