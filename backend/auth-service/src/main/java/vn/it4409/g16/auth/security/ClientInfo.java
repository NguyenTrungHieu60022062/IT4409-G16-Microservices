package vn.it4409.g16.auth.security;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Locale;

/**
 * Tiện ích thông tin thiết bị (IP, User-Agent) và chuẩn hoá/che email cho audit log.
 */
public record ClientInfo(String ip, String userAgent) {

    public static ClientInfo from(HttpServletRequest req) {
        return new ClientInfo(clean(req.getRemoteAddr(), 45), clean(req.getHeader("User-Agent"), 255));
    }

    /** Bỏ ký tự điều khiển (CR, LF, tab...) chống log injection. */
    static String clean(String value, int max) {
        if (value == null) return null;
        String s = value.replaceAll("\\p{Cntrl}", "");
        return s.length() > max ? s.substring(0, max) : s;
    }

    /** "  Ban@Example.COM " -> "ban@example.com". */
    public static String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    /** "nguyenvana@gmail.com" -> "ng***@gmail.com"; "danh162" -> "da***" — dùng cho log/audit để không lộ PII. */
    public static String maskEmail(String email) {
        if (email == null || email.isBlank()) return "***";
        int at = email.indexOf('@');
        if (at < 0) {
            String shown = email.length() <= 2 ? email.substring(0, 1) : email.substring(0, 2);
            return shown + "***";
        }
        if (at == 0) return "***";
        String local = email.substring(0, at);
        String shown = local.length() <= 2 ? local.substring(0, 1) : local.substring(0, 2);
        String masked = shown + "***" + email.substring(at);
        return masked.length() > 254 ? masked.substring(0, 254) : masked;
    }
}
