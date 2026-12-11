
package vn.it4409.g16.product.inventory.repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import jakarta.persistence.LockModeType;

import vn.it4409.g16.product.inventory.entity.InventoryReservation;
import vn.it4409.g16.product.inventory.entity.ReservationStatus;

public interface InventoryReservationRepository
        extends JpaRepository<InventoryReservation, UUID> {

    Optional<InventoryReservation> findByOrderId(UUID orderId);

    Optional<InventoryReservation> findByIdempotencyKey(String idempotencyKey);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM InventoryReservation r WHERE r.id = :id")
    Optional<InventoryReservation> findByIdForUpdate(
            @Param("id") UUID id
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT r
            FROM InventoryReservation r
            WHERE r.status = :status
              AND r.expiresAt <= :now
            ORDER BY r.expiresAt ASC, r.id ASC
            """)
    List<InventoryReservation> findExpiredReservations(
            @Param("status") ReservationStatus status,
            @Param("now") OffsetDateTime now,
            Pageable pageable
    );
}
