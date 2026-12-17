package vn.it4409.g16.auth;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import vn.it4409.g16.auth.ExternalAuthService.GoogleUser;
import vn.it4409.g16.auth.audit.AuditService;
import vn.it4409.g16.auth.security.ClientInfo;
import vn.it4409.g16.auth.security.LoginAttemptService;
import vn.it4409.g16.auth.security.PasswordPolicy;
import vn.it4409.g16.auth.token.AccessTokenService;
import vn.it4409.g16.auth.token.AccessTokenService.AccessToken;
import vn.it4409.g16.auth.token.RefreshToken;
import vn.it4409.g16.auth.token.RefreshTokenService;
import vn.it4409.g16.auth.token.RefreshTokenService.Issued;
import vn.it4409.g16.auth.user.UserAccount;
import vn.it4409.g16.auth.user.UserRepository;
import vn.it4409.g16.auth.web.ApiException;

@Service
public class AuthService {

    private static final Logger log = LoggerFactory.getLogger(AuthService.class);

    /** Kết quả đăng nhập/refresh: access token cho body + refresh token cho cookie. */
    public record Session(AccessToken accessToken, Issued refresh) {}

    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final PasswordPolicy policy;
    private final LoginAttemptService attempts;
    private final RefreshTokenService refreshTokens;
    private final AccessTokenService accessTokens;
    private final ExternalAuthService externalAuth;
    private final AuditService audit;
    private final Clock clock;
    /** Hash "giả" để so khi email không tồn tại — giữ thời gian phản hồi như nhau. */
    private final String dummyHash;

    public AuthService(UserRepository users, PasswordEncoder encoder, PasswordPolicy policy,
                       LoginAttemptService attempts, RefreshTokenService refreshTokens,
                       AccessTokenService accessTokens, ExternalAuthService externalAuth,
                       AuditService audit, Clock clock) {
        this.users = users;
        this.encoder = encoder;
        this.policy = policy;
        this.attempts = attempts;
        this.refreshTokens = refreshTokens;
        this.accessTokens = accessTokens;
        this.externalAuth = externalAuth;
        this.audit = audit;
        this.clock = clock;
        this.dummyHash = encoder.encode("dummy-password-for-constant-time-" + UUID.randomUUID());
    }

    // ---------------------------------------------------------------- đăng ký

    /**
     * Luôn trả về CÙNG một kết quả dù email đã tồn tại hay chưa (chống dò tài khoản).
     * Nếu tài khoản mới được tạo thành công, hệ thống phát hành mã OTP 6 chữ số và gửi qua Gmail SMTP.
     */
    public void register(String rawEmail, String rawPassword, ClientInfo client) {
        String email = ClientInfo.normalizeEmail(rawEmail);
        String password = PasswordPolicy.normalize(rawPassword);
        policy.validate(password, email);

        // Băm TRƯỚC khi kiểm tra tồn tại: cả 2 nhánh đều tốn ~cùng thời gian (chống timing attack).
        String hash = encoder.encode(password);
        if (users.existsByEmail(email)) {
            audit.record("REGISTER_DUPLICATE", null, ClientInfo.maskEmail(email), client, false);
            log.info("[DEV] Email {} đã có tài khoản — bỏ qua tạo trùng để chống dò tài khoản.",
                    ClientInfo.maskEmail(email));
            return;
        }
        try {
            UserAccount user = users.saveAndFlush(UserAccount.newCustomer(email, hash, clock.instant()));
            audit.record("REGISTER", user.getId(), ClientInfo.maskEmail(email), client, true);
            if (email.contains("@")) {
                externalAuth.issueOnRegister(user, client);
            }
        } catch (DataIntegrityViolationException race) {
            audit.record("REGISTER_DUPLICATE", null, ClientInfo.maskEmail(email), client, false);
        }
    }

    // ---------------------------------------------------------------- đăng nhập mật khẩu

