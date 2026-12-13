
package vn.it4409.g16.cart.cart.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import vn.it4409.g16.cart.web.ApiException;

import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withBadGateway;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withResourceNotFound;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;

class ProductClientTest {

    private MockRestServiceServer server;
    private ProductClient productClient;

    private final UUID productId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();

        server = MockRestServiceServer.bindTo(builder).build();

        productClient = new ProductClient(
                builder,
                "http://localhost:8086"
        );
    }

    @Test
    void getProduct_shouldReturnProduct() {
        server.expect(requestTo(
                "http://localhost:8086/api/products/" + productId
        ))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(
                        """
                        {
                            "id": "%s",
                            "status": "ACTIVE"
                        }
                        """.formatted(productId),
                        MediaType.APPLICATION_JSON
                ));

        ProductClient.ProductDetails result =
                productClient.getProduct(productId);

        assertEquals(productId, result.id());
        assertEquals("ACTIVE", result.status());

        server.verify();
    }

    @Test
    void getProduct_shouldThrowWhenProductNotFound() {
        server.expect(requestTo(
                "http://localhost:8086/api/products/" + productId
        ))
                .andRespond(withResourceNotFound());

        ApiException exception = assertThrows(
                ApiException.class,
                () -> productClient.getProduct(productId)
        );

        assertEquals("PRODUCT_NOT_FOUND", exception.code());
        assertEquals(HttpStatus.NOT_FOUND, exception.status());

        server.verify();
    }

    @Test
    void getProduct_shouldThrowWhenProductServiceReturnsServerError() {
        server.expect(requestTo(
                "http://localhost:8086/api/products/" + productId
        ))
                .andRespond(withBadGateway());

        ApiException exception = assertThrows(
                ApiException.class,
                () -> productClient.getProduct(productId)
        );

        assertEquals("PRODUCT_SERVICE_ERROR", exception.code());
        assertEquals(HttpStatus.BAD_GATEWAY, exception.status());

        server.verify();
    }

    @Test
    void getProduct_shouldRejectInvalidResponse() {
        server.expect(requestTo(
                "http://localhost:8086/api/products/" + productId
        ))
                .andRespond(withSuccess(
                        """
                        {
                            "id": "%s"
                        }
                        """.formatted(productId),
                        MediaType.APPLICATION_JSON
                ));

        ApiException exception = assertThrows(
                ApiException.class,
                () -> productClient.getProduct(productId)
        );

        assertEquals("INVALID_PRODUCT_RESPONSE", exception.code());
        assertEquals(HttpStatus.BAD_GATEWAY, exception.status());

        server.verify();
    }

    @Test
    void getProducts_shouldReturnMapKeyedByProductId() {
        UUID otherId = UUID.randomUUID();

        server.expect(requestTo(
                org.hamcrest.Matchers.startsWith("http://localhost:8086/api/products/batch")
        ))
                .andExpect(method(HttpMethod.GET))
                .andExpect(queryParam("ids", productId.toString(), otherId.toString()))
                .andRespond(withSuccess(
                        """
                        [
                          {"id": "%s", "name": "Ban phim", "sku": "KB-001", "price": 500000,
                           "originalPrice": null, "availableQuantity": 7, "inStock": true, "extra": "ignored"}
                        ]
                        """.formatted(productId),
                        MediaType.APPLICATION_JSON
                ));

        Map<UUID, ProductClient.ProductSummary> result =
                productClient.getProducts(List.of(productId, otherId));

        assertEquals(1, result.size());
        assertEquals("Ban phim", result.get(productId).name());
        assertEquals(0, new BigDecimal("500000").compareTo(result.get(productId).price()));
        assertEquals(7, result.get(productId).availableQuantity());

        server.verify();
    }

    @Test
    void getProducts_shouldThrowWhenProductServiceFails() {
        server.expect(requestTo(
                org.hamcrest.Matchers.startsWith("http://localhost:8086/api/products/batch")
        ))
                .andRespond(withBadGateway());

        ApiException exception = assertThrows(
                ApiException.class,
                () -> productClient.getProducts(List.of(productId))
        );

        assertEquals("PRODUCT_SERVICE_ERROR", exception.code());
        assertEquals(HttpStatus.BAD_GATEWAY, exception.status());

        server.verify();
    }
}
