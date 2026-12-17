
package vn.it4409.g16.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import vn.it4409.g16.product.category.entity.Category;
import vn.it4409.g16.product.category.repository.CategoryRepository;
import vn.it4409.g16.product.inventory.dto.InventoryDtos.InventoryAdjustmentRequest;
import vn.it4409.g16.product.inventory.entity.InventoryEventType;
import vn.it4409.g16.product.inventory.repository.InventoryRepository;
import vn.it4409.g16.product.inventory.service.InventoryService;
import vn.it4409.g16.product.product.dto.ProductDtos.CreateProductRequest;
import vn.it4409.g16.product.product.dto.ProductDtos.ProductResponse;
import vn.it4409.g16.product.product.service.ProductService;
import vn.it4409.g16.product.web.ApiException;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class InventoryServiceIntegrationTest {

    @Autowired
    private InventoryService inventoryService;

    @Autowired
    private ProductService productService;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private InventoryRepository inventoryRepository;

    private Category category;
    private ProductResponse product;

    @BeforeEach
    void setUp() {
        category = categoryRepository.save(
                new Category("Electronics", "electronics", "Electronic products")
        );

        product = createProduct("Laptop", "LAPTOP-001");
    }

    @Test
    void shouldGetInventoryForProduct() {
        var response = inventoryService.getInventory(product.id());

        assertThat(response.productId()).isEqualTo(product.id());
        assertThat(response.productName()).isEqualTo("Laptop");
        assertThat(response.sku()).isEqualTo("LAPTOP-001");
        assertThat(response.quantity()).isZero();
        assertThat(response.reservedQuantity()).isZero();
        assertThat(response.availableQuantity()).isZero();
    }

    @Test
    void shouldIncreaseInventory() {
        var response = inventoryService.adjustInventory(
                product.id(),
                new InventoryAdjustmentRequest(
                        10,
                        "adjustment-001",
                        "Initial stock"
                )
        );

        assertThat(response.quantity()).isEqualTo(10);
        assertThat(response.reservedQuantity()).isZero();
        assertThat(response.availableQuantity()).isEqualTo(10);
    }

    @Test
    void shouldDecreaseInventory() {
        inventoryService.adjustInventory(
                product.id(),
                new InventoryAdjustmentRequest(
                        10,
                        "adjustment-002",
                        "Add stock"
                )
        );

        var response = inventoryService.adjustInventory(
                product.id(),
                new InventoryAdjustmentRequest(
                        -3,
                        "adjustment-003",
                        "Remove damaged stock"
                )
        );

        assertThat(response.quantity()).isEqualTo(7);
        assertThat(response.availableQuantity()).isEqualTo(7);
    }

    @Test
    void shouldRejectAdjustmentThatMakesQuantityNegative() {
        assertThatThrownBy(() -> inventoryService.adjustInventory(
                product.id(),
                new InventoryAdjustmentRequest(
                        -1,
                        "adjustment-004",
                        "Invalid reduction"
                )
        ))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;
                    assertThat(apiException.status().value()).isEqualTo(400);
                    assertThat(apiException.code())
                            .isEqualTo("INVALID_INVENTORY_ADJUSTMENT");
                });
    }

    @Test
    void shouldRejectAdjustmentBelowReservedQuantity() {
        inventoryService.adjustInventory(
                product.id(),
                new InventoryAdjustmentRequest(
                        10,
                        "adjustment-005",
                        "Add stock"
                )
        );

        var inventory = inventoryRepository
                .findByProductId(product.id())
                .orElseThrow();

        inventory.reserve(7);

        assertThatThrownBy(() -> inventoryService.adjustInventory(
                product.id(),
                new InventoryAdjustmentRequest(
                        -4,
                        "adjustment-006",
                        "Reduce stock"
                )
        ))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;
                    assertThat(apiException.status().value()).isEqualTo(400);
                    assertThat(apiException.code())
                            .isEqualTo("INVALID_INVENTORY_ADJUSTMENT");
                });
    }

    @Test
    void shouldRejectZeroQuantityChange() {
        assertThatThrownBy(() -> inventoryService.adjustInventory(
                product.id(),
                new InventoryAdjustmentRequest(
                        0,
                        "adjustment-007",
                        "Zero adjustment"
                )
        ))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;
                    assertThat(apiException.status().value()).isEqualTo(400);
                    assertThat(apiException.code())
                            .isEqualTo("INVALID_QUANTITY_CHANGE");
                });
    }

    @Test
    void shouldNotApplySameIdempotentAdjustmentTwice() {
        var request = new InventoryAdjustmentRequest(
                10,
                "adjustment-008",
                "Add stock"
        );

        inventoryService.adjustInventory(product.id(), request);

        var repeatedResponse = inventoryService.adjustInventory(
                product.id(),
                request
        );

        assertThat(repeatedResponse.quantity()).isEqualTo(10);
        assertThat(repeatedResponse.availableQuantity()).isEqualTo(10);
    }

    @Test
    void shouldRejectReusingIdempotencyKeyWithDifferentPayload() {
        inventoryService.adjustInventory(
                product.id(),
                new InventoryAdjustmentRequest(
                        10,
                        "adjustment-009",
                        "Add stock"
                )
        );

        assertThatThrownBy(() -> inventoryService.adjustInventory(
                product.id(),
                new InventoryAdjustmentRequest(
                        20,
                        "adjustment-009",
                        "Different adjustment"
                )
        ))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;
                    assertThat(apiException.status().value()).isEqualTo(409);
                    assertThat(apiException.code())
                            .isEqualTo("IDEMPOTENCY_KEY_REUSED");
                });
    }

    @Test
    void shouldReturnInventoryEventsWithPagination() {
        inventoryService.adjustInventory(
                product.id(),
                new InventoryAdjustmentRequest(
                        10,
                        "adjustment-010",
                        "First adjustment"
                )
        );

        inventoryService.adjustInventory(
                product.id(),
                new InventoryAdjustmentRequest(
                        5,
                        "adjustment-011",
                        "Second adjustment"
                )
        );

        var response = inventoryService.getInventoryEvents(
                product.id(),
                0,
                1
        );

        assertThat(response.items()).hasSize(1);
        assertThat(response.page()).isZero();
        assertThat(response.size()).isEqualTo(1);
        assertThat(response.total()).isEqualTo(2);
        assertThat(response.items().get(0).eventType())
                .isEqualTo(InventoryEventType.STOCK_ADJUSTED);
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
