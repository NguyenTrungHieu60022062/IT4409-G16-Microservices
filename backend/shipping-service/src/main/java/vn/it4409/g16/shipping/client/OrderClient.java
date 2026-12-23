package vn.it4409.g16.shipping.client;

import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import vn.it4409.g16.shipping.config.InternalTokenFilter;
import vn.it4409.g16.shipping.config.ServiceProperties;

/** Gọi API nội bộ /internal/orders của order-service (cùng token ORDER_SERVICE_TOKEN). */
@Component
public class OrderClient {

    private final RestClient restClient;
    private final String internalToken;
    private final boolean enabled;

    public OrderClient(RestClient.Builder builder, ServiceProperties properties) {
        String url = properties.orderServiceUrl();
        this.enabled = url != null && !url.isBlank()
                && properties.internalServiceToken() != null && !properties.internalServiceToken().isBlank();
        this.restClient = builder.baseUrl(enabled ? url : "http://localhost").build();
        this.internalToken = properties.internalServiceToken();
    }

    public boolean isEnabled() {
        return enabled;
    }

    /** Báo trạng thái đơn giao hàng mới cho đơn hàng. Ném RestClientException nếu order-service lỗi. */
    public void reportShipmentStatus(UUID orderId, String status) {
        restClient.post()
                .uri("/internal/orders/{orderId}/shipment-status", orderId)
                .header(InternalTokenFilter.HEADER, internalToken)
                .body(Map.of("status", status))
                .retrieve()
                .toBodilessEntity();
    }
}
