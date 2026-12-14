package vn.it4409.g16.payment.model;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record Refund(UUID id, UUID paymentId, String refundCode, BigDecimal amount, String reason, String status,
                     OffsetDateTime createdAt, OffsetDateTime updatedAt) {
}
