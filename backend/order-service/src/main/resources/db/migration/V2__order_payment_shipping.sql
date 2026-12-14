-- Liên kết đơn hàng với Payment Service và Shipping Service (id thuộc database khác nên không có FK)
ALTER TABLE orders ADD COLUMN IF NOT EXISTS payment_method VARCHAR(20) NOT NULL DEFAULT 'COD';
ALTER TABLE orders ADD COLUMN IF NOT EXISTS payment_id UUID;
ALTER TABLE orders ADD COLUMN IF NOT EXISTS shipment_id UUID;
ALTER TABLE orders ADD COLUMN IF NOT EXISTS tracking_code VARCHAR(64);

ALTER TABLE orders ADD CONSTRAINT chk_orders_payment_method
    CHECK (payment_method IN ('COD', 'E_WALLET', 'BANK_CARD', 'BANK_TRANSFER'));
