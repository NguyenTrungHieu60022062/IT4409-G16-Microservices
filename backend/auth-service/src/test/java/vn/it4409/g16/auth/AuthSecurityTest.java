package vn.it4409.g16.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import vn.it4409.g16.auth.ExternalAuthService.GoogleVerifier;
import vn.it4409.g16.auth.ExternalAuthService.MailGateway;
import vn.it4409.g16.auth.ExternalAuthService.NimbusGoogleVerifier;
import vn.it4409.g16.auth.audit.AuditRepository;
import vn.it4409.g16.auth.config.AuthProperties;
import vn.it4409.g16.auth.security.ClientInfo;
import vn.it4409.g16.auth.security.RateLimiter;
import vn.it4409.g16.auth.web.ApiException;

/**
 * Mỗi test là một "bài tự tấn công" trong kế hoạch: ta đóng vai kẻ tấn công và khẳng định hệ thống
 * chặn được. Chạy: ./mvnw test
 */
@SpringBootTest(properties = {
        "auth.require-email-verification=false",
        "auth.google.client-id=test-google-client-id.apps.googleusercontent.com",
        "auth.rate-limit.verify-per-minute=1000"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthSecurityTest {

    static final String ORIGIN = "http://localhost:5173";
    static final String GOOD_PASSWORD = "ca-phe-sang-thu-hai-2026";
    static final String GOOGLE_CLIENT_ID = "test-google-client-id.apps.googleusercontent.com";
    static final RSAKey GOOGLE_TEST_KEY;
    static final RSAKey ATTACKER_GOOGLE_KEY;

    static {
        try {
            GOOGLE_TEST_KEY = new RSAKeyGenerator(2048).keyID("google-kid-1").generate();
            ATTACKER_GOOGLE_KEY = new RSAKeyGenerator(2048).keyID("evil-kid-1").generate();
        } catch (Exception e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    record SentMail(String email, String code, String verifyLink) {}

    static class RecordingMailSender implements MailGateway {
        private final Map<String, SentMail> outbox = new ConcurrentHashMap<>();

        @Override
        public void sendVerificationEmail(String toEmail, String code, String verifyLink, Duration ttl) {
            outbox.put(ClientInfo.normalizeEmail(toEmail), new SentMail(toEmail, code, verifyLink));
        }

        SentMail lastFor(String email) {
            return outbox.get(ClientInfo.normalizeEmail(email));
        }
    }

    static class MutableClock extends Clock {
        private volatile Instant now = Instant.now();
        public void advance(Duration d) { now = now.plus(d); }
        @Override public Instant instant() { return now; }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
    }

    @TestConfiguration
    static class TestClockConfig {
        @Bean
        @Primary
        MutableClock testClock() {
            return new MutableClock();
        }

        @Bean
        @Primary
        RecordingMailSender testMailSender() {
            return new RecordingMailSender();
        }

        @Bean
        @Primary
        GoogleVerifier testGoogleVerifier(AuthProperties props, Clock clock) {
            return new NimbusGoogleVerifier(props, clock, () -> {
                try {
                    return NimbusJwtDecoder.withPublicKey(GOOGLE_TEST_KEY.toRSAPublicKey())
                            .signatureAlgorithm(SignatureAlgorithm.RS256)
                            .build();
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
        }
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired MutableClock clock;
    @Autowired RSAKey rsaKey;
    @Autowired AuditRepository auditLog;
    @Autowired vn.it4409.g16.auth.token.RefreshTokenService refreshService;
    @Autowired vn.it4409.g16.auth.user.UserRepository userRepo;
    @Autowired ExternalAuthService emailVerification;
    @Autowired RecordingMailSender mailOutbox;
    @Autowired JdbcTemplate jdbc;

    // ------------------------------------------------------------------ helpers

    static String newEmail() {
        return "user-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
    }

    MockHttpServletRequestBuilder jsonPost(String url, Object body) throws Exception {
        return post(url).header("Origin", ORIGIN).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body));
    }

    void register(String email, String password) throws Exception {
        mvc.perform(jsonPost("/api/auth/register", new Reg(email, password))).andExpect(status().isAccepted());
    }

    MvcResult login(String email, String password, boolean remember) throws Exception {
        return mvc.perform(jsonPost("/api/auth/login", new Login(email, password, remember))).andReturn();
    }

    record Reg(String email, String password) {}
    record Login(String email, String password, boolean rememberMe) {}
    record ChangePw(String currentPassword, String newPassword) {}

    String accessToken(MvcResult r) throws Exception {
        return json.readTree(r.getResponse().getContentAsString()).get("accessToken").asText();
    }

    Cookie refreshCookie(MvcResult r) {
        return r.getResponse().getCookie("refresh_token");
    }

    MvcResult refresh(Cookie c) throws Exception {
        return mvc.perform(post("/api/auth/refresh").header("Origin", ORIGIN).cookie(c)).andReturn();
    }

    JsonNode jwtPayload(String token) throws Exception {
        return json.readTree(Base64.getUrlDecoder().decode(token.split("\\.")[1]));
    }

    // ================================================================== tests

    @Nested
    @DisplayName("Đăng ký & mật khẩu")
    class Registration {

        @Test
        @DisplayName("Đăng ký bằng tên tài khoản bất kỳ (không cần @gmail.com) -> đăng nhập ngay được")
        void usernameWithoutAtSymbolCanRegisterAndLoginImmediately() throws Exception {
            String username = "khachhang_" + UUID.randomUUID().toString().substring(0, 8);
            register(username, GOOD_PASSWORD);
            MvcResult res = login(username, GOOD_PASSWORD, false);
            assertThat(res.getResponse().getStatus()).isEqualTo(200);
            mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + accessToken(res)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.email").value(username))
                    .andExpect(jsonPath("$.role").value("CUSTOMER"));
        }

        @Test
        @DisplayName("Đăng ký rồi đăng nhập: nhận access token + cookie HttpOnly/Secure/SameSite=Strict")
        void registerThenLogin() throws Exception {
            String email = newEmail();
            register(email, GOOD_PASSWORD);
            MvcResult r = login(email, GOOD_PASSWORD, false);

            assertThat(r.getResponse().getStatus()).isEqualTo(200);
            String setCookie = r.getResponse().getHeader(HttpHeaders.SET_COOKIE);
            assertThat(setCookie).contains("HttpOnly", "Secure", "SameSite=Strict", "Path=/api/auth");
            assertThat(setCookie).doesNotContain("Max-Age"); // không "ghi nhớ" -> cookie phiên
            assertThat(r.getResponse().getHeader(HttpHeaders.CACHE_CONTROL)).contains("no-store");
        }

        @Test
        @DisplayName("Ghi nhớ đăng nhập -> cookie có Max-Age")
        void rememberMeCookieIsPersistent() throws Exception {
            String email = newEmail();
            register(email, GOOD_PASSWORD);
            assertThat(login(email, GOOD_PASSWORD, true).getResponse().getHeader(HttpHeaders.SET_COOKIE))
                    .contains("Max-Age=");
        }

        @Test
        @DisplayName("Chống dò tài khoản: đăng ký email đã tồn tại trả về y hệt email mới")
        void registerDoesNotRevealExistingEmail() throws Exception {
            String email = newEmail();
            String first = mvc.perform(jsonPost("/api/auth/register", new Reg(email, GOOD_PASSWORD)))
                    .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
            String again = mvc.perform(jsonPost("/api/auth/register", new Reg(email, "mot-mat-khau-khac-hoan-toan")))
                    .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
            assertThat(again).isEqualTo(first);
            // ...và lần đăng ký thứ 2 KHÔNG ghi đè mật khẩu của chủ tài khoản
            assertThat(login(email, GOOD_PASSWORD, false).getResponse().getStatus()).isEqualTo(200);
        }

        @Test
        @DisplayName("Email được chuẩn hoá: hoa/thường và khoảng trắng không tạo tài khoản trùng")
        void emailIsNormalized() throws Exception {
            String email = newEmail();
            register("  " + email.toUpperCase() + " ", GOOD_PASSWORD);
            assertThat(login(email, GOOD_PASSWORD, false).getResponse().getStatus()).isEqualTo(200);
        }

        @Test
        @DisplayName("Mật khẩu yếu bị từ chối: quá ngắn, quá phổ biến, chứa email")
        void weakPasswordsRejected() throws Exception {
            for (String weak : List.of("short", "password123", "12345678", "aaaaaaaaaa")) {
                mvc.perform(jsonPost("/api/auth/register", new Reg(newEmail(), weak)))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value("WEAK_PASSWORD"));
            }
            mvc.perform(jsonPost("/api/auth/register", new Reg("nguyenvana@example.com", "nguyenvana2026")))
                    .andExpect(status().isBadRequest());
        }

        @Test
        @DisplayName("Mật khẩu tiếng Việt có dấu được chấp nhận")
        void unicodePasswordAccepted() throws Exception {
            String email = newEmail();
            register(email, "cà phê sữa đá Hà Nội");
            assertThat(login(email, "cà phê sữa đá Hà Nội", false).getResponse().getStatus()).isEqualTo(200);
        }

        @Test
        @DisplayName("Mass assignment: gửi kèm \"role\":\"ADMIN\" -> 400; token luôn có role CUSTOMER")
        void cannotSelfAssignRole() throws Exception {
            String email = newEmail();
            String body = "{\"email\":\"" + email + "\",\"password\":\"" + GOOD_PASSWORD + "\",\"role\":\"ADMIN\"}";
            mvc.perform(post("/api/auth/register").header("Origin", ORIGIN)
                            .contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));

            register(email, GOOD_PASSWORD);
            JsonNode payload = jwtPayload(accessToken(login(email, GOOD_PASSWORD, false)));
            assertThat(payload.get("roles").toString()).isEqualTo("[\"CUSTOMER\"]");
            assertThat(payload.has("email")).as("không đưa PII vào JWT").isFalse();
        }

        @Test
        @DisplayName("Mật khẩu được lưu bằng Argon2id, không phải plaintext; /me không trả hash")
        void passwordStoredAsArgon2(@Autowired vn.it4409.g16.auth.user.UserRepository users) throws Exception {
            String email = newEmail();
            register(email, GOOD_PASSWORD);
            String hash = users.findByEmail(email).orElseThrow().getPasswordHash();
            assertThat(hash).startsWith("{argon2}$argon2id$v=19$m=19456,t=2,p=1$").doesNotContain(GOOD_PASSWORD);

            String token = accessToken(login(email, GOOD_PASSWORD, false));
            String me = mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            assertThat(me).contains(email).doesNotContain("argon2").doesNotContainIgnoringCase("password\"");
        }
    }

    @Nested
    @DisplayName("Đăng nhập: brute force & dò tài khoản")
    class Login_ {

        @Test
        @DisplayName("Sai email và sai mật khẩu trả về CÙNG một phản hồi")
        void sameErrorForUnknownEmailAndWrongPassword() throws Exception {
            String email = newEmail();
            register(email, GOOD_PASSWORD);
            MvcResult wrongPw = login(email, "sai-mat-khau-roi-nhe", false);
            MvcResult noUser = login(newEmail(), "sai-mat-khau-roi-nhe", false);
            assertThat(wrongPw.getResponse().getStatus()).isEqualTo(401);
            assertThat(noUser.getResponse().getStatus()).isEqualTo(401);
            assertThat(wrongPw.getResponse().getContentAsString()).isEqualTo(noUser.getResponse().getContentAsString());
        }

        @Test
        @DisplayName("Sai 5 lần -> khoá tạm thời, kể cả nhập đúng; hết hạn khoá thì vào lại được")
        void lockoutAfterRepeatedFailures() throws Exception {
            String email = newEmail();
            register(email, GOOD_PASSWORD);
            for (int i = 0; i < 5; i++) login(email, "doan-mo-lan-" + i, false);

            MvcResult locked = login(email, GOOD_PASSWORD, false);
            assertThat(locked.getResponse().getStatus()).isEqualTo(429);
            assertThat(locked.getResponse().getHeader(HttpHeaders.RETRY_AFTER)).isNotBlank();

            clock.advance(Duration.ofSeconds(61));
            assertThat(login(email, GOOD_PASSWORD, false).getResponse().getStatus()).isEqualTo(200);
        }

        @Test
        @DisplayName("Email KHÔNG tồn tại cũng bị khoá như email thật (không lộ qua 429)")
        void lockoutAlsoAppliesToUnknownEmails() throws Exception {
            String ghost = newEmail();
            for (int i = 0; i < 5; i++) login(ghost, "doan-mo-lan-" + i, false);
            assertThat(login(ghost, "doan-mo-lan-6", false).getResponse().getStatus()).isEqualTo(429);
        }

        @Test
        @DisplayName("Rate limit theo IP: vượt ngưỡng -> 429 + Retry-After")
        void rateLimiterBlocksBursts() {
            RateLimiter limiter = new RateLimiter(clock);
            for (int i = 0; i < 3; i++) limiter.check("login", "10.0.0.1", 3, Duration.ofMinutes(1));
            try {
                limiter.check("login", "10.0.0.1", 3, Duration.ofMinutes(1));
                throw new AssertionError("lẽ ra phải bị chặn");
            } catch (ApiException e) {
                assertThat(e.status().value()).isEqualTo(429);
                assertThat(e.retryAfterSeconds()).isPositive();
            }
            limiter.check("login", "10.0.0.2", 3, Duration.ofMinutes(1)); // IP khác không bị ảnh hưởng
        }
    }

    @Nested
    @DisplayName("JWT: giả mạo token")
    class JwtForgery {

        String sub;
        String validToken;

        void setUp() throws Exception {
            String email = newEmail();
            register(email, GOOD_PASSWORD);
            validToken = accessToken(login(email, GOOD_PASSWORD, false));
            sub = jwtPayload(validToken).get("sub").asText();
        }

        JWTClaimsSet claims(String role) {
            Instant now = clock.instant();
            return new JWTClaimsSet.Builder().subject(sub).issuer("g16-auth-service").audience("g16-api")
                    .issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(600)))
                    .claim("roles", List.of(role)).build();
        }

        int callMe(String token) throws Exception {
            return mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                    .andReturn().getResponse().getStatus();
        }

        @Test
        @DisplayName("Token hợp lệ -> 200 (đối chứng)")
        void validTokenWorks() throws Exception {
            setUp();
            assertThat(callMe(validToken)).isEqualTo(200);
        }

        @Test
        @DisplayName("alg=none (bỏ chữ ký) -> 401")
        void algNoneRejected() throws Exception {
            setUp();
            Base64.Encoder b64 = Base64.getUrlEncoder().withoutPadding();
            String header = b64.encodeToString("{\"alg\":\"none\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
            String payload = b64.encodeToString(claims("ADMIN").toString().getBytes(StandardCharsets.UTF_8));
            assertThat(callMe(header + "." + payload + ".")).isEqualTo(401);
        }

        @Test
        @DisplayName("Nhầm thuật toán: ký HS256 bằng chính public key -> 401")
        void algorithmConfusionRejected() throws Exception {
            setUp();
            SignedJWT forged = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims("ADMIN"));
            forged.sign(new MACSigner(rsaKey.toRSAPublicKey().getEncoded()));
            assertThat(callMe(forged.serialize())).isEqualTo(401);
        }

        @Test
        @DisplayName("Sửa payload (CUSTOMER -> ADMIN) nhưng giữ chữ ký cũ -> 401")
        void tamperedPayloadRejected() throws Exception {
            setUp();
            String[] parts = validToken.split("\\.");
            String evil = Base64.getUrlEncoder().withoutPadding().encodeToString(
                    claims("ADMIN").toString().getBytes(StandardCharsets.UTF_8));
            assertThat(callMe(parts[0] + "." + evil + "." + parts[2])).isEqualTo(401);
        }

        @Test
        @DisplayName("Ký bằng khoá RSA khác (của kẻ tấn công) -> 401")
        void foreignKeyRejected() throws Exception {
            setUp();
            RSAKey attacker = new com.nimbusds.jose.jwk.gen.RSAKeyGenerator(2048).keyID(rsaKey.getKeyID()).generate();
            SignedJWT forged = new SignedJWT(
                    new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(rsaKey.getKeyID()).build(), claims("ADMIN"));
            forged.sign(new RSASSASigner(attacker));
            assertThat(callMe(forged.serialize())).isEqualTo(401);
        }

        @Test
        @DisplayName("Sai audience (token dành cho hệ thống khác) -> 401")
        void wrongAudienceRejected() throws Exception {
            setUp();
            JWTClaimsSet c = new JWTClaimsSet.Builder(claims("CUSTOMER")).audience("other-app").build();
            SignedJWT t = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(rsaKey.getKeyID()).build(), c);
            t.sign(new RSASSASigner(rsaKey));
            assertThat(callMe(t.serialize())).isEqualTo(401);
        }

        @Test
        @DisplayName("JWKS chỉ công bố public key, không bao giờ lộ private key")
        void jwksNeverLeaksPrivateKey() throws Exception {
            JsonNode key = json.readTree(mvc.perform(get("/.well-known/jwks.json"))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString()).get("keys").get(0);
            assertThat(key.get("kty").asText()).isEqualTo("RSA");
            assertThat(key.has("kid")).isTrue();
            for (String secret : List.of("d", "p", "q", "dp", "dq", "qi")) {
                assertThat(key.has(secret)).as("JWKS lộ tham số bí mật " + secret).isFalse();
            }
        }
    }

    @Nested
    @DisplayName("Refresh token: xoay vòng & phát hiện đánh cắp")
    class RefreshRotation {

        @Test
        @DisplayName("Refresh cấp token mới; dùng lại token cũ sau thời gian ân hạn -> thu hồi CẢ phiên")
        void reuseOfRotatedTokenRevokesFamily() throws Exception {
            String email = newEmail();
            register(email, GOOD_PASSWORD);
            Cookie c1 = refreshCookie(login(email, GOOD_PASSWORD, false));

            MvcResult r2 = refresh(c1);
            assertThat(r2.getResponse().getStatus()).isEqualTo(200);
            Cookie c2 = refreshCookie(r2);
            assertThat(c2.getValue()).isNotEqualTo(c1.getValue());

            // 2 tab refresh gần như cùng lúc -> 409 "thử lại", KHÔNG đăng xuất người dùng
            assertThat(refresh(c1).getResponse().getStatus()).isEqualTo(409);
            assertThat(refresh(c2).getResponse().getStatus()).as("phiên vẫn còn sống").isEqualTo(200);

            // Kẻ trộm dùng lại token cũ sau đó -> bị phát hiện
            clock.advance(Duration.ofSeconds(30));
            assertThat(refresh(c1).getResponse().getStatus()).isEqualTo(401);
            // ...và toàn bộ phiên bị thu hồi, kể cả token mới nhất mà người dùng thật đang giữ
            assertThat(refresh(c2).getResponse().getStatus()).isEqualTo(401);
            String sub = jwtPayload(accessToken(r2)).get("sub").asText();
            assertThat(auditLog.findByUserIdOrderByIdAsc(UUID.fromString(sub)))
                    .anyMatch(e -> e.getEvent().equals("REFRESH_REUSE_DETECTED"));
        }

        @Test
        @DisplayName("Token rác / không có cookie -> 401 và cookie bị xoá")
        void garbageTokenRejected() throws Exception {
            MvcResult r = refresh(new Cookie("refresh_token", "khong-phai-token-that"));
            assertThat(r.getResponse().getStatus()).isEqualTo(401);
            assertThat(r.getResponse().getHeader(HttpHeaders.SET_COOKIE)).contains("Max-Age=0");
            mvc.perform(post("/api/auth/refresh").header("Origin", ORIGIN)).andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("Hết hạn tuyệt đối của phiên -> refresh liên tục cũng không gia hạn được")
        void rotationDoesNotExtendSession() throws Exception {
            String email = newEmail();
            register(email, GOOD_PASSWORD);
            Cookie c = refreshCookie(login(email, GOOD_PASSWORD, false)); // phiên 1 ngày
            for (int i = 0; i < 3; i++) {
                clock.advance(Duration.ofHours(7));
                MvcResult r = refresh(c);
                assertThat(r.getResponse().getStatus()).isEqualTo(200);
                c = refreshCookie(r);
            }
            clock.advance(Duration.ofHours(4)); // tổng 25 giờ
            assertThat(refresh(c).getResponse().getStatus()).isEqualTo(401);
        }

        @Test
        @DisplayName("Đăng xuất -> refresh token không dùng được nữa, cookie bị xoá")
        void logoutRevokes() throws Exception {
            String email = newEmail();
            register(email, GOOD_PASSWORD);
            Cookie c = refreshCookie(login(email, GOOD_PASSWORD, true));
            mvc.perform(post("/api/auth/logout").header("Origin", ORIGIN).cookie(c))
                    .andExpect(status().isNoContent())
                    .andExpect(header().string(HttpHeaders.SET_COOKIE, org.hamcrest.Matchers.containsString("Max-Age=0")));
            assertThat(refresh(c).getResponse().getStatus()).isEqualTo(401);
        }
    }

    @Nested
    @DisplayName("Tài khoản: đổi mật khẩu, phiên, IDOR")
    class Account {

        @Test
        @DisplayName("Đổi mật khẩu -> mọi phiên bị thu hồi, access token cũ bị từ chối ngay")
        void changePasswordRevokesEverything() throws Exception {
            String email = newEmail();
            register(email, GOOD_PASSWORD);
            MvcResult laptop = login(email, GOOD_PASSWORD, false);
            MvcResult phone = login(email, GOOD_PASSWORD, true);
            String token = accessToken(laptop);

            clock.advance(Duration.ofSeconds(2));
            mvc.perform(jsonPost("/api/auth/change-password", new ChangePw(GOOD_PASSWORD, "mat-khau-moi-rat-dai-2026"))
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isNoContent());

            mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("TOKEN_REVOKED"));
            assertThat(refresh(refreshCookie(phone)).getResponse().getStatus()).isEqualTo(401);
            assertThat(login(email, GOOD_PASSWORD, false).getResponse().getStatus()).isEqualTo(401);
            assertThat(login(email, "mat-khau-moi-rat-dai-2026", false).getResponse().getStatus()).isEqualTo(200);
        }

        @Test
        @DisplayName("Đổi mật khẩu cần đúng mật khẩu hiện tại")
        void changePasswordNeedsCurrentPassword() throws Exception {
            String email = newEmail();
            register(email, GOOD_PASSWORD);
            String token = accessToken(login(email, GOOD_PASSWORD, false));
            mvc.perform(jsonPost("/api/auth/change-password", new ChangePw("doan-bua-thoi", "mat-khau-moi-rat-dai-2026"))
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_CURRENT_PASSWORD"));
        }

        @Test
        @DisplayName("IDOR: người dùng B không thu hồi được phiên của A (404, không phải 403)")
        void cannotRevokeOtherUsersSession() throws Exception {
            String a = newEmail();
            String b = newEmail();
            register(a, GOOD_PASSWORD);
            register(b, GOOD_PASSWORD);
            MvcResult aLogin = login(a, GOOD_PASSWORD, false);
            String aToken = accessToken(aLogin);
            String bToken = accessToken(login(b, GOOD_PASSWORD, false));

            JsonNode sessions = json.readTree(mvc.perform(get("/api/auth/sessions")
                            .header("Authorization", "Bearer " + aToken).cookie(refreshCookie(aLogin)))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
            assertThat(sessions.get(0).get("current").asBoolean()).isTrue();
            String aSessionId = sessions.get(0).get("id").asText();

            mvc.perform(delete("/api/auth/sessions/" + aSessionId).header("Origin", ORIGIN)
                            .header("Authorization", "Bearer " + bToken))
                    .andExpect(status().isNotFound());
            assertThat(refresh(refreshCookie(aLogin)).getResponse().getStatus()).as("phiên của A vẫn sống").isEqualTo(200);

            mvc.perform(delete("/api/auth/sessions/" + aSessionId).header("Origin", ORIGIN)
                            .header("Authorization", "Bearer " + aToken))
                    .andExpect(status().isNoContent());
        }

        @Test
        @DisplayName("Endpoint cần đăng nhập mà không có token -> 401 trả JSON chuẩn {code, message, details}")
        void protectedEndpointsNeedToken() throws Exception {
            mvc.perform(get("/api/auth/me"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, "Bearer"))
                    .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
            mvc.perform(get("/api/auth/sessions"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
            mvc.perform(post("/api/auth/logout-all").header("Origin", ORIGIN))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        }

        @Test
        @DisplayName("Dọn refresh token: chỉ xoá phiên đã hết hạn > 24h, giữ nguyên phiên đang sống & lịch sử xoay")
        void purgeRemovesOnlyExpiredTokens() throws Exception {
            String email = newEmail();
            register(email, GOOD_PASSWORD);
            Cookie shortSession = refreshCookie(login(email, GOOD_PASSWORD, false)); // TTL 1 ngày
            Cookie longSession = refreshCookie(login(email, GOOD_PASSWORD, true));   // TTL 30 ngày
            // Xoay vòng phiên dài 1 lần để có dòng ROTATED trong DB
            Cookie longRotated = refreshCookie(refresh(longSession));

            clock.advance(Duration.ofDays(3)); // phiên 1 ngày đã quá hạn > 24h; phiên 30 ngày vẫn còn sống
            int deleted = refreshService.purgeExpiredTokens();
            assertThat(deleted).isGreaterThanOrEqualTo(1);
            // Phiên 1 ngày đã bị dọn khỏi DB
            assertThat(refresh(shortSession).getResponse().getStatus()).isEqualTo(401);
            // Phiên 30 ngày vẫn hoạt động và vẫn phát hiện được nếu ai dùng lại token cũ đã xoay!
            assertThat(refresh(longSession).getResponse().getStatus()).isEqualTo(401);
            assertThat(refresh(longRotated).getResponse().getStatus()).as("reuse thu hồi cả phiên dài").isEqualTo(401);
        }
    }

    @Nested
    @DisplayName("CSRF & request lạ")
    class Csrf {

        @Test
        @DisplayName("POST từ Origin lạ (trang độc) -> 403")
        void foreignOriginRejected() throws Exception {
            mvc.perform(post("/api/auth/login").header("Origin", "https://evil.example")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"a@b.c\",\"password\":\"x\",\"rememberMe\":false}"))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("ORIGIN_NOT_ALLOWED"));
        }

        @Test
        @DisplayName("Form HTML (x-www-form-urlencoded) -> 415, không xử lý")
        void htmlFormRejected() throws Exception {
            mvc.perform(post("/api/auth/login").header("Origin", ORIGIN)
                            .contentType(MediaType.APPLICATION_FORM_URLENCODED).content("email=a@b.c&password=x"))
                    .andExpect(status().isUnsupportedMediaType());
        }

        @Test
        @DisplayName("Body quá lớn -> 413")
        void hugeBodyRejected() throws Exception {
            String huge = "{\"email\":\"a@b.c\",\"password\":\"" + "x".repeat(20_000) + "\"}";
            mvc.perform(post("/api/auth/login").header("Origin", ORIGIN)
                            .contentType(MediaType.APPLICATION_JSON).content(huge))
                    .andExpect(status().isPayloadTooLarge());
        }

        @Test
        @DisplayName("Header bảo mật có mặt; lỗi không lộ stack trace")
        void securityHeaders() throws Exception {
            MvcResult r = mvc.perform(get("/api/auth/me")).andReturn();
            assertThat(r.getResponse().getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
            assertThat(r.getResponse().getHeader("X-Frame-Options")).isEqualTo("DENY");
            assertThat(r.getResponse().getHeader("Content-Security-Policy")).contains("default-src 'none'");

            String body = mvc.perform(post("/api/auth/login").header("Origin", ORIGIN)
                            .contentType(MediaType.APPLICATION_JSON).content("{not json"))
                    .andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString();
            assertThat(body).doesNotContain("Exception", "at com.", "at org.");
        }
    }

    @Nested
    @DisplayName("Phân quyền RBAC & Quản trị tài khoản")
    class Rbac {

        record AccountInfo(UUID id, String email) {}

        AccountInfo newAccount() throws Exception {
            String email = "rbac-" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
            register(email, GOOD_PASSWORD);
            return new AccountInfo(userRepo.findByEmail(email).orElseThrow().getId(), email);
        }

        AccountInfo newAdmin() throws Exception {
            AccountInfo a = newAccount();
            var u = userRepo.findById(a.id()).orElseThrow();
            u.assignRole("ADMIN", clock.instant());
            userRepo.save(u);
            return a;
        }

        String token(AccountInfo a) throws Exception {
            MvcResult r = login(a.email(), GOOD_PASSWORD, false);
            assertThat(r.getResponse().getStatus()).isEqualTo(200);
            return accessToken(r);
        }

        List<String> perms(String token) throws Exception {
            List<String> out = new ArrayList<>();
            jwtPayload(token).get("perms").forEach(n -> out.add(n.asText()));
            return out;
        }

        MockHttpServletRequestBuilder authed(MockHttpServletRequestBuilder b, String token) {
            return b.header("Authorization", "Bearer " + token).header("Origin", ORIGIN);
        }

        MockHttpServletRequestBuilder putJson(String url, String token, Object body) throws Exception {
            return authed(put(url), token).contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsString(body));
        }

        AccountInfo newOperator() throws Exception {
            if (jdbc.queryForObject("SELECT COUNT(*) FROM roles WHERE code = 'OPERATOR'", Integer.class) == 0) {
                jdbc.update("INSERT INTO roles (code, name, description) VALUES ('OPERATOR', 'Vận hành', 'test')");
            }
            jdbc.update("DELETE FROM role_permissions WHERE role_code = 'OPERATOR'");
            jdbc.update("INSERT INTO role_permissions (role_code, permission_code) VALUES "
                    + "('OPERATOR', 'role:assign'), ('OPERATOR', 'account:lock')");
            AccountInfo a = newAccount();
            var u = userRepo.findById(a.id()).orElseThrow();
            u.assignRole("OPERATOR", clock.instant());
            userRepo.save(u);
            return a;
        }

        @Test
        @DisplayName("Tài khoản mới: role CUSTOMER, token chỉ có quyền khách")
        void newAccountGetsCustomerPermissions() throws Exception {
            String t = token(newAccount());
            assertThat(jwtPayload(t).get("roles").toString()).isEqualTo("[\"CUSTOMER\"]");
            assertThat(perms(t)).containsExactly("order:create", "review:write");

            mvc.perform(authed(get("/api/auth/me"), t))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.role").value("CUSTOMER"))
                    .andExpect(jsonPath("$.permissions.length()").value(2));
        }

        @Test
        @DisplayName("Leo quyền dọc: CUSTOMER gọi API quản trị -> 403")
        void customerCannotUseAdminApi() throws Exception {
            AccountInfo victim = newAccount();
            String t = token(newAccount());
            mvc.perform(authed(get("/api/admin/accounts"), t)).andExpect(status().isForbidden());
            mvc.perform(authed(get("/api/admin/roles"), t)).andExpect(status().isForbidden());
            mvc.perform(putJson("/api/admin/accounts/" + victim.id() + "/role", t, Map.of("role", "ADMIN")))
                    .andExpect(status().isForbidden());
            mvc.perform(putJson("/api/admin/accounts/" + victim.id() + "/status", t, Map.of("status", "DISABLED")))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("ADMIN xem được danh sách role và tài khoản (tối đa 50, không lộ password hash)")
        void adminCanReadRolesAndAccounts() throws Exception {
            String t = token(newAdmin());
            String roles = mvc.perform(authed(get("/api/admin/roles"), t))
                    .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
            assertThat(roles).contains("\"CUSTOMER\"", "\"ADMIN\"", "role:assign").doesNotContain("STAFF");

            String page = mvc.perform(authed(get("/api/admin/accounts?size=100000"), t))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.size").value(50))
                    .andReturn().getResponse().getContentAsString();
            assertThat(page).doesNotContain("argon2", "password");
        }

        @Test
        @DisplayName("Nâng CUSTOMER -> ADMIN: phiên cũ bị thu hồi ngay, token mới có quyền ADMIN")
        void changeRoleTakesEffectImmediately() throws Exception {
            String admin = token(newAdmin());
            AccountInfo user = newAccount();
            MvcResult oldLogin = login(user.email(), GOOD_PASSWORD, false);
            String oldToken = accessToken(oldLogin);
            Cookie oldCookie = refreshCookie(oldLogin);

            clock.advance(Duration.ofSeconds(2));
            mvc.perform(putJson("/api/admin/accounts/" + user.id() + "/role", admin, Map.of("role", "ADMIN")))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.role").value("ADMIN"));

            mvc.perform(authed(get("/api/auth/me"), oldToken))
                    .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("TOKEN_REVOKED"));
            assertThat(refresh(oldCookie).getResponse().getStatus()).isEqualTo(401);

            String promoted = token(user);
            assertThat(jwtPayload(promoted).get("roles").toString()).isEqualTo("[\"ADMIN\"]");
            assertThat(perms(promoted)).contains("role:assign", "account:read", "profile:read:any");
            mvc.perform(authed(get("/api/admin/accounts"), promoted)).andExpect(status().isOk());
            assertThat(auditLog.findAll()).anyMatch(e -> e.getEvent().equals("ROLE_CHANGED")
                    && user.id().equals(e.getUserId()) && e.getSubject().contains("CUSTOMER->ADMIN"));
        }

        @Test
        @DisplayName("Admin bị hạ quyền: token ADMIN còn hạn bị từ chối ngay")
        void demotedAdminLosesAccessImmediately() throws Exception {
            String a1 = token(newAdmin());
            AccountInfo a2 = newAdmin();
            String a2Token = token(a2);
            AccountInfo someone = newAccount();

            clock.advance(Duration.ofSeconds(2));
            mvc.perform(putJson("/api/admin/accounts/" + a2.id() + "/role", a1, Map.of("role", "CUSTOMER")))
                    .andExpect(status().isOk());

            mvc.perform(putJson("/api/admin/accounts/" + someone.id() + "/role", a2Token, Map.of("role", "ADMIN")))
                    .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("TOKEN_REVOKED"));
            assertThat(userRepo.findById(someone.id()).orElseThrow().getRole()).isEqualTo("CUSTOMER");
        }

        @Test
        @DisplayName("Không tự đổi role / tự khoá chính mình")
        void cannotChangeSelf() throws Exception {
            AccountInfo admin = newAdmin();
            String t = token(admin);
            mvc.perform(putJson("/api/admin/accounts/" + admin.id() + "/role", t, Map.of("role", "CUSTOMER")))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CANNOT_CHANGE_SELF"));
            mvc.perform(putJson("/api/admin/accounts/" + admin.id() + "/status", t, Map.of("status", "DISABLED")))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("CANNOT_CHANGE_SELF"));
        }

        @Test
        @DisplayName("Role không tồn tại / sai định dạng / gửi trường lạ -> 400; id không có -> 404")
        void invalidRoleRequests() throws Exception {
            String t = token(newAdmin());
            AccountInfo user = newAccount();
            String url = "/api/admin/accounts/" + user.id() + "/role";
            mvc.perform(putJson(url, t, Map.of("role", "STAFF")))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("UNKNOWN_ROLE"));
            mvc.perform(putJson(url, t, Map.of("role", "SUPERUSER")))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("UNKNOWN_ROLE"));
            mvc.perform(putJson(url, t, Map.of("role", "admin' OR 1=1--")))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
            mvc.perform(putJson(url, t, Map.of("role", "ADMIN", "status", "ACTIVE")))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("MALFORMED_REQUEST"));
            mvc.perform(putJson("/api/admin/accounts/" + UUID.randomUUID() + "/role", t, Map.of("role", "ADMIN")))
                    .andExpect(status().isNotFound());
        }

        @Test
        @DisplayName("Khoá tài khoản: không đăng nhập được, phiên bị thu hồi; mở khoá vào lại được")
        void disableAndEnableAccount() throws Exception {
            String admin = token(newAdmin());
            AccountInfo user = newAccount();
            Cookie cookie = refreshCookie(login(user.email(), GOOD_PASSWORD, false));

            clock.advance(Duration.ofSeconds(2));
            mvc.perform(putJson("/api/admin/accounts/" + user.id() + "/status", admin, Map.of("status", "DISABLED")))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("DISABLED"));
            assertThat(login(user.email(), GOOD_PASSWORD, false).getResponse().getStatus()).isEqualTo(401);
            assertThat(refresh(cookie).getResponse().getStatus()).isEqualTo(401);

            mvc.perform(putJson("/api/admin/accounts/" + user.id() + "/status", admin, Map.of("status", "ACTIVE")))
                    .andExpect(status().isOk());
            assertThat(login(user.email(), GOOD_PASSWORD, false).getResponse().getStatus()).isEqualTo(200);
        }

        @Test
        @DisplayName("Không để hệ thống còn 0 ADMIN đang hoạt động -> 409 LAST_ADMIN")
        void cannotRemoveLastAdmin() throws Exception {
            AccountInfo onlyAdmin = newAdmin();
            jdbc.update("UPDATE users SET role = 'CUSTOMER' WHERE role = 'ADMIN' AND id <> ?", onlyAdmin.id());
            String t = token(newOperator());

            mvc.perform(putJson("/api/admin/accounts/" + onlyAdmin.id() + "/role", t, Map.of("role", "CUSTOMER")))
                    .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LAST_ADMIN"));
            mvc.perform(putJson("/api/admin/accounts/" + onlyAdmin.id() + "/status", t, Map.of("status", "DISABLED")))
                    .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("LAST_ADMIN"));
            assertThat(userRepo.findById(onlyAdmin.id()).orElseThrow().getRole()).isEqualTo("ADMIN");
        }

        @Test
        @DisplayName("Quyền bị gỡ khỏi role trong DB: token cũ vẫn bị 403 ở API quản trị")
        void adminApiChecksPermissionInDatabase() throws Exception {
            String t = token(newOperator());
            AccountInfo target = newAccount();
            assertThat(perms(t)).contains("role:assign");

            jdbc.update("DELETE FROM role_permissions WHERE role_code = 'OPERATOR' AND permission_code = 'role:assign'");
            mvc.perform(putJson("/api/admin/accounts/" + target.id() + "/role", t, Map.of("role", "ADMIN")))
                    .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
            assertThat(userRepo.findById(target.id()).orElseThrow().getRole()).isEqualTo("CUSTOMER");
        }

        @Test
        @DisplayName("Token giả mạo claim perms cho CUSTOMER -> 403 ở API quản trị")
        void forgedPermsClaimRejectedByDatabaseCheck() throws Exception {
            AccountInfo customer = newAccount();
            AccountInfo victim = newAccount();
            Instant now = clock.instant();
            JWTClaimsSet claims = new JWTClaimsSet.Builder().subject(customer.id().toString())
                    .issuer("g16-auth-service").audience("g16-api")
                    .issueTime(Date.from(now)).expirationTime(Date.from(now.plusSeconds(600)))
                    .claim("roles", List.of("CUSTOMER")).claim("perms", List.of("role:assign")).build();
            SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(rsaKey.getKeyID()).build(), claims);
            jwt.sign(new RSASSASigner(rsaKey));

            mvc.perform(putJson("/api/admin/accounts/" + victim.id() + "/role", jwt.serialize(), Map.of("role", "ADMIN")))
                    .andExpect(status().isForbidden());
            assertThat(userRepo.findById(victim.id()).orElseThrow().getRole()).isEqualTo("CUSTOMER");
        }

        @Test
        @DisplayName("DB chặn role không tồn tại trong bảng roles (FK)")
        void databaseRejectsUnknownRole() throws Exception {
            AccountInfo user = newAccount();
            try {
                jdbc.update("UPDATE users SET role = 'HACKER' WHERE id = ?", user.id());
                throw new AssertionError("DB phải từ chối");
            } catch (org.springframework.dao.DataIntegrityViolationException expected) {
                assertThat(userRepo.findById(user.id()).orElseThrow().getRole()).isEqualTo("CUSTOMER");
            }
        }
    }

    @Nested
    @DisplayName("Xác thực email Gmail (OTP) & Đăng nhập bằng Google (OIDC)")
    class EmailAndGoogleAuth {

        String signGoogleToken(RSAKey signingKey, String issuer, String audience,
                               String sub, String email, boolean verified, Instant exp) throws Exception {
            JWTClaimsSet claims = new JWTClaimsSet.Builder()
                    .issuer(issuer)
                    .audience(audience)
                    .subject(sub)
                    .issueTime(Date.from(clock.instant()))
                    .expirationTime(Date.from(exp))
                    .claim("email", email)
                    .claim("email_verified", verified)
                    .claim("name", "Nguyen Van Test")
                    .build();
            SignedJWT jwt = new SignedJWT(
                    new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(signingKey.getKeyID()).build(),
                    claims);
            jwt.sign(new RSASSASigner(signingKey));
            return jwt.serialize();
        }

        @Test
        @DisplayName("Luồng xác nhận email Gmail: chặn đăng nhập trước khi nhập OTP, chống lộ tài khoản khi sai mật khẩu, mở khoá sau khi xác nhận")
        void emailVerificationLifecycle() throws Exception {
            String email = "gmail-" + UUID.randomUUID().toString().substring(0, 8) + "@gmail.com";
            register(email, GOOD_PASSWORD);

            SentMail sent = mailOutbox.lastFor(email);
            assertThat(sent).isNotNull();
            assertThat(sent.code()).matches("\\d{6}");
            assertThat(sent.verifyLink()).contains("verify=1").contains("code=" + sent.code());

            // DB chỉ lưu băm SHA-256 trên cột verification_code_hash, không bao giờ lưu mã OTP gốc
            String storedHash = jdbc.queryForObject(
                    "SELECT verification_code_hash FROM users WHERE email = ?",
                    String.class, email);
            assertThat(storedHash).hasSize(64).isNotEqualTo(sent.code());

            emailVerification.setVerificationRequired(true);
            try {
                // Sai mật khẩu -> vẫn trả 401 INVALID_CREDENTIALS (KHÔNG trả EMAIL_NOT_VERIFIED để chống dò email)
                mvc.perform(jsonPost("/api/auth/login", new Login(email, "mat-khau-sai-12345", false)))
                        .andExpect(status().isUnauthorized())
                        .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));

                // Đúng mật khẩu nhưng chưa xác nhận email -> 403 EMAIL_NOT_VERIFIED
                mvc.perform(jsonPost("/api/auth/login", new Login(email, GOOD_PASSWORD, false)))
                        .andExpect(status().isForbidden())
                        .andExpect(jsonPath("$.code").value("EMAIL_NOT_VERIFIED"));

                // Xác nhận đúng mã 6 chữ số -> 200 OK
                mvc.perform(jsonPost("/api/auth/verify-email", Map.of("email", email, "code", sent.code())))
                        .andExpect(status().isOk());

                // Đăng nhập thành công và /me báo emailVerified = true
                MvcResult loggedIn = login(email, GOOD_PASSWORD, false);
                assertThat(loggedIn.getResponse().getStatus()).isEqualTo(200);
                mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + accessToken(loggedIn)))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.emailVerified").value(true))
                        .andExpect(jsonPath("$.passwordSet").value(true));
            } finally {
                emailVerification.setVerificationRequired(false);
            }
        }

        @Test
        @DisplayName("Chống brute-force mã OTP 6 chữ số (tối đa 5 lần sai) và kiểm soát cooldown gửi lại mã (60 giây)")
        void otpBruteForceAndResendCooldown() throws Exception {
            String email = "otp-" + UUID.randomUUID().toString().substring(0, 8) + "@gmail.com";
            register(email, GOOD_PASSWORD);
            String firstCode = mailOutbox.lastFor(email).code();
            String wrongCode = firstCode.equals("000000") ? "999999" : "000000";

            for (int i = 0; i < 5; i++) {
                mvc.perform(jsonPost("/api/auth/verify-email", Map.of("email", email, "code", wrongCode)))
                        .andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value("INVALID_VERIFICATION_CODE"));
            }

            // Lần thứ 6: kể cả nhập đúng mã gốc cũng bị từ chối vì mã đã bị huỷ sau 5 lần đoán sai
            mvc.perform(jsonPost("/api/auth/verify-email", Map.of("email", email, "code", firstCode)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("INVALID_VERIFICATION_CODE"));

            // Gửi lại ngay lập tức (< 60s) -> 429 RESEND_TOO_SOON kèm Retry-After
            mvc.perform(jsonPost("/api/auth/resend-verification", Map.of("email", email)))
                    .andExpect(status().isTooManyRequests())
                    .andExpect(header().exists(HttpHeaders.RETRY_AFTER))
                    .andExpect(jsonPath("$.code").value("RESEND_TOO_SOON"));

            // Sau 61 giây -> gửi lại thành công mã mới, mã mới xác thực được ngay
            clock.advance(Duration.ofSeconds(61));
            mvc.perform(jsonPost("/api/auth/resend-verification", Map.of("email", email)))
                    .andExpect(status().isAccepted());
            String secondCode = mailOutbox.lastFor(email).code();
            mvc.perform(jsonPost("/api/auth/verify-email", Map.of("email", email, "code", secondCode)))
                    .andExpect(status().isOk());
            assertThat(userRepo.findByEmail(email).orElseThrow().isEmailVerified()).isTrue();
        }

        @Test
        @DisplayName("Đăng nhập bằng Google: tự tạo tài khoản CUSTOMER đã xác thực, cho phép đặt mật khẩu sau, chặn đăng nhập mật khẩu rỗng")
        void googleLoginCreatesAccountAndAllowsSettingPassword() throws Exception {
            String email = "guser-" + UUID.randomUUID().toString().substring(0, 8) + "@gmail.com";
            String sub = "google-sub-" + UUID.randomUUID().toString().substring(0, 12);
            String idToken = signGoogleToken(GOOGLE_TEST_KEY, "https://accounts.google.com",
                    GOOGLE_CLIENT_ID, sub, email, true, clock.instant().plusSeconds(300));

            MvcResult res = mvc.perform(jsonPost("/api/auth/google",
                            Map.of("credential", idToken, "rememberMe", true)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.accessToken").isNotEmpty())
                    .andReturn();
            assertThat(refreshCookie(res)).isNotNull();

            String token = accessToken(res);
            mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.email").value(email))
                    .andExpect(jsonPath("$.role").value("CUSTOMER"))
                    .andExpect(jsonPath("$.emailVerified").value(true))
                    .andExpect(jsonPath("$.passwordSet").value(false))
                    .andExpect(jsonPath("$.googleLinked").value(true));

            // Tài khoản chưa có mật khẩu -> thử đăng nhập bằng mật khẩu bất kỳ trả 401 an toàn (không NPE)
            assertThat(login(email, GOOD_PASSWORD, false).getResponse().getStatus()).isEqualTo(401);

            // Thiết lập mật khẩu lần đầu cho tài khoản Google
            clock.advance(Duration.ofSeconds(2));
            mvc.perform(jsonPost("/api/auth/change-password", new ChangePw("", GOOD_PASSWORD))
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isNoContent());

            assertThat(login(email, GOOD_PASSWORD, false).getResponse().getStatus()).isEqualTo(200);
        }

        @Test
        @DisplayName("Đăng nhập / Đăng ký nhanh bằng Gmail OTP 6 chữ số (không cần GOOGLE_CLIENT_ID)")
        void gmailQuickLoginOtpFlow() throws Exception {
            // Từ chối địa chỉ không phải @gmail.com
            mvc.perform(jsonPost("/api/auth/gmail/send-code", Map.of("email", "khach@yahoo.com")))
                    .andExpect(status().isBadRequest());

            String gmail = "quick-" + UUID.randomUUID().toString().substring(0, 8) + "@gmail.com";
            mvc.perform(jsonPost("/api/auth/gmail/send-code", Map.of("email", gmail)))
                    .andExpect(status().isAccepted());

            SentMail sent = mailOutbox.lastFor(gmail);
            assertThat(sent).isNotNull();
            assertThat(sent.code()).matches("\\d{6}");

            // Sai mã -> 401
            String wrong = sent.code().equals("000000") ? "111111" : "000000";
            mvc.perform(jsonPost("/api/auth/gmail/verify-code",
                            Map.of("email", gmail, "code", wrong, "rememberMe", false)))
                    .andExpect(status().isUnauthorized());

            // Đúng mã -> tự kích hoạt tài khoản CUSTOMER đã xác thực và cấp phiên đăng nhập ngay
            MvcResult res = mvc.perform(jsonPost("/api/auth/gmail/verify-code",
                            Map.of("email", gmail, "code", sent.code(), "rememberMe", true)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.accessToken").isNotEmpty())
                    .andReturn();
            assertThat(refreshCookie(res)).isNotNull();

            mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + accessToken(res)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.email").value(gmail))
                    .andExpect(jsonPath("$.emailVerified").value(true))
                    .andExpect(jsonPath("$.passwordSet").value(false));
        }

        @Test
        @DisplayName("Đăng nhập bằng Google chặn token giả mạo chữ ký, sai client_id (aud), sai issuer, hết hạn hoặc email chưa xác minh")
        void googleLoginRejectsInvalidTokens() throws Exception {
            String email = "attack-" + UUID.randomUUID().toString().substring(0, 8) + "@gmail.com";
            Instant future = clock.instant().plusSeconds(300);

            // 1. Ký bằng khoá RSA giả của kẻ tấn công
            String badSig = signGoogleToken(ATTACKER_GOOGLE_KEY, "https://accounts.google.com",
                    GOOGLE_CLIENT_ID, "sub-1", email, true, future);
            mvc.perform(jsonPost("/api/auth/google", Map.of("credential", badSig, "rememberMe", false)))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_GOOGLE_TOKEN"));

            // 2. Token thật của ứng dụng khác (sai audience)
            String wrongAud = signGoogleToken(GOOGLE_TEST_KEY, "https://accounts.google.com",
                    "other-app.apps.googleusercontent.com", "sub-2", email, true, future);
            mvc.perform(jsonPost("/api/auth/google", Map.of("credential", wrongAud, "rememberMe", false)))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_GOOGLE_TOKEN"));

            // 3. Sai issuer
            String wrongIss = signGoogleToken(GOOGLE_TEST_KEY, "https://evil-idp.example",
                    GOOGLE_CLIENT_ID, "sub-3", email, true, future);
            mvc.perform(jsonPost("/api/auth/google", Map.of("credential", wrongIss, "rememberMe", false)))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_GOOGLE_TOKEN"));

            // 4. Token hết hạn
            String expired = signGoogleToken(GOOGLE_TEST_KEY, "https://accounts.google.com",
                    GOOGLE_CLIENT_ID, "sub-4", email, true, clock.instant().minusSeconds(120));
            mvc.perform(jsonPost("/api/auth/google", Map.of("credential", expired, "rememberMe", false)))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_GOOGLE_TOKEN"));

            // 5. Email trên Google chưa verified
            String unverified = signGoogleToken(GOOGLE_TEST_KEY, "https://accounts.google.com",
                    GOOGLE_CLIENT_ID, "sub-5", email, false, future);
            mvc.perform(jsonPost("/api/auth/google", Map.of("credential", unverified, "rememberMe", false)))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("GOOGLE_EMAIL_UNVERIFIED"));
        }
    }
}
