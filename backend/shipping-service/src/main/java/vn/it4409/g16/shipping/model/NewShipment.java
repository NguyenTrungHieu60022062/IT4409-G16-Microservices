package vn.it4409.g16.shipping.model;

import java.util.UUID;

/** Dữ liệu tạo đơn giao hàng (đã kiểm tra hợp lệ ở tầng web). */
public record NewShipment(UUID orderId, UUID customerId, String carrier,
                          String receiverName, String receiverPhone, String shippingAddress) {
}
