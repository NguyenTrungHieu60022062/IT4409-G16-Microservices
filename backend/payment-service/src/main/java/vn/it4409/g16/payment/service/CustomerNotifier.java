package vn.it4409.g16.payment.service;

import java.math.BigDecimal;
import java.util.Locale;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import vn.it4409.g16.payment.client.NotificationClient;

/**
 * Sau khi kết quả thanh toán đã commit, tạo thông báo cho khách (thanh toán thành công / thất bại).
 * COD thu tiền khi giao hàng không đi qua đây (đơn hoàn tất đã có thông báo riêng). Lỗi chỉ ghi log.
 */
@Component
public class CustomerNotifier {

    private static final Logger log = LoggerFactory.getLogger(CustomerNotifier.class);

    private final NotificationClient notifications;

    public CustomerNotifier(NotificationClient notifications) {
        this.notifications = notifications;
    }

    @Order(1)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPaymentResult(PaymentResult event) {
        if (!notifications.isEnabled() || event.customerId() == null) {
            return;
        }
        String amount = money(event.amount());
        String detail = event.detail() == null || event.detail().isBlank() ? "" : " (" + event.detail().trim() + ")";
        try {
            if (event.refunding()) {
                notifications.send(event.eventKey(), event.customerId(), "PAYMENT_SUCCESS", "Đã nhận tiền, đang chờ hoàn lại",
                        "Giao dịch " + event.transactionCode() + " số tiền " + amount
                                + " được thanh toán khi đơn hàng đã bị hủy hoặc hết hạn."
                                + " Chúng tôi đã tạo yêu cầu hoàn lại toàn bộ số tiền này cho bạn.");
            } else if (event.success()) {
                notifications.send(event.eventKey(), event.customerId(), "PAYMENT_SUCCESS", "Thanh toán thành công",
                        "Giao dịch " + event.transactionCode() + " số tiền " + amount
                                + " đã được thanh toán. Đơn hàng sẽ sớm được xác nhận.");
            } else {
                notifications.send(event.eventKey(), event.customerId(), "PAYMENT_FAILED", "Thanh toán chưa thành công",
                        "Giao dịch " + event.transactionCode() + " số tiền " + amount + " chưa thanh toán được"
                                + detail + ". Bạn có thể thử thanh toán lại trong mục Đơn hàng.");
            }
        } catch (RuntimeException e) {
            log.warn("Không tạo được thông báo thanh toán {}: {}", event.transactionCode(), e.getMessage());
        }
    }

    /** 230000.00 -> "230.000 ₫". */
    static String money(BigDecimal amount) {
        if (amount == null) {
            return "0 ₫";
        }
        return String.format(Locale.US, "%,.0f", amount).replace(',', '.') + " ₫";
    }
}
