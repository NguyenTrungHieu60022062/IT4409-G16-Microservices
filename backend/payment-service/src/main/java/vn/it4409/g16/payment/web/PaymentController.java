package vn.it4409.g16.payment.web;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import vn.it4409.g16.payment.model.NewPayment;
import vn.it4409.g16.payment.model.Payment;
import vn.it4409.g16.payment.model.PaymentMethod;
import vn.it4409.g16.payment.model.PaymentStatus;
import vn.it4409.g16.payment.model.Refund;
import vn.it4409.g16.payment.model.RefundStatus;
import vn.it4409.g16.payment.service.PaymentService;

@RestController
public class PaymentController {

    private final PaymentService payments;

    public PaymentController(PaymentService payments) {
        this.payments = payments;
    }

    public record CreateRequest(@NotNull UUID orderId, @NotNull UUID customerId,
                                @NotNull @DecimalMin("0.01") BigDecimal amount, @NotNull PaymentMethod paymentMethod) {
        NewPayment toNewPayment() {
            return new NewPayment(orderId, customerId, amount, paymentMethod);
        }
    }

    public record StatusRequest(@NotNull PaymentStatus status, @Size(max = 255) String providerReference,
                                @Size(max = 1000) String description) {
    }

    public record RefundRequest(@NotNull @DecimalMin("0.01") BigDecimal amount, @Size(max = 1000) String reason) {
    }

    public record RefundStatusRequest(@NotNull RefundStatus status) {
    }

    /** Kết quả mô phỏng từ cổng thanh toán giả lập: SUCCESS hoặc FAILED. */
    public record SimulateRequest(@NotNull PaymentStatus result) {
    }

    @GetMapping("/api/payments/me")
    public List<Payment> mine(@AuthenticationPrincipal Jwt jwt) {
        return payments.listMine(subject(jwt));
    }

    @GetMapping("/api/payments/me/{id}")
    public Payment getMine(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return payments.getMine(subject(jwt), id);
    }

    /** Cổng thanh toán giả lập: chủ giao dịch tự chốt kết quả cho giao dịch PENDING của mình. */
    @PostMapping("/api/payments/me/{id}/simulate")
    public Payment simulate(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                            @Valid @RequestBody SimulateRequest request) {
        return payments.simulate(subject(jwt), id, request.result());
    }

    @PostMapping("/api/admin/payments")
    @ResponseStatus(HttpStatus.CREATED)
    public Payment create(@Valid @RequestBody CreateRequest request) {
        return payments.create(request.toNewPayment());
    }

    @GetMapping("/api/admin/payments")
    public List<Payment> allPayments() {
        return payments.listAll();
    }

    @PostMapping("/api/admin/payments/{id}/status")
    public Payment changeStatus(@PathVariable UUID id, @Valid @RequestBody StatusRequest request) {
        return payments.changeStatus(id, request.status(), request.providerReference(), request.description());
    }

    @GetMapping("/api/admin/refunds")
    public List<Refund> allRefunds(@RequestParam(required = false) UUID paymentId) {
        return payments.listRefunds(paymentId);
    }

    @PostMapping("/api/admin/payments/{id}/refunds")
    @ResponseStatus(HttpStatus.CREATED)
    public Refund createRefund(@PathVariable UUID id, @Valid @RequestBody RefundRequest request) {
        return payments.createRefund(id, request.amount(), request.reason());
    }

    @PatchMapping("/api/admin/refunds/{refundId}/status")
    public Refund updateRefund(@PathVariable UUID refundId, @Valid @RequestBody RefundStatusRequest request) {
        return payments.updateRefund(refundId, request.status());
    }

    static UUID subject(Jwt jwt) {
        try {
            return UUID.fromString(jwt.getSubject());
        } catch (RuntimeException ex) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid subject");
        }
    }
}
