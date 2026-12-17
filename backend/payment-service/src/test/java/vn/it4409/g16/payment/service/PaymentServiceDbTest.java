package vn.it4409.g16.payment.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import vn.it4409.g16.payment.EmbeddedDb;
import vn.it4409.g16.payment.model.NewPayment;
import vn.it4409.g16.payment.model.Payment;
import vn.it4409.g16.payment.model.PaymentMethod;
import vn.it4409.g16.payment.model.PaymentStatus;
import vn.it4409.g16.payment.model.Refund;
import vn.it4409.g16.payment.model.RefundStatus;
import vn.it4409.g16.payment.repository.PaymentRepository;

/** PaymentService + PaymentRepository chạy SQL thật trên PostgreSQL embedded (schema Flyway). */
class PaymentServiceDbTest {

    private static final BigDecimal AMOUNT = new BigDecimal("230000.00");

    private final JdbcTemplate jdbc = new JdbcTemplate(EmbeddedDb.dataSource());
    private final PaymentService service = new PaymentService(new PaymentRepository(jdbc));
    private final UUID customer = UUID.randomUUID();

    private NewPayment order(PaymentMethod method) {
        return new NewPayment(UUID.randomUUID(), customer, AMOUNT, method);
    }

    private List<String> events(UUID paymentId) {
        return jdbc.queryForList("SELECT new_status FROM payment_events WHERE payment_id=? ORDER BY created_at, id",
                String.class, paymentId);
    }

    @Test
    void ensureForOrderIsIdempotentAndRecreatesAfterFailure() {
        NewPayment req = order(PaymentMethod.BANK_TRANSFER);
        Payment first = service.ensureForOrder(req);
        assertEquals("PENDING", first.status());
        assertEquals(0, AMOUNT.compareTo(first.amount()));
        assertEquals(first.id(), service.ensureForOrder(req).id());

        service.changeStatus(first.id(), PaymentStatus.FAILED, null, "Ngân hàng từ chối");
        Payment retry = service.ensureForOrder(req);
        assertEquals("PENDING", retry.status());
        assertEquals(retry.id(), service.findByOrder(req.orderId()).id());
        assertEquals(List.of("PENDING", "FAILED"), events(first.id()));
    }

    @Test
    void simulateOnlyOwnerPendingPayment() {
        Payment p = service.ensureForOrder(order(PaymentMethod.E_WALLET));

        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> service.simulate(UUID.randomUUID(), p.id(), PaymentStatus.SUCCESS)).getStatusCode().value());
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> service.simulate(customer, p.id(), PaymentStatus.REFUNDED)).getStatusCode().value());

        Payment paid = service.simulate(customer, p.id(), PaymentStatus.SUCCESS);
        assertEquals("SUCCESS", paid.status());
        assertNotNull(paid.paidAt());
        assertEquals(true, paid.providerReference().startsWith("SIM-"));
        assertEquals(List.of("PENDING", "SUCCESS"), events(p.id()));

        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> service.simulate(customer, p.id(), PaymentStatus.FAILED)).getStatusCode().value());

        Payment other = service.ensureForOrder(order(PaymentMethod.BANK_CARD));
        assertEquals("FAILED", service.simulate(customer, other.id(), PaymentStatus.FAILED).status());
    }

    @Test
    void completeForOrderMarksPaidOnce() {
        NewPayment req = order(PaymentMethod.COD);
        Payment p = service.ensureForOrder(req);

        Payment paid = service.completeForOrder(req.orderId(), "COD-1", null);
        assertEquals("SUCCESS", paid.status());
        assertEquals("COD-1", paid.providerReference());
        assertNotNull(paid.paidAt());
        assertEquals(paid.paidAt(), service.completeForOrder(req.orderId(), null, null).paidAt());
        assertEquals(List.of("PENDING", "SUCCESS"), events(p.id()));

        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> service.completeForOrder(UUID.randomUUID(), null, null)).getStatusCode().value());
    }

    @Test
    void cancelPendingPaymentMarksFailed() {
        NewPayment req = order(PaymentMethod.COD);
        Payment p = service.ensureForOrder(req);

        Payment cancelled = service.cancelForOrder(req.orderId(), null);

        assertEquals("FAILED", cancelled.status());
        assertNull(cancelled.paidAt());
        assertEquals(List.of(), service.listRefunds(p.id()));
        // Không còn giao dịch nào chưa FAILED để ghi nhận thu tiền
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> service.completeForOrder(req.orderId(), null, null)).getStatusCode().value());
    }

    @Test
    void cancelPaidPaymentCreatesOneRefundForRemainder() {
        NewPayment req = order(PaymentMethod.E_WALLET);
        Payment p = service.ensureForOrder(req);
        service.changeStatus(p.id(), PaymentStatus.SUCCESS, "MOMO-1", null);
        service.createRefund(p.id(), new BigDecimal("30000"), "Thiếu hàng");

        service.cancelForOrder(req.orderId(), "Khách hủy");
        service.cancelForOrder(req.orderId(), "Khách hủy");

        List<Refund> refunds = service.listRefunds(p.id());
        assertEquals(2, refunds.size());
        assertEquals(0, new BigDecimal("200000.00").compareTo(refunds.get(0).amount()));
        assertEquals("Khách hủy", refunds.get(0).reason());
    }

    @Test
    void refundsCannotExceedAmountAndUpdatePaymentStatus() {
        Payment p = service.create(order(PaymentMethod.BANK_CARD));
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> service.createRefund(p.id(), new BigDecimal("1000"), null)).getStatusCode().value());

        service.changeStatus(p.id(), PaymentStatus.SUCCESS, null, null);
        Refund part = service.createRefund(p.id(), new BigDecimal("100000"), "Một phần");
        assertThrows(ResponseStatusException.class, () -> service.createRefund(p.id(), new BigDecimal("130001"), null));

        service.updateRefund(part.id(), RefundStatus.SUCCESS);
        assertEquals("PARTIALLY_REFUNDED", service.getMine(customer, p.id()).status());
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> service.updateRefund(part.id(), RefundStatus.FAILED)).getStatusCode().value());

        Refund rest = service.createRefund(p.id(), new BigDecimal("130000"), "Phần còn lại");
        assertEquals("SUCCESS", service.updateRefund(rest.id(), RefundStatus.SUCCESS).status());
        assertEquals("REFUNDED", service.getMine(customer, p.id()).status());
        assertEquals(List.of("PENDING", "SUCCESS", "PARTIALLY_REFUNDED", "REFUNDED"), events(p.id()));
    }

    @Test
    void changeStatusOnlyFromPending() {
        Payment p = service.create(order(PaymentMethod.COD));
        service.changeStatus(p.id(), PaymentStatus.SUCCESS, null, null);
        assertThrows(ResponseStatusException.class, () -> service.changeStatus(p.id(), PaymentStatus.FAILED, null, null));

        Payment q = service.create(order(PaymentMethod.COD));
        assertThrows(ResponseStatusException.class, () -> service.changeStatus(q.id(), PaymentStatus.REFUNDED, null, null));
    }

    @Test
    void customerCannotReadOthersPayment() {
        Payment p = service.create(order(PaymentMethod.COD));
        assertEquals(p.id(), service.getMine(customer, p.id()).id());
        assertThrows(ResponseStatusException.class, () -> service.getMine(UUID.randomUUID(), p.id()));
        assertEquals(true, service.listMine(customer).stream().anyMatch(x -> x.id().equals(p.id())));
    }
}
