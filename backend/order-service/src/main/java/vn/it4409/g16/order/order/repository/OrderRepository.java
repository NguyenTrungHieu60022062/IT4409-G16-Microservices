package vn.it4409.g16.order.order.repository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import vn.it4409.g16.order.order.entity.CustomerOrder;
import vn.it4409.g16.order.order.entity.OrderStatus;
import vn.it4409.g16.order.order.entity.PaymentMethod;

public interface OrderRepository extends JpaRepository<CustomerOrder, UUID> {

    Optional<CustomerOrder> findByIdAndUserId(UUID id, UUID userId);

    Optional<CustomerOrder> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);

    List<CustomerOrder> findByUserIdOrderByCreatedAtDesc(UUID userId, Pageable pageable);

    List<CustomerOrder> findByUserIdAndStatusOrderByCreatedAtDesc(
            UUID userId, OrderStatus status, Pageable pageable);

    List<CustomerOrder> findAllByOrderByCreatedAtDesc(Pageable pageable);

    List<CustomerOrder> findByStatusOrderByCreatedAtDesc(OrderStatus status, Pageable pageable);

    /** Khóa dòng đơn để hai thao tác đổi trạng thái đồng thời không đè nhau. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from CustomerOrder o where o.id = :id")
    Optional<CustomerOrder> findByIdForUpdate(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from CustomerOrder o where o.id = :id and o.userId = :userId")
    Optional<CustomerOrder> findByIdAndUserIdForUpdate(
            @Param("id") UUID id, @Param("userId") UUID userId);

    @Query("""
            select o.id from CustomerOrder o
            where o.status = :status and o.reservationExpiresAt < :now
            order by o.reservationExpiresAt asc
            """)
    List<UUID> findExpiredIds(
            @Param("status") OrderStatus status,
            @Param("now") OffsetDateTime now,
            Pageable pageable);

    @Query("""
            select o.id from CustomerOrder o
            where o.status = :status and o.paymentMethod <> :excluded and o.reservationExpiresAt >= :now
            order by o.reservationExpiresAt asc, o.id
            """)
    List<UUID> findIdsAwaitingPayment(
            @Param("status") OrderStatus status,
            @Param("excluded") PaymentMethod excluded,
            @Param("now") OffsetDateTime now,
            Pageable pageable);

    @Query("""
            select o.id from CustomerOrder o
            where o.status in :statuses and o.shipmentId is not null
            order by o.id
            """)
    List<UUID> findIdsWithShipment(@Param("statuses") List<OrderStatus> statuses, Pageable pageable);
}
