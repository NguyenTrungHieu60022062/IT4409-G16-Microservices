package vn.it4409.g16.payment.service;

import java.math.BigDecimal;
import java.util.UUID;

import vn.it4409.g16.payment.model.Payment;

/**
 * Kết quả một lần thanh toán (thành công / thất bại) cần báo cho khách; xử lý sau khi transaction commit.
 * refunding: tiền về khi đơn đã hủy/hết hạn, đã tạo yêu cầu hoàn tiền.
 * eventKey giúp notification-service bỏ qua sự kiện gửi trùng.
 */
public record PaymentResult(String eventKey, UUID paymentId, UUID orderId, UUID customerId, String transactionCode,
                            BigDecimal amount, String paymentMethod, boolean success, String detail, boolean refunding) {

    static PaymentResult of(Payment p, boolean success, String detail, String eventKey) {
        return of(p, success, detail, eventKey, false);
    }

    static PaymentResult of(Payment p, boolean success, String detail, String eventKey, boolean refunding) {
        return new PaymentResult(eventKey, p.id(), p.orderId(), p.customerId(), p.transactionCode(), p.amount(),
                p.paymentMethod(), success, detail, refunding);
    }
}
