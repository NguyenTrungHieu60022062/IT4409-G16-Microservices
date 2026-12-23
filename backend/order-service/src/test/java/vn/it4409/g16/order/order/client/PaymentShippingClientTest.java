package vn.it4409.g16.order.order.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withResourceNotFound;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import vn.it4409.g16.order.config.OrderProperties;
import vn.it4409.g16.order.order.entity.CustomerOrder;
import vn.it4409.g16.order.order.entity.PaymentMethod;
import vn.it4409.g16.order.web.ApiException;

class PaymentShippingClientTest {

    private static final OrderProperties PROPS = new OrderProperties(
            "http://auth/jwks", "iss", "aud", List.of(), "http://product", "http://cart",
            "http://payment", "http://shipping", "G16-Mart Express", "secret-token",
            BigDecimal.ZERO, BigDecimal.ZERO);

    @Test
    void ensurePaymentSendsInternalTokenAndOrderAmount() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        PaymentClient client = new PaymentClient(builder, PROPS);
        UUID orderId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();

        server.expect(requestTo("http://payment/internal/payments"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Internal-Service-Token", "secret-token"))
                .andExpect(jsonPath("$.orderId").value(orderId.toString()))
                .andExpect(jsonPath("$.amount").value(230000.0))
                .andExpect(jsonPath("$.paymentMethod").value("COD"))
                .andRespond(withSuccess("{\"id\":\"" + paymentId + "\",\"transactionCode\":\"G16-1\",\"status\":\"PENDING\",\"paidAt\":null}",
                        MediaType.APPLICATION_JSON));

        var view = client.ensurePayment(orderId, UUID.randomUUID(), new BigDecimal("230000.00"), PaymentMethod.COD);

        assertEquals(paymentId, view.id());
        server.verify();
    }

    @Test
    void cancelPaymentTreatsMissingPaymentAsNothingToDo() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        PaymentClient client = new PaymentClient(builder, PROPS);
        UUID orderId = UUID.randomUUID();

        server.expect(requestTo("http://payment/internal/payments/orders/" + orderId + "/cancel"))
                .andExpect(jsonPath("$.description").value("Khách hủy"))
                .andRespond(withResourceNotFound());

        assertTrue(client.cancelPayment(orderId, "Khách hủy").isEmpty());
        server.verify();
    }

    @Test
    void findPaymentReadsStatusOrEmptyWhenMissing() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        PaymentClient client = new PaymentClient(builder, PROPS);
        UUID orderId = UUID.randomUUID();
        UUID missing = UUID.randomUUID();

        server.expect(requestTo("http://payment/internal/payments/orders/" + orderId))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Internal-Service-Token", "secret-token"))
                .andRespond(withSuccess("{\"id\":\"" + UUID.randomUUID() + "\",\"status\":\"SUCCESS\"}",
                        MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://payment/internal/payments/orders/" + missing))
                .andRespond(withResourceNotFound());

        assertTrue(client.findPayment(orderId).orElseThrow().isPaid());
        assertTrue(client.findPayment(missing).isEmpty());
        server.verify();
    }

    @Test
    void paymentServerErrorBecomesBadGateway() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        PaymentClient client = new PaymentClient(builder, PROPS);

        server.expect(requestTo("http://payment/internal/payments")).andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        ApiException e = assertThrows(ApiException.class,
                () -> client.ensurePayment(UUID.randomUUID(), UUID.randomUUID(), BigDecimal.TEN, PaymentMethod.E_WALLET));
        assertEquals(HttpStatus.BAD_GATEWAY, e.status());
    }

    @Test
    void ensureShipmentSendsReceiverFromOrder() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ShippingClient client = new ShippingClient(builder, PROPS);
        CustomerOrder order = new CustomerOrder(UUID.randomUUID(), "ORD-1", UUID.randomUUID(),
                "Nguyen Van A", "0912345678", "1 Dai Co Viet, Ha Noi", null, null);
        UUID shipmentId = UUID.randomUUID();

        server.expect(requestTo("http://shipping/internal/shipments"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Internal-Service-Token", "secret-token"))
                .andExpect(jsonPath("$.orderId").value(order.getId().toString()))
                .andExpect(jsonPath("$.customerId").value(order.getUserId().toString()))
                .andExpect(jsonPath("$.carrier").value("G16-Mart Express"))
                .andExpect(jsonPath("$.receiverName").value("Nguyen Van A"))
                .andExpect(jsonPath("$.shippingAddress").value("1 Dai Co Viet, Ha Noi"))
                .andRespond(withSuccess("{\"id\":\"" + shipmentId + "\",\"trackingCode\":\"SP-XYZ\",\"status\":\"WAITING_PICKUP\"}",
                        MediaType.APPLICATION_JSON));

        var view = client.ensureShipment(order);

        assertEquals("SP-XYZ", view.trackingCode());
        server.verify();
    }

    @Test
    void findShipmentReadsLatestShipmentOrEmptyWhenMissing() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ShippingClient client = new ShippingClient(builder, PROPS);
        UUID orderId = UUID.randomUUID();
        UUID missing = UUID.randomUUID();

        server.expect(requestTo("http://shipping/internal/shipments/orders/" + orderId))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header("X-Internal-Service-Token", "secret-token"))
                .andRespond(withSuccess("{\"id\":\"" + UUID.randomUUID() + "\",\"trackingCode\":\"SP-1\",\"orderId\":\""
                        + orderId + "\",\"status\":\"DELIVERED\",\"carrier\":\"x\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://shipping/internal/shipments/orders/" + missing))
                .andRespond(withResourceNotFound());

        assertEquals("DELIVERED", client.findShipment(orderId).orElseThrow().status());
        assertTrue(client.findShipment(missing).isEmpty());
        server.verify();
    }
}
