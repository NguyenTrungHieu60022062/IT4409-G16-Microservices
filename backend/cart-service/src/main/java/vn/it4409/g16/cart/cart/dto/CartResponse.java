package vn.it4409.g16.cart.cart.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import vn.it4409.g16.cart.cart.entity.CartStatus;

/**
 * {@code totalQuantity}: tổng số lượng của mọi dòng. {@code subtotal}: tổng tiền các dòng còn bán.
 * {@code hasIssues}: có dòng hết bán hoặc vượt tồn kho (frontend nên chặn thanh toán).
 */
public record CartResponse(
        UUID id,
        UUID userId,
        CartStatus status,
        List<CartItemResponse> items,
        int totalQuantity,
        BigDecimal subtotal,
        boolean hasIssues,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
}
