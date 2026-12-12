package vn.it4409.g16.cart.cart.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record CartItemResponse(
        UUID id,
        UUID productId,
        int quantity,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
}
