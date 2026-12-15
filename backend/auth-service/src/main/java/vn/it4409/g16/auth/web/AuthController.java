package vn.it4409.g16.auth.web;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import vn.it4409.g16.auth.AuthService;
import vn.it4409.g16.auth.AuthService.Session;
import vn.it4409.g16.auth.ExternalAuthService;
import vn.it4409.g16.auth.config.AuthProperties;
import vn.it4409.g16.auth.rbac.Role;
import vn.it4409.g16.auth.rbac.RoleRepository;
import vn.it4409.g16.auth.security.ClientInfo;
import vn.it4409.g16.auth.security.RateLimiter;
import vn.it4409.g16.auth.token.RefreshToken;
import vn.it4409.g16.auth.token.RefreshTokenService;
import vn.it4409.g16.auth.user.UserAccount;
import vn.it4409.g16.auth.web.AuthDtos.AuthProvidersResponse;
import vn.it4409.g16.auth.web.AuthDtos.ChangePasswordRequest;
import vn.it4409.g16.auth.web.AuthDtos.ErrorResponse;
import vn.it4409.g16.auth.web.AuthDtos.GmailCodeLoginRequest;
import vn.it4409.g16.auth.web.AuthDtos.GmailCodeSendRequest;
import vn.it4409.g16.auth.web.AuthDtos.GoogleLoginRequest;
import vn.it4409.g16.auth.web.AuthDtos.LoginRequest;
import vn.it4409.g16.auth.web.AuthDtos.MeResponse;
import vn.it4409.g16.auth.web.AuthDtos.MessageResponse;
import vn.it4409.g16.auth.web.AuthDtos.RegisterRequest;
import vn.it4409.g16.auth.web.AuthDtos.ResendVerificationRequest;
import vn.it4409.g16.auth.web.AuthDtos.SessionResponse;
import vn.it4409.g16.auth.web.AuthDtos.TokenResponse;
import vn.it4409.g16.auth.web.AuthDtos.VerifyEmailRequest;

@RestController
@RequestMapping(path = "/api/auth", produces = MediaType.APPLICATION_JSON_VALUE)
public class AuthController {

    public static final String REFRESH_COOKIE = "refresh_token";

    private final AuthService auth;
    private final ExternalAuthService externalAuth;
    private final RefreshTokenService refreshTokens;
    private final RateLimiter rateLimiter;
    private final AuthProperties props;
    private final Clock clock;
    private final RoleRepository roles;

    public AuthController(AuthService auth, ExternalAuthService externalAuth,
                          RefreshTokenService refreshTokens, RateLimiter rateLimiter,
                          AuthProperties props, Clock clock, RoleRepository roles) {
        this.auth = auth;
        this.externalAuth = externalAuth;
        this.refreshTokens = refreshTokens;
        this.rateLimiter = rateLimiter;
        this.props = props;
        this.clock = clock;
        this.roles = roles;
    }

