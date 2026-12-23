package vn.it4409.g16.order.order.client;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import vn.it4409.g16.order.config.OrderProperties;
import vn.it4409.g16.order.web.ApiException;

/**
 * Gọi Product Service: tra giá/tồn kho (public) và giữ hàng/xác nhận/trả lại số hàng đã giữ (internal,
 * xác thực bằng header X-Internal-Service-Token).
 */
@Component
public class ProductClient {

    static final int BATCH_SIZE = 50;
    private static final String TOKEN_HEADER = "X-Internal-Service-Token";

    private final RestClient restClient;
    private final String internalToken;

    public ProductClient(RestClient.Builder builder, OrderProperties properties) {
        this.restClient = builder.baseUrl(properties.productServiceUrl()).build();
        this.internalToken = properties.internalServiceToken();
    }

    /** Sản phẩm không có trong kết quả = không tồn tại hoặc đã ngừng bán. */
    public Map<UUID, ProductSummary> getProducts(Collection<UUID> productIds) {
        List<UUID> ids = List.copyOf(new LinkedHashSet<>(productIds));
        Map<UUID, ProductSummary> result = new HashMap<>();

        try {
            for (int from = 0; from < ids.size(); from += BATCH_SIZE) {
                List<UUID> chunk = ids.subList(from, Math.min(from + BATCH_SIZE, ids.size()));
                Object[] idValues = chunk.stream().map(UUID::toString).toArray();

                List<ProductSummary> products = restClient.get()
                        .uri(uri -> uri
                                .path("/api/products/batch")
                                .queryParam("ids", idValues)
                                .build())
                        .retrieve()
                        .body(new ParameterizedTypeReference<List<ProductSummary>>() {});

                if (products == null) {
                    throw invalidResponse();
                }
                for (ProductSummary product : products) {
                    if (product == null || product.id() == null || product.price() == null) {
                        throw invalidResponse();
                    }
                    result.put(product.id(), product);
                }
            }
            return result;
        } catch (RestClientException e) {
            throw translate(e);
        }
    }

    public ReservationResult reserve(UUID orderId, String idempotencyKey, Map<UUID, Integer> quantities) {
        List<ReservationLine> lines = quantities.entrySet().stream()
                .map(e -> new ReservationLine(e.getKey(), e.getValue()))
                .toList();
        try {
            ReservationResult result = restClient.post()
                    .uri("/internal/inventory/reservations")
                    .header(TOKEN_HEADER, internalToken)
                    .body(new ReservationRequest(orderId, idempotencyKey, lines))
                    .retrieve()
                    .body(ReservationResult.class);
            if (result == null || result.id() == null || result.expiresAt() == null) {
                throw invalidResponse();
            }
            return result;
        } catch (RestClientException e) {
            throw translateOrReject(e);
        }
    }

    public void confirmReservation(UUID reservationId) {
        postReservationAction(reservationId, "confirm");
    }

    public void releaseReservation(UUID reservationId) {
        postReservationAction(reservationId, "release");
    }

    private void postReservationAction(UUID reservationId, String action) {
        try {
            restClient.post()
                    .uri("/internal/inventory/reservations/{id}/" + action, reservationId)
                    .header(TOKEN_HEADER, internalToken)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException e) {
            throw translateOrReject(e);
        }
    }

    /** 4xx -> ProductServiceException (để caller quyết định); còn lại -> ApiException 502/503. */
    private RuntimeException translateOrReject(RestClientException e) {
        if (e instanceof HttpClientErrorException http) {
            String code = "PRODUCT_SERVICE_REJECTED";
            String message = "Product Service từ chối yêu cầu.";
            try {
                ErrorBody body = http.getResponseBodyAs(ErrorBody.class);
                if (body != null && body.code() != null) {
                    code = body.code();
                }
                if (body != null && body.message() != null) {
                    message = body.message();
                }
            } catch (RuntimeException ignored) {
                // body không đọc được -> dùng mã mặc định
            }
            return new ProductServiceException(http.getStatusCode().value(), code, message);
        }
        return translate(e);
    }

    private static ApiException translate(RestClientException e) {
        if (e instanceof ResourceAccessException) {
            return ApiException.of(HttpStatus.SERVICE_UNAVAILABLE,
                    "PRODUCT_SERVICE_UNAVAILABLE", "Product Service tạm thời không hoạt động. Vui lòng thử lại sau.");
        }
        return ApiException.of(HttpStatus.BAD_GATEWAY,
                "PRODUCT_SERVICE_ERROR", "Không thể xử lý phản hồi từ Product Service.");
    }

    private static ApiException invalidResponse() {
        return ApiException.of(HttpStatus.BAD_GATEWAY,
                "INVALID_PRODUCT_RESPONSE", "Product Service trả về dữ liệu không hợp lệ.");
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ProductSummary(
            UUID id,
            String name,
            String sku,
            BigDecimal price,
            BigDecimal originalPrice,
            int availableQuantity
    ) {
    }

    public record ReservationLine(UUID productId, Integer quantity) {
    }

    public record ReservationRequest(UUID orderId, String idempotencyKey, List<ReservationLine> items) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ReservationResult(UUID id, UUID orderId, String status, OffsetDateTime expiresAt) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record ErrorBody(String code, String message) {
    }
}
