
package vn.it4409.g16.product.inventory.service;
import org.springframework.data.domain.PageRequest;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import vn.it4409.g16.product.config.ProductProperties;
import vn.it4409.g16.product.inventory.dto.ReservationDtos.ReservationItemRequest;
import vn.it4409.g16.product.inventory.dto.ReservationDtos.ReservationResponse;
import vn.it4409.g16.product.inventory.dto.ReservationDtos.ReservationRequest;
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
import vn.it4409.g16.product.product.entity.ProductStatus;
import vn.it4409.g16.product.product.repository.ProductRepository;
import vn.it4409.g16.product.web.ApiException;

@Service
@Transactional(readOnly = true)
public class InventoryReservationService {

    private final InventoryReservationRepository reservationRepository;
    private final InventoryReservationItemRepository itemRepository;
    private final InventoryRepository inventoryRepository;
    private final InventoryEventRepository eventRepository;
    private final ProductRepository productRepository;
    private final ProductProperties properties;

    public InventoryReservationService(
            InventoryReservationRepository reservationRepository,
            InventoryReservationItemRepository itemRepository,
            InventoryRepository inventoryRepository,
            InventoryEventRepository eventRepository,
            ProductRepository productRepository,
            ProductProperties properties
    ) {
        this.reservationRepository = reservationRepository;
        this.itemRepository = itemRepository;
        this.inventoryRepository = inventoryRepository;
        this.eventRepository = eventRepository;
        this.productRepository = productRepository;
        this.properties = properties;
    }

    @Transactional
    public ReservationResponse createReservation(ReservationRequest request) {
        if (request == null || request.orderId() == null) {
            throw ApiException.badRequest(
                    "INVALID_RESERVATION_REQUEST",
                    "Order ID is required",
                    List.of()
            );
        }

        String idempotencyKey = normalizeIdempotencyKey(
                request.idempotencyKey()
        );

        Map<UUID, Integer> requestedItems = normalizeItems(request.items());

        // Return the existing reservation when this request was processed before.
        var existingByKey = reservationRepository
                .findByIdempotencyKey(idempotencyKey);

        if (existingByKey.isPresent()) {
            InventoryReservation existing = existingByKey.get();

            if (!existing.getOrderId().equals(request.orderId())
                    || !hasSameItems(existing, requestedItems)) {
                throw ApiException.conflict(
                        "IDEMPOTENCY_KEY_REUSED",
                        "Idempotency key has already been used for another request"
                );
            }

            return getReservationResponse(existing);
        }

        // An order can have only one reservation.
        var existingByOrder = reservationRepository
                .findByOrderId(request.orderId());

        if (existingByOrder.isPresent()) {
            throw ApiException.conflict(
                    "ORDER_RESERVATION_EXISTS",
                    "This order already has a reservation"
            );
        }

        // Lock all products in ascending UUID order.
        Map<UUID, Product> products = new TreeMap<>();

        for (UUID productId : requestedItems.keySet()) {
            Product product = productRepository.findByIdForUpdate(productId)
                    .orElseThrow(() -> ApiException.notFound(
                            "PRODUCT_NOT_FOUND",
                            "Product not found: " + productId
                    ));

            if (product.getStatus() != ProductStatus.ACTIVE) {
                throw ApiException.conflict(
                        "PRODUCT_NOT_ACTIVE",
                        "Cannot reserve an inactive product"
                );
            }

            products.put(productId, product);
        }

        // Lock inventories in the same order, then check all stock.
        Map<UUID, Inventory> inventories = new TreeMap<>();

        for (UUID productId : requestedItems.keySet()) {
            Inventory inventory = inventoryRepository
                    .findByProductIdForUpdate(productId)
                    .orElseThrow(() -> ApiException.conflict(
                            "INVENTORY_NOT_INITIALIZED",
                            "Inventory has not been initialized for product: "
                                    + productId
                    ));

            int requestedQuantity = requestedItems.get(productId);

            if (inventory.getAvailableQuantity() < requestedQuantity) {
                throw ApiException.conflict(
                        "INSUFFICIENT_INVENTORY",
                        "Insufficient available inventory for product: "
                                + productId
                );
            }

            inventories.put(productId, inventory);
        }

        long ttlMinutes = properties.reservationTtlMinutes();

        if (ttlMinutes <= 0) {
            throw new IllegalStateException(
                    "Product reservation TTL must be greater than zero"
            );
        }

        OffsetDateTime now = OffsetDateTime.now();

        InventoryReservation reservation = new InventoryReservation(
                request.orderId(),
                idempotencyKey,
                now.plusMinutes(ttlMinutes)
        );

        reservation = reservationRepository.saveAndFlush(reservation);

        List<InventoryReservationItem> reservationItems =
                new ArrayList<>();

        List<InventoryEvent> events = new ArrayList<>();

        // Apply all stock reservations within the same transaction.
        for (Map.Entry<UUID, Integer> entry : requestedItems.entrySet()) {
            UUID productId = entry.getKey();
            int quantity = entry.getValue();

            Product product = products.get(productId);
            Inventory inventory = inventories.get(productId);

            inventory.reserve(quantity);

            reservationItems.add(
                    new InventoryReservationItem(
                            reservation,
                            product,
                            quantity
                    )
            );

            events.add(
                    new InventoryEvent(
                            product,
                            reservation,
                            InventoryEventType.RESERVED,
                            0,
                            quantity,
                            "Reserved for order " + request.orderId(),
                            null
                    )
            );
        }

        itemRepository.saveAllAndFlush(reservationItems);
        eventRepository.saveAllAndFlush(events);

        return ReservationResponse.from(reservation, reservationItems);
    }
    

