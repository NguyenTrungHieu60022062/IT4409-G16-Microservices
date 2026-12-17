package vn.it4409.g16.order.order.web;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import vn.it4409.g16.order.order.dto.OrderDtos.OrderResponse;
import vn.it4409.g16.order.order.dto.OrderDtos.OrderSummaryResponse;
import vn.it4409.g16.order.order.dto.OrderDtos.UpdateOrderStatusRequest;
import vn.it4409.g16.order.order.entity.OrderStatus;
import vn.it4409.g16.order.order.service.OrderService;

/** Chỉ ADMIN (được chặn ở SecurityConfig bằng /api/admin/**). */
@RestController
@RequestMapping("/api/admin/orders")
public class AdminOrderController {

    private final OrderService orderService;

    public AdminOrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping
    public List<OrderSummaryResponse> list(
            @RequestParam(name = "status", required = false) OrderStatus status,
            @RequestParam(name = "limit", required = false) Integer limit
    ) {
        return orderService.listAllOrders(status, limit);
    }

    @GetMapping("/{id}")
    public OrderResponse get(@PathVariable UUID id) {
        return orderService.getOrder(id);
    }

    @PatchMapping("/{id}/status")
    public OrderResponse updateStatus(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateOrderStatusRequest request
    ) {
        return orderService.updateStatus(
                UUID.fromString(jwt.getSubject()),
                id,
                request.status(),
                request.reason());
    }
}
