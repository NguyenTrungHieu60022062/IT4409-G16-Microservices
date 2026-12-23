package vn.it4409.g16.payment.repository;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;

import vn.it4409.g16.payment.model.NewPayment;
import vn.it4409.g16.payment.model.Payment;
import vn.it4409.g16.payment.model.PaymentStatus;
import vn.it4409.g16.payment.model.Refund;
import vn.it4409.g16.payment.model.RefundStatus;

/** Toàn bộ SQL của bảng payments / payment_events / payment_refunds. */
@Repository
public class PaymentRepository {

    static final RowMapper<Payment> PAYMENT = (r, n) -> new Payment(
            r.getObject("id", UUID.class), r.getString("transaction_code"), r.getObject("order_id", UUID.class),
            r.getObject("customer_id", UUID.class), r.getBigDecimal("amount"), r.getString("payment_method"),
            r.getString("status"), r.getString("provider_reference"), r.getObject("paid_at", OffsetDateTime.class),
            r.getObject("created_at", OffsetDateTime.class), r.getObject("updated_at", OffsetDateTime.class));

    static final RowMapper<Refund> REFUND = (r, n) -> new Refund(
            r.getObject("id", UUID.class), r.getObject("payment_id", UUID.class), r.getString("refund_code"),
            r.getBigDecimal("amount"), r.getString("reason"), r.getString("status"),
            r.getObject("created_at", OffsetDateTime.class), r.getObject("updated_at", OffsetDateTime.class));

    private final JdbcTemplate db;

    public PaymentRepository(JdbcTemplate db) {
        this.db = db;
    }

    // ------------------------------------------------------------------ payments

    public void insert(UUID id, String transactionCode, NewPayment p) {
        db.update("INSERT INTO payments(id,transaction_code,order_id,customer_id,amount,payment_method) VALUES (?,?,?,?,?,?)",
                id, transactionCode, p.orderId(), p.customerId(), p.amount(), p.paymentMethod().name());
    }

    public void insertEvent(UUID paymentId, PaymentStatus oldStatus, PaymentStatus newStatus, String description) {
        db.update("INSERT INTO payment_events(payment_id,old_status,new_status,description) VALUES (?,?,?,?)",
                paymentId, oldStatus == null ? null : oldStatus.name(), newStatus.name(), description);
    }

    /** Đã thu tiền: SUCCESS + paid_at; giữ provider_reference cũ nếu không truyền mới. */
    public void markPaid(UUID id, String providerReference) {
        db.update("UPDATE payments SET status='SUCCESS',provider_reference=COALESCE(?,provider_reference),"
                + "paid_at=NOW(),updated_at=NOW() WHERE id=?", providerReference, id);
    }

    public void markFailed(UUID id, String providerReference) {
        db.update("UPDATE payments SET status='FAILED',provider_reference=COALESCE(?,provider_reference),"
                + "updated_at=NOW() WHERE id=?", providerReference, id);
    }

    /** Đổi sang REFUNDED / PARTIALLY_REFUNDED (paid_at giữ nguyên). */
    public void updateRefundedStatus(UUID id, PaymentStatus status) {
        db.update("UPDATE payments SET status=?,updated_at=NOW() WHERE id=?", status.name(), id);
    }

    /** Lưu mã vnp_TxnRef của lần chuyển sang VNPay gần nhất. */
    public void setGatewayTxnRef(UUID id, String txnRef) {
        db.update("UPDATE payments SET gateway_txn_ref=?,updated_at=NOW() WHERE id=?", txnRef, id);
    }

    public Optional<Payment> findByGatewayTxnRefForUpdate(String txnRef) {
        return first(db.query("SELECT * FROM payments WHERE gateway_txn_ref=? FOR UPDATE", PAYMENT, txnRef));
    }

    /** Đánh dấu đơn của các giao dịch này đã đóng (hủy/hết hạn); giữ mốc đầu tiên nếu gọi lại. */
    public void markOrderClosed(UUID orderId) {
        db.update("UPDATE payments SET order_closed_at=NOW() WHERE order_id=? AND order_closed_at IS NULL", orderId);
    }

