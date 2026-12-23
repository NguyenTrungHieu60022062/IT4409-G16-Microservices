-- Thời điểm order-service báo đơn đã hủy/hết hạn. Tiền VNPay về sau mốc này phải được hoàn lại.
ALTER TABLE payments ADD COLUMN order_closed_at TIMESTAMPTZ;