    @Transactional
    public ReservationResponse confirmReservation(UUID reservationId) {
        InventoryReservation reservation = reservationRepository
                .findByIdForUpdate(reservationId)
                .orElseThrow(() -> ApiException.notFound(
                        "RESERVATION_NOT_FOUND",
                        "Reservation not found: " + reservationId
                ));

        if (reservation.getStatus() != ReservationStatus.RESERVED) {
            throw ApiException.conflict(
                    "RESERVATION_NOT_CONFIRMABLE",
                    "Only a reserved reservation can be confirmed"
            );
        }

        if (!reservation.getExpiresAt().isAfter(OffsetDateTime.now())) {
            throw ApiException.conflict(
                    "RESERVATION_EXPIRED",
                    "Reservation has expired and cannot be confirmed"
            );
        }

        List<InventoryReservationItem> items = itemRepository
                .findByReservationIdOrderByProductIdAsc(reservationId);

        List<InventoryEvent> events = new ArrayList<>();

        for (InventoryReservationItem item : items) {
            UUID productId = item.getProduct().getId();

            Inventory inventory = inventoryRepository
                    .findByProductIdForUpdate(productId)
                    .orElseThrow(() -> ApiException.conflict(
                            "INVENTORY_NOT_FOUND",
                            "Inventory not found for product: " + productId
                    ));

            int quantity = item.getQuantity();
            inventory.confirm(quantity);

            events.add(new InventoryEvent(
                    item.getProduct(),
                    reservation,
                    InventoryEventType.CONFIRMED,
                    -quantity,
                    -quantity,
                    "Confirmed for order " + reservation.getOrderId(),
                    null
            ));
        }

        reservation.confirm();
        eventRepository.saveAllAndFlush(events);

        return ReservationResponse.from(reservation, items);
    }

    @Transactional
    public ReservationResponse releaseReservation(UUID reservationId) {
        InventoryReservation reservation = reservationRepository
                .findByIdForUpdate(reservationId)
                .orElseThrow(() -> ApiException.notFound(
                        "RESERVATION_NOT_FOUND",
                        "Reservation not found: " + reservationId
                ));

        if (reservation.getStatus() == ReservationStatus.RELEASED
                || reservation.getStatus() == ReservationStatus.EXPIRED) {
            return getReservationResponse(reservation);
        }

        if (reservation.getStatus() == ReservationStatus.CONFIRMED) {
            throw ApiException.conflict(
                    "RESERVATION_NOT_RELEASABLE",
                    "A confirmed reservation cannot be released"
            );
        }

        List<InventoryReservationItem> items = itemRepository
                .findByReservationIdOrderByProductIdAsc(reservationId);

        boolean expired = !reservation.getExpiresAt()
                .isAfter(OffsetDateTime.now());

        List<InventoryEvent> events = new ArrayList<>();

        for (InventoryReservationItem item : items) {
            UUID productId = item.getProduct().getId();

            Inventory inventory = inventoryRepository
                    .findByProductIdForUpdate(productId)
                    .orElseThrow(() -> ApiException.conflict(
                            "INVENTORY_NOT_FOUND",
                            "Inventory not found for product: " + productId
                    ));

            int quantity = item.getQuantity();
            inventory.release(quantity);

            events.add(new InventoryEvent(
                    item.getProduct(),
                    reservation,
                    expired
                            ? InventoryEventType.EXPIRED
                            : InventoryEventType.RELEASED,
                    0,
                    -quantity,
                    (expired ? "Expired" : "Released")
                            + " reservation for order "
                            + reservation.getOrderId(),
                    null
            ));
        }

        if (expired) {
            reservation.expire();
        } else {
            reservation.release();
        }

        eventRepository.saveAllAndFlush(events);

        return ReservationResponse.from(reservation, items);
    }
    
