package vn.it4409.g16.payment.client;

import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import vn.it4409.g16.payment.config.InternalTokenFilter;
import vn.it4409.g16.payment.config.ServiceProperties;

/** Gọi API nội bộ /internal/orders của order-service (cùng token ORDER_SERVICE_TOKEN). */
@Component
public class OrderClient {

    private final RestClient restClient;
    private final String internalToken;
    private final boolean enabled;

    public OrderClient(RestClient.Builder builder, ServiceProperties properties) {
        String url = properties.orderServiceUrl();
        this.internalToken = properties.internalServiceToken();
        this.enabled = url != null && !url.isBlank() && internalToken != null && !internalToken.isBlank();
        this.restClient = builder.baseUrl(enabled ? url : "http://localhost").build();
    }

    public boolean isEnabled() {
        return enabled;
    }

    /** Báo đơn đã được thanh toán. Ném RestClientException nếu order-service lỗi hoặc từ chối. */
    public void reportPaid(UUID orderId) {
        restClient.post()
                .uri("/internal/orders/{orderId}/payment-status", orderId)
                .header(InternalTokenFilter.HEADER, internalToken)
                .body(Map.of("status", "SUCCESS"))
                .retrieve()
                .toBodilessEntity();
    }
}
