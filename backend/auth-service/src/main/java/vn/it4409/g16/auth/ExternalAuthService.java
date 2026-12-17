package vn.it4409.g16.auth;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimNames;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.util.HtmlUtils;
import vn.it4409.g16.auth.audit.AuditService;
import vn.it4409.g16.auth.config.AuthProperties;
import vn.it4409.g16.auth.security.ClientInfo;
import vn.it4409.g16.auth.user.UserAccount;
import vn.it4409.g16.auth.user.UserRepository;
import vn.it4409.g16.auth.web.ApiException;

/**
 * Dịch vụ tích hợp Gmail bên ngoài cho Auth Service (gom chung tại một file giống AuthDtos / AdminService):
 * 1) Gửi và xác minh mã OTP 6 chữ số qua Gmail SMTP (STARTTLS cổng 587).
 * 2) Xác thực chữ ký RS256 của Google ID Token qua JWKS chính thức của Google OIDC.
 */
@Service
public class ExternalAuthService {

    private static final Logger log = LoggerFactory.getLogger(ExternalAuthService.class);

    public record GoogleUser(String sub, String email, boolean emailVerified, String name) {}

    public interface MailGateway {
        void sendVerificationEmail(String toEmail, String code, String verifyLink, Duration ttl);

        default void sendGoogleWelcomeEmail(String toEmail) {}

        default boolean isSmtpConfigured() { return false; }
    }

    public interface GoogleVerifier {
        GoogleUser verify(String idToken);
    }

    private final SecureRandom random = new SecureRandom();
    private final UserRepository users;
    private final MailGateway mailGateway;
    private final GoogleVerifier googleVerifier;
    private final AuthProperties props;
    private final AuditService audit;
    private final Clock clock;
    private final AtomicBoolean requireVerification;

    public ExternalAuthService(UserRepository users, MailGateway mailGateway, GoogleVerifier googleVerifier,
                               AuthProperties props, AuditService audit, Clock clock) {
        this.users = users;
        this.mailGateway = mailGateway;
        this.googleVerifier = googleVerifier;
        this.props = props;
        this.audit = audit;
        this.clock = clock;
        this.requireVerification = new AtomicBoolean(props.requireEmailVerification());
    }

    public boolean isVerificationRequired() {
        return requireVerification.get();
    }

    public void setVerificationRequired(boolean required) {
        this.requireVerification.set(required);
    }

    public GoogleUser verifyGoogleToken(String credential) {
        return googleVerifier.verify(credential);
    }

    public boolean isSmtpConfigured() {
        return mailGateway.isSmtpConfigured();
    }

