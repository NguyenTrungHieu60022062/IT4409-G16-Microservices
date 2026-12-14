package vn.it4409.g16.payment.model;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

public record Payment(UUID id, String transactionCode, UUID orderId, UUID customerId, BigDecimal amount,
                      String paymentMethod, String status, String providerReference, OffsetDateTime paidAt,
                      OffsetDateTime createdAt, OffsetDateTime updatedAt) {

    public boolean hasStatus(PaymentStatus s) {
        return s.name().equals(status);
    }
}
