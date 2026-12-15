package vn.it4409.g16.auth.web;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import vn.it4409.g16.auth.rbac.Role;
import vn.it4409.g16.auth.user.UserAccount;

/**
 * Toàn bộ DTO request/response của Auth Service gom chung tại một file để dễ kiểm tra và chống
 * mass assignment (không bao giờ trả thẳng Entity ra JSON).
 */
public final class AuthDtos {
    private AuthDtos() {}

    /** Cho phép cả tên tài khoản tự đặt (chữ, số, . _ -) lẫn địa chỉ email (@). */
    public static final String ACCOUNT_REGEX = "^[a-zA-Z0-9._@+\\-]+$";

    public record RegisterRequest(
            @NotBlank(message = "Vui lòng nhập tên tài khoản.")
            @Size(min = 3, max = 254, message = "Tên tài khoản phải từ 3 đến 254 ký tự.")
            @Pattern(regexp = ACCOUNT_REGEX, message = "Tên tài khoản chỉ gồm chữ cái không dấu, chữ số và các ký tự . _ - @")
            String email,
            @NotNull(message = "Vui lòng nhập mật khẩu.")
            @Size(max = 512, message = "Mật khẩu quá dài.")
            String password) {
        public RegisterRequest {
            email = email == null ? null : email.trim();
        }
    }

    public record LoginRequest(
            @NotBlank(message = "Vui lòng nhập tên tài khoản.")
            @Size(max = 254, message = "Tên tài khoản quá dài.")
            String email,
            @NotNull(message = "Vui lòng nhập mật khẩu.")
            @Size(max = 512, message = "Mật khẩu quá dài.")
            String password,
            boolean rememberMe) {
        public LoginRequest {
            email = email == null ? null : email.trim();
        }
    }

    public record GoogleLoginRequest(
            @NotBlank(message = "Thiếu mã xác thực từ Google.")
            @Size(max = 4096, message = "Mã xác thực từ Google quá dài.")
            String credential,
            boolean rememberMe) {}

    public record GmailCodeSendRequest(
            @NotBlank(message = "Vui lòng nhập địa chỉ Gmail.")
            @Email(message = "Địa chỉ Gmail không hợp lệ.")
            @Size(max = 254, message = "Địa chỉ Gmail quá dài.")
            @Pattern(
                    regexp = "(?i)^[a-z0-9._%+\\-]+@(gmail\\.com|googlemail\\.com)$",
                    message = "Vui lòng sử dụng địa chỉ @gmail.com.")
            String email) {
        public GmailCodeSendRequest {
            email = email == null ? null : email.trim();
        }
    }

    public record GmailCodeLoginRequest(
            @NotBlank(message = "Vui lòng nhập địa chỉ Gmail.")
            @Email(message = "Địa chỉ Gmail không hợp lệ.")
            @Size(max = 254, message = "Địa chỉ Gmail quá dài.")
            @Pattern(
                    regexp = "(?i)^[a-z0-9._%+\\-]+@(gmail\\.com|googlemail\\.com)$",
                    message = "Vui lòng sử dụng địa chỉ @gmail.com.")
            String email,
            @NotBlank(message = "Vui lòng nhập mã xác nhận.")
            @Pattern(regexp = "\\d{6}", message = "Mã xác nhận gồm đúng 6 chữ số.")
            String code,
            boolean rememberMe) {
        public GmailCodeLoginRequest {
            email = email == null ? null : email.trim();
            code = code == null ? null : code.trim();
        }
    }

    public record AuthProvidersResponse(String googleClientId, boolean smtpConfigured) {}

    public record VerifyEmailRequest(
            @NotBlank(message = "Vui lòng nhập email.")
            @Email(message = "Email không hợp lệ.")
            @Size(max = 254, message = "Email quá dài.")
            String email,
            @NotBlank(message = "Vui lòng nhập mã xác nhận.")
            @Pattern(regexp = "\\d{6}", message = "Mã xác nhận gồm đúng 6 chữ số.")
            String code) {
        public VerifyEmailRequest {
            email = email == null ? null : email.trim();
            code = code == null ? null : code.trim();
        }
    }

    public record ResendVerificationRequest(
            @NotBlank(message = "Vui lòng nhập email.")
            @Email(message = "Email không hợp lệ.")
            @Size(max = 254, message = "Email quá dài.")
            String email) {
        public ResendVerificationRequest {
            email = email == null ? null : email.trim();
        }
    }

    public record ChangePasswordRequest(
            @Size(max = 512, message = "Mật khẩu quá dài.")
            String currentPassword,
            @NotNull(message = "Vui lòng nhập mật khẩu mới.")
            @Size(max = 512, message = "Mật khẩu quá dài.")
            String newPassword) {}

    public record TokenResponse(String accessToken, String tokenType, long expiresIn) {
        public static TokenResponse bearer(String token, long expiresIn) {
            return new TokenResponse(token, "Bearer", expiresIn);
        }
    }

    public record MeResponse(
            UUID id,
            String email,
            String role,
            List<String> permissions,
            boolean emailVerified,
            boolean passwordSet,
            boolean googleLinked,
            Instant createdAt,
            Instant passwordChangedAt) {}

    public record SessionResponse(
            UUID id,
            boolean current,
            Instant startedAt,
            Instant lastActiveAt,
            Instant expiresAt,
            String ip,
            String userAgent,
            boolean rememberMe) {}

    public record MessageResponse(String message) {}

    public record ErrorResponse(String code, String message, List<String> details) {}

    public record AccountResponse(UUID id, String email, String role, String status, boolean emailVerified, Instant createdAt) {
        public static AccountResponse of(UserAccount u) {
            return new AccountResponse(u.getId(), u.getEmail(), u.getRole(), u.getStatus().name(),
                    u.isEmailVerified(), u.getCreatedAt());
        }
    }

    public record RoleResponse(String code, String name, String description, List<String> permissions) {
        public static RoleResponse of(Role r) {
            return new RoleResponse(r.getCode(), r.getName(), r.getDescription(), r.sortedPermissions());
        }
    }

    public record ChangeRoleRequest(
            @NotBlank(message = "Chưa chọn role.")
            @Pattern(regexp = "[A-Z_]{1,20}", message = "Mã role không hợp lệ.")
            String role) {}

    public record ChangeStatusRequest(
            @NotNull(message = "Chưa chọn trạng thái.")
            UserAccount.Status status) {}

    public record PageResponse<T>(List<T> items, int page, int size, long total) {}
}
