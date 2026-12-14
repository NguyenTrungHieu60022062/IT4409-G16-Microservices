package vn.it4409.g16.payment.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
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
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import vn.it4409.g16.payment.config.SecurityConfig;
import vn.it4409.g16.payment.model.Payment;
import vn.it4409.g16.payment.model.PaymentMethod;
import vn.it4409.g16.payment.service.PaymentService;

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
    @MockitoBean PaymentService payments;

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
        verify(payments, never()).ensureForOrder(any());
    }

    @Test
    void adminJwtCannotCallInternalApi() throws Exception {
        mvc.perform(post("/internal/payments").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN")))
                        .contentType(MediaType.APPLICATION_JSON).content(body("COD")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void ensurePassesOrderToService() throws Exception {
        Payment created = payment("PENDING");
        when(payments.ensureForOrder(any())).thenReturn(created);

        mvc.perform(post("/internal/payments").header(HEADER, TOKEN).contentType(MediaType.APPLICATION_JSON).content(body("BANK_TRANSFER")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(created.id().toString()))
                .andExpect(jsonPath("$.status").value("PENDING"));

        verify(payments).ensureForOrder(argThat(p -> p.orderId().equals(orderId)
                && p.paymentMethod() == PaymentMethod.BANK_TRANSFER && p.amount().compareTo(new BigDecimal("230000")) == 0));
    }

    @Test
    void rejectsInvalidAmountAndUnknownMethod() throws Exception {
        mvc.perform(post("/internal/payments").header(HEADER, TOKEN).contentType(MediaType.APPLICATION_JSON)
                        .content(body("COD").replace("230000", "0")))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/internal/payments").header(HEADER, TOKEN).contentType(MediaType.APPLICATION_JSON)
                        .content(body("CASH")))
                .andExpect(status().isBadRequest());
        verify(payments, never()).ensureForOrder(any());
    }

    @Test
    void completeAndCancelAcceptEmptyBody() throws Exception {
        when(payments.completeForOrder(orderId, null, null)).thenReturn(payment("SUCCESS"));
        when(payments.cancelForOrder(orderId, "Khách hủy")).thenReturn(payment("FAILED"));

        mvc.perform(post("/internal/payments/orders/" + orderId + "/complete").header(HEADER, TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUCCESS"));
        mvc.perform(post("/internal/payments/orders/" + orderId + "/cancel").header(HEADER, TOKEN)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"description\":\"Khách hủy\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAILED"));
        verify(payments).cancelForOrder(eq(orderId), eq("Khách hủy"));
    }
}
