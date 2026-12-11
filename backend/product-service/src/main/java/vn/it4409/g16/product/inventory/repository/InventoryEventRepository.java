package vn.it4409.g16.product.inventory.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import vn.it4409.g16.product.inventory.entity.InventoryEvent;

public interface InventoryEventRepository
        extends JpaRepository<InventoryEvent, UUID> {

    Page<InventoryEvent> findByProductIdOrderByCreatedAtDesc(
            UUID productId,
            Pageable pageable
    );

    List<InventoryEvent> findByReservationId(UUID reservationId);

    Optional<InventoryEvent> findByIdempotencyKey(String idempotencyKey);
}
