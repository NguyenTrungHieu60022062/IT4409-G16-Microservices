
package vn.it4409.g16.product.inventory.repository;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import vn.it4409.g16.product.inventory.entity.InventoryReservationItem;

public interface InventoryReservationItemRepository
        extends JpaRepository<InventoryReservationItem, UUID> {

    @EntityGraph(attributePaths = {"product"})
    List<InventoryReservationItem> findByReservationIdOrderByProductIdAsc(
            UUID reservationId
    );
}