    /**
     * Gửi mã OTP 6 chữ số để Đăng nhập / Đăng ký nhanh bằng Gmail (không cần mật khẩu).
     * Nếu địa chỉ Gmail chưa có tài khoản, tự khởi tạo tài khoản CUSTOMER (password_hash = NULL) để gắn mã OTP.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public void sendGmailQuickLoginCode(String rawEmail, ClientInfo client) {
        String email = ClientInfo.normalizeEmail(rawEmail);
        UserAccount user = users.findByEmail(email).orElse(null);
        if (user == null) {
            user = users.saveAndFlush(UserAccount.newCustomer(email, null, clock.instant()));
            audit.record("REGISTER_GMAIL_OTP", user.getId(), ClientInfo.maskEmail(email), client, true);
        } else if (!user.isActive()) {
            audit.record("GMAIL_OTP_SEND_BLOCKED", user.getId(), ClientInfo.maskEmail(email), client, false);
            return;
        }

        Instant now = clock.instant();
        Duration cooldown = props.verification().resendCooldown();
        Instant lastSent = user.getVerificationSentAt();
        if (lastSent != null && Duration.between(lastSent, now).compareTo(cooldown) < 0) {
            long retrySeconds = Math.max(1, cooldown.minus(Duration.between(lastSent, now)).toSeconds());
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RESEND_TOO_SOON",
                    "Mã xác nhận vừa được gửi. Vui lòng kiểm tra Gmail (hoặc Terminal auth-service) hay thử lại sau "
                            + retrySeconds + " giây.",
                    null, retrySeconds);
        }

        IssuedCode issued = assignNewCode(user);
        try {
            mailGateway.sendVerificationEmail(user.getEmail(), issued.rawCode(), issued.verifyLink(),
                    props.verification().codeTtl());
            audit.record("GMAIL_OTP_SENT", user.getId(), ClientInfo.maskEmail(email), client, true);
        } catch (MailException ex) {
            log.error("Không gửi được mã đăng nhập Gmail cho {}: {}", ClientInfo.maskEmail(email), ex.getMessage());
            audit.record("GMAIL_OTP_SEND_FAILED", user.getId(), ClientInfo.maskEmail(email), client, false);
            throw ApiException.of(HttpStatus.SERVICE_UNAVAILABLE, "MAIL_DELIVERY_FAILED",
                    "Không thể gửi email tới Gmail lúc này. Vui lòng kiểm tra cấu hình MAIL_USERNAME/MAIL_PASSWORD.");
        }
    }

    /**
     * Kiểm tra mã OTP 6 chữ số của luồng Đăng nhập / Đăng ký nhanh bằng Gmail và trả về UserAccount đã xác thực.
     */
    @Transactional(noRollbackFor = ApiException.class)
    public UserAccount verifyGmailQuickLoginCode(String rawEmail, String rawCode, ClientInfo client) {
        String email = ClientInfo.normalizeEmail(rawEmail);
        String code = rawCode == null ? "" : rawCode.trim();

        UserAccount user = users.findByEmail(email).orElse(null);
        if (user == null || !user.isActive()) {
            audit.record("GMAIL_OTP_LOGIN_FAILURE", user == null ? null : user.getId(),
                    ClientInfo.maskEmail(email), client, false);
            throw ApiException.unauthorized("INVALID_VERIFICATION_CODE",
                    "Mã xác nhận Gmail không đúng hoặc đã hết hạn.");
        }

        Instant now = clock.instant();
        int maxAttempts = Math.max(1, props.verification().maxAttempts());
        if (!user.hasActiveVerificationCode(now, maxAttempts)) {
            user.clearVerificationCode();
            users.saveAndFlush(user);
            audit.record("GMAIL_OTP_LOGIN_FAILURE", user.getId(), ClientInfo.maskEmail(email), client, false);
            throw ApiException.unauthorized("INVALID_VERIFICATION_CODE",
                    "Mã xác nhận đã hết hạn hoặc nhập sai quá 5 lần. Vui lòng bấm gửi mã mới.");
        }

        String candidateHash = sha256Hex(user.getId(), code);
        boolean matched = MessageDigest.isEqual(
                candidateHash.getBytes(StandardCharsets.UTF_8),
                user.getVerificationCodeHash().getBytes(StandardCharsets.UTF_8));

        if (!matched) {
            user.recordFailedVerificationAttempt(maxAttempts);
            users.saveAndFlush(user);
            audit.record("GMAIL_OTP_LOGIN_FAILURE", user.getId(), ClientInfo.maskEmail(email), client, false);
            throw ApiException.unauthorized("INVALID_VERIFICATION_CODE",
                    "Mã xác nhận không đúng. Vui lòng kiểm tra lại mã 6 chữ số.");
        }

        user.markEmailVerified(now);
        UserAccount saved = users.saveAndFlush(user);
        audit.record("GMAIL_OTP_VERIFIED", saved.getId(), ClientInfo.maskEmail(email), client, true);
        return saved;
    }

    public void sendGoogleWelcomeNotice(String email) {
        try {
            mailGateway.sendGoogleWelcomeEmail(email);
        } catch (MailException ex) {
            log.warn("Không gửi được email chào mừng Google cho {}: {}", ClientInfo.maskEmail(email), ex.getMessage());
        }
    }

    // ---------------------------------------------------------------- Xác thực email OTP 6 chữ số

