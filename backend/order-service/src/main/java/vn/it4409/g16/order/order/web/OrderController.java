package vn.it4409.g16.order.order.web;

import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import vn.it4409.g16.order.order.dto.OrderDtos.CancelOrderRequest;
import vn.it4409.g16.order.order.dto.OrderDtos.CreateOrderRequest;
import vn.it4409.g16.order.order.dto.OrderDtos.OrderResponse;
import vn.it4409.g16.order.order.dto.OrderDtos.OrderSummaryResponse;
import vn.it4409.g16.order.order.entity.OrderStatus;
import vn.it4409.g16.order.order.service.OrderService;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrderResponse create(
            @AuthenticationPrincipal Jwt jwt,
            @RequestHeader(name = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody CreateOrderRequest request
    ) {
        return orderService.createOrder(
                UUID.fromString(jwt.getSubject()),
                jwt.getTokenValue(),
                idempotencyKey,
                request);
    }

    @GetMapping("/me")
    public List<OrderSummaryResponse> mine(
            @AuthenticationPrincipal Jwt jwt,
            @RequestParam(name = "status", required = false) OrderStatus status,
            @RequestParam(name = "limit", required = false) Integer limit
    ) {
        return orderService.listMyOrders(UUID.fromString(jwt.getSubject()), status, limit);
    }

    @GetMapping("/me/{id}")
    public OrderResponse mineById(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id
    ) {
        return orderService.getMyOrder(UUID.fromString(jwt.getSubject()), id);
    }

    @PostMapping("/me/{id}/cancel")
    public OrderResponse cancel(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) CancelOrderRequest request
    ) {
        return orderService.cancelMyOrder(
                UUID.fromString(jwt.getSubject()),
                id,
                request == null ? null : request.reason());
    }
}
