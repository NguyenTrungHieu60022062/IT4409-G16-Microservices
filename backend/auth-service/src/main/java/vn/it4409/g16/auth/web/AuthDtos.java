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

    public record RegisterRequest(
            @NotBlank(message = "Vui lòng nhập email.")
            @Email(message = "Email không hợp lệ.")
            @Size(max = 254, message = "Email quá dài.")
            String email,
            @NotNull(message = "Vui lòng nhập mật khẩu.")
            @Size(max = 512, message = "Mật khẩu quá dài.")
            String password) {
        public RegisterRequest {
            email = email == null ? null : email.trim();
        }
    }

    public record LoginRequest(
            @NotBlank(message = "Vui lòng nhập email.")
            @Size(max = 254, message = "Email quá dài.")
            String email,
            @NotNull(message = "Vui lòng nhập mật khẩu.")
            @Size(max = 512, message = "Mật khẩu quá dài.")
            String password,
            boolean rememberMe) {
        public LoginRequest {
            email = email == null ? null : email.trim();
        }
    }

    public record ChangePasswordRequest(
            @NotNull(message = "Vui lòng nhập mật khẩu hiện tại.")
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

    public record AccountResponse(UUID id, String email, String role, String status, Instant createdAt) {
        public static AccountResponse of(UserAccount u) {
            return new AccountResponse(u.getId(), u.getEmail(), u.getRole(), u.getStatus().name(), u.getCreatedAt());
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
