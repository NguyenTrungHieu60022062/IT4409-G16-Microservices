package vn.it4409.g16.order.order.client;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import vn.it4409.g16.order.config.OrderProperties;
import vn.it4409.g16.order.order.entity.PaymentMethod;
import vn.it4409.g16.order.web.ApiException;

/**
 * Gọi API nội bộ /internal/payments của Payment Service (header X-Internal-Service-Token).
 * Các API bên kia không tạo trùng khi gọi lại với cùng orderId nên thử lại khi lỗi mạng là an toàn.
 */
@Component
public class PaymentClient {

    static final String TOKEN_HEADER = "X-Internal-Service-Token";

    private final RestClient restClient;
    private final String internalToken;

    public PaymentClient(RestClient.Builder builder, OrderProperties properties) {
        this.restClient = builder.baseUrl(properties.paymentServiceUrl()).build();
        this.internalToken = properties.internalServiceToken();
    }

    /** Lấy giao dịch hiện có của đơn hoặc tạo mới (PENDING). */
    public PaymentView ensurePayment(UUID orderId, UUID customerId, BigDecimal amount, PaymentMethod method) {
        try {
            PaymentView view = restClient.post()
                    .uri("/internal/payments")
                    .header(TOKEN_HEADER, internalToken)
                    .body(new EnsurePaymentRequest(orderId, customerId, amount, method.name()))
                    .retrieve()
                    .body(PaymentView.class);
            return requireValid(view);
        } catch (RestClientException e) {
            throw translate(e);
        }
    }

    /** Đánh dấu đã thu tiền (COD khi giao xong). */
    public PaymentView completePayment(UUID orderId, String description) {
        try {
            PaymentView view = restClient.post()
                    .uri("/internal/payments/orders/{orderId}/complete", orderId)
                    .header(TOKEN_HEADER, internalToken)
                    .body(Map.of("description", description))
                    .retrieve()
                    .body(PaymentView.class);
            return requireValid(view);
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode().value() == 404 || e.getStatusCode().value() == 409) {
                throw ApiException.conflict("PAYMENT_NOT_COMPLETABLE",
                        "Không ghi nhận được thanh toán cho đơn này.");
            }
            throw translate(e);
        } catch (RestClientException e) {
            throw translate(e);
        }
    }

    /** Giao dịch mới nhất của đơn; empty nếu đơn chưa có giao dịch nào. */
    public Optional<PaymentView> findPayment(UUID orderId) {
        try {
            return Optional.of(requireValid(restClient.get()
                    .uri("/internal/payments/orders/{orderId}", orderId)
                    .header(TOKEN_HEADER, internalToken)
                    .retrieve()
                    .body(PaymentView.class)));
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        } catch (RestClientException e) {
            throw translate(e);
        }
    }

    /**
     * Đơn bị hủy/hết hạn: giao dịch chờ -> FAILED, đã thu tiền -> tạo yêu cầu hoàn tiền.
     * Trả empty nếu đơn chưa có giao dịch nào.
     */
    public Optional<PaymentView> cancelPayment(UUID orderId, String reason) {
        try {
            PaymentView view = restClient.post()
                    .uri("/internal/payments/orders/{orderId}/cancel", orderId)
                    .header(TOKEN_HEADER, internalToken)
                    .body(Map.of("description", reason))
                    .retrieve()
                    .body(PaymentView.class);
            return Optional.of(requireValid(view));
        } catch (HttpClientErrorException.NotFound e) {
            return Optional.empty();
        } catch (RestClientException e) {
            throw translate(e);
        }
    }

    private static PaymentView requireValid(PaymentView view) {
        if (view == null || view.id() == null || view.status() == null) {
            throw ApiException.of(HttpStatus.BAD_GATEWAY,
                    "INVALID_PAYMENT_RESPONSE", "Payment Service trả về dữ liệu không hợp lệ.");
        }
        return view;
    }

    private static ApiException translate(RestClientException e) {
        if (e instanceof ResourceAccessException) {
            return ApiException.of(HttpStatus.SERVICE_UNAVAILABLE,
                    "PAYMENT_SERVICE_UNAVAILABLE", "Payment Service tạm thời không hoạt động. Vui lòng thử lại sau.");
        }
        return ApiException.of(HttpStatus.BAD_GATEWAY,
                "PAYMENT_SERVICE_ERROR", "Không xử lý được yêu cầu với Payment Service.");
    }

    public record EnsurePaymentRequest(UUID orderId, UUID customerId, BigDecimal amount, String paymentMethod) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record PaymentView(UUID id, String transactionCode, UUID orderId, BigDecimal amount,
                              String paymentMethod, String status) {
        public boolean isPaid() {
            return "SUCCESS".equals(status);
        }
    }
}
