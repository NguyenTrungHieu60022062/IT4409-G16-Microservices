package vn.it4409.g16.payment.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Cấu hình cổng VNPay (môi trường Sandbox). tmnCode và hashSecret lấy từ email VNPay gửi khi đăng ký
 * tài khoản test tại https://sandbox.vnpayment.vn/devreg/. Để trống = tắt thanh toán VNPay.
 *
 * @param payUrl           địa chỉ trang thanh toán (sandbox: https://sandbox.vnpayment.vn/paymentv2/vpcpay.html)
 * @param returnPath       đường dẫn trang kết quả trên frontend, ghép sau origin của trình duyệt
 * @param defaultReturnUrl dùng khi trình duyệt không gửi origin hợp lệ
 * @param expireMinutes    thời gian hiệu lực của URL thanh toán
 */
@ConfigurationProperties("payment.vnpay")
public record VnpayProperties(String tmnCode, String hashSecret, String payUrl, String returnPath,
                              String defaultReturnUrl, int expireMinutes) {

    public boolean enabled() {
        return tmnCode != null && !tmnCode.isBlank() && hashSecret != null && !hashSecret.isBlank();
    }
}
