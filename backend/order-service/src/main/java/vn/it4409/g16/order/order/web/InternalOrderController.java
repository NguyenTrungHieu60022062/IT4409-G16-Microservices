package vn.it4409.g16.order.order.web;

import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import vn.it4409.g16.order.order.dto.OrderDtos.OrderResponse;
import vn.it4409.g16.order.order.service.OrderService;

/**
 * API nội bộ cho shipping-service và payment-service (header X-Internal-Service-Token, xem SecurityConfig).
 * Shipping báo trạng thái đơn giao hàng mới, Payment báo giao dịch đã thanh toán; gọi lại nhiều lần với cùng trạng thái là an toàn.
 */
@RestController
@RequestMapping("/internal/orders")
public class InternalOrderController {

    private final OrderService orderService;

    public InternalOrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    public record ShipmentStatusRequest(@NotBlank @Size(max = 30) String status) {
    }

    public record PaymentStatusRequest(@NotBlank @Size(max = 30) String status) {
    }

    @PostMapping("/{orderId}/payment-status")
    public OrderResponse paymentStatus(@PathVariable UUID orderId,
                                       @Valid @RequestBody PaymentStatusRequest request) {
        return orderService.syncPaymentStatus(orderId, request.status());
    }

    @PostMapping("/{orderId}/shipment-status")
    public OrderResponse shipmentStatus(@PathVariable UUID orderId,
                                        @Valid @RequestBody ShipmentStatusRequest request) {
        return orderService.syncShipmentStatus(orderId, request.status());
    }
}
