package vn.it4409.g16.product.inventory.entity;

import java.time.OffsetDateTime;
import java.util.UUID;
import jakarta.persistence.*;
import vn.it4409.g16.product.product.entity.Product;

@Entity
@Table(name = "inventories")
public class Inventory {
    @Id
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false, unique = true)
    private Product product;

    @Column(nullable = false)
    private Integer quantity = 0;

    @Column(name = "reserved_quantity", nullable = false)
    private Integer reservedQuantity = 0;

    @Version
    @Column(nullable = false)
    private Long version;

    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    protected Inventory() {}

    public Inventory(Product product) {
        this.id = UUID.randomUUID();
        this.product = product;
        this.quantity = 0;
        this.reservedQuantity = 0;
    }

    @PrePersist
    protected void onCreate() {
        if (id == null) id = UUID.randomUUID();
        updatedAt = OffsetDateTime.now();
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = OffsetDateTime.now();
    }

    public UUID getId() { return id; }
    public Product getProduct() { return product; }
    public Integer getQuantity() { return quantity; }
    public Integer getReservedQuantity() { return reservedQuantity; }
    public Integer getAvailableQuantity() { return quantity - reservedQuantity; }
    public Long getVersion() { return version; }
    public OffsetDateTime getUpdatedAt() { return updatedAt; }

    public void adjustQuantity(int quantityChange) {
        long newQuantity = (long) this.quantity + quantityChange;

        if (newQuantity < this.reservedQuantity) {
            throw new IllegalArgumentException(
                    "Quantity cannot be lower than reserved quantity"
            );
        }

        if (newQuantity > Integer.MAX_VALUE) {
            throw new IllegalArgumentException(
                    "Quantity exceeds the maximum allowed value"
            );
        }

        this.quantity = (int) newQuantity;
    }

    public void reserve(int quantity) {
        requirePositiveQuantity(quantity);

        if (quantity > getAvailableQuantity()) {
            throw new IllegalArgumentException(
                    "Insufficient available inventory"
            );
        }

        long newReservedQuantity = (long) this.reservedQuantity + quantity;

        if (newReservedQuantity > Integer.MAX_VALUE) {
            throw new IllegalArgumentException(
                    "Reserved quantity exceeds the maximum allowed value"
            );
        }

        this.reservedQuantity = (int) newReservedQuantity;
    }

    public void release(int quantity) {
        requirePositiveQuantity(quantity);

        if (quantity > this.reservedQuantity) {
            throw new IllegalArgumentException(
                    "Cannot release more than reserved quantity"
            );
        }

        this.reservedQuantity -= quantity;
    }

    public void confirm(int quantity) {
        requirePositiveQuantity(quantity);

        if (quantity > this.reservedQuantity) {
            throw new IllegalArgumentException(
                    "Cannot confirm more than reserved quantity"
            );
        }

        this.quantity -= quantity;
        this.reservedQuantity -= quantity;
    }

    private void requirePositiveQuantity(int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException(
                    "Quantity must be greater than zero"
            );
        }
    }
}
