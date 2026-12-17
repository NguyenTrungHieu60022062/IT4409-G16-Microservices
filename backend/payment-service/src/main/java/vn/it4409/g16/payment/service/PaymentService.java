package vn.it4409.g16.payment.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import vn.it4409.g16.payment.model.NewPayment;
import vn.it4409.g16.payment.model.Payment;
import vn.it4409.g16.payment.model.PaymentStatus;
import vn.it4409.g16.payment.model.Refund;
import vn.it4409.g16.payment.model.RefundStatus;
import vn.it4409.g16.payment.repository.PaymentRepository;

/**
 * Nghiệp vụ giao dịch và hoàn tiền.
 * Vòng đời: PENDING -> SUCCESS | FAILED; SUCCESS -> PARTIALLY_REFUNDED -> REFUNDED khi hoàn tiền xong.
 */
@Service
public class PaymentService {

    static final int CUSTOMER_LIMIT = 200;
    static final int ADMIN_LIMIT = 500;

    private final PaymentRepository payments;

    public PaymentService(PaymentRepository payments) {
        this.payments = payments;
    }

    // ------------------------------------------------------------------ đọc

    @Transactional(readOnly = true)
    public List<Payment> listMine(UUID customerId) {
        return payments.findByCustomer(customerId, CUSTOMER_LIMIT);
    }

    @Transactional(readOnly = true)
    public Payment getMine(UUID customerId, UUID id) {
        return payments.findByIdAndCustomer(id, customerId).orElseThrow(PaymentService::notFound);
    }

    @Transactional(readOnly = true)
    public List<Payment> listAll() {
        return payments.findAll(ADMIN_LIMIT);
    }

    @Transactional(readOnly = true)
    public List<Refund> listRefunds(UUID paymentId) {
        return payments.findRefunds(paymentId, ADMIN_LIMIT);
    }

    // ------------------------------------------------------------------ admin

    @Transactional
    public Payment create(NewPayment request) {
        return insert(request, "Payment created");
    }

    /** Admin chốt kết quả giao dịch đang chờ: chỉ PENDING -> SUCCESS | FAILED. */
    @Transactional
    public Payment changeStatus(UUID id, PaymentStatus next, String providerReference, String description) {
        Payment p = payments.findByIdForUpdate(id).orElseThrow(PaymentService::notFound);
        if (!p.hasStatus(PaymentStatus.PENDING) || !(next == PaymentStatus.SUCCESS || next == PaymentStatus.FAILED)) {
            throw conflict("Invalid payment status transition");
        }
        if (next == PaymentStatus.SUCCESS) {
            payments.markPaid(id, providerReference);
        } else {
            payments.markFailed(id, providerReference);
        }
        payments.insertEvent(id, PaymentStatus.PENDING, next, description);
        return reload(id);
    }

    // ------------------------------------------------------------------ cổng giả lập

    /**
     * Cổng thanh toán giả lập (chỉ để demo, không chuyển tiền thật): chủ giao dịch chốt PENDING -> SUCCESS | FAILED,
     * hệ thống sinh mã tham chiếu giả có tiền tố SIM-. Giao dịch của người khác trả 404.
     */
    @Transactional
    public Payment simulate(UUID customerId, UUID id, PaymentStatus result) {
        Payment p = payments.findByIdForUpdate(id).orElseThrow(PaymentService::notFound);
        if (!p.customerId().equals(customerId)) {
            throw notFound();
        }
        if (!p.hasStatus(PaymentStatus.PENDING) || !(result == PaymentStatus.SUCCESS || result == PaymentStatus.FAILED)) {
            throw conflict("Only pending payments can be simulated as SUCCESS or FAILED");
        }
        String reference = "SIM-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase();
        if (result == PaymentStatus.SUCCESS) {
            payments.markPaid(id, reference);
        } else {
            payments.markFailed(id, reference);
        }
        payments.insertEvent(id, PaymentStatus.PENDING, result, "Simulated payment gateway result");
        return reload(id);
    }

    // ------------------------------------------------------------------ admin (hoàn tiền)

    /** Tạo yêu cầu hoàn tiền; tổng hoàn (đã xong + đang chờ) không vượt số tiền giao dịch. */
    @Transactional
    public Refund createRefund(UUID paymentId, BigDecimal amount, String reason) {
        Payment p = payments.findByIdForUpdate(paymentId).orElseThrow(PaymentService::notFound);
        if (!p.hasStatus(PaymentStatus.SUCCESS) && !p.hasStatus(PaymentStatus.PARTIALLY_REFUNDED)) {
            throw conflict("Payment is not refundable");
        }
        BigDecimal reserved = payments.sumRefunds(paymentId, RefundStatus.SUCCESS, RefundStatus.PENDING);
        if (reserved.add(amount).compareTo(p.amount()) > 0) {
            throw conflict("Refund amount exceeds payment amount");
        }
        UUID id = UUID.randomUUID();
        payments.insertRefund(id, paymentId, newCode("RF-"), amount, reason);
        return payments.findRefund(id).orElseThrow(PaymentService::notFound);
    }

