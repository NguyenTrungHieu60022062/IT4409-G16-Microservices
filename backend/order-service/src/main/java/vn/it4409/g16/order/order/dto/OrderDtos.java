package vn.it4409.g16.order.order.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import vn.it4409.g16.order.order.entity.CustomerOrder;
import vn.it4409.g16.order.order.entity.OrderEvent;
import vn.it4409.g16.order.order.entity.OrderItem;
import vn.it4409.g16.order.order.entity.OrderStatus;
import vn.it4409.g16.order.order.entity.PaymentMethod;

public final class OrderDtos {

    private OrderDtos() {
    }

    public record OrderItemRequest(
            @NotNull(message = "Mã sản phẩm là bắt buộc.")
            UUID productId,

            @NotNull(message = "Số lượng là bắt buộc.")
            @Min(value = 1, message = "Số lượng phải từ 1 trở lên.")
            @Max(value = 1000, message = "Số lượng mỗi sản phẩm tối đa 1000.")
            Integer quantity
    ) {
    }

    /**
     * {@code items} bỏ trống -> đặt hàng toàn bộ giỏ hàng hiện tại (đọc từ Cart Service
     * bằng chính token của người dùng) và làm trống giỏ sau khi đặt thành công.
     * Giá luôn lấy từ Product Service, client không gửi giá.
     */
    public record CreateOrderRequest(
            @NotBlank(message = "Họ tên người nhận là bắt buộc.")
            @Size(max = 120, message = "Họ tên tối đa 120 ký tự.")
            String receiverName,

            @NotBlank(message = "Số điện thoại là bắt buộc.")
            @Pattern(regexp = "^\\+?[0-9]{8,15}$", message = "Số điện thoại không hợp lệ.")
            String receiverPhone,

            @NotBlank(message = "Địa chỉ giao hàng là bắt buộc.")
            @Size(max = 500, message = "Địa chỉ tối đa 500 ký tự.")
            String shippingAddress,

            @Size(max = 500, message = "Ghi chú tối đa 500 ký tự.")
            String note,

            @Size(max = 50, message = "Mỗi đơn tối đa 50 sản phẩm khác nhau.")
            List<@Valid OrderItemRequest> items,

            /** Bỏ trống = COD (thanh toán khi nhận hàng). */
            PaymentMethod paymentMethod
    ) {
    }

    public record CancelOrderRequest(
            @Size(max = 255, message = "Lý do tối đa 255 ký tự.")
            String reason
    ) {
    }

    public record UpdateOrderStatusRequest(
            @NotNull(message = "Trạng thái là bắt buộc.")
            OrderStatus status,

            @Size(max = 255, message = "Ghi chú tối đa 255 ký tự.")
            String reason
    ) {
    }

    public record OrderItemResponse(
            UUID productId,
            String productName,
            String sku,
            BigDecimal unitPrice,
            int quantity,
            BigDecimal lineTotal
    ) {
        static OrderItemResponse from(OrderItem item) {
            return new OrderItemResponse(
                    item.getProductId(),
                    item.getProductName(),
                    item.getSku(),
                    item.getUnitPrice(),
                    item.getQuantity(),
                    item.getLineTotal());
        }
    }

    public record OrderEventResponse(
            OrderStatus fromStatus,
            OrderStatus toStatus,
            UUID actorId,
            String note,
            OffsetDateTime createdAt
    ) {
        static OrderEventResponse from(OrderEvent event) {
            return new OrderEventResponse(
                    event.getFromStatus(),
                    event.getToStatus(),
                    event.getActorId(),
                    event.getNote(),
                    event.getCreatedAt());
        }
    }

    /** Dòng trong danh sách (không kèm sản phẩm để tránh tải thừa). */
    public record OrderSummaryResponse(
            UUID id,
            String orderCode,
            UUID userId,
            OrderStatus status,
            String receiverName,
            BigDecimal totalAmount,
            OffsetDateTime reservationExpiresAt,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt
    ) {
        public static OrderSummaryResponse from(CustomerOrder order) {
            return new OrderSummaryResponse(
                    order.getId(),
                    order.getOrderCode(),
                    order.getUserId(),
                    order.getStatus(),
                    order.getReceiverName(),
                    order.getTotalAmount(),
                    order.getReservationExpiresAt(),
                    order.getCreatedAt(),
                    order.getUpdatedAt());
        }
    }

    /** Chi tiết đơn. Phải được tạo trong transaction vì đọc các collection lazy. */
    public record OrderResponse(
            UUID id,
            String orderCode,
            UUID userId,
            OrderStatus status,
            String receiverName,
            String receiverPhone,
            String shippingAddress,
            String note,
            BigDecimal subtotal,
            BigDecimal shippingFee,
            BigDecimal totalAmount,
            String cancelReason,
            PaymentMethod paymentMethod,
            UUID paymentId,
            UUID shipmentId,
            String trackingCode,
            OffsetDateTime reservationExpiresAt,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt,
            List<OrderItemResponse> items,
            List<OrderEventResponse> history
    ) {
        public static OrderResponse from(CustomerOrder order) {
            return new OrderResponse(
                    order.getId(),
                    order.getOrderCode(),
                    order.getUserId(),
                    order.getStatus(),
                    order.getReceiverName(),
                    order.getReceiverPhone(),
                    order.getShippingAddress(),
                    order.getNote(),
                    order.getSubtotal(),
                    order.getShippingFee(),
                    order.getTotalAmount(),
                    order.getCancelReason(),
                    order.getPaymentMethod(),
                    order.getPaymentId(),
                    order.getShipmentId(),
                    order.getTrackingCode(),
                    order.getReservationExpiresAt(),
                    order.getCreatedAt(),
                    order.getUpdatedAt(),
                    order.getItems().stream().map(OrderItemResponse::from).toList(),
                    order.getEvents().stream().map(OrderEventResponse::from).toList());
        }
    }
}
