package vn.it4409.g16.order.order.service;

import java.math.BigDecimal;
import java.util.UUID;

import vn.it4409.g16.order.order.entity.CustomerOrder;
import vn.it4409.g16.order.order.entity.OrderStatus;
import vn.it4409.g16.order.order.entity.PaymentMethod;

/**
 * Phát ra khi đơn được tạo (status = PENDING, previous = null) hoặc đổi trạng thái;
 * CustomerNotifier xử lý sau khi transaction commit.
 */
public record OrderStatusChanged(UUID orderId, String orderCode, UUID userId, OrderStatus previous,
                                 OrderStatus status, BigDecimal totalAmount, PaymentMethod paymentMethod,
                                 String trackingCode, String reason) {

    static OrderStatusChanged of(CustomerOrder order, OrderStatus previous) {
        return new OrderStatusChanged(order.getId(), order.getOrderCode(), order.getUserId(), previous,
                order.getStatus(), order.getTotalAmount(), order.getPaymentMethod(), order.getTrackingCode(),
                order.getCancelReason());
    }
}
