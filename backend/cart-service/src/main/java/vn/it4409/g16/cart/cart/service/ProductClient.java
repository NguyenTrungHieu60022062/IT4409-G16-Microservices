
package vn.it4409.g16.cart.cart.service;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import vn.it4409.g16.cart.web.ApiException;

@Component
public class ProductClient {

    /** Product Service giới hạn 50 id mỗi lần gọi /api/products/batch. */
    static final int BATCH_SIZE = 50;

    private final RestClient restClient;

    public ProductClient(
            RestClient.Builder builder,
            @Value("${cart.product-service.base-url}") String baseUrl
    ) {
        this.restClient = builder
                .baseUrl(baseUrl)
                .build();
    }

    public ProductDetails getProduct(UUID productId) {
        try {
            ProductDetails product = restClient.get()
                    .uri("/api/products/{id}", productId)
                    .retrieve()
                    .body(ProductDetails.class);

            if (product == null || product.status() == null) {
                throw ApiException.of(
                        HttpStatus.BAD_GATEWAY,
                        "INVALID_PRODUCT_RESPONSE",
                        "Product Service trả về dữ liệu không hợp lệ."
                );
            }

            return product;

        } catch (HttpClientErrorException.NotFound e) {
            throw ApiException.notFound(
                    "PRODUCT_NOT_FOUND",
                    "Không tìm thấy sản phẩm."
            );

        } catch (ResourceAccessException e) {
            throw ApiException.of(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "PRODUCT_SERVICE_UNAVAILABLE",
                    "Product Service tạm thời không hoạt động. Vui lòng thử lại sau."
            );

        } catch (RestClientException e) {
            throw ApiException.of(
                    HttpStatus.BAD_GATEWAY,
                    "PRODUCT_SERVICE_ERROR",
                    "Không thể xử lý phản hồi từ Product Service."
            );
        }
    }

    /**
     * Lấy tên, giá, tồn kho của nhiều sản phẩm bằng /api/products/batch.
     * Sản phẩm không có trong kết quả = không tồn tại hoặc đã ngừng bán.
     */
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

        } catch (ResourceAccessException e) {
            throw ApiException.of(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "PRODUCT_SERVICE_UNAVAILABLE",
                    "Product Service tạm thời không hoạt động. Vui lòng thử lại sau."
            );

        } catch (RestClientException e) {
            throw ApiException.of(
                    HttpStatus.BAD_GATEWAY,
                    "PRODUCT_SERVICE_ERROR",
                    "Không thể xử lý phản hồi từ Product Service."
            );
        }
    }

    private static ApiException invalidResponse() {
        return ApiException.of(
                HttpStatus.BAD_GATEWAY,
                "INVALID_PRODUCT_RESPONSE",
                "Product Service trả về dữ liệu không hợp lệ."
        );
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ProductDetails(
            UUID id,
            String status
    ) {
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
}
