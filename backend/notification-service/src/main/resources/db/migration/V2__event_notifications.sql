-- Thông báo tự động theo sự kiện (đơn hàng, thanh toán, giao hàng).
-- event_key duy nhất để service gửi lại cùng một sự kiện (retry, job đối soát) không tạo thông báo trùng.
ALTER TABLE notifications DROP CONSTRAINT IF EXISTS notifications_type_check;
ALTER TABLE notifications ADD CONSTRAINT notifications_type_check CHECK (type IN (
    'ORDER_CONFIRMATION', 'ORDER_UPDATE', 'PAYMENT_SUCCESS', 'PAYMENT_FAILED', 'SHIPPING_UPDATE', 'PROMOTION'));

ALTER TABLE notifications ADD COLUMN event_key VARCHAR(150);
ALTER TABLE notifications ADD CONSTRAINT uq_notifications_event_key UNIQUE (event_key); -- NULL (thông báo admin tạo tay) không bị ràng buộc
