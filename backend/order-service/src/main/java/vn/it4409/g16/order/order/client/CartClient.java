package vn.it4409.g16.order.order.client;

import java.util.List;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import vn.it4409.g16.order.config.OrderProperties;
import vn.it4409.g16.order.web.ApiException;

/**
 * Gọi Cart Service thay mặt người dùng bằng chính access token của họ
 * (Cart Service tự xác định giỏ theo claim sub, nên không thể đọc giỏ của người khác).
 */
@Component
public class CartClient {

    private static final Logger log = LoggerFactory.getLogger(CartClient.class);

    private final RestClient restClient;

    public CartClient(RestClient.Builder builder, OrderProperties properties) {
        this.restClient = builder.baseUrl(properties.cartServiceUrl()).build();
    }

    public List<CartLine> getItems(String bearerToken) {
        try {
            CartView cart = restClient.get()
                    .uri("/api/cart")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken)
                    .retrieve()
                    .body(CartView.class);
            if (cart == null || cart.items() == null) {
                return List.of();
            }
            return cart.items();
        } catch (ResourceAccessException e) {
            throw ApiException.of(HttpStatus.SERVICE_UNAVAILABLE,
                    "CART_SERVICE_UNAVAILABLE", "Cart Service tạm thời không hoạt động. Vui lòng thử lại sau.");
        } catch (RestClientException e) {
            throw ApiException.of(HttpStatus.BAD_GATEWAY,
                    "CART_SERVICE_ERROR", "Không đọc được giỏ hàng.");
        }
    }

    /** Làm trống giỏ sau khi đặt hàng. Lỗi chỉ ghi log vì đơn đã được tạo thành công. */
    public void clear(String bearerToken) {
        try {
            restClient.delete()
                    .uri("/api/cart/items")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearerToken)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException e) {
            log.warn("Không làm trống được giỏ hàng sau khi đặt đơn: {}", e.getMessage());
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CartView(List<CartLine> items) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CartLine(UUID productId, int quantity) {
    }
}
