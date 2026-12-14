package vn.it4409.g16.shipping.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.OffsetDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.server.ResponseStatusException;

import vn.it4409.g16.shipping.config.SecurityConfig;
import vn.it4409.g16.shipping.model.Shipment;
import vn.it4409.g16.shipping.service.ShipmentService;

@WebMvcTest(InternalShippingController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "shipping.jwks-uri=http://localhost:1/jwks.json",
        "shipping.issuer=test", "shipping.audience=test",
        "shipping.allowed-origins=http://localhost:5173",
        "shipping.internal-service-token=test-internal-token"})
class InternalShippingControllerTest {

    private static final String HEADER = "X-Internal-Service-Token";
    private static final String TOKEN = "test-internal-token";

    @Autowired MockMvc mvc;
    @MockitoBean ShipmentService shipments;

    private final UUID orderId = UUID.randomUUID();

    private String body() {
        return "{\"orderId\":\"" + orderId + "\",\"customerId\":\"" + UUID.randomUUID()
                + "\",\"carrier\":\"G16-Mart Express\",\"receiverName\":\" Nguyen Van A \","
                + "\"receiverPhone\":\"0912345678\",\"shippingAddress\":\"Ha Noi\"}";
    }

    private Shipment shipment() {
        OffsetDateTime now = OffsetDateTime.now();
        return new Shipment(UUID.randomUUID(), "SP-ABC", orderId, UUID.randomUUID(), "G16-Mart Express",
                "Nguyen Van A", "0912345678", "Ha Noi", "WAITING_PICKUP", null, null, now, now);
    }

    @Test
    void rejectsMissingToken() throws Exception {
        mvc.perform(post("/internal/shipments").contentType(MediaType.APPLICATION_JSON).content(body()))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/internal/shipments/orders/" + orderId).header(HEADER, "wrong"))
                .andExpect(status().isUnauthorized());
        verify(shipments, never()).ensureForOrder(any());
    }

    @Test
    void ensurePassesRequestToService() throws Exception {
        when(shipments.ensureForOrder(any())).thenReturn(shipment());

        mvc.perform(post("/internal/shipments").header(HEADER, TOKEN).contentType(MediaType.APPLICATION_JSON).content(body()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trackingCode").value("SP-ABC"))
                .andExpect(jsonPath("$.status").value("WAITING_PICKUP"));

        verify(shipments).ensureForOrder(argThat(s -> s.orderId().equals(orderId)
                && s.carrier().equals("G16-Mart Express") && s.receiverName().equals(" Nguyen Van A ")));
    }

    @Test
    void rejectsMissingReceiver() throws Exception {
        mvc.perform(post("/internal/shipments").header(HEADER, TOKEN).contentType(MediaType.APPLICATION_JSON)
                        .content(body().replace("\" Nguyen Van A \"", "\"\"")))
                .andExpect(status().isBadRequest());
        verify(shipments, never()).ensureForOrder(any());
    }

    @Test
    void byOrderReturns404WhenNoShipment() throws Exception {
        when(shipments.findByOrder(orderId)).thenThrow(new ResponseStatusException(HttpStatus.NOT_FOUND));
        mvc.perform(get("/internal/shipments/orders/" + orderId).header(HEADER, TOKEN))
                .andExpect(status().isNotFound());
    }
}
