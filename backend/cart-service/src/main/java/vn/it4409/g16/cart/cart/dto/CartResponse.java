package vn.it4409.g16.cart.cart.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import vn.it4409.g16.cart.cart.entity.CartStatus;

public record CartResponse(
        UUID id,
        UUID userId,
        CartStatus status,
        List<CartItemResponse> items,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
}
