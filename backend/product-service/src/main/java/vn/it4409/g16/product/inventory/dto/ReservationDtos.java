
package vn.it4409.g16.product.inventory.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import vn.it4409.g16.product.inventory.entity.InventoryReservation;
import vn.it4409.g16.product.inventory.entity.InventoryReservationItem;
import vn.it4409.g16.product.inventory.entity.ReservationStatus;

public final class ReservationDtos {

    private ReservationDtos() {
    }

    public record ReservationItemRequest(
            @NotNull UUID productId,
            @NotNull @Min(1) Integer quantity
    ) {
    }

    public record ReservationRequest(
            @NotNull UUID orderId,
            @NotBlank @Size(max = 100) String idempotencyKey,
            @NotEmpty @Size(max = 100)
            List<@Valid ReservationItemRequest> items
    ) {
    }

    public record ReservationItemResponse(
            UUID productId,
            String productName,
            String sku,
            Integer quantity
    ) {
        public static ReservationItemResponse from(
                InventoryReservationItem item
        ) {
            return new ReservationItemResponse(
                    item.getProduct().getId(),
                    item.getProduct().getName(),
                    item.getProduct().getSku(),
                    item.getQuantity()
            );
        }
    }

    public record ReservationResponse(
            UUID id,
            UUID orderId,
            ReservationStatus status,
            OffsetDateTime expiresAt,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt,
            List<ReservationItemResponse> items
    ) {
        public static ReservationResponse from(
                InventoryReservation reservation,
                List<InventoryReservationItem> items
        ) {
            return new ReservationResponse(
                    reservation.getId(),
                    reservation.getOrderId(),
                    reservation.getStatus(),
                    reservation.getExpiresAt(),
                    reservation.getCreatedAt(),
                    reservation.getUpdatedAt(),
                    items.stream()
                            .map(ReservationItemResponse::from)
                            .toList()
            );
        }
    }
}