    @Transactional
public int expireReservations() {
    OffsetDateTime now = OffsetDateTime.now();

    List<InventoryReservation> expiredReservations =
            reservationRepository.findExpiredReservations(
                    ReservationStatus.RESERVED,
                    now,
                    PageRequest.of(0, 100)
            );

    int expiredCount = 0;

    for (InventoryReservation reservation : expiredReservations) {
        List<InventoryReservationItem> items = itemRepository
                .findByReservationIdOrderByProductIdAsc(
                        reservation.getId()
                );

        List<InventoryEvent> events = new ArrayList<>();

        for (InventoryReservationItem item : items) {
            UUID productId = item.getProduct().getId();

            Inventory inventory = inventoryRepository
                    .findByProductIdForUpdate(productId)
                    .orElseThrow(() -> ApiException.conflict(
                            "INVENTORY_NOT_FOUND",
                            "Inventory not found for product: " + productId
                    ));

            int quantity = item.getQuantity();
            inventory.release(quantity);

            events.add(new InventoryEvent(
                    item.getProduct(),
                    reservation,
                    InventoryEventType.EXPIRED,
                    0,
                    -quantity,
                    "Expired reservation for order "
                            + reservation.getOrderId(),
                    null
            ));
        }

        reservation.expire();
        eventRepository.saveAll(events);

        expiredCount++;
    }

    return expiredCount;
}
    private ReservationResponse getReservationResponse(
            InventoryReservation reservation
    ) {
        List<InventoryReservationItem> items = itemRepository
                .findByReservationIdOrderByProductIdAsc(reservation.getId());

        return ReservationResponse.from(reservation, items);
    }

    private boolean hasSameItems(
            InventoryReservation reservation,
            Map<UUID, Integer> requestedItems
    ) {
        List<InventoryReservationItem> existingItems = itemRepository
                .findByReservationIdOrderByProductIdAsc(reservation.getId());

        if (existingItems.size() != requestedItems.size()) {
            return false;
        }

        for (InventoryReservationItem item : existingItems) {
            Integer requestedQuantity = requestedItems.get(
                    item.getProduct().getId()
            );

            if (!Objects.equals(requestedQuantity, item.getQuantity())) {
                return false;
            }
        }

        return true;
    }

    private Map<UUID, Integer> normalizeItems(
            List<ReservationItemRequest> items
    ) {
        if (items == null || items.isEmpty()) {
            throw ApiException.badRequest(
                    "INVALID_RESERVATION_ITEMS",
                    "At least one reservation item is required",
                    List.of()
            );
        }

        if (items.size() > 100) {
            throw ApiException.badRequest(
                    "INVALID_RESERVATION_ITEMS",
                    "A reservation cannot contain more than 100 items",
                    List.of()
            );
        }

        Map<UUID, Integer> normalized = new TreeMap<>();

        for (ReservationItemRequest item : items) {
            if (item == null
                    || item.productId() == null
                    || item.quantity() == null
                    || item.quantity() <= 0) {
                throw ApiException.badRequest(
                        "INVALID_RESERVATION_ITEMS",
                        "Each item requires a product ID and positive quantity",
                        List.of()
                );
            }

            if (normalized.putIfAbsent(
                    item.productId(),
                    item.quantity()
            ) != null) {
                throw ApiException.badRequest(
                        "DUPLICATE_RESERVATION_PRODUCT",
                        "A product can only appear once in a reservation",
                        List.of()
                );
            }
        }

        return normalized;
    }

    private String normalizeIdempotencyKey(String key) {
        if (key == null || key.isBlank()) {
            throw ApiException.badRequest(
                    "INVALID_IDEMPOTENCY_KEY",
                    "Idempotency key is required",
                    List.of()
            );
        }

        String normalized = key.trim();

        if (normalized.length() > 100) {
            throw ApiException.badRequest(
                    "INVALID_IDEMPOTENCY_KEY",
                    "Idempotency key must not exceed 100 characters",
                    List.of()
            );
        }

        return normalized;
    }
}
