package vn.it4409.g16.payment.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import vn.it4409.g16.payment.EmbeddedDb;
import vn.it4409.g16.payment.config.VnpayProperties;
import vn.it4409.g16.payment.model.NewPayment;
import vn.it4409.g16.payment.model.Payment;
import vn.it4409.g16.payment.model.PaymentMethod;
import vn.it4409.g16.payment.model.PaymentStatus;
import vn.it4409.g16.payment.repository.PaymentRepository;

/** Luồng VNPay trên PostgreSQL embedded: tạo URL có chữ ký, rồi giả lập VNPay gọi IPN/return. */
class VnpayServiceDbTest {

    private static final String SECRET = "TESTSECRETKEY0123456789";
    private static final String ORIGIN = "https://demo.trycloudflare.com";

    private final JdbcTemplate jdbc = new JdbcTemplate(EmbeddedDb.dataSource());
    private final PaymentRepository repo = new PaymentRepository(jdbc);
    private final PaymentService payments = new PaymentService(repo);
    /** Sự kiện PaymentResult đã phát (CustomerNotifier xử lý sau commit). */
    private final List<Object> published = new ArrayList<>();
    private final VnpayService vnpay = new VnpayService(repo,
            new VnpayProperties("G16TEST1", SECRET, "https://sandbox.vnpayment.vn/paymentv2/vpcpay.html",
                    "/payments/vnpay-return", "http://localhost:5173/payments/vnpay-return", 15),
            List.of("http://localhost:5173", ORIGIN),
            Clock.fixed(Instant.parse("2026-12-17T09:30:00Z"), VnpayService.VN), published::add);
    private final UUID customer = UUID.randomUUID();

    private Payment pending(PaymentMethod method) {
        return payments.ensureForOrder(new NewPayment(UUID.randomUUID(), customer, new BigDecimal("230000.00"), method));
    }

