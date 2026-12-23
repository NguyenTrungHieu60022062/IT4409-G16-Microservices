package vn.it4409.g16.payment.client;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import vn.it4409.g16.payment.config.ServiceProperties;

class OrderClientTest {

    private static ServiceProperties props(String token, String url) {
        return new ServiceProperties("http://auth/jwks", "iss", "aud", List.of(), token, url);
    }

    @Test
    void postsSuccessWithInternalToken() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        OrderClient client = new OrderClient(builder, props("secret-token", "http://order"));
        UUID orderId = UUID.randomUUID();
        server.expect(requestTo("http://order/internal/orders/" + orderId + "/payment-status"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("X-Internal-Service-Token", "secret-token"))
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andRespond(withSuccess());

        client.reportPaid(orderId);

        assertTrue(client.isEnabled());
        server.verify();
    }

    @Test
    void disabledWithoutUrlOrToken() {
        assertFalse(new OrderClient(RestClient.builder(), props("secret-token", "")).isEnabled());
        assertFalse(new OrderClient(RestClient.builder(), props("", "http://order")).isEnabled());
    }
}
