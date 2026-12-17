package vn.it4409.g16.payment.service;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Ký và kiểm tra chữ ký VNPay 2.1.0: sắp xếp tham số theo tên, URL-encode (US-ASCII, dấu cách thành '+'),
 * nối "key=value&..." rồi HMAC-SHA512 với hashSecret, kết quả dạng hex.
 */
public final class VnpaySigner {

    private VnpaySigner() {
    }

    /** Chuỗi query đã sắp xếp và encode; đây cũng chính là dữ liệu để ký. Bỏ qua giá trị rỗng. */
    public static String canonicalQuery(Map<String, String> params) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, String> e : new TreeMap<>(params).entrySet()) {
            if (e.getValue() == null || e.getValue().isEmpty()) {
                continue;
            }
            if (!sb.isEmpty()) {
                sb.append('&');
            }
            sb.append(encode(e.getKey())).append('=').append(encode(e.getValue()));
        }
        return sb.toString();
    }

    public static String sign(String secret, Map<String, String> params) {
        return hmacSha512(secret, canonicalQuery(params));
    }

    /** Kiểm tra vnp_SecureHash của tham số VNPay gửi về (return URL hoặc IPN). */
    public static boolean verify(String secret, Map<String, String> received) {
        String provided = received.get("vnp_SecureHash");
        if (provided == null || secret == null || secret.isBlank()) {
            return false;
        }
        Map<String, String> data = new TreeMap<>();
        received.forEach((k, v) -> {
            if (k.startsWith("vnp_") && !k.equals("vnp_SecureHash") && !k.equals("vnp_SecureHashType")) {
                data.put(k, v);
            }
        });
        byte[] expected = sign(secret, data).getBytes(StandardCharsets.US_ASCII);
        return MessageDigest.isEqual(expected, provided.toLowerCase().getBytes(StandardCharsets.US_ASCII));
    }

    static String hmacSha512(String secret, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA512");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("Không ký được dữ liệu VNPay", e);
        }
    }

    private static String encode(String s) {
        return URLEncoder.encode(s, StandardCharsets.US_ASCII);
    }
}