    @Transactional
    public void issueOnRegister(UserAccount user, ClientInfo client) {
        if (user.isEmailVerified()) return;
        IssuedCode issued = assignNewCode(user);
        try {
            mailGateway.sendVerificationEmail(user.getEmail(), issued.rawCode(), issued.verifyLink(),
                    props.verification().codeTtl());
            audit.record("VERIFICATION_EMAIL_SENT", user.getId(), ClientInfo.maskEmail(user.getEmail()), client, true);
        } catch (MailException ex) {
            log.error("Không gửi được email xác nhận lúc đăng ký cho {}: {}",
                    ClientInfo.maskEmail(user.getEmail()), ex.getMessage());
            audit.record("VERIFICATION_EMAIL_FAILED", user.getId(), ClientInfo.maskEmail(user.getEmail()), client, false);
        }
    }

    @Transactional
    public void ensureActiveCodeOnUnverifiedLogin(UserAccount user, ClientInfo client) {
        int maxAttempts = Math.max(1, props.verification().maxAttempts());
        if (user.hasActiveVerificationCode(clock.instant(), maxAttempts)) {
            return;
        }
        issueOnRegister(user, client);
    }

    @Transactional(noRollbackFor = ApiException.class)
    public void resend(String rawEmail, ClientInfo client) {
        String email = ClientInfo.normalizeEmail(rawEmail);
        UserAccount user = users.findByEmail(email).orElse(null);
        if (user == null || !user.isActive() || user.isEmailVerified()) {
            audit.record("VERIFICATION_RESEND_IGNORED", user == null ? null : user.getId(),
                    ClientInfo.maskEmail(email), client, false);
            return;
        }

        Instant now = clock.instant();
        Duration cooldown = props.verification().resendCooldown();
        Instant lastSent = user.getVerificationSentAt();
        if (lastSent != null && Duration.between(lastSent, now).compareTo(cooldown) < 0) {
            long retrySeconds = Math.max(1, cooldown.minus(Duration.between(lastSent, now)).toSeconds());
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RESEND_TOO_SOON",
                    "Bạn vừa yêu cầu gửi mã xác nhận. Vui lòng kiểm tra hộp thư Gmail hoặc thử lại sau "
                            + retrySeconds + " giây.",
                    null, retrySeconds);
        }

