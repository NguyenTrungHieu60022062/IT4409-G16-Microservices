package vn.it4409.g16.shipping.config;

import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("shipping")
public record ServiceProperties(String jwksUri, String issuer, String audience, List<String> allowedOrigins,
                                String internalServiceToken, String orderServiceUrl) {
}
