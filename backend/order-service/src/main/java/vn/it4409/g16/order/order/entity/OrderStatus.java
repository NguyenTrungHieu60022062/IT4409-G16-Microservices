package vn.it4409.g16.order.order.entity;

/**
 * Vòng đời đơn hàng:
 * PENDING -> CONFIRMED -> SHIPPING -> COMPLETED
 * PENDING -> CANCELLED (khách/admin hủy) | EXPIRED (hết hạn giữ hàng)
 *
 * Đơn đã CONFIRMED thì tồn kho đã bị trừ thật ở Product Service (reservation CONFIRMED,
 * không có API hoàn kho) nên không cho hủy.
 */
public enum OrderStatus {
    PENDING,
    CONFIRMED,
    SHIPPING,
    COMPLETED,
    CANCELLED,
    EXPIRED;

    public boolean canTransitionTo(OrderStatus next) {
        return switch (this) {
            case PENDING -> next == CONFIRMED || next == CANCELLED || next == EXPIRED;
            case CONFIRMED -> next == SHIPPING;
            case SHIPPING -> next == COMPLETED;
            case COMPLETED, CANCELLED, EXPIRED -> false;
        };
    }
}
