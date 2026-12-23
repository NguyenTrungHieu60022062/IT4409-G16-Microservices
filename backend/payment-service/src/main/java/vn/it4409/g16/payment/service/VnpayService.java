package vn.it4409.g16.payment.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import vn.it4409.g16.payment.config.ServiceProperties;
import vn.it4409.g16.payment.config.VnpayProperties;
import vn.it4409.g16.payment.model.Payment;
import vn.it4409.g16.payment.model.PaymentMethod;
import vn.it4409.g16.payment.model.PaymentStatus;
import vn.it4409.g16.payment.repository.PaymentRepository;

/**
 * Thanh toán trực tuyến qua VNPay (Sandbox), theo luồng chuẩn của VNPay 2.1.0:
 * <ol>
 *   <li>Khách bấm thanh toán: backend tạo URL có chữ ký HMAC-SHA512, trình duyệt chuyển sang VNPay.</li>
 *   <li>Khách nhập thẻ test trên trang VNPay.</li>
 *   <li>VNPay gọi IPN (server-to-server) để báo kết quả: backend kiểm chữ ký, số tiền, trạng thái rồi cập nhật.</li>
 *   <li>VNPay chuyển trình duyệt về return URL: frontend gửi tham số cho backend kiểm chữ ký và hiển thị kết quả.</li>
 * </ol>
 * IPN là nguồn chính. Khi chạy ở localhost VNPay không gọi được IPN, nên return URL (đã kiểm chữ ký) cũng ghi
 * nhận kết quả theo cùng một logic; hai đường đều idempotent nên gọi cả hai không ghi trùng.
 */
@Service
public class VnpayService {

    static final ZoneId VN = ZoneId.of("Asia/Ho_Chi_Minh");
    static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final Map<String, String> RESPONSE_MESSAGES = Map.ofEntries(
            Map.entry("00", "Giao dịch thành công"),
            Map.entry("07", "Trừ tiền thành công nhưng giao dịch bị nghi ngờ"),
            Map.entry("09", "Thẻ/Tài khoản chưa đăng ký InternetBanking"),
            Map.entry("10", "Xác thực thông tin thẻ/tài khoản sai quá 3 lần"),
            Map.entry("11", "Đã hết hạn chờ thanh toán"),
            Map.entry("12", "Thẻ/Tài khoản bị khóa"),
            Map.entry("13", "Nhập sai mã OTP"),
            Map.entry("24", "Khách hàng đã hủy giao dịch"),
            Map.entry("51", "Tài khoản không đủ số dư"),
            Map.entry("65", "Vượt quá hạn mức giao dịch trong ngày"),
            Map.entry("75", "Ngân hàng đang bảo trì"),
            Map.entry("79", "Nhập sai mật khẩu thanh toán quá số lần quy định"),
            Map.entry("99", "Lỗi không xác định"));

    private final PaymentRepository payments;
    private final VnpayProperties vnpay;
    private final List<String> allowedOrigins;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    @Autowired
    public VnpayService(PaymentRepository payments, VnpayProperties vnpay, ServiceProperties service,
                        ApplicationEventPublisher events) {
        this(payments, vnpay, service.allowedOrigins(), Clock.system(VN), events);
    }

    VnpayService(PaymentRepository payments, VnpayProperties vnpay, List<String> allowedOrigins, Clock clock) {
        this(payments, vnpay, allowedOrigins, clock, event -> { });
    }

    VnpayService(PaymentRepository payments, VnpayProperties vnpay, List<String> allowedOrigins, Clock clock,
                 ApplicationEventPublisher events) {
        this.payments = payments;
        this.vnpay = vnpay;
        this.allowedOrigins = allowedOrigins == null ? List.of() : allowedOrigins;
        this.clock = clock;
        this.events = events;
    }

    // ------------------------------------------------------------------ bước 1: tạo URL thanh toán

    /** Tạo URL chuyển sang VNPay cho giao dịch PENDING (không phải COD) của chính khách. */
    @Transactional
    public String createPaymentUrl(UUID customerId, UUID paymentId, String returnOrigin, String clientIp) {
        if (!vnpay.enabled()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Chưa cấu hình VNPay (VNPAY_TMN_CODE, VNPAY_HASH_SECRET)");
        }
        Payment p = payments.findByIdForUpdate(paymentId)
                .filter(x -> x.customerId().equals(customerId))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (!p.hasStatus(PaymentStatus.PENDING)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Giao dịch không còn ở trạng thái chờ thanh toán");
        }
        if (PaymentMethod.COD.name().equals(p.paymentMethod())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Đơn COD thanh toán khi nhận hàng");
        }

        ZonedDateTime now = ZonedDateTime.now(clock).withZoneSameInstant(VN);
        // Mỗi lần bấm thanh toán dùng mã mới, vì VNPay không nhận lại vnp_TxnRef đã dùng.
        String txnRef = p.transactionCode().replace("-", "") + now.format(DateTimeFormatter.ofPattern("yyMMddHHmmss"));
        payments.setGatewayTxnRef(p.id(), txnRef);

        Map<String, String> params = new LinkedHashMap<>();
        params.put("vnp_Version", "2.1.0");
        params.put("vnp_Command", "pay");
        params.put("vnp_TmnCode", vnpay.tmnCode());
        params.put("vnp_Amount", String.valueOf(toVnpAmount(p.amount())));
        params.put("vnp_CurrCode", "VND");
        params.put("vnp_TxnRef", txnRef);
        params.put("vnp_OrderInfo", "Thanh toan giao dich " + p.transactionCode());
        params.put("vnp_OrderType", "other");
        params.put("vnp_Locale", "vn");
        params.put("vnp_ReturnUrl", returnUrl(returnOrigin));
        params.put("vnp_IpAddr", clientIp == null || clientIp.isBlank() ? "127.0.0.1" : clientIp);
        params.put("vnp_CreateDate", now.format(TIME));
        params.put("vnp_ExpireDate", now.plusMinutes(Math.max(vnpay.expireMinutes(), 1)).format(TIME));

        String query = VnpaySigner.canonicalQuery(params);
        return vnpay.payUrl() + "?" + query + "&vnp_SecureHash=" + VnpaySigner.sign(vnpay.hashSecret(), params);
    }

