package vn.it4409.g16.shipping;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import vn.it4409.g16.shipping.config.SecurityConfig;
import vn.it4409.g16.shipping.web.InternalShippingController;
import vn.it4409.g16.shipping.web.ShippingController.Shipment;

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
    @MockitoBean JdbcTemplate db;

    private final UUID orderId = UUID.randomUUID();

    private String body() {
        return "{\"orderId\":\"" + orderId + "\",\"customerId\":\"" + UUID.randomUUID()
                + "\",\"carrier\":\"Sprylo Express\",\"receiverName\":\" Nguyen Van A \","
                + "\"receiverPhone\":\"0912345678\",\"shippingAddress\":\"Ha Noi\"}";
    }

    private Shipment shipment() {
        OffsetDateTime now = OffsetDateTime.now();
        return new Shipment(UUID.randomUUID(), "SP-ABC", orderId, UUID.randomUUID(), "Sprylo Express",
                "Nguyen Van A", "0912345678", "Ha Noi", "WAITING_PICKUP", null, null, now, now);
    }

    @Test
    void rejectsMissingToken() throws Exception {
        mvc.perform(post("/internal/shipments").contentType(MediaType.APPLICATION_JSON).content(body()))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/internal/shipments/orders/" + orderId).header(HEADER, "wrong"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @SuppressWarnings("unchecked")
    void ensureReturnsExistingShipment() throws Exception {
        Shipment existing = shipment();
        when(db.query(contains("WHERE order_id=?"), any(RowMapper.class), eq(orderId))).thenReturn(List.of(existing));

        mvc.perform(post("/internal/shipments").header(HEADER, TOKEN).contentType(MediaType.APPLICATION_JSON).content(body()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trackingCode").value("SP-ABC"));

        verify(db, never()).update(contains("INSERT INTO shipments"), any(Object[].class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void ensureCreatesShipmentWithTrimmedReceiver() throws Exception {
        when(db.query(contains("WHERE id=?"), any(RowMapper.class), any(UUID.class))).thenReturn(List.of(shipment()));

        mvc.perform(post("/internal/shipments").header(HEADER, TOKEN).contentType(MediaType.APPLICATION_JSON).content(body()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("WAITING_PICKUP"));

        verify(db).update(contains("INSERT INTO shipments"), any(), anyString(), eq(orderId), any(),
                eq("Sprylo Express"), eq("Nguyen Van A"), eq("0912345678"), eq("Ha Noi"));
    }

    @Test
    void rejectsMissingReceiver() throws Exception {
        mvc.perform(post("/internal/shipments").header(HEADER, TOKEN).contentType(MediaType.APPLICATION_JSON)
                        .content(body().replace("\" Nguyen Van A \"", "\"\"")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void byOrderReturns404WhenNoShipment() throws Exception {
        mvc.perform(get("/internal/shipments/orders/" + orderId).header(HEADER, TOKEN))
                .andExpect(status().isNotFound());
    }
}
