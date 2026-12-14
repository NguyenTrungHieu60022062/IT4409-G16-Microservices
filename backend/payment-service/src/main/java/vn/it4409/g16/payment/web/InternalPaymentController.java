package vn.it4409.g16.payment.web;

import static vn.it4409.g16.payment.web.PaymentController.PAYMENT;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import vn.it4409.g16.payment.web.PaymentController.Method;
import vn.it4409.g16.payment.web.PaymentController.Payment;

/**
 * API nội bộ cho order-service (header X-Internal-Service-Token, xem SecurityConfig).
 * Mọi thao tác theo orderId và idempotent: order-service có thể gọi lại an toàn khi retry.
 */
@RestController
@RequestMapping("/internal/payments")
public class InternalPaymentController {
    private final JdbcTemplate db;
    public InternalPaymentController(JdbcTemplate db) { this.db = db; }

    public record EnsureRequest(@NotNull UUID orderId, @NotNull UUID customerId, @NotNull @DecimalMin("0.01") BigDecimal amount, @NotNull Method paymentMethod) {}
    public record NoteRequest(@Size(max = 255) String providerReference, @Size(max = 1000) String description) {}

    /** Trả giao dịch hiện có (chưa FAILED) của đơn, nếu chưa có thì tạo mới ở trạng thái PENDING. */
    @PostMapping @Transactional
    public Payment ensure(@Valid @RequestBody EnsureRequest req) {
        lockOrder(req.orderId());
        Payment existing = latest(req.orderId(), "AND status <> 'FAILED'");
        if (existing != null) return existing;
        UUID id = UUID.randomUUID();
        String code = "G16-" + UUID.randomUUID().toString().replace("-", "").substring(0, 20).toUpperCase();
        db.update("INSERT INTO payments(id,transaction_code,order_id,customer_id,amount,payment_method) VALUES (?,?,?,?,?,?)",
                id, code, req.orderId(), req.customerId(), req.amount(), req.paymentMethod().name());
        db.update("INSERT INTO payment_events(payment_id,new_status,description) VALUES (?,'PENDING','Tạo tự động khi đặt đơn')", id);
        return byId(id);
    }

    @GetMapping("/orders/{orderId}")
    public Payment byOrder(@PathVariable UUID orderId) {
        Payment p = latest(orderId, "");
        if (p == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return p;
    }

    /** Ghi nhận đã thu tiền (vd. COD khi giao xong). Đã SUCCESS thì trả nguyên trạng. */
    @PostMapping("/orders/{orderId}/complete") @Transactional
    public Payment complete(@PathVariable UUID orderId, @Valid @RequestBody(required = false) NoteRequest req) {
        lockOrder(orderId);
        Payment p = latest(orderId, "AND status <> 'FAILED'");
        if (p == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if (!p.status().equals("PENDING")) {
            if (p.status().equals("SUCCESS")) return p;
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Payment cannot be completed");
        }
        String ref = req == null ? null : req.providerReference();
        String desc = req == null || req.description() == null ? "Đã thu tiền" : req.description();
        db.update("UPDATE payments SET status='SUCCESS',provider_reference=COALESCE(?,provider_reference),paid_at=NOW(),updated_at=NOW() WHERE id=?", ref, p.id());
        db.update("INSERT INTO payment_events(payment_id,old_status,new_status,description) VALUES (?,'PENDING','SUCCESS',?)", p.id(), desc);
        return byId(p.id());
    }

    /**
     * Đơn bị hủy/hết hạn: giao dịch PENDING -> FAILED; đã thu tiền thì tạo yêu cầu hoàn phần còn lại
     * (PENDING) để admin xử lý. Gọi lại nhiều lần không tạo thêm hoàn tiền.
     */
    @PostMapping("/orders/{orderId}/cancel") @Transactional
    public Payment cancel(@PathVariable UUID orderId, @Valid @RequestBody(required = false) NoteRequest req) {
        lockOrder(orderId);
        String reason = req == null || req.description() == null ? "Đơn hàng đã bị hủy" : req.description();
        List<Payment> all = db.query("SELECT * FROM payments WHERE order_id=? ORDER BY created_at DESC FOR UPDATE", PAYMENT, orderId);
        if (all.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        for (Payment p : all) {
            if (p.status().equals("PENDING")) {
                db.update("UPDATE payments SET status='FAILED',updated_at=NOW() WHERE id=?", p.id());
                db.update("INSERT INTO payment_events(payment_id,old_status,new_status,description) VALUES (?,'PENDING','FAILED',?)", p.id(), reason);
            } else if (p.status().equals("SUCCESS") || p.status().equals("PARTIALLY_REFUNDED")) {
                BigDecimal refunded = db.queryForObject("SELECT COALESCE(SUM(amount),0) FROM payment_refunds WHERE payment_id=? AND status IN ('PENDING','SUCCESS')", BigDecimal.class, p.id());
                BigDecimal remaining = p.amount().subtract(refunded);
                if (remaining.signum() > 0) {
                    String code = "RF-" + UUID.randomUUID().toString().replace("-", "").substring(0, 20).toUpperCase();
                    db.update("INSERT INTO payment_refunds(id,payment_id,refund_code,amount,reason) VALUES (?,?,?,?,?)", UUID.randomUUID(), p.id(), code, remaining, reason);
                }
            }
        }
        return byId(all.get(0).id());
    }

    /** Khoá theo orderId để hai lời gọi song song không tạo hai giao dịch cho cùng một đơn. */
    private void lockOrder(UUID orderId) {
        db.query("SELECT pg_advisory_xact_lock(hashtext(?))", rs -> null, "payment-order:" + orderId);
    }
    private Payment latest(UUID orderId, String filter) {
        return db.query("SELECT * FROM payments WHERE order_id=? " + filter + " ORDER BY created_at DESC LIMIT 1", PAYMENT, orderId).stream().findFirst().orElse(null);
    }
    private Payment byId(UUID id) {
        return db.query("SELECT * FROM payments WHERE id=?", PAYMENT, id).stream().findFirst().orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }
}
