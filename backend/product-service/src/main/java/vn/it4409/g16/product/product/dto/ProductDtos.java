package vn.it4409.g16.product.product.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import vn.it4409.g16.product.product.entity.Product;
import vn.it4409.g16.product.product.entity.ProductStatus;

public final class ProductDtos {

    private ProductDtos() {}

    public record CreateProductRequest(
            @NotNull(message = "Category ID is required")
            UUID categoryId,

            @NotBlank(message = "Product name is required")
            @Size(max = 200, message = "Product name must not exceed 200 characters")
            String name,

            @Size(max = 5000, message = "Description must not exceed 5000 characters")
            String description,

            @NotBlank(message = "SKU is required")
            @Size(max = 64, message = "SKU must not exceed 64 characters")
            String sku,

            @NotNull(message = "Price is required")
            @DecimalMin(value = "0.00", message = "Price must not be negative")
            @Digits(integer = 13, fraction = 2, message = "Price must have at most 2 decimal places")
            BigDecimal price,

            @DecimalMin(value = "0.00", message = "Original price must not be negative")
            @Digits(integer = 13, fraction = 2, message = "Original price must have at most 2 decimal places")
            BigDecimal originalPrice
    ) {}

    public record UpdateProductRequest(
            @NotNull(message = "Category ID is required")
            UUID categoryId,

            @NotBlank(message = "Product name is required")
            @Size(max = 200, message = "Product name must not exceed 200 characters")
            String name,

            @Size(max = 5000, message = "Description must not exceed 5000 characters")
            String description,

            @NotNull(message = "Price is required")
            @DecimalMin(value = "0.00", message = "Price must not be negative")
            @Digits(integer = 13, fraction = 2, message = "Price must have at most 2 decimal places")
            BigDecimal price,

            @DecimalMin(value = "0.00", message = "Original price must not be negative")
            @Digits(integer = 13, fraction = 2, message = "Original price must have at most 2 decimal places")
            BigDecimal originalPrice
    ) {}

    public record ProductResponse(
            UUID id,
            UUID categoryId,
            String categoryName,
            String name,
            String description,
            String sku,
            BigDecimal price,
            BigDecimal originalPrice,
            ProductStatus status,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt
    ) {
        public static ProductResponse from(Product product) {
            return new ProductResponse(
                    product.getId(),
                    product.getCategory().getId(),
                    product.getCategory().getName(),
                    product.getName(),
                    product.getDescription(),
                    product.getSku(),
                    product.getPrice(),
                    product.getOriginalPrice(),
                    product.getStatus(),
                    product.getCreatedAt(),
                    product.getUpdatedAt()
            );
        }
    }

    /** Thông tin rút gọn để giỏ hàng/đơn hàng tra cứu nhiều sản phẩm một lần (công khai, chỉ sản phẩm ACTIVE). */
    public record ProductBatchItem(
            UUID id,
            String name,
            String sku,
            BigDecimal price,
            BigDecimal originalPrice,
            int availableQuantity,
            boolean inStock
    ) {}
}
