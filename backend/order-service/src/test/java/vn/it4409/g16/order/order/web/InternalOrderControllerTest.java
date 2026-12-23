package vn.it4409.g16.order.order.web;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import vn.it4409.g16.order.config.SecurityConfig;
import vn.it4409.g16.order.order.service.OrderService;

@WebMvcTest(InternalOrderController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "order.jwks-uri=http://localhost:1/jwks.json",
        "order.issuer=test", "order.audience=test",
        "order.allowed-origins=http://localhost:5173",
        "order.internal-service-token=test-internal-token"})
class InternalOrderControllerTest {

    @Autowired MockMvc mvc;
    @MockitoBean OrderService orderService;

    private final UUID orderId = UUID.randomUUID();

    @Test
    void rejectsMissingOrWrongToken() throws Exception {
        mvc.perform(post("/internal/orders/" + orderId + "/shipment-status")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"DELIVERED\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/internal/orders/" + orderId + "/shipment-status")
                        .header("X-Internal-Service-Token", "wrong")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"DELIVERED\"}"))
                .andExpect(status().isUnauthorized());
        verify(orderService, never()).syncShipmentStatus(ArgumentMatchers.any(), ArgumentMatchers.any());
    }

    @Test
    void forwardsShipmentStatusToOrderService() throws Exception {
        mvc.perform(post("/internal/orders/" + orderId + "/shipment-status")
                        .header("X-Internal-Service-Token", "test-internal-token")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"DELIVERED\"}"))
                .andExpect(status().isOk());
        verify(orderService).syncShipmentStatus(eq(orderId), eq("DELIVERED"));
    }

    @Test
    void forwardsPaymentStatusOnlyWithValidToken() throws Exception {
        mvc.perform(post("/internal/orders/" + orderId + "/payment-status")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"SUCCESS\"}"))
                .andExpect(status().isUnauthorized());
        verify(orderService, never()).syncPaymentStatus(ArgumentMatchers.any(), ArgumentMatchers.any());

        mvc.perform(post("/internal/orders/" + orderId + "/payment-status")
                        .header("X-Internal-Service-Token", "test-internal-token")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"SUCCESS\"}"))
                .andExpect(status().isOk());
        verify(orderService).syncPaymentStatus(orderId, "SUCCESS");
    }

    @Test
    void rejectsBlankStatus() throws Exception {
        mvc.perform(post("/internal/orders/" + orderId + "/shipment-status")
                        .header("X-Internal-Service-Token", "test-internal-token")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"\"}"))
                .andExpect(status().isBadRequest());
    }
}
