
package vn.it4409.g16.product.config;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "product")
public record ProductProperties(
        String jwksUri,
        String issuer,
        String audience,
        List<String> allowedOrigins,
        String internalServiceToken,
        long reservationTtlMinutes
) {
}
