package vn.it4409.g16.shipping.model;

import java.time.OffsetDateTime;
import java.util.UUID;

public record Shipment(UUID id, String trackingCode, UUID orderId, UUID customerId, String carrier,
                       String receiverName, String receiverPhone, String shippingAddress, String status,
                       OffsetDateTime shippedAt, OffsetDateTime deliveredAt,
                       OffsetDateTime createdAt, OffsetDateTime updatedAt) {
}
