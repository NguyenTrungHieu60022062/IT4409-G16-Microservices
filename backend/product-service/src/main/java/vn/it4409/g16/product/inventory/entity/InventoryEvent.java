package vn.it4409.g16.product.inventory.entity;

import java.time.OffsetDateTime;
import java.util.UUID;

import jakarta.persistence.*;

import vn.it4409.g16.product.product.entity.Product;

@Entity
@Table(name = "inventory_events")
public class InventoryEvent {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reservation_id")
    private InventoryReservation reservation;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 30)
    private InventoryEventType eventType;

    @Column(name = "quantity_change", nullable = false)
    private Integer quantityChange;

    @Column(name = "reserved_change", nullable = false)
    private Integer reservedChange;

    @Column(columnDefinition = "text")
    private String description;

    @Column(name = "idempotency_key", unique = true, length = 100)
    private String idempotencyKey;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    protected InventoryEvent() {
    }

    public InventoryEvent(
            Product product,
            InventoryReservation reservation,
            InventoryEventType eventType,
            Integer quantityChange,
            Integer reservedChange,
            String description,
            String idempotencyKey
    ) {
        this.id = UUID.randomUUID();
        this.product = product;
        this.reservation = reservation;
        this.eventType = eventType;
        this.quantityChange = quantityChange;
        this.reservedChange = reservedChange;
        this.description = description;
        this.idempotencyKey = idempotencyKey;
    }

    @PrePersist
    protected void onCreate() {
        if (id == null) {
            id = UUID.randomUUID();
        }
        createdAt = OffsetDateTime.now();
    }

    public UUID getId() {
        return id;
    }

    public Product getProduct() {
        return product;
    }

    public InventoryReservation getReservation() {
        return reservation;
    }

    public InventoryEventType getEventType() {
        return eventType;
    }

    public Integer getQuantityChange() {
        return quantityChange;
    }

    public Integer getReservedChange() {
        return reservedChange;
    }

    public String getDescription() {
        return description;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }
}
