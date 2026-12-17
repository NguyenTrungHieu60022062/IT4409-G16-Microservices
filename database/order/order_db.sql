-- =====================================================
-- G16-MART - ORDER DATABASE
-- Database: order_db
-- Service: Order Service
-- PostgreSQL 17
-- (Giống migration Flyway V1__init_order_schema.sql của order-service)
-- product_id / user_id thuộc service khác nên không có FK liên database.
-- =====================================================

BEGIN;

CREATE TABLE IF NOT EXISTS orders (
    id UUID PRIMARY KEY,
    order_code VARCHAR(32) NOT NULL,
    user_id UUID NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    receiver_name VARCHAR(120) NOT NULL,
    receiver_phone VARCHAR(20) NOT NULL,
    shipping_address VARCHAR(500) NOT NULL,
    note VARCHAR(500),
    subtotal NUMERIC(15,2) NOT NULL,
    shipping_fee NUMERIC(15,2) NOT NULL DEFAULT 0,
    total_amount NUMERIC(15,2) NOT NULL,
    reservation_id UUID,
    reservation_expires_at TIMESTAMPTZ,
    idempotency_key VARCHAR(100),
    cancel_reason VARCHAR(255),
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_orders_order_code UNIQUE (order_code),
    CONSTRAINT chk_orders_status
        CHECK (status IN ('PENDING', 'CONFIRMED', 'SHIPPING', 'COMPLETED', 'CANCELLED', 'EXPIRED')),
    CONSTRAINT chk_orders_amounts
        CHECK (subtotal >= 0 AND shipping_fee >= 0 AND total_amount >= 0)
);

-- Chống tạo trùng đơn khi người dùng bấm đặt hàng nhiều lần (cùng Idempotency-Key)
CREATE UNIQUE INDEX IF NOT EXISTS uq_orders_user_idempotency
    ON orders (user_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_orders_user_created ON orders (user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_orders_status_created ON orders (status, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_orders_pending_expiry
    ON orders (reservation_expires_at)
    WHERE status = 'PENDING';

CREATE TABLE IF NOT EXISTS order_items (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL,
    line_no INTEGER NOT NULL,
    -- product_id thuộc Product Service nên không có FK liên database
    product_id UUID NOT NULL,
    product_name VARCHAR(200) NOT NULL,
    sku VARCHAR(64),
    unit_price NUMERIC(15,2) NOT NULL,
    quantity INTEGER NOT NULL,
    line_total NUMERIC(15,2) NOT NULL,

    CONSTRAINT fk_order_items_order
        FOREIGN KEY (order_id) REFERENCES orders(id) ON DELETE CASCADE,
    CONSTRAINT uq_order_items_product UNIQUE (order_id, product_id),
    CONSTRAINT chk_order_items_quantity CHECK (quantity > 0),
    CONSTRAINT chk_order_items_amounts CHECK (unit_price >= 0 AND line_total >= 0)
);

CREATE INDEX IF NOT EXISTS idx_order_items_order_id ON order_items (order_id);

CREATE TABLE IF NOT EXISTS order_events (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL,
    from_status VARCHAR(20),
    to_status VARCHAR(20) NOT NULL,
    actor_id UUID,
    note VARCHAR(255),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_order_events_order
        FOREIGN KEY (order_id) REFERENCES orders(id) ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_order_events_order_id ON order_events (order_id, created_at);

COMMIT;
