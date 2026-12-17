
package vn.it4409.g16.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import vn.it4409.g16.product.category.entity.Category;
import vn.it4409.g16.product.category.repository.CategoryRepository;
import vn.it4409.g16.product.inventory.dto.InventoryDtos.InventoryAdjustmentRequest;
import vn.it4409.g16.product.inventory.dto.ReservationDtos.ReservationItemRequest;
import vn.it4409.g16.product.inventory.dto.ReservationDtos.ReservationRequest;
import vn.it4409.g16.product.inventory.entity.InventoryEventType;
import vn.it4409.g16.product.inventory.repository.InventoryEventRepository;
import vn.it4409.g16.product.inventory.repository.InventoryRepository;
import vn.it4409.g16.product.inventory.repository.InventoryReservationItemRepository;
import vn.it4409.g16.product.inventory.repository.InventoryReservationRepository;
import vn.it4409.g16.product.inventory.service.InventoryReservationService;
import vn.it4409.g16.product.inventory.service.InventoryService;
import vn.it4409.g16.product.product.dto.ProductDtos.CreateProductRequest;
import vn.it4409.g16.product.product.dto.ProductDtos.ProductResponse;
import vn.it4409.g16.product.product.service.ProductService;
import vn.it4409.g16.product.web.ApiException;
import java.time.OffsetDateTime;
import jakarta.persistence.EntityManager;
import vn.it4409.g16.product.inventory.entity.ReservationStatus;
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class InventoryReservationServiceIntegrationTest {

    @Autowired
    private InventoryReservationService reservationService;

    @Autowired
    private InventoryService inventoryService;

    @Autowired
    private ProductService productService;

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private InventoryRepository inventoryRepository;

    @Autowired
    private InventoryReservationRepository reservationRepository;

    @Autowired
    private InventoryReservationItemRepository itemRepository;

    @Autowired
    private InventoryEventRepository eventRepository;

    @Autowired
    private EntityManager entityManager;

    private Category category;
    private ProductResponse product;

    @BeforeEach
    void setUp() {
        category = categoryRepository.save(
                new Category(
                        "Electronics",
                        "electronics",
                        "Electronic products"
                )
        );

        product = createProduct("Laptop", "LAPTOP-001");
        addStock(product.id(), 20, "stock-laptop");
    }

    @Test
    void shouldCreateReservationAndIncreaseReservedQuantity() {
        UUID orderId = UUID.randomUUID();

        var response = reservationService.createReservation(
                createRequest(
                        orderId,
                        "reservation-001",
                        new ReservationItemRequest(product.id(), 5)
                )
        );

        assertThat(response.id()).isNotNull();
        assertThat(response.orderId()).isEqualTo(orderId);
        assertThat(response.status().name()).isEqualTo("RESERVED");
        assertThat(response.expiresAt()).isAfter(response.createdAt());
        assertThat(response.items()).hasSize(1);
        assertThat(response.items().get(0).quantity()).isEqualTo(5);

        var inventory = inventoryService.getInventory(product.id());

        assertThat(inventory.quantity()).isEqualTo(20);
        assertThat(inventory.reservedQuantity()).isEqualTo(5);
        assertThat(inventory.availableQuantity()).isEqualTo(15);

        var events = eventRepository.findByReservationId(response.id());

        assertThat(events).hasSize(1);
        assertThat(events.get(0).getEventType())
                .isEqualTo(InventoryEventType.RESERVED);
        assertThat(events.get(0).getQuantityChange()).isZero();
        assertThat(events.get(0).getReservedChange()).isEqualTo(5);
    }

    @Test
    void shouldCreateReservationForMultipleProducts() {
        ProductResponse secondProduct = createProduct(
                "Keyboard",
                "KEYBOARD-001"
        );
        addStock(secondProduct.id(), 10, "stock-keyboard");

        UUID orderId = UUID.randomUUID();

        var response = reservationService.createReservation(
                createRequest(
                        orderId,
                        "reservation-002",
                        new ReservationItemRequest(product.id(), 3),
                        new ReservationItemRequest(secondProduct.id(), 4)
                )
        );

        assertThat(response.items()).hasSize(2);

        assertThat(inventoryService.getInventory(product.id())
                .reservedQuantity()).isEqualTo(3);

        assertThat(inventoryService.getInventory(secondProduct.id())
                .reservedQuantity()).isEqualTo(4);

        assertThat(eventRepository.findByReservationId(response.id()))
                .hasSize(2);
    }

    @Test
    void shouldReturnExistingReservationForSameIdempotentRequest() {
        ReservationRequest request = createRequest(
                UUID.randomUUID(),
                "reservation-003",
                new ReservationItemRequest(product.id(), 5)
        );

        var firstResponse = reservationService.createReservation(request);
        var repeatedResponse = reservationService.createReservation(request);

        assertThat(repeatedResponse.id()).isEqualTo(firstResponse.id());
        assertThat(repeatedResponse.items()).hasSize(1);

        var inventory = inventoryService.getInventory(product.id());

        assertThat(inventory.quantity()).isEqualTo(20);
        assertThat(inventory.reservedQuantity()).isEqualTo(5);
        assertThat(eventRepository.findByReservationId(firstResponse.id()))
                .hasSize(1);

        assertThat(reservationRepository.findAll()).hasSize(1);
    }

    @Test
    void shouldRejectReusingIdempotencyKeyWithDifferentPayload() {
        reservationService.createReservation(
                createRequest(
                        UUID.randomUUID(),
                        "reservation-004",
                        new ReservationItemRequest(product.id(), 5)
                )
        );

        assertThatThrownBy(() -> reservationService.createReservation(
                createRequest(
                        UUID.randomUUID(),
                        "reservation-004",
                        new ReservationItemRequest(product.id(), 8)
                )
        ))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;

                    assertThat(apiException.status().value()).isEqualTo(409);
                    assertThat(apiException.code())
                            .isEqualTo("IDEMPOTENCY_KEY_REUSED");
                });

        assertThat(inventoryService.getInventory(product.id())
                .reservedQuantity()).isEqualTo(5);
    }

    @Test
    void shouldRejectCreatingAnotherReservationForSameOrder() {
        UUID orderId = UUID.randomUUID();

        reservationService.createReservation(
                createRequest(
                        orderId,
                        "reservation-005",
                        new ReservationItemRequest(product.id(), 5)
                )
        );

        assertThatThrownBy(() -> reservationService.createReservation(
                createRequest(
                        orderId,
                        "reservation-006",
                        new ReservationItemRequest(product.id(), 3)
                )
        ))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;

                    assertThat(apiException.status().value()).isEqualTo(409);
                    assertThat(apiException.code())
                            .isEqualTo("ORDER_RESERVATION_EXISTS");
                });

        assertThat(inventoryService.getInventory(product.id())
                .reservedQuantity()).isEqualTo(5);
    }

    @Test
    void shouldRejectReservationWhenInventoryIsInsufficient() {
        assertThatThrownBy(() -> reservationService.createReservation(
                createRequest(
                        UUID.randomUUID(),
                        "reservation-007",
                        new ReservationItemRequest(product.id(), 25)
                )
        ))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;

                    assertThat(apiException.status().value()).isEqualTo(409);
                    assertThat(apiException.code())
                            .isEqualTo("INSUFFICIENT_INVENTORY");
                });

        var inventory = inventoryService.getInventory(product.id());

        assertThat(inventory.quantity()).isEqualTo(20);
        assertThat(inventory.reservedQuantity()).isZero();
        assertThat(reservationRepository.findAll()).isEmpty();
    }

    @Test
    void shouldRejectDuplicateProductInReservationRequest() {
        assertThatThrownBy(() -> reservationService.createReservation(
                createRequest(
                        UUID.randomUUID(),
                        "reservation-008",
                        new ReservationItemRequest(product.id(), 2),
                        new ReservationItemRequest(product.id(), 3)
                )
        ))
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;

                    assertThat(apiException.status().value()).isEqualTo(400);
                    assertThat(apiException.code())
                            .isEqualTo("DUPLICATE_RESERVATION_PRODUCT");
                });

        assertThat(inventoryService.getInventory(product.id())
                .reservedQuantity()).isZero();
    }

    @Test
    void shouldConfirmReservationAndDecreaseQuantityAndReservedQuantity() {
        var reservation = reservationService.createReservation(
                createRequest(
                        UUID.randomUUID(),
                        "confirm-001",
                        new ReservationItemRequest(product.id(), 5)
                )
        );

        var confirmed = reservationService.confirmReservation(reservation.id());

        assertThat(confirmed.status()).isEqualTo(ReservationStatus.CONFIRMED);

        var inventory = inventoryService.getInventory(product.id());

        assertThat(inventory.quantity()).isEqualTo(15);
        assertThat(inventory.reservedQuantity()).isZero();
        assertThat(inventory.availableQuantity()).isEqualTo(15);

        var events = eventRepository.findByReservationId(reservation.id());

        assertThat(events).hasSize(2);
        assertThat(events)
                .anySatisfy(event -> {
                    assertThat(event.getEventType())
                            .isEqualTo(InventoryEventType.CONFIRMED);
                    assertThat(event.getQuantityChange()).isEqualTo(-5);
                    assertThat(event.getReservedChange()).isEqualTo(-5);
                });
    }

    @Test
    void shouldReleaseReservationWithoutDecreasingQuantity() {
        var reservation = reservationService.createReservation(
                createRequest(
                        UUID.randomUUID(),
                        "release-001",
                        new ReservationItemRequest(product.id(), 5)
                )
        );

        var released = reservationService.releaseReservation(reservation.id());

        assertThat(released.status()).isEqualTo(ReservationStatus.RELEASED);

        var inventory = inventoryService.getInventory(product.id());

        assertThat(inventory.quantity()).isEqualTo(20);
        assertThat(inventory.reservedQuantity()).isZero();
        assertThat(inventory.availableQuantity()).isEqualTo(20);

        var events = eventRepository.findByReservationId(reservation.id());

        assertThat(events).hasSize(2);
        assertThat(events)
                .anySatisfy(event -> {
                    assertThat(event.getEventType())
                            .isEqualTo(InventoryEventType.RELEASED);
                    assertThat(event.getQuantityChange()).isZero();
                    assertThat(event.getReservedChange()).isEqualTo(-5);
                });
    }

    @Test
    void shouldNotReleaseReservationMoreThanOnce() {
        var reservation = reservationService.createReservation(
                createRequest(
                        UUID.randomUUID(),
                        "release-002",
                        new ReservationItemRequest(product.id(), 5)
                )
        );

        reservationService.releaseReservation(reservation.id());
        reservationService.releaseReservation(reservation.id());

        var inventory = inventoryService.getInventory(product.id());

        assertThat(inventory.quantity()).isEqualTo(20);
        assertThat(inventory.reservedQuantity()).isZero();

        assertThat(eventRepository.findByReservationId(reservation.id()))
                .hasSize(2);
    }

    @Test
    void shouldRejectConfirmingExpiredReservation() {
        var reservation = reservationService.createReservation(
                createRequest(
                        UUID.randomUUID(),
                        "confirm-002",
                        new ReservationItemRequest(product.id(), 5)
                )
        );

        entityManager.createQuery("""
                UPDATE InventoryReservation r
                SET r.expiresAt = :expiresAt
                WHERE r.id = :id
                """)
                .setParameter("expiresAt", OffsetDateTime.now().minusMinutes(1))
                .setParameter("id", reservation.id())
                .executeUpdate();

        entityManager.flush();
        entityManager.clear();

        assertThatThrownBy(() ->
                reservationService.confirmReservation(reservation.id())
        )
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;
                    assertThat(apiException.status().value()).isEqualTo(409);
                    assertThat(apiException.code()).isEqualTo("RESERVATION_EXPIRED");
                });

        var inventory = inventoryService.getInventory(product.id());

        assertThat(inventory.quantity()).isEqualTo(20);
        assertThat(inventory.reservedQuantity()).isEqualTo(5);
    }
    
    @Test
