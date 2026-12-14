package vn.it4409.g16.order.config;

import java.math.BigDecimal;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("order")
public record OrderProperties(
        String jwksUri,
        String issuer,
        String audience,
        List<String> allowedOrigins,
        String productServiceUrl,
        String cartServiceUrl,
        String paymentServiceUrl,
        String shippingServiceUrl,
        String shippingCarrier,
        String internalServiceToken,
        BigDecimal shippingFee,
        BigDecimal freeShippingThreshold
) {
}