    private static Map<String, String> query(String url) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String pair : URI.create(url).getRawQuery().split("&")) {
            String[] kv = pair.split("=", 2);
            out.put(URLDecoder.decode(kv[0], StandardCharsets.US_ASCII), URLDecoder.decode(kv[1], StandardCharsets.US_ASCII));
        }
        return out;
    }

    /** Tham số VNPay gửi về sau khi khách thanh toán, ký bằng cùng hash secret. */
    private static Map<String, String> callback(Map<String, String> sent, String responseCode, String amount) {
        Map<String, String> p = new HashMap<>();
        p.put("vnp_TmnCode", sent.get("vnp_TmnCode"));
        p.put("vnp_Amount", amount == null ? sent.get("vnp_Amount") : amount);
        p.put("vnp_BankCode", "NCB");
        p.put("vnp_BankTranNo", "VNP14700000");
        p.put("vnp_CardType", "ATM");
        p.put("vnp_OrderInfo", sent.get("vnp_OrderInfo"));
        p.put("vnp_PayDate", "20261217163500");
        p.put("vnp_ResponseCode", responseCode);
        p.put("vnp_TransactionNo", "14700000");
        p.put("vnp_TransactionStatus", "00".equals(responseCode) ? "00" : "02");
        p.put("vnp_TxnRef", sent.get("vnp_TxnRef"));
        p.put("vnp_SecureHash", VnpaySigner.sign(SECRET, p));
        return p;
    }

    @Test
    void paymentUrlIsSignedAndUsesBrowserOrigin() {
        Payment p = pending(PaymentMethod.BANK_CARD);
        String url = vnpay.createPaymentUrl(customer, p.id(), ORIGIN, "203.0.113.5");
        assertTrue(url.startsWith("https://sandbox.vnpayment.vn/paymentv2/vpcpay.html?"));

        Map<String, String> q = query(url);
        assertEquals("23000000", q.get("vnp_Amount"));
        assertEquals("20261217163000", q.get("vnp_CreateDate"));
        assertEquals("20261217164500", q.get("vnp_ExpireDate"));
        assertEquals(ORIGIN + "/payments/vnpay-return", q.get("vnp_ReturnUrl"));
        assertEquals("203.0.113.5", q.get("vnp_IpAddr"));
        assertTrue(VnpaySigner.verify(SECRET, q));

        String other = vnpay.createPaymentUrl(customer, p.id(), "https://evil.example", null);
        assertEquals("http://localhost:5173/payments/vnpay-return", query(other).get("vnp_ReturnUrl"));
    }

    @Test
    void successfulIpnMarksPaidOnceThenReturnSeesConfirmed() {
        Payment p = pending(PaymentMethod.E_WALLET);
        Map<String, String> sent = query(vnpay.createPaymentUrl(customer, p.id(), null, null));
        Map<String, String> result = callback(sent, "00", null);

        VnpayService.CallbackResult ipn = vnpay.handleCallback(result, "IPN");
        assertEquals("00", ipn.rspCode());
        assertTrue(ipn.paid());
        assertEquals("SUCCESS", ipn.payment().status());
        assertEquals("VNPAY-14700000", ipn.payment().providerReference());
        assertNotNull(ipn.payment().paidAt());

        VnpayService.CallbackResult again = vnpay.handleCallback(result, "return");
        assertEquals("02", again.rspCode());
        assertTrue(again.paid());

        // Chỉ một thông báo "thanh toán thành công" dù VNPay báo về hai lần.
        assertEquals(1, published.size());
        PaymentResult event = (PaymentResult) published.get(0);
        assertTrue(event.success());
        assertEquals("payment:" + p.id() + ":SUCCESS", event.eventKey());
        assertEquals(customer, event.customerId());
    }

    @Test
    void moneyArrivingAfterOrderClosedIsRecordedAndRefundedOnce() {
        Payment p = pending(PaymentMethod.BANK_CARD);
        Map<String, String> sent = query(vnpay.createPaymentUrl(customer, p.id(), null, null));
        payments.cancelForOrder(p.orderId(), "Đơn hết thời gian giữ hàng");

        // Khách bỏ thanh toán sau khi đơn đóng: không có tiền nên không đổi gì.
        assertEquals("02", vnpay.handleCallback(callback(sent, "24", null), "IPN").rspCode());
        assertEquals("FAILED", payments.getMine(customer, p.id()).status());
        assertEquals(List.of(), payments.listRefunds(p.id()));

        VnpayService.CallbackResult ipn = vnpay.handleCallback(callback(sent, "00", null), "IPN");
        assertEquals("00", ipn.rspCode());
        assertTrue(ipn.paid());
        assertTrue(ipn.refunding());
        assertEquals("SUCCESS", ipn.payment().status());

        VnpayService.CallbackResult again = vnpay.handleCallback(callback(sent, "00", null), "return");
        assertEquals("02", again.rspCode());
        assertTrue(again.refunding());
        payments.cancelForOrder(p.orderId(), "Gọi lại");

        assertEquals(1, payments.listRefunds(p.id()).size());
        assertEquals(0, p.amount().compareTo(payments.listRefunds(p.id()).get(0).amount()));
        assertEquals(1, published.size());
        assertTrue(((PaymentResult) published.get(0)).refunding());
    }

    @Test
    void lateMoneyForStillOpenOrderIsNotRefunded() {
        Payment p = pending(PaymentMethod.BANK_CARD);
        Map<String, String> sent = query(vnpay.createPaymentUrl(customer, p.id(), null, null));
        payments.changeStatus(p.id(), PaymentStatus.FAILED, null, "Admin đánh dấu thất bại");

        VnpayService.CallbackResult r = vnpay.handleCallback(callback(sent, "00", null), "IPN");

        assertEquals("SUCCESS", r.payment().status());
        assertFalse(r.refunding());
        assertEquals(List.of(), payments.listRefunds(p.id()));
        assertFalse(((PaymentResult) published.get(0)).refunding());
    }

    @Test
    void cancelledPaymentStaysPendingForRetry() {
        Payment p = pending(PaymentMethod.BANK_TRANSFER);
        Map<String, String> sent = query(vnpay.createPaymentUrl(customer, p.id(), null, null));
        VnpayService.CallbackResult r = vnpay.handleCallback(callback(sent, "24", null), "return");
        assertEquals("00", r.rspCode());
        PaymentResult failed = (PaymentResult) published.get(published.size() - 1);
        assertFalse(failed.success());
        assertEquals("payment:" + p.id() + ":VNPAY_FAILED:" + sent.get("vnp_TxnRef"), failed.eventKey());
        assertEquals("Khách hàng đã hủy giao dịch", failed.detail());
        assertFalse(r.paid());
        assertEquals("PENDING", r.payment().status());
        assertEquals("Khách hàng đã hủy giao dịch", r.responseMessage());
        // Thanh toán lại: mã TxnRef mới vẫn được chấp nhận
        assertNotNull(vnpay.createPaymentUrl(customer, p.id(), null, null));
    }

    @Test
    void rejectsBadSignatureWrongAmountAndUnknownRef() {
        Payment p = pending(PaymentMethod.BANK_CARD);
        Map<String, String> sent = query(vnpay.createPaymentUrl(customer, p.id(), null, null));

        Map<String, String> tampered = callback(sent, "00", null);
        tampered.put("vnp_Amount", "100");
        assertEquals("97", vnpay.handleCallback(tampered, "IPN").rspCode());

        assertEquals("04", vnpay.handleCallback(callback(sent, "00", "100"), "IPN").rspCode());

        Map<String, String> unknown = new HashMap<>(sent);
        unknown.put("vnp_TxnRef", "KHONGTONTAI");
        assertEquals("01", vnpay.handleCallback(callback(unknown, "00", null), "IPN").rspCode());

        assertEquals("PENDING", payments.getMine(customer, p.id()).status());
    }

    @Test
    void onlyOwnerAndPrepaidPendingPaymentsCanPay() {
        Payment card = pending(PaymentMethod.BANK_CARD);
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> vnpay.createPaymentUrl(UUID.randomUUID(), card.id(), null, null)).getStatusCode().value());

        Payment cod = pending(PaymentMethod.COD);
        assertEquals(409, assertThrows(ResponseStatusException.class,
                () -> vnpay.createPaymentUrl(customer, cod.id(), null, null)).getStatusCode().value());
    }

    @Test
    void disabledWithoutCredentials() {
        VnpayService off = new VnpayService(repo, new VnpayProperties("", "", "x", "/r", "x", 15), List.of(), Clock.systemUTC());
        Payment p = pending(PaymentMethod.BANK_CARD);
        assertEquals(503, assertThrows(ResponseStatusException.class,
                () -> off.createPaymentUrl(customer, p.id(), null, null)).getStatusCode().value());
    }
}
