package vn.it4409.g16.payment.web;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.constraints.Size;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import vn.it4409.g16.payment.model.Payment;
import vn.it4409.g16.payment.service.VnpayService;
import vn.it4409.g16.payment.service.VnpayService.CallbackResult;

/** Thanh toán qua VNPay Sandbox: tạo URL, nhận IPN và kiểm tra kết quả ở trang return. */
@RestController
public class VnpayController {

    private final VnpayService vnpay;

    public VnpayController(VnpayService vnpay) {
        this.vnpay = vnpay;
    }

    /** returnOrigin: origin của trang web (vd. link Cloudflare Tunnel); phải nằm trong ALLOWED_ORIGINS. */
    public record CreateUrlRequest(@Size(max = 255) String returnOrigin) {
    }

    public record PaymentUrl(String paymentUrl) {
    }

    /** Thông tin trả cho trang kết quả: chỉ những gì khách cần xem. */
    public record ReturnView(boolean valid, boolean paid, String responseCode, String message,
                             String transactionCode, UUID orderId, BigDecimal amount, String status, boolean refunding) {
        static ReturnView of(CallbackResult r) {
            Payment p = r.payment();
            boolean valid = !"97".equals(r.rspCode()) && !"01".equals(r.rspCode()) && !"04".equals(r.rspCode());
            return new ReturnView(valid, r.paid(), r.responseCode(), r.responseMessage(),
                    p == null ? null : p.transactionCode(), p == null ? null : p.orderId(),
                    p == null ? null : p.amount(), p == null ? null : p.status(), r.refunding());
        }
    }

    @PostMapping("/api/payments/me/{id}/vnpay")
    public PaymentUrl create(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                             @RequestBody(required = false) CreateUrlRequest request, HttpServletRequest http) {
        String origin = request == null ? null : request.returnOrigin();
        return new PaymentUrl(vnpay.createPaymentUrl(PaymentController.subject(jwt), id, origin, clientIp(http)));
    }

    /** IPN: VNPay gọi server-to-server (GET). Phản hồi đúng định dạng {"RspCode","Message"} VNPay yêu cầu. */
    @GetMapping("/api/payments/vnpay/ipn")
    public Map<String, String> ipn(@RequestParam Map<String, String> params) {
        CallbackResult r;
        try {
            r = vnpay.handleCallback(params, "IPN");
        } catch (RuntimeException e) {
            return Map.of("RspCode", "99", "Message", "Unknown error");
        }
        return Map.of("RspCode", r.rspCode(), "Message", r.message());
    }

    /** Trang return của frontend chuyển nguyên query string VNPay gửi về để backend kiểm chữ ký. */
    @GetMapping("/api/payments/vnpay/return")
    public ReturnView returnUrl(@RequestParam Map<String, String> params) {
        return ReturnView.of(vnpay.handleCallback(params, "return"));
    }

    private static String clientIp(HttpServletRequest http) {
        String forwarded = http.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return http.getRemoteAddr();
    }
}
