package vn.it4409.g16.auth.user;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import vn.it4409.g16.auth.rbac.Role;

@Entity
@Table(name = "users")
public class UserAccount {

    public enum Status { ACTIVE, DISABLED }

    @Id
    private UUID id;

    @Column(nullable = false, unique = true, length = 254)
    private String email;

    /** Có thể NULL đối với tài khoản tạo qua Google OAuth2 chưa đặt mật khẩu riêng. */
    @Column(name = "password_hash")
    private String passwordHash;

    @Column(nullable = false, length = 20)
    private String role;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status;

    @Column(name = "email_verified", nullable = false)
    private boolean emailVerified;

    @Column(name = "email_verified_at")
    private Instant emailVerifiedAt;

    @Column(name = "google_sub", unique = true, length = 64)
    private String googleSub;

    @Column(name = "verification_code_hash", length = 64)
    private String verificationCodeHash;

    @Column(name = "verification_attempts", nullable = false)
    private int verificationAttempts;

    @Column(name = "verification_sent_at")
    private Instant verificationSentAt;

    @Column(name = "verification_expires_at")
    private Instant verificationExpiresAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "password_changed_at", nullable = false)
    private Instant passwordChangedAt;

    @Column(name = "authz_changed_at")
    private Instant authzChangedAt;

    protected UserAccount() {}

    public static UserAccount newCustomer(String email, String passwordHash, Instant now) {
        UserAccount u = new UserAccount();
        u.id = UUID.randomUUID();
        u.email = email;
        u.passwordHash = passwordHash;
        u.role = Role.CUSTOMER;
        u.status = Status.ACTIVE;
        u.emailVerified = false;
        u.createdAt = now;
        u.passwordChangedAt = now;
        return u;
    }

    public static UserAccount newGoogleCustomer(String email, String googleSub, Instant now) {
        UserAccount u = new UserAccount();
        u.id = UUID.randomUUID();
        u.email = email;
        u.passwordHash = null;
        u.role = Role.CUSTOMER;
        u.status = Status.ACTIVE;
        u.emailVerified = true;
        u.emailVerifiedAt = now;
        u.googleSub = googleSub;
        u.createdAt = now;
        u.passwordChangedAt = now;
        return u;
    }

    public void changePassword(String newHash, Instant now) {
        this.passwordHash = newHash;
        this.passwordChangedAt = now;
    }

    public void rehash(String newHash) {
        this.passwordHash = newHash;
    }

    public void issueVerificationCode(String codeHash, Instant now, Instant expiresAt) {
        this.verificationCodeHash = codeHash;
        this.verificationAttempts = 0;
        this.verificationSentAt = now;
        this.verificationExpiresAt = expiresAt;
    }

    public boolean hasActiveVerificationCode(Instant now, int maxAttempts) {
        return verificationCodeHash != null
                && verificationExpiresAt != null
                && now.isBefore(verificationExpiresAt)
                && verificationAttempts < maxAttempts;
    }

    public void recordFailedVerificationAttempt(int maxAttempts) {
        this.verificationAttempts++;
        if (this.verificationAttempts >= maxAttempts) {
            this.verificationCodeHash = null;
            this.verificationExpiresAt = null;
        }
    }

    public void clearVerificationCode() {
        this.verificationCodeHash = null;
        this.verificationExpiresAt = null;
    }

    public void markEmailVerified(Instant now) {
        this.emailVerified = true;
        if (this.emailVerifiedAt == null) {
            this.emailVerifiedAt = now;
        }
        this.verificationCodeHash = null;
        this.verificationExpiresAt = null;
        this.verificationAttempts = 0;
    }

    public void linkGoogle(String sub, Instant now) {
        this.googleSub = sub;
        markEmailVerified(now);
    }

    public void assignRole(String roleCode, Instant now) {
        this.role = roleCode;
        this.authzChangedAt = now;
        if (Role.ADMIN.equals(roleCode)) {
            markEmailVerified(now);
        }
    }

    public void changeStatus(Status newStatus, Instant now) {
        this.status = newStatus;
        this.authzChangedAt = now;
    }

    public boolean isActive() { return status == Status.ACTIVE; }
    public boolean hasPassword() { return passwordHash != null && !passwordHash.isBlank(); }
    public boolean isEmailVerified() { return emailVerified; }
    public boolean isGoogleLinked() { return googleSub != null && !googleSub.isBlank(); }

    public UUID getId() { return id; }
    public String getEmail() { return email; }
    public String getPasswordHash() { return passwordHash; }
    public String getRole() { return role; }
    public Status getStatus() { return status; }
    public Instant getEmailVerifiedAt() { return emailVerifiedAt; }
    public String getGoogleSub() { return googleSub; }
    public String getVerificationCodeHash() { return verificationCodeHash; }
    public int getVerificationAttempts() { return verificationAttempts; }
    public Instant getVerificationSentAt() { return verificationSentAt; }
    public Instant getVerificationExpiresAt() { return verificationExpiresAt; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getPasswordChangedAt() { return passwordChangedAt; }
    public Instant getAuthzChangedAt() { return authzChangedAt; }
}