    /** Chốt yêu cầu hoàn; hoàn thành công thì cập nhật giao dịch sang (PARTIALLY_)REFUNDED. */
    @Transactional
    public Refund updateRefund(UUID refundId, RefundStatus next) {
        Refund refund = payments.findRefundForUpdate(refundId).orElseThrow(PaymentService::notFound);
        Payment p = payments.findByIdForUpdate(refund.paymentId()).orElseThrow(PaymentService::notFound);
        if (!RefundStatus.PENDING.name().equals(refund.status())) {
            throw conflict("Refund is already finalized");
        }
        payments.updateRefundStatus(refundId, next);
        if (next == RefundStatus.SUCCESS) {
            BigDecimal refunded = payments.sumRefunds(p.id(), RefundStatus.SUCCESS);
            PaymentStatus target = refunded.compareTo(p.amount()) >= 0
                    ? PaymentStatus.REFUNDED : PaymentStatus.PARTIALLY_REFUNDED;
            if (!p.hasStatus(target)) {
                payments.updateRefundedStatus(p.id(), target);
                payments.insertEvent(p.id(), PaymentStatus.valueOf(p.status()), target, "Refund completed");
            }
        }
        return payments.findRefund(refundId).orElseThrow(PaymentService::notFound);
    }

    // ------------------------------------------------------------------ order-service (nội bộ)

    /** Trả giao dịch hiện có (chưa FAILED) của đơn, nếu chưa có thì tạo mới ở trạng thái PENDING. */
    @Transactional
    public Payment ensureForOrder(NewPayment request) {
        payments.lockOrder(request.orderId());
        return payments.findLatestByOrder(request.orderId(), true)
                .orElseGet(() -> insert(request, "Tạo tự động khi đặt đơn"));
    }

    @Transactional(readOnly = true)
    public Payment findByOrder(UUID orderId) {
        return payments.findLatestByOrder(orderId, false).orElseThrow(PaymentService::notFound);
    }

    /** Ghi nhận đã thu tiền (vd. COD khi giao xong). Đã SUCCESS thì trả nguyên trạng. */
    @Transactional
    public Payment completeForOrder(UUID orderId, String providerReference, String description) {
        payments.lockOrder(orderId);
        Payment p = payments.findLatestByOrder(orderId, true).orElseThrow(PaymentService::notFound);
        if (p.hasStatus(PaymentStatus.SUCCESS)) {
            return p;
        }
        if (!p.hasStatus(PaymentStatus.PENDING)) {
            throw conflict("Payment cannot be completed");
        }
        payments.markPaid(p.id(), providerReference);
        payments.insertEvent(p.id(), PaymentStatus.PENDING, PaymentStatus.SUCCESS,
                description == null ? "Đã thu tiền" : description);
        return reload(p.id());
    }

    /**
     * Đơn bị hủy/hết hạn: giao dịch PENDING -> FAILED; đã thu tiền thì tạo yêu cầu hoàn phần còn lại
     * (PENDING) để admin xử lý. Gọi lại nhiều lần không tạo thêm hoàn tiền.
     */
    @Transactional
    public Payment cancelForOrder(UUID orderId, String reason) {
        payments.lockOrder(orderId);
        String why = reason == null ? "Đơn hàng đã bị hủy" : reason;
        List<Payment> all = payments.findAllByOrderForUpdate(orderId);
        if (all.isEmpty()) {
            throw notFound();
        }
        for (Payment p : all) {
            if (p.hasStatus(PaymentStatus.PENDING)) {
                payments.markFailed(p.id(), null);
                payments.insertEvent(p.id(), PaymentStatus.PENDING, PaymentStatus.FAILED, why);
            } else if (p.hasStatus(PaymentStatus.SUCCESS) || p.hasStatus(PaymentStatus.PARTIALLY_REFUNDED)) {
                BigDecimal remaining = p.amount().subtract(
                        payments.sumRefunds(p.id(), RefundStatus.PENDING, RefundStatus.SUCCESS));
                if (remaining.signum() > 0) {
                    payments.insertRefund(UUID.randomUUID(), p.id(), newCode("RF-"), remaining, why);
                }
            }
        }
        return reload(all.get(0).id());
    }

    // ------------------------------------------------------------------ helpers

    private Payment insert(NewPayment request, String description) {
        UUID id = UUID.randomUUID();
        payments.insert(id, newCode("G16-"), request);
        payments.insertEvent(id, null, PaymentStatus.PENDING, description);
        return reload(id);
    }

    private Payment reload(UUID id) {
        return payments.findById(id).orElseThrow(PaymentService::notFound);
    }

    static String newCode(String prefix) {
        return prefix + UUID.randomUUID().toString().replace("-", "").substring(0, 20).toUpperCase();
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    private static ResponseStatusException conflict(String reason) {
        return new ResponseStatusException(HttpStatus.CONFLICT, reason);
    }
}
