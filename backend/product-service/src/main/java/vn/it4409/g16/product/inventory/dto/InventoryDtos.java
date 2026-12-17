
package vn.it4409.g16.product.inventory.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import vn.it4409.g16.product.inventory.entity.Inventory;
import vn.it4409.g16.product.inventory.entity.InventoryEvent;
import vn.it4409.g16.product.inventory.entity.InventoryEventType;

public final class InventoryDtos {

    private InventoryDtos() {}

    public record InventoryAdjustmentRequest(
            @NotNull
            Integer quantityChange,

            @NotBlank
            @Size(max = 100)
            String idempotencyKey,

            @Size(max = 500)
            String description
    ) {}

    public record InventoryResponse(
            UUID productId,
            String productName,
            String sku,
            Integer quantity,
            Integer reservedQuantity,
            Integer availableQuantity,
            Long version,
            OffsetDateTime updatedAt
    ) {
        public static InventoryResponse from(Inventory inventory) {
            return new InventoryResponse(
                    inventory.getProduct().getId(),
                    inventory.getProduct().getName(),
                    inventory.getProduct().getSku(),
                    inventory.getQuantity(),
                    inventory.getReservedQuantity(),
                    inventory.getAvailableQuantity(),
                    inventory.getVersion(),
                    inventory.getUpdatedAt()
            );
        }
    }

    /** Thông tin công khai cho khách: chỉ số lượng còn bán được, không lộ số đang giữ. */
    public record AvailabilityResponse(
            UUID productId,
            int availableQuantity,
            boolean inStock
    ) {}

    public record InventoryEventResponse(
            UUID id,
            UUID productId,
            UUID reservationId,
            InventoryEventType eventType,
            Integer quantityChange,
            Integer reservedChange,
            String description,
            String idempotencyKey,
            OffsetDateTime createdAt
    ) {
        public static InventoryEventResponse from(InventoryEvent event) {
            return new InventoryEventResponse(
                    event.getId(),
                    event.getProduct().getId(),
                    event.getReservation() == null
                            ? null
                            : event.getReservation().getId(),
                    event.getEventType(),
                    event.getQuantityChange(),
                    event.getReservedChange(),
                    event.getDescription(),
                    event.getIdempotencyKey(),
                    event.getCreatedAt()
            );
        }
    }
}
