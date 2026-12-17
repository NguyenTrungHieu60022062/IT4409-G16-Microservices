package vn.it4409.g16.payment.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import vn.it4409.g16.payment.config.SecurityConfig;
import vn.it4409.g16.payment.service.VnpayService;
import vn.it4409.g16.payment.service.VnpayService.CallbackResult;

@WebMvcTest(VnpayController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "payment.jwks-uri=http://localhost:1/jwks.json",
        "payment.issuer=test", "payment.audience=test",
        "payment.allowed-origins=http://localhost:5173"})
class VnpayControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean VnpayService vnpay;

    @Test
    void createUrlRequiresLoginAndUsesCallerAsOwner() throws Exception {
        UUID user = UUID.randomUUID();
        UUID id = UUID.randomUUID();
        mvc.perform(post("/api/payments/me/" + id + "/vnpay")).andExpect(status().isUnauthorized());
        verify(vnpay, never()).createPaymentUrl(any(), any(), any(), any());

        when(vnpay.createPaymentUrl(eq(user), eq(id), eq("http://localhost:5173"), any())).thenReturn("https://vnpay/x");
        mvc.perform(post("/api/payments/me/" + id + "/vnpay").with(jwt().jwt(j -> j.subject(user.toString())))
                        .header("X-Forwarded-For", "203.0.113.5, 10.0.0.2")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"returnOrigin\":\"http://localhost:5173\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.paymentUrl").value("https://vnpay/x"));
        verify(vnpay).createPaymentUrl(user, id, "http://localhost:5173", "203.0.113.5");
    }

    @Test
    void ipnIsPublicAndAnswersInVnpayFormat() throws Exception {
        when(vnpay.handleCallback(anyMap(), eq("IPN")))
                .thenReturn(new CallbackResult("97", "Invalid Checksum", false, "00", "x", null));
        mvc.perform(get("/api/payments/vnpay/ipn").param("vnp_TxnRef", "A"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.RspCode").value("97"))
                .andExpect(jsonPath("$.Message").value("Invalid Checksum"));

        when(vnpay.handleCallback(anyMap(), eq("IPN"))).thenThrow(new RuntimeException("db down"));
        mvc.perform(get("/api/payments/vnpay/ipn")).andExpect(jsonPath("$.RspCode").value("99"));
    }

    @Test
    void returnIsPublic() throws Exception {
        when(vnpay.handleCallback(anyMap(), eq("return")))
                .thenReturn(new CallbackResult("00", "Confirm Success", true, "00", "Giao dịch thành công", null));
        mvc.perform(get("/api/payments/vnpay/return").param("vnp_TxnRef", "A"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.valid").value(true))
                .andExpect(jsonPath("$.paid").value(true));
    }
}
