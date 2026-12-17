package vn.it4409.g16.product;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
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
class ProductControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private ProductService productService;

    private Category category;

    @BeforeEach
    void setUp() {
        category = categoryRepository.save(
                new Category("Electronics", "electronics", "Electronic products")
        );
    }

    @Test
    void shouldAllowPublicAccessToProductList() throws Exception {
        mockMvc.perform(get("/api/products"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items").isArray())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20));
    }

    @Test
    void shouldRejectInvalidPagination() throws Exception {
        mockMvc.perform(get("/api/products")
                        .param("page", "-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PAGINATION"));
    }

    @Test
    void shouldRejectInvalidPriceRange() throws Exception {
        mockMvc.perform(get("/api/products")
                        .param("minPrice", "2000000")
                        .param("maxPrice", "1000000"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_PRICE_RANGE"));
    }

    @Test
    void shouldRejectUnsupportedSortField() throws Exception {
        mockMvc.perform(get("/api/products")
                        .param("sortBy", "sku"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_SORT_FIELD"));
    }

    @Test
    void shouldRequireAuthenticationForProductCreation() throws Exception {
        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "categoryId": "%s",
                                    "name": "Laptop",
                                    "description": "Gaming laptop",
                                    "sku": "LAPTOP-001",
                                    "price": 25000000,
                                    "originalPrice": 28000000
                                }
                                """.formatted(category.getId())))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(authorities = "product:read")
    void shouldRejectUserWithoutProductWritePermission() throws Exception {
        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "categoryId": "%s",
                                    "name": "Laptop",
                                    "sku": "LAPTOP-001",
                                    "price": 25000000
                                }
                                """.formatted(category.getId())))
                .andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(authorities = "product:write")
    void shouldCreateProductWithProductWritePermission() throws Exception {
        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "categoryId": "%s",
                                    "name": "Laptop",
                                    "description": "Gaming laptop",
                                    "sku": "LAPTOP-001",
                                    "price": 25000000,
                                    "originalPrice": 28000000
                                }
                                """.formatted(category.getId())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Laptop"))
                .andExpect(jsonPath("$.sku").value("LAPTOP-001"))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    @WithMockUser(authorities = "product:write")
    void shouldRejectProductWithMissingRequiredFields() throws Exception {
        mockMvc.perform(post("/api/products")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                    "categoryId": "%s",
                                    "name": "",
                                    "sku": "",
                                    "price": 1000000
                                }
                                """.formatted(category.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    @WithMockUser(authorities = "product:write")
    void shouldArchiveProductThroughDeleteEndpoint() throws Exception {
        ProductResponse product = productService.createProduct(
                new CreateProductRequest(
                        category.getId(),
                        "Keyboard",
                        null,
                        "KEYBOARD-001",
                        new BigDecimal("500000"),
                        null
                )
        );

        mockMvc.perform(delete("/api/products/{id}", product.id()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/products/{id}", product.id()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("PRODUCT_NOT_FOUND"));
    }

    @Test
    void shouldReturnActiveProductsFromBatchEndpointPublicly() throws Exception {
        ProductResponse product = productService.createProduct(
                new CreateProductRequest(
                        category.getId(),
                        "Mouse",
                        null,
                        "MOUSE-001",
                        new BigDecimal("300000"),
                        null
                )
        );

        mockMvc.perform(get("/api/products/batch")
                        .param("ids", product.id().toString(), java.util.UUID.randomUUID().toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(product.id().toString()))
                .andExpect(jsonPath("$[0].name").value("Mouse"))
                .andExpect(jsonPath("$[0].availableQuantity").value(0))
                .andExpect(jsonPath("$[0].inStock").value(false));
    }

    @Test
    void shouldRejectBatchRequestWithoutIds() throws Exception {
        mockMvc.perform(get("/api/products/batch"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_IDS"));
    }
}
