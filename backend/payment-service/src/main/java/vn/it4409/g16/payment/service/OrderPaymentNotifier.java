package vn.it4409.g16.payment.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import vn.it4409.g16.payment.client.OrderClient;

/**
 * Sau khi giao dịch SUCCESS đã commit, báo sang order-service để đơn thanh toán trước tự chuyển CONFIRMED.
 * Phải chạy sau commit vì order-service đọc lại giao dịch trước khi xác nhận.
 * Đơn đã hủy/hết hạn và đã tạo yêu cầu hoàn tiền thì không cần báo.
 * Lỗi chỉ ghi log: order-service có tác vụ kiểm tra lại chạy định kỳ nên đơn sẽ được xác nhận ở lần quét sau.
 */
@Component
public class OrderPaymentNotifier {

    private static final Logger log = LoggerFactory.getLogger(OrderPaymentNotifier.class);

    private final OrderClient orders;

    public OrderPaymentNotifier(OrderClient orders) {
        this.orders = orders;
    }

    /** Chạy sau CustomerNotifier để khách nhận "Thanh toán thành công" trước "Đơn đã xác nhận". */
    @Order(2)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPaymentResult(PaymentResult event) {
        if (!event.success() || event.refunding() || event.orderId() == null || !orders.isEnabled()) {
            return;
        }
        try {
            orders.reportPaid(event.orderId());
        } catch (RuntimeException e) {
            log.warn("Không báo được giao dịch {} đã thanh toán cho order-service: {}",
                    event.transactionCode(), e.getMessage());
        }
    }
}
