package vn.it4409.g16.product.category.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import vn.it4409.g16.product.category.entity.Category;
import vn.it4409.g16.product.category.entity.CategoryStatus;

public final class CategoryDtos {

    private CategoryDtos() {
    }

    public record CategoryRequest(
            @NotBlank(message = "Category name is required")
            @Size(max = 120, message = "Category name must not exceed 120 characters")
            String name,

            @Size(max = 1000, message = "Description must not exceed 1000 characters")
            String description
    ) {
    }

    public record CategoryStatusRequest(
            @NotNull(message = "Category status is required")
            CategoryStatus status
    ) {
    }

    public record CategoryResponse(
            UUID id,
            String name,
            String description,
            CategoryStatus status,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt
    ) {
        public static CategoryResponse from(Category category) {
            return new CategoryResponse(
                    category.getId(),
                    category.getName(),
                    category.getDescription(),
                    category.getStatus(),
                    category.getCreatedAt(),
                    category.getUpdatedAt()
            );
        }
    }
}