    // ------------------------------------------------------------------ bước 3, 4: VNPay báo kết quả

    /**
     * Kết quả xử lý một lần VNPay báo về; rspCode/message theo đúng định dạng phản hồi IPN của VNPay.
     * refunding: đã nhận tiền nhưng đơn đã đóng nên có yêu cầu hoàn tiền.
     */
    public record CallbackResult(String rspCode, String message, boolean paid, String responseCode,
                                 String responseMessage, Payment payment, boolean refunding) {
        public CallbackResult(String rspCode, String message, boolean paid, String responseCode,
                              String responseMessage, Payment payment) {
            this(rspCode, message, paid, responseCode, responseMessage, payment, false);
        }
    }

    /**
     * Kiểm chữ ký, tìm giao dịch theo vnp_TxnRef, so số tiền, rồi ghi nhận kết quả nếu giao dịch còn PENDING.
     * Thành công -> SUCCESS. Thất bại/hủy -> giữ PENDING (ghi lịch sử) để khách thanh toán lại.
     * Giao dịch đã FAILED (đơn hủy/hết hạn trong lúc khách đang ở trang VNPay) mà VNPay báo thành công thì
     * tiền đã thật sự bị trừ: vẫn ghi SUCCESS, và nếu đơn đã đóng thì tạo luôn yêu cầu hoàn toàn bộ.
     */
    @Transactional
    public CallbackResult handleCallback(Map<String, String> params, String source) {
        String responseCode = params.get("vnp_ResponseCode");
        String responseMessage = RESPONSE_MESSAGES.getOrDefault(responseCode, "Giao dịch không thành công");
        if (!VnpaySigner.verify(vnpay.hashSecret(), params)) {
            return new CallbackResult("97", "Invalid Checksum", false, responseCode, "Chữ ký không hợp lệ", null);
        }
        String txnRef = params.get("vnp_TxnRef");
        Payment p = txnRef == null ? null : payments.findByGatewayTxnRefForUpdate(txnRef).orElse(null);
        if (p == null) {
            return new CallbackResult("01", "Order not found", false, responseCode, "Không tìm thấy giao dịch", null);
        }
        if (!String.valueOf(toVnpAmount(p.amount())).equals(params.get("vnp_Amount"))) {
            return new CallbackResult("04", "Invalid amount", false, responseCode, "Số tiền không khớp", p);
        }
        boolean success = "00".equals(responseCode) && "00".equals(params.get("vnp_TransactionStatus"));
        boolean late = success && p.hasStatus(PaymentStatus.FAILED);
        if (!p.hasStatus(PaymentStatus.PENDING) && !late) {
            boolean paid = p.paidAt() != null;
            return new CallbackResult("02", "Order already confirmed", paid, responseCode, responseMessage, p,
                    paid && payments.isOrderClosed(p.id()));
        }
        boolean refunding = late && payments.isOrderClosed(p.id());
        String detail = "VNPay " + source + ": " + responseMessage + " (mã " + responseCode
                + ", ngân hàng " + params.getOrDefault("vnp_BankCode", "?")
                + ", số GD VNPay " + params.getOrDefault("vnp_TransactionNo", "?") + ")";
        if (success) {
            payments.markPaid(p.id(), "VNPAY-" + params.getOrDefault("vnp_TransactionNo", txnRef));
            payments.insertEvent(p.id(), PaymentStatus.valueOf(p.status()), PaymentStatus.SUCCESS, detail);
            if (refunding) {
                payments.insertRefund(UUID.randomUUID(), p.id(), PaymentService.newCode("RF-"), p.amount(),
                        "Khách thanh toán khi đơn đã hủy hoặc hết hạn");
            }
        } else {
            payments.insertEvent(p.id(), PaymentStatus.PENDING, PaymentStatus.PENDING, detail);
        }
        Payment updated = payments.findById(p.id()).orElse(p);
        // IPN và trang return cùng báo một lần thanh toán: khoá theo vnp_TxnRef để chỉ có một thông báo.
        events.publishEvent(PaymentResult.of(updated, success, responseMessage,
                "payment:" + p.id() + ":" + (success ? "SUCCESS" : "VNPAY_FAILED:" + txnRef), refunding));
        return new CallbackResult("00", "Confirm Success", success, responseCode, responseMessage, updated,
                refunding);
    }

    // ------------------------------------------------------------------ helpers

    /** VNPay nhận số tiền nhân 100, không có phần thập phân. */
    static long toVnpAmount(BigDecimal amount) {
        return amount.setScale(0, RoundingMode.HALF_UP).movePointRight(2).longValueExact();
    }

    private String returnUrl(String origin) {
        if (origin != null && allowedOrigins.contains(origin)) {
            return origin.replaceAll("/+$", "") + vnpay.returnPath();
        }
        return vnpay.defaultReturnUrl();
    }
}
