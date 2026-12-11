
-- Product Service - Initial database schema
-- PostgreSQL 17
-- Each microservice owns its own database.

-- =====================================================
-- 1. CATEGORIES
-- =====================================================

CREATE TABLE categories (
    id UUID PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    name_normalized VARCHAR(120) NOT NULL,
    description TEXT,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT chk_categories_name
        CHECK (LENGTH(BTRIM(name)) > 0),

    CONSTRAINT chk_categories_status
        CHECK (status IN ('ACTIVE', 'INACTIVE')),

    CONSTRAINT uq_categories_name_normalized
        UNIQUE (name_normalized)
);


-- =====================================================
-- 2. PRODUCTS
-- =====================================================

CREATE TABLE products (
    id UUID PRIMARY KEY,
    category_id UUID NOT NULL,
    name VARCHAR(200) NOT NULL,
    description TEXT,
    sku VARCHAR(64) NOT NULL,
    price NUMERIC(15, 2) NOT NULL,
    original_price NUMERIC(15, 2),
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_products_category
        FOREIGN KEY (category_id)
        REFERENCES categories(id)
        ON DELETE RESTRICT,

    CONSTRAINT uq_products_sku
        UNIQUE (sku),

    CONSTRAINT chk_products_name
        CHECK (LENGTH(BTRIM(name)) > 0),

    CONSTRAINT chk_products_sku
        CHECK (LENGTH(BTRIM(sku)) > 0),

    CONSTRAINT chk_products_price
        CHECK (price >= 0),

    CONSTRAINT chk_products_original_price
        CHECK (original_price IS NULL OR original_price >= price),

    CONSTRAINT chk_products_status
        CHECK (status IN ('ACTIVE', 'INACTIVE', 'ARCHIVED')),

    CONSTRAINT chk_products_version
        CHECK (version >= 0)
);

CREATE INDEX idx_products_category
    ON products (category_id);

CREATE INDEX idx_products_status
    ON products (status);

CREATE INDEX idx_products_name
    ON products (name);

CREATE INDEX idx_products_price
    ON products (price);

-- =====================================================
-- 3. INVENTORIES
-- =====================================================

CREATE TABLE inventories (
    id UUID PRIMARY KEY,
    product_id UUID NOT NULL,
    quantity INTEGER NOT NULL DEFAULT 0,
    reserved_quantity INTEGER NOT NULL DEFAULT 0,
    version BIGINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_inventories_product
        FOREIGN KEY (product_id)
        REFERENCES products(id)
        ON DELETE RESTRICT,

    CONSTRAINT uq_inventories_product
        UNIQUE (product_id),

    CONSTRAINT chk_inventories_quantity
        CHECK (quantity >= 0),

    CONSTRAINT chk_inventories_reserved
        CHECK (
            reserved_quantity >= 0
            AND reserved_quantity <= quantity
        ),

    CONSTRAINT chk_inventories_version
        CHECK (version >= 0)
);

-- Available quantity is calculated as:
-- quantity - reserved_quantity

-- =====================================================
-- 4. INVENTORY RESERVATIONS
-- =====================================================

CREATE TABLE inventory_reservations (
    id UUID PRIMARY KEY,
    order_id UUID NOT NULL,
    idempotency_key VARCHAR(100) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'RESERVED',
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT uq_reservations_order
        UNIQUE (order_id),

    CONSTRAINT uq_reservations_idempotency
        UNIQUE (idempotency_key),

    CONSTRAINT chk_reservations_idempotency_key
        CHECK (LENGTH(BTRIM(idempotency_key)) > 0),

    CONSTRAINT chk_reservations_status
        CHECK (
            status IN (
                'RESERVED',
                'CONFIRMED',
                'RELEASED',
                'EXPIRED'
            )
        )
);

CREATE INDEX idx_reservations_expiry
    ON inventory_reservations (status, expires_at);

CREATE INDEX idx_reservations_status
    ON inventory_reservations (status);

-- =====================================================
-- 5. INVENTORY RESERVATION ITEMS
-- =====================================================

CREATE TABLE inventory_reservation_items (
    id UUID PRIMARY KEY,
    reservation_id UUID NOT NULL,
    product_id UUID NOT NULL,
    quantity INTEGER NOT NULL,

    CONSTRAINT fk_reservation_items_reservation
        FOREIGN KEY (reservation_id)
        REFERENCES inventory_reservations(id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_reservation_items_product
        FOREIGN KEY (product_id)
        REFERENCES products(id)
        ON DELETE RESTRICT,

    CONSTRAINT uq_reservation_items_product
        UNIQUE (reservation_id, product_id),

    CONSTRAINT chk_reservation_items_quantity
        CHECK (quantity > 0)
);

CREATE INDEX idx_reservation_items_product
    ON inventory_reservation_items (product_id);

-- =====================================================
-- 6. INVENTORY EVENTS
-- =====================================================

CREATE TABLE inventory_events (
    id UUID PRIMARY KEY,
    product_id UUID NOT NULL,
    reservation_id UUID,
    event_type VARCHAR(30) NOT NULL,
    quantity_change INTEGER NOT NULL DEFAULT 0,
    reserved_change INTEGER NOT NULL DEFAULT 0,
    description TEXT,
    idempotency_key VARCHAR(100),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,

    CONSTRAINT fk_inventory_events_product
        FOREIGN KEY (product_id)
        REFERENCES products(id)
        ON DELETE RESTRICT,

    CONSTRAINT fk_inventory_events_reservation
        FOREIGN KEY (reservation_id)
        REFERENCES inventory_reservations(id)
        ON DELETE RESTRICT,

    CONSTRAINT chk_inventory_events_type
        CHECK (
            event_type IN (
                'STOCK_ADJUSTED',
                'RESERVED',
                'CONFIRMED',
                'RELEASED',
                'EXPIRED'
            )
        ),

    CONSTRAINT chk_inventory_events_idempotency
        CHECK (
            idempotency_key IS NULL
            OR LENGTH(BTRIM(idempotency_key)) > 0
        )
);

-- PostgreSQL permits multiple NULL values in a UNIQUE index.
-- Non-NULL adjustment idempotency keys must be unique.

CREATE UNIQUE INDEX uq_inventory_events_idempotency
    ON inventory_events (idempotency_key);

CREATE INDEX idx_inventory_events_product_created
    ON inventory_events (product_id, created_at DESC);

CREATE INDEX idx_inventory_events_reservation
    ON inventory_events (reservation_id);

CREATE INDEX idx_inventory_events_type
    ON inventory_events (event_type);
