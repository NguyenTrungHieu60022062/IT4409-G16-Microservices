
package vn.it4409.g16.product.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;


import org.springframework.stereotype.Component;

import vn.it4409.g16.product.config.ProductProperties;

@Component
public class InternalTokenService {

    private static final String HEADER_NAME = "X-Internal-Service-Token";

    private final byte[] expectedToken;

    public InternalTokenService(ProductProperties properties) {
        String configuredToken = properties.internalServiceToken();

        this.expectedToken = configuredToken == null
                ? new byte[0]
                : configuredToken.getBytes(StandardCharsets.UTF_8);
    }

    public boolean isValid(String providedToken) {
        if (expectedToken.length == 0 || providedToken == null) {
            return false;
        }

        byte[] providedBytes = providedToken.getBytes(StandardCharsets.UTF_8);

        return MessageDigest.isEqual(expectedToken, providedBytes);
    }

    public String headerName() {
        return HEADER_NAME;
    }
}
