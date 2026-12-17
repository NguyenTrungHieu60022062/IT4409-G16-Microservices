
package vn.it4409.g16.product.inventory.service;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import vn.it4409.g16.product.inventory.dto.InventoryDtos.AvailabilityResponse;
import vn.it4409.g16.product.inventory.dto.InventoryDtos.InventoryAdjustmentRequest;
import vn.it4409.g16.product.inventory.dto.InventoryDtos.InventoryEventResponse;
import vn.it4409.g16.product.inventory.dto.InventoryDtos.InventoryResponse;
import vn.it4409.g16.product.inventory.entity.Inventory;
import vn.it4409.g16.product.inventory.entity.InventoryEvent;
import vn.it4409.g16.product.inventory.entity.InventoryEventType;
import vn.it4409.g16.product.inventory.repository.InventoryEventRepository;
import vn.it4409.g16.product.inventory.repository.InventoryRepository;
import vn.it4409.g16.product.product.entity.Product;
import vn.it4409.g16.product.product.entity.ProductStatus;
import vn.it4409.g16.product.product.repository.ProductRepository;
import vn.it4409.g16.product.web.ApiException;
import vn.it4409.g16.product.web.ProductDtos.PageResponse;

@Service
@Transactional(readOnly = true)
public class InventoryService {

    private static final int MAX_PAGE_SIZE = 50;

    private final InventoryRepository inventoryRepository;
    private final InventoryEventRepository inventoryEventRepository;
    private final ProductRepository productRepository;

    public InventoryService(
            InventoryRepository inventoryRepository,
            InventoryEventRepository inventoryEventRepository,
            ProductRepository productRepository
    ) {
        this.inventoryRepository = inventoryRepository;
        this.inventoryEventRepository = inventoryEventRepository;
        this.productRepository = productRepository;
    }

    public InventoryResponse getInventory(UUID productId) {
        Product product = getActiveProduct(productId);

        Inventory inventory = inventoryRepository
                .findByProductId(product.getId())
                .orElseThrow(() -> ApiException.notFound(
                        "INVENTORY_NOT_FOUND",
                        "Inventory not found"
                ));

        return InventoryResponse.from(inventory);
    }

    public AvailabilityResponse getAvailability(UUID productId) {
        InventoryResponse inventory = getInventory(productId);
        int available = Math.max(0, inventory.availableQuantity());

        return new AvailabilityResponse(
                inventory.productId(),
                available,
                available > 0
        );
    }

    @Transactional
    public InventoryResponse adjustInventory(
            UUID productId,
            InventoryAdjustmentRequest request
    ) {
        if (request == null || request.quantityChange() == null) {
            throw ApiException.badRequest(
                    "INVALID_QUANTITY_CHANGE",
                    "Quantity change is required",
                    List.of()
            );
        }

        int quantityChange = request.quantityChange();

        if (quantityChange == 0) {
            throw ApiException.badRequest(
                    "INVALID_QUANTITY_CHANGE",
                    "Quantity change must not be zero",
                    List.of()
            );
        }

        String idempotencyKey = normalizeIdempotencyKey(
                request.idempotencyKey()
        );

        String description = normalizeDescription(request.description());

        // Lock Product first to maintain a consistent lock order.
        Product product = productRepository.findByIdForUpdate(productId)
                .orElseThrow(() -> ApiException.notFound(
                        "PRODUCT_NOT_FOUND",
                        "Product not found"
                ));

        if (product.getStatus() != ProductStatus.ACTIVE) {
            throw ApiException.conflict(
                    "PRODUCT_NOT_ACTIVE",
                    "Cannot adjust inventory for an inactive product"
            );
        }

        // Check whether this request has already been processed.
        var existingEvent = inventoryEventRepository
                .findByIdempotencyKey(idempotencyKey);

        if (existingEvent.isPresent()) {
            InventoryEvent event = existingEvent.get();

            boolean sameRequest =
                    event.getProduct().getId().equals(productId)
                    && event.getEventType() == InventoryEventType.STOCK_ADJUSTED
                    && Objects.equals(event.getQuantityChange(), quantityChange)
                    && Objects.equals(event.getDescription(), description);

            if (!sameRequest) {
                throw ApiException.conflict(
                        "IDEMPOTENCY_KEY_REUSED",
                        "Idempotency key has already been used for another request"
                );
            }

            Inventory existingInventory = inventoryRepository
                    .findByProductIdForUpdate(productId)
                    .orElseThrow(() -> ApiException.conflict(
                            "INVENTORY_NOT_INITIALIZED",
                            "Inventory has not been initialized for this product"
                    ));

            return InventoryResponse.from(existingInventory);
        }

        // Lock Inventory after Product.
        Inventory inventory = inventoryRepository
                .findByProductIdForUpdate(productId)
                .orElseThrow(() -> ApiException.conflict(
                        "INVENTORY_NOT_INITIALIZED",
                        "Inventory has not been initialized for this product"
                ));

        try {
            inventory.adjustQuantity(quantityChange);
        } catch (IllegalArgumentException exception) {
            throw ApiException.badRequest(
                    "INVALID_INVENTORY_ADJUSTMENT",
                    exception.getMessage(),
                    List.of()
            );
        }

        InventoryEvent event = new InventoryEvent(
                product,
                null,
                InventoryEventType.STOCK_ADJUSTED,
                quantityChange,
                0,
                description,
                idempotencyKey
        );

        inventoryEventRepository.save(event);

        return InventoryResponse.from(inventory);
    }

    public PageResponse<InventoryEventResponse> getInventoryEvents(
            UUID productId,
            int page,
            int size
    ) {
        getActiveProduct(productId);
        validatePagination(page, size);

        Pageable pageable = PageRequest.of(
                page,
                size,
                Sort.by(Sort.Direction.DESC, "createdAt")
        );

        Page<InventoryEvent> events =
                inventoryEventRepository
                        .findByProductIdOrderByCreatedAtDesc(
                                productId,
                                pageable
                        );

        List<InventoryEventResponse> items = events.getContent()
                .stream()
                .map(InventoryEventResponse::from)
                .toList();

        return new PageResponse<>(
                items,
                events.getNumber(),
                events.getSize(),
                events.getTotalElements()
        );
    }

    private Product getActiveProduct(UUID productId) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> ApiException.notFound(
                        "PRODUCT_NOT_FOUND",
                        "Product not found"
                ));

        if (product.getStatus() != ProductStatus.ACTIVE) {
            throw ApiException.notFound(
                    "PRODUCT_NOT_FOUND",
                    "Product not found"
            );
        }

        return product;
    }

    private void validatePagination(int page, int size) {
        if (page < 0 || size < 1 || size > MAX_PAGE_SIZE) {
            throw ApiException.badRequest(
                    "INVALID_PAGINATION",
                    "Page must be non-negative and size must be between 1 and 50",
                    List.of()
            );
        }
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

    private String normalizeDescription(String description) {
        if (description == null || description.isBlank()) {
            return null;
        }

        String normalized = description.trim();

        if (normalized.length() > 500) {
            throw ApiException.badRequest(
                    "INVALID_DESCRIPTION",
                    "Description must not exceed 500 characters",
                    List.of()
            );
        }

        return normalized;
    }
}
