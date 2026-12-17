package vn.it4409.g16.payment.model;

import java.math.BigDecimal;
import java.util.UUID;

public record NewPayment(UUID orderId, UUID customerId, BigDecimal amount, PaymentMethod paymentMethod) {
}