    public Session login(String rawEmail, String rawPassword, boolean rememberMe, ClientInfo client) {
        String email = ClientInfo.normalizeEmail(rawEmail);
        String password = PasswordPolicy.normalize(rawPassword);
        attempts.checkNotLocked(email);

        UserAccount user = users.findByEmail(email).orElse(null);
        boolean ok;
        if (user == null || !user.hasPassword()) {
            encoder.matches(password, dummyHash);
            ok = false;
        } else {
            ok = encoder.matches(password, user.getPasswordHash()) && user.isActive();
        }

        if (!ok) {
            attempts.recordFailure(email);
            audit.record("LOGIN_FAILURE", user == null ? null : user.getId(), ClientInfo.maskEmail(email), client, false);
            throw ApiException.unauthorized("INVALID_CREDENTIALS", "Email hoặc mật khẩu không đúng.");
        }

        attempts.reset(email);
        upgradeHashIfNeeded(user, password);

        if (externalAuth.isVerificationRequired() && !user.isEmailVerified()) {
            externalAuth.ensureActiveCodeOnUnverifiedLogin(user, client);
            audit.record("LOGIN_UNVERIFIED", user.getId(), ClientInfo.maskEmail(email), client, false);
            throw ApiException.of(HttpStatus.FORBIDDEN, "EMAIL_NOT_VERIFIED",
                    "Tài khoản chưa xác nhận email. Vui lòng nhập mã xác nhận 6 chữ số đã gửi tới hộp thư của bạn.");
        }

        Issued refresh = refreshTokens.startSession(user.getId(), rememberMe, client);
        audit.record("LOGIN_SUCCESS", user.getId(), ClientInfo.maskEmail(email), client, true);
        return new Session(accessTokens.issue(user), refresh);
    }

    // ---------------------------------------------------------------- đăng nhập bằng Google (Gmail)

    @Transactional(noRollbackFor = ApiException.class)
    public Session loginWithGoogle(String credential, boolean rememberMe, ClientInfo client) {
        GoogleUser gUser = externalAuth.verifyGoogleToken(credential);
        String email = ClientInfo.normalizeEmail(gUser.email());
        attempts.checkNotLocked(email);

        UserAccount user = users.findByGoogleSub(gUser.sub()).orElse(null);
        if (user == null) {
            user = users.findByEmail(email).orElse(null);
            if (user != null) {
                if (user.getGoogleSub() != null && !user.getGoogleSub().equals(gUser.sub())) {
                    audit.record("GOOGLE_LOGIN_CONFLICT", user.getId(), ClientInfo.maskEmail(email), client, false);
                    throw ApiException.of(HttpStatus.CONFLICT, "GOOGLE_ACCOUNT_CONFLICT",
                            "Email này đã được liên kết với một tài khoản Google khác.");
                }
                if (!user.isActive()) {
                    audit.record("GOOGLE_LOGIN_FAILURE", user.getId(), ClientInfo.maskEmail(email), client, false);
                    throw ApiException.unauthorized("INVALID_CREDENTIALS", "Tài khoản không thể đăng nhập.");
                }
                user.linkGoogle(gUser.sub(), clock.instant());
                user = users.saveAndFlush(user);
                audit.record("GOOGLE_ACCOUNT_LINKED", user.getId(), ClientInfo.maskEmail(email), client, true);
            } else {
                try {
                    user = users.saveAndFlush(UserAccount.newGoogleCustomer(email, gUser.sub(), clock.instant()));
                    audit.record("REGISTER_GOOGLE", user.getId(), ClientInfo.maskEmail(email), client, true);
                    externalAuth.sendGoogleWelcomeNotice(email);
                } catch (DataIntegrityViolationException race) {
                    user = users.findByEmail(email).orElseThrow(() ->
                            ApiException.unauthorized("INVALID_CREDENTIALS", "Không thể hoàn tất đăng nhập Google."));
                }
            }
        }

        if (!user.isActive()) {
            audit.record("GOOGLE_LOGIN_FAILURE", user.getId(), ClientInfo.maskEmail(email), client, false);
            throw ApiException.unauthorized("INVALID_CREDENTIALS", "Tài khoản không thể đăng nhập.");
        }

        attempts.reset(email);
        Issued refresh = refreshTokens.startSession(user.getId(), rememberMe, client);
        audit.record("GOOGLE_LOGIN_SUCCESS", user.getId(), ClientInfo.maskEmail(email), client, true);
        return new Session(accessTokens.issue(user), refresh);
    }

    /** Đăng nhập / Đăng ký nhanh một bước bằng mã xác nhận 6 chữ số gửi về Gmail. */
    @Transactional(noRollbackFor = ApiException.class)
    public Session loginWithGmailCode(String rawEmail, String rawCode, boolean rememberMe, ClientInfo client) {
        String email = ClientInfo.normalizeEmail(rawEmail);
        attempts.checkNotLocked(email);
        UserAccount user = externalAuth.verifyGmailQuickLoginCode(email, rawCode, client);
        attempts.reset(email);
        Issued refresh = refreshTokens.startSession(user.getId(), rememberMe, client);
        audit.record("GMAIL_OTP_LOGIN_SUCCESS", user.getId(), ClientInfo.maskEmail(email), client, true);
        return new Session(accessTokens.issue(user), refresh);
    }

