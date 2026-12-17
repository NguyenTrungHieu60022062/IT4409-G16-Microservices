package vn.it4409.g16.order.order.entity;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import org.springframework.http.HttpStatus;

import vn.it4409.g16.order.web.ApiException;

/** Đơn hàng. Đặt tên CustomerOrder để không trùng từ khóa ORDER của SQL/JPQL. */
@Entity
@Table(name = "orders")
public class CustomerOrder {

    @Id
    private UUID id;

    @Column(name = "order_code", nullable = false, updatable = false, length = 32)
    private String orderCode;

    @Column(name = "user_id", nullable = false, updatable = false)
    private UUID userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrderStatus status = OrderStatus.PENDING;

    @Column(name = "receiver_name", nullable = false, length = 120)
    private String receiverName;

    @Column(name = "receiver_phone", nullable = false, length = 20)
    private String receiverPhone;

    @Column(name = "shipping_address", nullable = false, length = 500)
    private String shippingAddress;

    @Column(length = 500)
    private String note;

    @Column(nullable = false, precision = 15, scale = 2)
    private BigDecimal subtotal;

    @Column(name = "shipping_fee", nullable = false, precision = 15, scale = 2)
    private BigDecimal shippingFee;

    @Column(name = "total_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal totalAmount;

    @Column(name = "reservation_id")
    private UUID reservationId;

    @Column(name = "reservation_expires_at")
    private OffsetDateTime reservationExpiresAt;

    @Column(name = "idempotency_key", updatable = false, length = 100)
    private String idempotencyKey;

    @Column(name = "cancel_reason", length = 255)
    private String cancelReason;

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", nullable = false, length = 20)
    private PaymentMethod paymentMethod = PaymentMethod.COD;

    /** Giao dịch bên Payment Service (null nếu chưa tạo được, sẽ tạo lại khi xác nhận đơn). */
    @Column(name = "payment_id")
    private UUID paymentId;

    @Column(name = "shipment_id")
    private UUID shipmentId;

    @Column(name = "tracking_code", length = 64)
    private String trackingCode;

    @Version
    private Long version;

    @Column(name = "created_at", nullable = false, updatable = false)
    private OffsetDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lineNo ASC")
    private List<OrderItem> items = new ArrayList<>();

    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("createdAt ASC")
    private List<OrderEvent> events = new ArrayList<>();

    protected CustomerOrder() {
    }

    public CustomerOrder(UUID id, String orderCode, UUID userId,
                         String receiverName, String receiverPhone, String shippingAddress,
                         String note, String idempotencyKey) {
        this.id = id;
        this.orderCode = orderCode;
        this.userId = userId;
        this.receiverName = receiverName;
        this.receiverPhone = receiverPhone;
        this.shippingAddress = shippingAddress;
        this.note = note;
        this.idempotencyKey = idempotencyKey;
        this.subtotal = BigDecimal.ZERO;
        this.shippingFee = BigDecimal.ZERO;
        this.totalAmount = BigDecimal.ZERO;
        OffsetDateTime now = OffsetDateTime.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void addItem(UUID productId, String productName, String sku,
                        BigDecimal unitPrice, int quantity) {
        OrderItem item = new OrderItem(
                this, items.size() + 1, productId, productName, sku, unitPrice, quantity);
        items.add(item);
    }

    /** Tính tạm tính từ các dòng hàng (totalAmount cập nhật theo phí vận chuyển hiện có). */
    public void calculateSubtotal() {
        this.subtotal = items.stream()
                .map(OrderItem::getLineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        this.totalAmount = this.subtotal.add(this.shippingFee);
    }

    public void applyShippingFee(BigDecimal fee) {
        this.shippingFee = fee;
        this.totalAmount = this.subtotal.add(fee);
    }

    public void attachReservation(UUID reservationId, OffsetDateTime expiresAt) {
        this.reservationId = reservationId;
        this.reservationExpiresAt = expiresAt;
    }

    public void choosePaymentMethod(PaymentMethod method) {
        this.paymentMethod = method == null ? PaymentMethod.COD : method;
    }

    public void attachPayment(UUID paymentId) {
        this.paymentId = paymentId;
    }

    public void attachShipment(UUID shipmentId, String trackingCode) {
        this.shipmentId = shipmentId;
        this.trackingCode = trackingCode;
    }

    public void recordCreated(UUID actorId) {
        events.add(new OrderEvent(this, null, OrderStatus.PENDING, actorId, "Tạo đơn hàng"));
    }

    /** Chuyển trạng thái hợp lệ và ghi lịch sử; ném 409 nếu không được phép. */
    public void transitionTo(OrderStatus next, UUID actorId, String note) {
        if (!status.canTransitionTo(next)) {
            throw ApiException.of(
                    HttpStatus.CONFLICT,
                    "INVALID_ORDER_TRANSITION",
                    "Không thể chuyển đơn từ " + status + " sang " + next + ".");
        }
        OrderStatus previous = this.status;
        this.status = next;
        this.updatedAt = OffsetDateTime.now();
        if (next == OrderStatus.CANCELLED || next == OrderStatus.EXPIRED) {
            this.cancelReason = note;
        }
        events.add(new OrderEvent(this, previous, next, actorId, note));
    }

    public UUID getId() { return id; }
    public String getOrderCode() { return orderCode; }
    public UUID getUserId() { return userId; }
    public OrderStatus getStatus() { return status; }
    public String getReceiverName() { return receiverName; }
    public String getReceiverPhone() { return receiverPhone; }
    public String getShippingAddress() { return shippingAddress; }
    public String getNote() { return note; }
    public BigDecimal getSubtotal() { return subtotal; }
    public BigDecimal getShippingFee() { return shippingFee; }
    public BigDecimal getTotalAmount() { return totalAmount; }
    public UUID getReservationId() { return reservationId; }
    public OffsetDateTime getReservationExpiresAt() { return reservationExpiresAt; }
    public String getCancelReason() { return cancelReason; }
    public PaymentMethod getPaymentMethod() { return paymentMethod; }
    public UUID getPaymentId() { return paymentId; }
    public UUID getShipmentId() { return shipmentId; }
    public String getTrackingCode() { return trackingCode; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }
    public List<OrderItem> getItems() { return items; }
    public List<OrderEvent> getEvents() { return events; }
}
