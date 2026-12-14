package vn.it4409.g16.gateway;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.reactive.AutoConfigureWebTestClient;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

/** Mỗi service giả lập bằng một MockWebServer; kiểm tra gateway chuyển đúng nơi, đúng đường dẫn. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureWebTestClient
class GatewayRoutingTest {

    private static final String[] SERVICES = {"auth", "user", "notification", "payment", "shipping", "product", "cart", "order"};
    private static final MockWebServer[] SERVERS = new MockWebServer[SERVICES.length];

    static {
        for (int i = 0; i < SERVICES.length; i++) {
            SERVERS[i] = new MockWebServer();
            try {
                SERVERS[i].start();
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    @DynamicPropertySource
    static void routes(DynamicPropertyRegistry r) {
        for (int i = 0; i < SERVICES.length; i++) {
            String url = "http://localhost:" + SERVERS[i].getPort();
            r.add(SERVICES[i].toUpperCase() + "_SERVICE_URL", () -> url);
        }
    }

    @AfterAll
    static void stop() throws IOException {
        for (MockWebServer s : SERVERS) {
            s.shutdown();
        }
    }

    @Autowired WebTestClient web;

    private void expectRoute(String method, String path, String service) throws InterruptedException {
        MockWebServer server = SERVERS[java.util.Arrays.asList(SERVICES).indexOf(service)];
        server.enqueue(new MockResponse().setResponseCode(200).setBody("{\"from\":\"" + service + "\"}")
                .addHeader("Content-Type", "application/json"));

        web.method(org.springframework.http.HttpMethod.valueOf(method)).uri(path)
                .header("Authorization", "Bearer abc")
                .header("X-Internal-Service-Token", "spoofed")
                .exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.from").isEqualTo(service);

        RecordedRequest req = server.takeRequest(2, TimeUnit.SECONDS);
        assertEquals(path, req.getPath());
        assertEquals(method, req.getMethod());
        assertEquals("Bearer abc", req.getHeader("Authorization"));
        assertNull(req.getHeader("X-Internal-Service-Token"));
    }

    @Test
    void routesEachPrefixToItsService() throws InterruptedException {
        expectRoute("POST", "/api/auth/login", "auth");
        expectRoute("GET", "/api/admin/accounts?page=0", "auth");
        expectRoute("GET", "/api/users/me", "user");
        expectRoute("GET", "/api/admin/users", "user");
        expectRoute("GET", "/api/notifications/me", "notification");
        expectRoute("GET", "/api/admin/notifications/summary", "notification");
        expectRoute("GET", "/api/payments/me", "payment");
        expectRoute("GET", "/api/admin/refunds", "payment");
        expectRoute("GET", "/api/shipping/track/SP-1", "shipping");
        expectRoute("PATCH", "/api/admin/shipments/1/status", "shipping");
        expectRoute("GET", "/api/products", "product");
        expectRoute("GET", "/api/categories", "product");
        expectRoute("GET", "/api/cart", "cart");
        expectRoute("DELETE", "/api/cart/items/1", "cart");
        expectRoute("POST", "/api/orders", "order");
        expectRoute("GET", "/api/admin/orders/1", "order");
    }

    @Test
    void internalAndUnknownPathsAreNotRouted() {
        int[] before = java.util.Arrays.stream(SERVERS).mapToInt(MockWebServer::getRequestCount).toArray();

        web.post().uri("/internal/payments").exchange().expectStatus().isNotFound();
        web.post().uri("/internal/orders/1/shipment-status").exchange().expectStatus().isNotFound();
        web.get().uri("/.well-known/jwks.json").exchange().expectStatus().isNotFound();
        web.get().uri("/api/unknown").exchange().expectStatus().isNotFound();

        for (int i = 0; i < SERVERS.length; i++) {
            assertEquals(before[i], SERVERS[i].getRequestCount(), SERVICES[i] + " không được nhận request");
        }
    }

    @Test
    void healthIsUp() {
        web.get().uri("/actuator/health").exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.status").isEqualTo("UP");
    }
}