    /** Tham số Argon2 tăng lên theo thời gian -> băm lại hash cũ ngay khi biết mật khẩu gốc (lúc đăng nhập). */
    private void upgradeHashIfNeeded(UserAccount user, String password) {
        if (user.hasPassword() && encoder.upgradeEncoding(user.getPasswordHash())) {
            user.rehash(encoder.encode(password));
            users.save(user);
        }
    }

    // ---------------------------------------------------------------- refresh / logout

    public Session refresh(String rawRefreshToken, ClientInfo client) {
        Issued next = refreshTokens.rotate(rawRefreshToken, client);
        UserAccount user = users.findById(next.token().getUserId()).orElse(null);
        if (user == null || !user.isActive()) {
            refreshTokens.revokeFamily(next.token().getFamilyId(), "USER_DISABLED");
            throw ApiException.unauthorized("INVALID_REFRESH_TOKEN", "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.");
        }
        return new Session(accessTokens.issue(user), next);
    }

    public void logout(String rawRefreshToken, ClientInfo client) {
        RefreshToken t = refreshTokens.revokeByRawToken(rawRefreshToken, "LOGOUT");
        if (t != null) audit.record("LOGOUT", t.getUserId(), null, client, true);
    }

    public void logoutAll(Jwt jwt, ClientInfo client) {
        UserAccount user = requireActiveUser(jwt);
        refreshTokens.revokeAllOfUser(user.getId(), "LOGOUT_ALL");
        audit.record("LOGOUT_ALL", user.getId(), null, client, true);
    }

    // ---------------------------------------------------------------- tài khoản

    public UserAccount me(Jwt jwt) {
        return requireActiveUser(jwt);
    }

    @Transactional
    public void changePassword(Jwt jwt, String currentPassword, String newPassword, ClientInfo client) {
        UserAccount user = requireActiveUser(jwt);
        String key = "change-password:" + user.getId();
        attempts.checkNotLocked(key);

        String next = PasswordPolicy.normalize(newPassword);
        if (user.hasPassword()) {
            String current = PasswordPolicy.normalize(currentPassword == null ? "" : currentPassword);
            if (!encoder.matches(current, user.getPasswordHash())) {
                attempts.recordFailure(key);
                audit.record("PASSWORD_CHANGE_FAILURE", user.getId(), null, client, false);
                throw ApiException.badRequest("INVALID_CURRENT_PASSWORD", "Mật khẩu hiện tại không đúng.", List.of());
            }
            if (next.equals(current)) {
                throw ApiException.badRequest("SAME_PASSWORD", "Mật khẩu mới phải khác mật khẩu hiện tại.", List.of());
            }
        }
        policy.validate(next, user.getEmail());

        attempts.reset(key);
        user.changePassword(encoder.encode(next), clock.instant());
        users.save(user);
        refreshTokens.revokeAllOfUser(user.getId(), "PASSWORD_CHANGED");
        audit.record("PASSWORD_CHANGED", user.getId(), null, client, true);
    }

    public List<RefreshToken> sessions(Jwt jwt) {
        return refreshTokens.activeSessions(requireActiveUser(jwt).getId());
    }

    public void revokeSession(Jwt jwt, UUID familyId, ClientInfo client) {
        UserAccount user = requireActiveUser(jwt);
        if (!refreshTokens.revokeFamilyOfUser(familyId, user.getId(), "SESSION_REVOKED")) {
            throw ApiException.of(HttpStatus.NOT_FOUND, "SESSION_NOT_FOUND", "Không tìm thấy phiên đăng nhập.");
        }
        audit.record("SESSION_REVOKED", user.getId(), null, client, true);
    }

    private UserAccount requireActiveUser(Jwt jwt) {
        UUID id;
        try {
            id = UUID.fromString(jwt.getSubject());
        } catch (IllegalArgumentException | NullPointerException e) {
            throw ApiException.unauthorized("INVALID_TOKEN", "Phiên đăng nhập không hợp lệ.");
        }
        UserAccount user = users.findById(id).orElse(null);
        if (user == null || !user.isActive()) {
            throw ApiException.unauthorized("INVALID_TOKEN", "Phiên đăng nhập không hợp lệ.");
        }
        Instant issuedAt = jwt.getIssuedAt();
        if (issuedAt == null || issuedAt.isBefore(user.getPasswordChangedAt().truncatedTo(ChronoUnit.SECONDS))
                || (user.getAuthzChangedAt() != null
                    && issuedAt.isBefore(user.getAuthzChangedAt().truncatedTo(ChronoUnit.SECONDS)))) {
            throw ApiException.unauthorized("TOKEN_REVOKED", "Phiên đăng nhập đã hết hiệu lực. Vui lòng đăng nhập lại.");
        }
        return user;
    }
}
