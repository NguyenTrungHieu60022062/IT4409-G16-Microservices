
package vn.it4409.g16.product;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import vn.it4409.g16.product.category.entity.Category;
import vn.it4409.g16.product.category.repository.CategoryRepository;
import vn.it4409.g16.product.product.dto.ProductDtos.CreateProductRequest;
import vn.it4409.g16.product.product.dto.ProductDtos.ProductResponse;
import vn.it4409.g16.product.product.service.ProductService;
import vn.it4409.g16.product.inventory.dto.InventoryDtos.InventoryAdjustmentRequest;
import vn.it4409.g16.product.inventory.service.InventoryService;
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class InternalInventoryReservationControllerIntegrationTest {

    private static final String INTERNAL_TOKEN = "test-internal-token";
    private static final String TOKEN_HEADER = "X-Internal-Service-Token";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private ProductService productService;

    @Autowired
    private InventoryService inventoryService;

    private ProductResponse product;
    private UUID orderId;

    @BeforeEach
    void setUp() {
        Category category = categoryRepository.save(
                new Category("Electronics", "electronics", "Electronic products")
        );

        product = productService.createProduct(
                new CreateProductRequest(
                        category.getId(),
                        "Test Laptop",
                        "Laptop for reservation testing",
                        "RESERVATION-TEST-001",
                        new BigDecimal("20000000"),
                        null
                )
        );

        orderId = UUID.randomUUID();
        inventoryService.adjustInventory(
        product.id(),
        new InventoryAdjustmentRequest(
                10,
                "initial-stock-" + orderId,
                "Initial stock for reservation testing"
        )
);
    }

    @Test
    void shouldRejectRequestWithoutInternalToken() throws Exception {
        mockMvc.perform(post("/internal/inventory/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createReservationRequest()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void shouldRejectRequestWithInvalidInternalToken() throws Exception {
        mockMvc.perform(post("/internal/inventory/reservations")
                        .header(TOKEN_HEADER, "invalid-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createReservationRequest()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }

    @Test
    void shouldCreateReservationWithValidInternalToken() throws Exception {
        mockMvc.perform(post("/internal/inventory/reservations")
                        .header(TOKEN_HEADER, INTERNAL_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createReservationRequest()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderId").value(orderId.toString()))
                .andExpect(jsonPath("$.status").value("RESERVED"))
                .andExpect(jsonPath("$.items[0].productId").value(product.id().toString()))
                .andExpect(jsonPath("$.items[0].quantity").value(2));
    }

    @Test
    void shouldConfirmReservationWithValidInternalToken() throws Exception {
        String response = mockMvc.perform(post("/internal/inventory/reservations")
                        .header(TOKEN_HEADER, INTERNAL_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createReservationRequest()))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();

        UUID reservationId = extractReservationId(response);

        mockMvc.perform(post(
                        "/internal/inventory/reservations/{reservationId}/confirm",
                        reservationId
                ).header(TOKEN_HEADER, INTERNAL_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));
    }

    @Test
    void shouldReleaseReservationWithValidInternalToken() throws Exception {
        String response = mockMvc.perform(post("/internal/inventory/reservations")
                        .header(TOKEN_HEADER, INTERNAL_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(createReservationRequest()))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString();

        UUID reservationId = extractReservationId(response);

        mockMvc.perform(post(
                        "/internal/inventory/reservations/{reservationId}/release",
                        reservationId
                ).header(TOKEN_HEADER, INTERNAL_TOKEN))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RELEASED"));
    }

    @Test
    void shouldRejectConfirmRequestWithoutInternalToken() throws Exception {
        mockMvc.perform(post(
                        "/internal/inventory/reservations/{reservationId}/confirm",
                        UUID.randomUUID()
                ))
                .andExpect(status().isUnauthorized());
    }

    private String createReservationRequest() {
        return """
                {
                    "orderId": "%s",
                    "idempotencyKey": "reservation-%s",
                    "items": [
                        {
                            "productId": "%s",
                            "quantity": 2
                        }
                    ]
                }
                """.formatted(
                orderId,
                orderId,
                product.id()
        );
    }

    private UUID extractReservationId(String response) throws Exception {
        com.fasterxml.jackson.databind.JsonNode json =
                new com.fasterxml.jackson.databind.ObjectMapper().readTree(response);

        return UUID.fromString(json.get("id").asText());
    }
}
