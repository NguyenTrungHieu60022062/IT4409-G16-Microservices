package vn.it4409.g16.product.inventory.entity;

import java.util.UUID;

import jakarta.persistence.*;

import vn.it4409.g16.product.product.entity.Product;

@Entity
@Table(
    name = "inventory_reservation_items",
    uniqueConstraints = {
        @UniqueConstraint(
            name = "uk_reservation_item_product",
            columnNames = {"reservation_id", "product_id"}
        )
    }
)
public class InventoryReservationItem {

    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reservation_id", nullable = false)
    private InventoryReservation reservation;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Column(nullable = false)
    private Integer quantity;

    protected InventoryReservationItem() {
    }

    public InventoryReservationItem(
            InventoryReservation reservation,
            Product product,
            Integer quantity
    ) {
        this.id = UUID.randomUUID();
        this.reservation = reservation;
        this.product = product;
        this.quantity = quantity;
    }

    @PrePersist
    protected void onCreate() {
        if (id == null) {
            id = UUID.randomUUID();
        }
    }

    public UUID getId() {
        return id;
    }

    public InventoryReservation getReservation() {
        return reservation;
    }

    public Product getProduct() {
        return product;
    }

    public Integer getQuantity() {
        return quantity;
    }
}
