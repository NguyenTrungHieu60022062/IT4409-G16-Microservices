
package vn.it4409.g16.cart.cart.service;

import java.util.UUID;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import vn.it4409.g16.cart.web.ApiException;

@Component
public class ProductClient {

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
                    "Product Service hiện không khả dụng."
            );

        } catch (RestClientException e) {
            throw ApiException.of(
                    HttpStatus.BAD_GATEWAY,
                    "PRODUCT_SERVICE_ERROR",
                    "Không thể xử lý phản hồi từ Product Service."
            );
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ProductDetails(
            UUID id,
            String status
    ) {
    }
}
