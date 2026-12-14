package vn.it4409.g16.payment;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import vn.it4409.g16.payment.config.SecurityConfig;
import vn.it4409.g16.payment.web.InternalPaymentController;
import vn.it4409.g16.payment.web.PaymentController.Payment;

@WebMvcTest(InternalPaymentController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "payment.jwks-uri=http://localhost:1/jwks.json",
        "payment.issuer=test", "payment.audience=test",
        "payment.allowed-origins=http://localhost:5173",
        "payment.internal-service-token=test-internal-token"})
class InternalPaymentControllerTest {

    private static final String HEADER = "X-Internal-Service-Token";
    private static final String TOKEN = "test-internal-token";

    @Autowired MockMvc mvc;
    @MockitoBean JdbcTemplate db;

    private final UUID orderId = UUID.randomUUID();

    private String body(String method) {
        return "{\"orderId\":\"" + orderId + "\",\"customerId\":\"" + UUID.randomUUID()
                + "\",\"amount\":230000,\"paymentMethod\":\"" + method + "\"}";
    }

    private Payment payment(String status) {
        OffsetDateTime now = OffsetDateTime.now();
        return new Payment(UUID.randomUUID(), "G16-X", orderId, UUID.randomUUID(), new BigDecimal("230000.00"),
                "COD", status, null, null, now, now);
    }

    @Test
    void rejectsMissingOrWrongToken() throws Exception {
        mvc.perform(post("/internal/payments").contentType(MediaType.APPLICATION_JSON).content(body("COD")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mvc.perform(post("/internal/payments").header(HEADER, "wrong").contentType(MediaType.APPLICATION_JSON).content(body("COD")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void adminJwtCannotCallInternalApi() throws Exception {
        mvc.perform(post("/internal/payments").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON).content(body("COD")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @SuppressWarnings("unchecked")
    void ensureReturnsExistingPaymentWithoutCreatingAnother() throws Exception {
        Payment existing = payment("PENDING");
        when(db.query(contains("WHERE order_id=?"), any(RowMapper.class), eq(orderId))).thenReturn(List.of(existing));

        mvc.perform(post("/internal/payments").header(HEADER, TOKEN).contentType(MediaType.APPLICATION_JSON).content(body("COD")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(existing.id().toString()));

        verify(db, never()).update(contains("INSERT INTO payments"), any(Object[].class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void ensureCreatesPendingPaymentWhenOrderHasNone() throws Exception {
        Payment created = payment("PENDING");
        when(db.query(contains("WHERE id=?"), any(RowMapper.class), any(UUID.class))).thenReturn(List.of(created));

        mvc.perform(post("/internal/payments").header(HEADER, TOKEN).contentType(MediaType.APPLICATION_JSON).content(body("BANK_TRANSFER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"));

        verify(db).update(contains("INSERT INTO payments"), any(), anyString(), eq(orderId), any(), any(), eq("BANK_TRANSFER"));
    }

    @Test
    void rejectsInvalidAmount() throws Exception {
        String bad = body("COD").replace("230000", "0");
        mvc.perform(post("/internal/payments").header(HEADER, TOKEN).contentType(MediaType.APPLICATION_JSON).content(bad))
                .andExpect(status().isBadRequest());
    }

    @Test
    @SuppressWarnings("unchecked")
    void cancelMarksPendingPaymentFailed() throws Exception {
        Payment pending = payment("PENDING");
        when(db.query(contains("FOR UPDATE"), any(RowMapper.class), eq(orderId))).thenReturn(List.of(pending));
        when(db.query(contains("WHERE id=?"), any(RowMapper.class), eq(pending.id()))).thenReturn(List.of(pending));

        mvc.perform(post("/internal/payments/orders/" + orderId + "/cancel").header(HEADER, TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"description\":\"Khách hủy\"}"))
                .andExpect(status().isOk());

        verify(db).update(contains("SET status='FAILED'"), eq(pending.id()));
        verify(db, never()).update(contains("INSERT INTO payment_refunds"), any(Object[].class));
    }
}
