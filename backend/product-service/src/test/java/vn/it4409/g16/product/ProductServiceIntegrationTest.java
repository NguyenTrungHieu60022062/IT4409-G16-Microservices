package vn.it4409.g16.product;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import vn.it4409.g16.product.category.entity.Category;
import vn.it4409.g16.product.category.entity.CategoryStatus;
import vn.it4409.g16.product.category.repository.CategoryRepository;
import vn.it4409.g16.product.product.dto.ProductDtos.CreateProductRequest;
import vn.it4409.g16.product.product.dto.ProductDtos.ProductResponse;
import vn.it4409.g16.product.product.dto.ProductDtos.UpdateProductRequest;
import vn.it4409.g16.product.product.entity.ProductStatus;
import vn.it4409.g16.product.product.service.ProductService;
import vn.it4409.g16.product.web.ApiException;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ProductServiceIntegrationTest {

    @Autowired
    private ProductService productService;

    @Autowired
    private CategoryRepository categoryRepository;

    private Category category;

    @BeforeEach
    void setUp() {
        category = categoryRepository.save(
                new Category("Electronics", "electronics", "Electronic products")
        );
    }

    @Test
    void shouldCreateProduct() {
        ProductResponse response = productService.createProduct(
                new CreateProductRequest(
                        category.getId(),
                        "Laptop",
                        "Gaming laptop",
                        "LAPTOP-001",
                        new BigDecimal("25000000"),
                        new BigDecimal("28000000")
                )
        );

        assertEquals("Laptop", response.name());
        assertEquals("LAPTOP-001", response.sku());
        assertEquals(ProductStatus.ACTIVE, response.status());
        assertEquals(category.getId(), response.categoryId());
    }

    @Test
    void shouldNormalizeSkuToUppercase() {
        ProductResponse response = productService.createProduct(
                new CreateProductRequest(
                        category.getId(),
                        "Mouse",
                        null,
                        " mouse-001 ",
                        new BigDecimal("500000"),
                        null
                )
        );

        assertEquals("MOUSE-001", response.sku());
    }

    @Test
    void shouldRejectDuplicateSku() {
        createProduct("Keyboard", "KEYBOARD-001");

        ApiException exception = assertThrows(
                ApiException.class,
                () -> createProduct("Another keyboard", " keyboard-001 ")
        );

        assertEquals(HttpStatus.CONFLICT, exception.status());
        assertEquals("SKU_ALREADY_EXISTS", exception.code());
    }

    @Test
    void shouldRejectProductWithInactiveCategory() {
        category.changeStatus(CategoryStatus.INACTIVE);
        categoryRepository.save(category);

        ApiException exception = assertThrows(
                ApiException.class,
                () -> createProduct("Monitor", "MONITOR-001")
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.status());
        assertEquals("CATEGORY_NOT_AVAILABLE", exception.code());
    }

    @Test
    void shouldRejectOriginalPriceLowerThanPrice() {
        ApiException exception = assertThrows(
                ApiException.class,
                () -> productService.createProduct(
                        new CreateProductRequest(
                                category.getId(),
                                "Headphone",
                                null,
                                "HEADPHONE-001",
                                new BigDecimal("1000000"),
                                new BigDecimal("900000")
                        )
                )
        );

        assertEquals(HttpStatus.BAD_REQUEST, exception.status());
        assertEquals("INVALID_PRICE_RANGE", exception.code());
    }

    @Test
    void shouldUpdateProductWithoutChangingSku() {
        ProductResponse created = createProduct("Mouse", "MOUSE-002");

        ProductResponse updated = productService.updateProduct(
                created.id(),
                new UpdateProductRequest(
                        category.getId(),
                        "Wireless Mouse",
                        "Updated description",
                        new BigDecimal("650000"),
                        new BigDecimal("750000")
                )
        );

        assertEquals("Wireless Mouse", updated.name());
        assertEquals("MOUSE-002", updated.sku());
        assertEquals(new BigDecimal("650000"), updated.price());
    }

    @Test
    void shouldArchiveProductAndHideItFromPublicQueries() {
        ProductResponse created = createProduct("Webcam", "WEBCAM-001");

        productService.archiveProduct(created.id());

        ApiException exception = assertThrows(
                ApiException.class,
                () -> productService.getProduct(created.id())
        );

        assertEquals(HttpStatus.NOT_FOUND, exception.status());
        assertEquals("PRODUCT_NOT_FOUND", exception.code());

        var result = productService.getProducts(
                null, category.getId(), null, null, 0, 20, null, null
        );

        assertEquals(0, result.total());
    }

    private ProductResponse createProduct(String name, String sku) {
        return productService.createProduct(
                new CreateProductRequest(
                        category.getId(),
                        name,
                        null,
                        sku,
                        new BigDecimal("1000000"),
                        null
                )
        );
    }
}