        IssuedCode issued = assignNewCode(user);
        try {
            mailGateway.sendVerificationEmail(user.getEmail(), issued.rawCode(), issued.verifyLink(),
                    props.verification().codeTtl());
            audit.record("VERIFICATION_EMAIL_RESENT", user.getId(), ClientInfo.maskEmail(email), client, true);
        } catch (MailException ex) {
            log.error("Không gửi lại được email xác nhận cho {}: {}", ClientInfo.maskEmail(email), ex.getMessage());
            audit.record("VERIFICATION_EMAIL_FAILED", user.getId(), ClientInfo.maskEmail(email), client, false);
            throw ApiException.of(HttpStatus.SERVICE_UNAVAILABLE, "MAIL_DELIVERY_FAILED",
                    "Không thể gửi email xác nhận lúc này. Vui lòng kiểm tra cấu hình Gmail SMTP hoặc thử lại sau.");
        }
    }

    @Transactional(noRollbackFor = ApiException.class)
    public void verifyEmail(String rawEmail, String rawCode, ClientInfo client) {
        String email = ClientInfo.normalizeEmail(rawEmail);
        String code = rawCode == null ? "" : rawCode.trim();

        UserAccount user = users.findByEmail(email).orElse(null);
        if (user == null || !user.isActive()) {
            audit.record("EMAIL_VERIFY_FAILURE", user == null ? null : user.getId(),
                    ClientInfo.maskEmail(email), client, false);
            throw ApiException.badRequest("INVALID_VERIFICATION_CODE",
                    "Mã xác nhận không đúng hoặc đã hết hạn.", List.of());
        }
        if (user.isEmailVerified()) {
            return;
        }

        Instant now = clock.instant();
        int maxAttempts = Math.max(1, props.verification().maxAttempts());
        if (!user.hasActiveVerificationCode(now, maxAttempts)) {
            user.clearVerificationCode();
            users.saveAndFlush(user);
            audit.record("EMAIL_VERIFY_FAILURE", user.getId(), ClientInfo.maskEmail(email), client, false);
            throw ApiException.badRequest("INVALID_VERIFICATION_CODE",
                    "Mã xác nhận đã hết hạn hoặc vượt quá số lần thử. Vui lòng bấm gửi lại mã mới.", List.of());
        }

        String candidateHash = sha256Hex(user.getId(), code);
        boolean matched = MessageDigest.isEqual(
                candidateHash.getBytes(StandardCharsets.UTF_8),
                user.getVerificationCodeHash().getBytes(StandardCharsets.UTF_8));

        if (!matched) {
            user.recordFailedVerificationAttempt(maxAttempts);
            users.saveAndFlush(user);
            audit.record("EMAIL_VERIFY_FAILURE", user.getId(), ClientInfo.maskEmail(email), client, false);
            throw ApiException.badRequest("INVALID_VERIFICATION_CODE",
                    "Mã xác nhận không đúng. Vui lòng kiểm tra lại hộp thư Gmail của bạn.", List.of());
        }

        user.markEmailVerified(now);
        users.save(user);
        audit.record("EMAIL_VERIFIED", user.getId(), ClientInfo.maskEmail(email), client, true);
    }

    private record IssuedCode(String rawCode, String verifyLink) {}

    private IssuedCode assignNewCode(UserAccount user) {
        Instant now = clock.instant();
        String code = String.format("%06d", random.nextInt(1_000_000));
        String hash = sha256Hex(user.getId(), code);
        user.issueVerificationCode(hash, now, now.plus(props.verification().codeTtl()));
        users.saveAndFlush(user);
        return new IssuedCode(code, buildVerifyLink(user.getEmail(), code));
    }

    private String buildVerifyLink(String email, String code) {
        String base = StringUtils.hasText(props.frontendUrl()) ? props.frontendUrl().trim() : "http://localhost:5173";
        if (base.endsWith("/")) base = base.substring(0, base.length() - 1);
        return base + "/login?verify=1&email="
                + URLEncoder.encode(email, StandardCharsets.UTF_8)
                + "&code=" + URLEncoder.encode(code, StandardCharsets.UTF_8);
    }

    static String sha256Hex(UUID userId, String code) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest((userId + ":" + code).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    // ---------------------------------------------------------------- Gmail SMTP Gateway

    @Component
    public static class SmtpMailGateway implements MailGateway {
        private final ObjectProvider<JavaMailSender> mailSenderProvider;
        private final Environment env;
        private final AuthProperties props;

        public SmtpMailGateway(ObjectProvider<JavaMailSender> mailSenderProvider,
                               Environment env, AuthProperties props) {
            this.mailSenderProvider = mailSenderProvider;
            this.env = env;
            this.props = props;
        }

        @Override
        public boolean isSmtpConfigured() {
            return StringUtils.hasText(env.getProperty("spring.mail.username"))
                    && StringUtils.hasText(env.getProperty("spring.mail.password"))
                    && mailSenderProvider.getIfAvailable() != null;
        }

        @Override
        public void sendVerificationEmail(String toEmail, String code, String verifyLink, Duration ttl) {
            long minutes = Math.max(1, ttl.toMinutes());
            JavaMailSender sender = mailSenderProvider.getIfAvailable();
            boolean smtpReady = isSmtpConfigured();

            if (!smtpReady || sender == null) {
                log.info("[DEV-MAIL] Chưa cấu hình Gmail SMTP (MAIL_USERNAME/MAIL_PASSWORD). "
                                + "Mã xác nhận cho {} là: {} (hiệu lực {} phút) | Link: {}",
                        ClientInfo.maskEmail(toEmail), code, minutes, verifyLink);
                return;
            }

            String from = StringUtils.hasText(props.verification().fromAddress())
                    ? props.verification().fromAddress()
                    : env.getProperty("spring.mail.username");
            String safeLink = HtmlUtils.htmlEscape(verifyLink, StandardCharsets.UTF_8.name());
            String safeCode = HtmlUtils.htmlEscape(code, StandardCharsets.UTF_8.name());

            String textBody = "Mã xác nhận tài khoản G16-Mart của bạn là: " + code
                    + " (hiệu lực " + minutes + " phút).\nLiên kết xác nhận nhanh: " + verifyLink;
            String htmlBody = """
                    <div style="font-family:Inter,Segoe UI,Arial,sans-serif;max-width:520px;margin:0 auto;padding:24px;border:1px solid #e2e8f0;border-radius:12px;color:#0f172a">
                      <div style="font-weight:800;font-size:20px;color:#4f46e5;margin-bottom:16px">G16-Mart</div>
                      <h2 style="font-size:18px;margin:0 0 12px">Xác nhận địa chỉ email của bạn</h2>
                      <p style="font-size:14px;line-height:1.6;color:#334155;margin:0 0 16px">Nhập mã xác nhận 6 chữ số dưới đây trên trang G16-Mart:</p>
                      <div style="background:#eef2ff;border:1px solid #c7d2fe;border-radius:10px;padding:16px;text-align:center;font-family:monospace;font-size:28px;font-weight:700;letter-spacing:6px;color:#312e81;margin-bottom:18px">%s</div>
                      <p style="margin:0 0 20px"><a href="%s" style="display:inline-block;background:#4f46e5;color:#ffffff;text-decoration:none;font-weight:600;font-size:14px;padding:12px 20px;border-radius:8px">Xác nhận tài khoản (%d phút)</a></p>
                      <p style="font-size:12px;color:#64748b;margin:0">Không chia sẻ mã này cho bất kỳ ai.</p>
                    </div>
                    """.formatted(safeCode, safeLink, minutes);

            try {
                MimeMessage message = sender.createMimeMessage();
                MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
                helper.setFrom(from);
                helper.setTo(toEmail);
                helper.setSubject("[G16-Mart] Mã xác nhận tài khoản: " + code);
                helper.setText(textBody, htmlBody);
                sender.send(message);
                log.info("Đã gửi email xác nhận đăng ký tới {}", ClientInfo.maskEmail(toEmail));
            } catch (MessagingException e) {
                throw new MailSendException("Không tạo được nội dung email xác nhận", e);
            }
        }

        @Override
        public void sendGoogleWelcomeEmail(String toEmail) {
            JavaMailSender sender = mailSenderProvider.getIfAvailable();
            boolean smtpReady = StringUtils.hasText(env.getProperty("spring.mail.username"))
                    && StringUtils.hasText(env.getProperty("spring.mail.password"));
            if (!smtpReady || sender == null) {
                log.info("[DEV-MAIL] Đã xác nhận liên kết tài khoản Google cho {}", ClientInfo.maskEmail(toEmail));
                return;
            }
            String from = StringUtils.hasText(props.verification().fromAddress())
                    ? props.verification().fromAddress()
                    : env.getProperty("spring.mail.username");
            try {
                MimeMessage message = sender.createMimeMessage();
                MimeMessageHelper helper = new MimeMessageHelper(message, false, StandardCharsets.UTF_8.name());
                helper.setFrom(from);
                helper.setTo(toEmail);
                helper.setSubject("[G16-Mart] Xác nhận đăng ký tài khoản bằng Google thành công");
                helper.setText("Xin chào,\n\nTài khoản G16-Mart của bạn đã được tạo và xác thực thành công qua Google (" + toEmail + ").\nChúc bạn mua sắm vui vẻ tại G16-Mart!");
                sender.send(message);
            } catch (MessagingException e) {
                throw new MailSendException("Không tạo được email chào mừng Google", e);
            }
        }
    }

    // ---------------------------------------------------------------- Google OIDC JWKS Verifier

    @Component
    public static class NimbusGoogleVerifier implements GoogleVerifier {
        private static final Set<String> ALLOWED_ISSUERS = Set.of(
                "https://accounts.google.com",
                "accounts.google.com"
        );

        private final AuthProperties props;
        private final Clock clock;
        private final Supplier<NimbusJwtDecoder> rawDecoderFactory;
        private volatile JwtDecoder cachedDecoder;

        @Autowired
        public NimbusGoogleVerifier(AuthProperties props, Clock clock) {
            this(props, clock, () -> NimbusJwtDecoder.withJwkSetUri(props.google().jwkSetUri())
                    .jwsAlgorithm(SignatureAlgorithm.RS256)
                    .build());
        }

        public NimbusGoogleVerifier(AuthProperties props, Clock clock,
                                    Supplier<NimbusJwtDecoder> rawDecoderFactory) {
            this.props = props;
            this.clock = clock;
            this.rawDecoderFactory = rawDecoderFactory;
        }

        @Override
        public GoogleUser verify(String idToken) {
            String clientId = props.google() == null ? null : props.google().clientId();
            if (!StringUtils.hasText(clientId)) {
                throw ApiException.of(HttpStatus.SERVICE_UNAVAILABLE, "GOOGLE_AUTH_NOT_CONFIGURED",
                        "Đăng nhập bằng Google chưa được bật trên máy chủ (chưa cấu hình GOOGLE_CLIENT_ID).");
            }
            if (!StringUtils.hasText(idToken)) {
                throw ApiException.badRequest("INVALID_GOOGLE_TOKEN", "Thiếu thông tin xác thực từ Google.", List.of());
            }

            Jwt jwt;
            try {
                jwt = decoder(clientId.trim()).decode(idToken.trim());
            } catch (JwtException e) {
                throw ApiException.unauthorized("INVALID_GOOGLE_TOKEN",
                        "Phiên xác thực Google không hợp lệ hoặc đã hết hạn. Vui lòng thử lại.");
            }

            String sub = jwt.getSubject();
            String email = jwt.getClaimAsString("email");
            Object verifiedClaim = jwt.getClaims().get("email_verified");
            boolean emailVerified = Boolean.TRUE.equals(verifiedClaim)
                    || "true".equalsIgnoreCase(String.valueOf(verifiedClaim));

            if (!StringUtils.hasText(sub) || sub.length() > 64 || !StringUtils.hasText(email) || !email.contains("@")) {
                throw ApiException.unauthorized("INVALID_GOOGLE_TOKEN",
                        "Không đọc được định danh email hợp lệ từ tài khoản Google.");
            }
            if (!emailVerified) {
                throw ApiException.unauthorized("GOOGLE_EMAIL_UNVERIFIED",
                        "Địa chỉ email trên tài khoản Google này chưa được xác minh.");
            }
            return new GoogleUser(sub.trim(), email.trim(), true, jwt.getClaimAsString("name"));
        }

        private JwtDecoder decoder(String expectedClientId) {
            JwtDecoder existing = this.cachedDecoder;
            if (existing != null) return existing;
            synchronized (this) {
                if (this.cachedDecoder == null) {
                    NimbusJwtDecoder nimbus = rawDecoderFactory.get();
                    JwtTimestampValidator ts = new JwtTimestampValidator(Duration.ofSeconds(30));
                    ts.setClock(clock);
                    OAuth2TokenValidator<Jwt> iss = jwt -> {
                        String issuer = jwt.getClaimAsString(JwtClaimNames.ISS);
                        return issuer != null && ALLOWED_ISSUERS.contains(issuer)
                                ? OAuth2TokenValidatorResult.success()
                                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Bad iss", null));
                    };
                    OAuth2TokenValidator<Jwt> aud = new JwtClaimValidator<List<String>>(
                            JwtClaimNames.AUD, list -> list != null && list.contains(expectedClientId));
                    nimbus.setJwtValidator(new DelegatingOAuth2TokenValidator<>(ts, iss, aud));
                    this.cachedDecoder = nimbus;
                }
                return this.cachedDecoder;
            }
        }
    }
}
