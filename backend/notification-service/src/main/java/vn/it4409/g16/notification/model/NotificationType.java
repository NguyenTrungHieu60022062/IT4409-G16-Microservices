package vn.it4409.g16.notification.model;

/**
 * ORDER_CONFIRMATION: đơn mới tạo / đã xác nhận. ORDER_UPDATE: đơn hoàn tất, bị hủy, hết hạn.
 * PAYMENT_SUCCESS / PAYMENT_FAILED: kết quả thanh toán. SHIPPING_UPDATE: trạng thái giao hàng.
 */
public enum NotificationType {
    ORDER_CONFIRMATION, ORDER_UPDATE, PAYMENT_SUCCESS, PAYMENT_FAILED, SHIPPING_UPDATE, PROMOTION
}