    public boolean isOrderClosed(UUID id) {
        return Boolean.TRUE.equals(db.queryForObject(
                "SELECT order_closed_at IS NOT NULL FROM payments WHERE id=?", Boolean.class, id));
    }

    public Optional<Payment> findById(UUID id) {
        return first(db.query("SELECT * FROM payments WHERE id=?", PAYMENT, id));
    }

    public Optional<Payment> findByIdForUpdate(UUID id) {
        return first(db.query("SELECT * FROM payments WHERE id=? FOR UPDATE", PAYMENT, id));
    }

    public Optional<Payment> findByIdAndCustomer(UUID id, UUID customerId) {
        return first(db.query("SELECT * FROM payments WHERE id=? AND customer_id=?", PAYMENT, id, customerId));
    }

    public List<Payment> findByCustomer(UUID customerId, int limit) {
        return db.query("SELECT * FROM payments WHERE customer_id=? ORDER BY created_at DESC LIMIT ?", PAYMENT, customerId, limit);
    }

    public List<Payment> findAll(int limit) {
        return db.query("SELECT * FROM payments ORDER BY created_at DESC LIMIT ?", PAYMENT, limit);
    }

    /** Giao dịch mới nhất của đơn; {@code excludeFailed} bỏ qua giao dịch FAILED. */
    public Optional<Payment> findLatestByOrder(UUID orderId, boolean excludeFailed) {
        String sql = "SELECT * FROM payments WHERE order_id=? " + (excludeFailed ? "AND status <> 'FAILED' " : "")
                + "ORDER BY created_at DESC LIMIT 1";
        return first(db.query(sql, PAYMENT, orderId));
    }

    public List<Payment> findAllByOrderForUpdate(UUID orderId) {
        return db.query("SELECT * FROM payments WHERE order_id=? ORDER BY created_at DESC FOR UPDATE", PAYMENT, orderId);
    }

    /** Khoá theo orderId (advisory lock) để hai lời gọi song song không tạo hai giao dịch cho một đơn. */
    public void lockOrder(UUID orderId) {
        db.query("SELECT pg_advisory_xact_lock(hashtext(?))", rs -> null, "payment-order:" + orderId);
    }

    // ------------------------------------------------------------------ refunds

    public void insertRefund(UUID id, UUID paymentId, String refundCode, BigDecimal amount, String reason) {
        db.update("INSERT INTO payment_refunds(id,payment_id,refund_code,amount,reason) VALUES (?,?,?,?,?)",
                id, paymentId, refundCode, amount, reason);
    }

    public Optional<Refund> findRefund(UUID id) {
        return first(db.query("SELECT * FROM payment_refunds WHERE id=?", REFUND, id));
    }

    public Optional<Refund> findRefundForUpdate(UUID id) {
        return first(db.query("SELECT * FROM payment_refunds WHERE id=? FOR UPDATE", REFUND, id));
    }

    public List<Refund> findRefunds(UUID paymentId, int limit) {
        return paymentId == null
                ? db.query("SELECT * FROM payment_refunds ORDER BY created_at DESC LIMIT ?", REFUND, limit)
                : db.query("SELECT * FROM payment_refunds WHERE payment_id=? ORDER BY created_at DESC LIMIT ?", REFUND, paymentId, limit);
    }

    public void updateRefundStatus(UUID id, RefundStatus status) {
        db.update("UPDATE payment_refunds SET status=?,updated_at=NOW() WHERE id=?", status.name(), id);
    }

    /** Tổng tiền các yêu cầu hoàn của giao dịch ở các trạng thái cho trước. */
    public BigDecimal sumRefunds(UUID paymentId, RefundStatus... statuses) {
        String[] names = java.util.Arrays.stream(statuses).map(Enum::name).toArray(String[]::new);
        return db.queryForObject("SELECT COALESCE(SUM(amount),0) FROM payment_refunds WHERE payment_id=? AND status = ANY(?)",
                BigDecimal.class, paymentId, names);
    }

    private static <T> Optional<T> first(List<T> rows) {
        return rows.stream().findFirst();
    }
}
