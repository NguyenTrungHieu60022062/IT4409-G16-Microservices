package vn.it4409.g16.payment.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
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
import vn.it4409.g16.payment.model.PaymentStatus;
import vn.it4409.g16.payment.model.RefundStatus;
import vn.it4409.g16.payment.service.PaymentService;

@WebMvcTest(PaymentController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "payment.jwks-uri=http://localhost:1/jwks.json",
        "payment.issuer=test", "payment.audience=test",
        "payment.allowed-origins=http://localhost:5173"})
class PaymentControllerTest {

    private static final SimpleGrantedAuthority ADMIN = new SimpleGrantedAuthority("ROLE_ADMIN");

    @Autowired MockMvc mvc;
    @MockitoBean PaymentService payments;

    @Test
    void customerSeesOwnPaymentsOnly() throws Exception {
        UUID user = UUID.randomUUID();
        mvc.perform(get("/api/payments/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/payments/me").with(jwt().jwt(j -> j.subject(user.toString()))))
                .andExpect(status().isOk());
        verify(payments).listMine(user);
    }

    @Test
    void adminEndpointsRequireAdminRole() throws Exception {
        UUID id = UUID.randomUUID();
        mvc.perform(get("/api/admin/payments").with(jwt())).andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/payments/" + id + "/status").with(jwt())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"SUCCESS\"}"))
                .andExpect(status().isForbidden());
        verify(payments, never()).changeStatus(any(), any(), any(), any());

        mvc.perform(post("/api/admin/payments/" + id + "/status").with(jwt().authorities(ADMIN))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"SUCCESS\",\"providerReference\":\"VNP-1\"}"))
                .andExpect(status().isOk());
        verify(payments).changeStatus(id, PaymentStatus.SUCCESS, "VNP-1", null);
    }

    @Test
    void refundEndpointsValidateInput() throws Exception {
        UUID id = UUID.randomUUID();
        mvc.perform(post("/api/admin/payments/" + id + "/refunds").with(jwt().authorities(ADMIN))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amount\":0}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/admin/payments/" + id + "/refunds").with(jwt().authorities(ADMIN))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"amount\":1000,\"reason\":\"Lỗi\"}"))
                .andExpect(status().isCreated());
        verify(payments).createRefund(eq(id), eq(new BigDecimal("1000")), eq("Lỗi"));

        mvc.perform(patch("/api/admin/refunds/" + id + "/status").with(jwt().authorities(ADMIN))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"SUCCESS\"}"))
                .andExpect(status().isOk());
        verify(payments).updateRefund(id, RefundStatus.SUCCESS);
    }
}
