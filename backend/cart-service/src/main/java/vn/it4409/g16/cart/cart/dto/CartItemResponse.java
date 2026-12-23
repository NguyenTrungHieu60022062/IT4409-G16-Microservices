package vn.it4409.g16.cart.cart.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Một dòng trong giỏ, đã gắn thông tin sản phẩm từ Product Service.
 *
 * <p>{@code available = false}: sản phẩm không còn bán (đã ngừng bán/xoá) -> name, sku, giá, lineTotal là null
 * và dòng này không được tính vào subtotal. {@code exceedsStock = true}: còn bán nhưng số lượng trong giỏ
 * lớn hơn số hàng còn.
 */
public record CartItemResponse(
        UUID id,
        UUID productId,
        int quantity,
        String name,
        String sku,
        BigDecimal unitPrice,
        BigDecimal originalPrice,
        BigDecimal lineTotal,
        boolean available,
        int availableQuantity,
        boolean inStock,
        boolean exceedsStock,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
}