void shouldExpireReservationAndReleaseReservedInventory() {
    ProductResponse secondProduct = createProduct(
            "Keyboard",
            "KEYBOARD-002"
    );
    addStock(secondProduct.id(), 10, "stock-keyboard-expiry");

    var reservation = reservationService.createReservation(
            createRequest(
                    UUID.randomUUID(),
                    "expiry-001",
                    new ReservationItemRequest(product.id(), 5),
                    new ReservationItemRequest(secondProduct.id(), 3)
            )
    );

    entityManager.createQuery("""
            UPDATE InventoryReservation r
            SET r.expiresAt = :expiresAt
            WHERE r.id = :id
            """)
            .setParameter("expiresAt", OffsetDateTime.now().minusMinutes(1))
            .setParameter("id", reservation.id())
            .executeUpdate();

    entityManager.flush();
    entityManager.clear();

    int expiredCount = reservationService.expireReservations();

assertThat(expiredCount).isEqualTo(1);

entityManager.flush();
entityManager.clear();

    var expiredReservation = reservationRepository
            .findById(reservation.id())
            .orElseThrow();

    assertThat(expiredReservation.getStatus())
            .isEqualTo(ReservationStatus.EXPIRED);

    var firstInventory = inventoryService.getInventory(product.id());

    assertThat(firstInventory.quantity()).isEqualTo(20);
    assertThat(firstInventory.reservedQuantity()).isZero();
    assertThat(firstInventory.availableQuantity()).isEqualTo(20);

    var secondInventory = inventoryService.getInventory(secondProduct.id());

    assertThat(secondInventory.quantity()).isEqualTo(10);
    assertThat(secondInventory.reservedQuantity()).isZero();
    assertThat(secondInventory.availableQuantity()).isEqualTo(10);

    var events = eventRepository.findByReservationId(reservation.id());

    assertThat(events).hasSize(4);

    assertThat(events)
            .filteredOn(event ->
                    event.getEventType() == InventoryEventType.EXPIRED
            )
            .hasSize(2);

    assertThat(events)
            .filteredOn(event ->
                    event.getEventType() == InventoryEventType.EXPIRED
            )
            .allSatisfy(event -> {
                assertThat(event.getQuantityChange()).isZero();
                assertThat(event.getReservedChange()).isNegative();
            });
}
    @Test
    void shouldRejectReleasingConfirmedReservation() {
        var reservation = reservationService.createReservation(
                createRequest(
                        UUID.randomUUID(),
                        "release-003",
                        new ReservationItemRequest(product.id(), 5)
                )
        );

        reservationService.confirmReservation(reservation.id());

        assertThatThrownBy(() ->
                reservationService.releaseReservation(reservation.id())
        )
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;
                    assertThat(apiException.status().value()).isEqualTo(409);
                    assertThat(apiException.code())
                            .isEqualTo("RESERVATION_NOT_RELEASABLE");
                });

        var inventory = inventoryService.getInventory(product.id());

        assertThat(inventory.quantity()).isEqualTo(15);
        assertThat(inventory.reservedQuantity()).isZero();
    }

    @Test
    void shouldRejectConfirmingReleasedReservation() {
        var reservation = reservationService.createReservation(
                createRequest(
                        UUID.randomUUID(),
                        "confirm-003",
                        new ReservationItemRequest(product.id(), 5)
                )
        );

        reservationService.releaseReservation(reservation.id());

        assertThatThrownBy(() ->
                reservationService.confirmReservation(reservation.id())
        )
                .isInstanceOf(ApiException.class)
                .satisfies(exception -> {
                    ApiException apiException = (ApiException) exception;
                    assertThat(apiException.status().value()).isEqualTo(409);
                    assertThat(apiException.code())
                            .isEqualTo("RESERVATION_NOT_CONFIRMABLE");
                });

        var inventory = inventoryService.getInventory(product.id());

        assertThat(inventory.quantity()).isEqualTo(20);
        assertThat(inventory.reservedQuantity()).isZero();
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

    private void addStock(
            UUID productId,
            int quantity,
            String idempotencyKey
    ) {
        inventoryService.adjustInventory(
                productId,
                new InventoryAdjustmentRequest(
                        quantity,
                        idempotencyKey,
                        "Initial stock"
                )
        );
    }

    private ReservationRequest createRequest(
            UUID orderId,
            String idempotencyKey,
            ReservationItemRequest... items
    ) {
        return new ReservationRequest(
                orderId,
                idempotencyKey,
                List.of(items)
        );
    }
}
