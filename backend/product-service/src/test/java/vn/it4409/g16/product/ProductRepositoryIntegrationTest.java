package vn.it4409.g16.product;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import vn.it4409.g16.product.category.entity.Category;
import vn.it4409.g16.product.category.repository.CategoryRepository;
import vn.it4409.g16.product.inventory.entity.Inventory;
import vn.it4409.g16.product.inventory.entity.InventoryEvent;
import vn.it4409.g16.product.inventory.entity.InventoryEventType;
import vn.it4409.g16.product.inventory.entity.InventoryReservation;
import vn.it4409.g16.product.inventory.entity.InventoryReservationItem;
import vn.it4409.g16.product.inventory.entity.ReservationStatus;
import vn.it4409.g16.product.inventory.repository.InventoryEventRepository;
import vn.it4409.g16.product.inventory.repository.InventoryRepository;
import vn.it4409.g16.product.inventory.repository.InventoryReservationItemRepository;
import vn.it4409.g16.product.inventory.repository.InventoryReservationRepository;
import vn.it4409.g16.product.product.entity.Product;
import vn.it4409.g16.product.product.repository.ProductRepository;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ProductRepositoryIntegrationTest {

    @Autowired
    private CategoryRepository categoryRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private InventoryRepository inventoryRepository;

    @Autowired
    private InventoryReservationRepository reservationRepository;

    @Autowired
    private InventoryReservationItemRepository reservationItemRepository;

    @Autowired
    private InventoryEventRepository inventoryEventRepository;

    @Test
    void shouldSaveAndQueryAllRepositories() {
        // 1. Category
        Category category = categoryRepository.saveAndFlush(
                new Category("Electronics", "electronics", "Electronic products")
        );

        assertThat(categoryRepository.findByNameNormalized("electronics"))
                .isPresent();

        assertThat(categoryRepository.existsByNameNormalized("electronics"))
                .isTrue();

        // 2. Product
        Product product = productRepository.saveAndFlush(
                new Product(
                        category,
                        "Wireless Mouse",
                        "Bluetooth wireless mouse",
                        "TEST-MOUSE-001",
                        new BigDecimal("250000.00"),
                        new BigDecimal("300000.00")
                )
        );

        assertThat(productRepository.findBySku("TEST-MOUSE-001"))
                .isPresent();

        assertThat(productRepository.existsBySku("TEST-MOUSE-001"))
                .isTrue();

        // 3. Inventory
        Inventory inventory = new Inventory(product);
        inventory.adjustQuantity(20);

        inventory = inventoryRepository.saveAndFlush(inventory);

        assertThat(inventoryRepository.findByProductId(product.getId()))
                .isPresent();

        assertThat(inventory.getAvailableQuantity()).isEqualTo(20);

        assertThat(inventoryRepository.findByProductIdForUpdate(product.getId()))
                .isPresent();

        // 4. Reservation
        UUID orderId = UUID.randomUUID();
        String idempotencyKey = "test-reservation-" + UUID.randomUUID();

        InventoryReservation reservation = reservationRepository.saveAndFlush(
                new InventoryReservation(
                        orderId,
                        idempotencyKey,
                        OffsetDateTime.now().plusMinutes(15)
                )
        );

        assertThat(reservationRepository.findByOrderId(orderId))
                .isPresent();

        assertThat(reservationRepository.findByIdempotencyKey(idempotencyKey))
                .isPresent();

        assertThat(reservationRepository.findByIdForUpdate(reservation.getId()))
                .isPresent();

        assertThat(reservationRepository.findExpiredReservations(
        ReservationStatus.RESERVED,
        OffsetDateTime.now().plusHours(1),
        PageRequest.of(0, 10)
)).hasSize(1);

        // 5. Reservation item
        InventoryReservationItem item = reservationItemRepository.saveAndFlush(
                new InventoryReservationItem(reservation, product, 3)
        );

        assertThat(reservationItemRepository
        .findByReservationIdOrderByProductIdAsc(reservation.getId()))
                .hasSize(1)
                .first()
                .extracting(InventoryReservationItem::getQuantity)
                .isEqualTo(3);

        // 6. Inventory event
        String eventIdempotencyKey = "test-event-" + UUID.randomUUID();

        InventoryEvent event = inventoryEventRepository.saveAndFlush(
                new InventoryEvent(
                        product,
                        reservation,
                        InventoryEventType.STOCK_ADJUSTED,
                        20,
                        0,
                        "Initial test stock",
                        eventIdempotencyKey
                )
        );

        assertThat(inventoryEventRepository.findByIdempotencyKey(eventIdempotencyKey))
                .isPresent();

        assertThat(inventoryEventRepository.findByReservationId(reservation.getId()))
                .hasSize(1);

        assertThat(inventoryEventRepository
                .findByProductIdOrderByCreatedAtDesc(
                        product.getId(),
                        PageRequest.of(0, 10)
                ).getContent())
                .hasSize(1)
                .first()
                .extracting(InventoryEvent::getId)
                .isEqualTo(event.getId());
    }
}