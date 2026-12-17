package vn.it4409.g16.shipping.client;

import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import vn.it4409.g16.shipping.config.InternalTokenFilter;
import vn.it4409.g16.shipping.config.ServiceProperties;

/**
 * Gọi API nội bộ /internal/notifications của notification-service (cùng token ORDER_SERVICE_TOKEN).
 * URL hoặc token trống = tắt thông báo tự động.
 */
@Component
public class NotificationClient {

    private final RestClient restClient;
    private final String internalToken;
    private final boolean enabled;

    public NotificationClient(RestClient.Builder builder, ServiceProperties properties,
                              @Value("${shipping.notification-service-url:}") String url) {
        this.internalToken = properties.internalServiceToken();
        this.enabled = url != null && !url.isBlank() && internalToken != null && !internalToken.isBlank();
        this.restClient = builder.baseUrl(enabled ? url : "http://localhost").build();
    }

    public boolean isEnabled() {
        return enabled;
    }

    /** Ném RestClientException nếu notification-service lỗi. Cùng eventKey gửi lại không tạo trùng. */
    public void send(String eventKey, UUID userId, String type, String title, String content) {
        restClient.post()
                .uri("/internal/notifications")
                .header(InternalTokenFilter.HEADER, internalToken)
                .body(new Request(eventKey, userId, type, title, content))
                .retrieve()
                .toBodilessEntity();
    }

    record Request(String eventKey, UUID userId, String type, String title, String content) {
    }
}