    @PostMapping(path = "/register", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<MessageResponse> register(@Valid @RequestBody RegisterRequest body, HttpServletRequest req) {
        ClientInfo client = ClientInfo.from(req);
        rateLimiter.check("register", client.ip(), props.rateLimit().registerPerHour(), Duration.ofHours(1));
        auth.register(body.email(), body.password(), client);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(new MessageResponse(
                "Nếu email hợp lệ và chưa được sử dụng, tài khoản đã được tạo và mã xác nhận 6 chữ số đã được gửi tới email của bạn."));
    }

    @PostMapping(path = "/verify-email", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<MessageResponse> verifyEmail(@Valid @RequestBody VerifyEmailRequest body,
                                                       HttpServletRequest req) {
        ClientInfo client = ClientInfo.from(req);
        rateLimiter.check("verify", client.ip(), props.rateLimit().verifyPerMinute(), Duration.ofMinutes(1));
        externalAuth.verifyEmail(body.email(), body.code(), client);
        return ResponseEntity.ok(new MessageResponse(
                "Xác nhận email thành công. Bạn có thể đăng nhập ngay bây giờ."));
    }

    @PostMapping(path = "/resend-verification", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<MessageResponse> resendVerification(@Valid @RequestBody ResendVerificationRequest body,
                                                              HttpServletRequest req) {
        ClientInfo client = ClientInfo.from(req);
        rateLimiter.check("resend-verify", client.ip(), props.rateLimit().verifyPerMinute(), Duration.ofMinutes(1));
        externalAuth.resend(body.email(), client);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(new MessageResponse(
                "Nếu tài khoản tồn tại và chưa xác thực, mã xác nhận mới đã được gửi tới hộp thư của bạn."));
    }

    @PostMapping(path = "/login", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<TokenResponse> login(@Valid @RequestBody LoginRequest body, HttpServletRequest req) {
        ClientInfo client = ClientInfo.from(req);
        rateLimiter.check("login", client.ip(), props.rateLimit().loginPerMinute(), Duration.ofMinutes(1));
        return withSession(auth.login(body.email(), body.password(), body.rememberMe(), client));
    }

    @GetMapping("/providers")
    public AuthProvidersResponse providers() {
        String cid = props.google() == null || props.google().clientId() == null
                ? ""
                : props.google().clientId().trim();
        return new AuthProvidersResponse(cid, externalAuth.isSmtpConfigured());
    }

    @PostMapping(path = "/gmail/send-code", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<MessageResponse> sendGmailCode(@Valid @RequestBody GmailCodeSendRequest body,
                                                         HttpServletRequest req) {
        ClientInfo client = ClientInfo.from(req);
        rateLimiter.check("verify", client.ip(), props.rateLimit().verifyPerMinute(), Duration.ofMinutes(1));
        externalAuth.sendGmailQuickLoginCode(body.email(), client);
        String msg = externalAuth.isSmtpConfigured()
                ? "Mã xác nhận 6 chữ số đã được gửi tới hộp thư Gmail của bạn (hiệu lực 15 phút)."
                : "Đã tạo mã xác nhận 6 chữ số! (Chế độ chạy thử cục bộ chưa điền mật khẩu ứng dụng SMTP: xem mã ở dòng [DEV-MAIL] trong cửa sổ Terminal auth-service).";
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(new MessageResponse(msg));
    }

    @PostMapping(path = "/gmail/verify-code", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<TokenResponse> loginWithGmailCode(@Valid @RequestBody GmailCodeLoginRequest body,
                                                            HttpServletRequest req) {
        ClientInfo client = ClientInfo.from(req);
        rateLimiter.check("login", client.ip(), props.rateLimit().loginPerMinute(), Duration.ofMinutes(1));
        return withSession(auth.loginWithGmailCode(body.email(), body.code(), body.rememberMe(), client));
    }

    @PostMapping(path = "/google", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<TokenResponse> loginWithGoogle(@Valid @RequestBody GoogleLoginRequest body,
                                                         HttpServletRequest req) {
        ClientInfo client = ClientInfo.from(req);
        rateLimiter.check("login", client.ip(), props.rateLimit().loginPerMinute(), Duration.ofMinutes(1));
        return withSession(auth.loginWithGoogle(body.credential(), body.rememberMe(), client));
    }

    @PostMapping("/refresh")
    public ResponseEntity<?> refresh(@CookieValue(name = REFRESH_COOKIE, required = false) String cookie,
                                     HttpServletRequest req) {
        ClientInfo client = ClientInfo.from(req);
        rateLimiter.check("refresh", client.ip(), props.rateLimit().refreshPerMinute(), Duration.ofMinutes(1));
        try {
            return withSession(auth.refresh(cookie, client));
        } catch (ApiException e) {
            if (e.status() == HttpStatus.UNAUTHORIZED) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .header(HttpHeaders.SET_COOKIE, clearCookie().toString())
                        .body(new ErrorResponse(e.code(), e.getMessage(), e.details()));
            }
            throw e;
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@CookieValue(name = REFRESH_COOKIE, required = false) String cookie,
                                       HttpServletRequest req) {
        auth.logout(cookie, ClientInfo.from(req));
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, clearCookie().toString()).build();
    }

    @PostMapping("/logout-all")
    public ResponseEntity<Void> logoutAll(@AuthenticationPrincipal Jwt jwt, HttpServletRequest req) {
        auth.logoutAll(jwt, ClientInfo.from(req));
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, clearCookie().toString()).build();
    }

    @GetMapping("/me")
    public MeResponse me(@AuthenticationPrincipal Jwt jwt) {
        UserAccount u = auth.me(jwt);
        List<String> perms = roles.findById(u.getRole()).map(Role::sortedPermissions).orElse(List.of());
        return new MeResponse(u.getId(), u.getEmail(), u.getRole(), perms,
                u.isEmailVerified(), u.hasPassword(), u.isGoogleLinked(),
                u.getCreatedAt(), u.getPasswordChangedAt());
    }

    @PostMapping(path = "/change-password", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Void> changePassword(@AuthenticationPrincipal Jwt jwt,
                                               @Valid @RequestBody ChangePasswordRequest body,
                                               HttpServletRequest req) {
        auth.changePassword(jwt, body.currentPassword(), body.newPassword(), ClientInfo.from(req));
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, clearCookie().toString()).build();
    }

    @GetMapping("/sessions")
    public List<SessionResponse> sessions(@AuthenticationPrincipal Jwt jwt,
                                          @CookieValue(name = REFRESH_COOKIE, required = false) String cookie) {
        UUID currentFamily = refreshTokens.familyOf(cookie);
        return auth.sessions(jwt).stream()
                .map(t -> toResponse(t, Objects.equals(t.getFamilyId(), currentFamily)))
                .toList();
    }

    @DeleteMapping("/sessions/{id}")
    public ResponseEntity<Void> revokeSession(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
                                              HttpServletRequest req) {
        auth.revokeSession(jwt, id, ClientInfo.from(req));
        return ResponseEntity.noContent().build();
    }

    private ResponseEntity<TokenResponse> withSession(Session s) {
        RefreshToken t = s.refresh().token();
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, refreshCookie(s.refresh().rawToken(), t).toString())
                .body(TokenResponse.bearer(s.accessToken().value(), s.accessToken().expiresInSeconds()));
    }

    private ResponseCookie refreshCookie(String raw, RefreshToken t) {
        ResponseCookie.ResponseCookieBuilder b = ResponseCookie.from(REFRESH_COOKIE, raw)
                .httpOnly(true)
                .secure(props.cookie().secure())
                .sameSite("Strict")
                .path(props.cookie().path());
        if (t.isRememberMe()) {
            b.maxAge(Duration.between(Instant.now(clock), t.getExpiresAt()));
        }
        return b.build();
    }

    private ResponseCookie clearCookie() {
        return ResponseCookie.from(REFRESH_COOKIE, "")
                .httpOnly(true)
                .secure(props.cookie().secure())
                .sameSite("Strict")
                .path(props.cookie().path())
                .maxAge(0)
                .build();
    }

    private static SessionResponse toResponse(RefreshToken t, boolean current) {
        return new SessionResponse(t.getFamilyId(), current, t.getSessionStartedAt(), t.getCreatedAt(),
                t.getExpiresAt(), t.getCreatedIp(), t.getUserAgent(), t.isRememberMe());
    }

    /** Công bố PUBLIC key (toPublicJWK) để các service khác tự kiểm chữ ký JWT RS256. */
    @RestController
    public static class JwksEndpoint {
        private final Map<String, Object> jwks;

        public JwksEndpoint(RSAKey rsaKey) {
            this.jwks = new JWKSet(rsaKey.toPublicJWK()).toJSONObject();
        }

        @GetMapping("/.well-known/jwks.json")
        public ResponseEntity<Map<String, Object>> jwks() {
            return ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ofMinutes(5)).cachePublic()).body(jwks);
        }
    }
}
