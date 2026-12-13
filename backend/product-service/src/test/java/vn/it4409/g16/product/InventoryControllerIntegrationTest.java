
package vn.it4409.g16.product;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import vn.it4409.g16.product.category.entity.Category;
import vn.it4409.g16.product.category.repository.CategoryRepository;
import vn.it4409.g16.product.product.dto.ProductDtos.CreateProductRequest;
import vn.it4409.g16.product.product.dto.ProductDtos.ProductResponse;
import vn.it4409.g16.product.product.service.ProductService;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class InventoryControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private ProductService productService;

    private Category category;
    private ProductResponse product;

    @BeforeEach
    void setUp() {
        category = categoryRepository.save(
                new Category("Electronics", "electronics", "Electronic products")
        );

        product = productService.createProduct(
                new CreateProductRequest(
                        category.getId(),
                        "Test Laptop",
                        "Laptop for inventory testing",
                        "TEST-LAPTOP-001",
                        new BigDecimal("20000000"),
                        null
                )
        );
    }

    @Test
    void shouldRequireAuthenticationForInventoryRead() throws Exception {
        mockMvc.perform(get("/api/products/{productId}/inventory", product.id()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void shouldRequireAuthenticationForInventoryEvents() throws Exception {
        mockMvc.perform(get(
                        "/api/products/{productId}/inventory/events",
                        product.id()
                ))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(authorities = "product:read")
    void shouldRejectInventoryReadWithoutProductWritePermission() throws Exception {
        mockMvc.perform(get("/api/products/{productId}/inventory", product.id()))
                .andExpect(status().isForbidden());
    }

    @Test
    void shouldExposeOnlyAvailabilityPublicly() throws Exception {
        mockMvc.perform(get("/api/products/{productId}/availability", product.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productId").value(product.id().toString()))
                .andExpect(jsonPath("$.availableQuantity").value(0))
                .andExpect(jsonPath("$.inStock").value(false))
                .andExpect(jsonPath("$.reservedQuantity").doesNotExist())
                .andExpect(jsonPath("$.quantity").doesNotExist());
    }

    @Test
    @WithMockUser(authorities = "product:write")
    void shouldReadInventoryWithProductWritePermission() throws Exception {
        mockMvc.perform(get("/api/products/{productId}/inventory", product.id()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.productId").value(product.id().toString()))
                .andExpect(jsonPath("$.quantity").value(0))
                .andExpect(jsonPath("$.reservedQuantity").value(0))
                .andExpect(jsonPath("$.availableQuantity").value(0));
    }

    @Test
    @WithMockUser(authorities = "product:write")
    void shouldReadInventoryEventsWithProductWritePermission() throws Exception {
        mockMvc.perform(get(
                        "/api/products/{productId}/inventory/events",
                        product.id()
                ))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20));
    }

    @Test
    @WithMockUser(authorities = "product:write")
    void shouldReturnNotFoundForUnknownProductInventory() throws Exception {
        mockMvc.perform(get(
                        "/api/products/{productId}/inventory",
                        java.util.UUID.randomUUID()
                ))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRODUCT_NOT_FOUND"));
    }

    @Test
    void shouldRequireAuthenticationForInventoryAdjustment() throws Exception {
        mockMvc.perform(post(
                        "/api/products/{productId}/inventory/adjustments",
                        product.id()
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "quantityChange": 10,
                                    "idempotencyKey": "adjustment-001",
                                    "description": "Initial stock"
                                }
                                """))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(authorities = "product:read")
    void shouldRejectUserWithoutProductWritePermission() throws Exception {
        mockMvc.perform(post(
                        "/api/products/{productId}/inventory/adjustments",
                        product.id()
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "quantityChange": 10,
                                    "idempotencyKey": "adjustment-002",
                                    "description": "Initial stock"
                                }
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(authorities = "product:write")
    void shouldAdjustInventoryWithProductWritePermission() throws Exception {
        mockMvc.perform(post(
                        "/api/products/{productId}/inventory/adjustments",
                        product.id()
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "quantityChange": 10,
                                    "idempotencyKey": "adjustment-003",
                                    "description": "Initial stock"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quantity").value(10))
                .andExpect(jsonPath("$.reservedQuantity").value(0))
                .andExpect(jsonPath("$.availableQuantity").value(10));
    }

    @Test
    @WithMockUser(authorities = "product:write")
    void shouldRejectInvalidAdjustmentRequest() throws Exception {
        mockMvc.perform(post(
                        "/api/products/{productId}/inventory/adjustments",
                        product.id()
                )
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "quantityChange": 10,
                                    "idempotencyKey": ""
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    @WithMockUser(authorities = "product:write")
    void shouldRejectInvalidInventoryEventPagination() throws Exception {
        mockMvc.perform(get(
                        "/api/products/{productId}/inventory/events",
                        product.id()
                ).param("size", "100"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PAGINATION"));
    }
}
