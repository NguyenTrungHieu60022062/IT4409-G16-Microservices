package vn.it4409.g16.payment.web;

import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;

import org.springframework.web.bind.annotation.*;

import vn.it4409.g16.payment.model.Payment;
import vn.it4409.g16.payment.service.PaymentService;
import vn.it4409.g16.payment.web.PaymentController.CreateRequest;

/**
 * API nội bộ cho order-service (header X-Internal-Service-Token, xem SecurityConfig).
 * Mọi thao tác theo orderId và không tạo trùng: order-service có thể gọi lại an toàn khi retry.
 */
@RestController
@RequestMapping("/internal/payments")
public class InternalPaymentController {

    private final PaymentService payments;

    public InternalPaymentController(PaymentService payments) {
        this.payments = payments;
    }

    public record NoteRequest(@Size(max = 255) String providerReference, @Size(max = 1000) String description) {
    }

    @PostMapping
    public Payment ensure(@Valid @RequestBody CreateRequest request) {
        return payments.ensureForOrder(request.toNewPayment());
    }

    @GetMapping("/orders/{orderId}")
    public Payment byOrder(@PathVariable UUID orderId) {
        return payments.findByOrder(orderId);
    }

    @PostMapping("/orders/{orderId}/complete")
    public Payment complete(@PathVariable UUID orderId, @Valid @RequestBody(required = false) NoteRequest request) {
        return payments.completeForOrder(orderId,
                request == null ? null : request.providerReference(),
                request == null ? null : request.description());
    }

    @PostMapping("/orders/{orderId}/cancel")
    public Payment cancel(@PathVariable UUID orderId, @Valid @RequestBody(required = false) NoteRequest request) {
        return payments.cancelForOrder(orderId, request == null ? null : request.description());
    }
}
