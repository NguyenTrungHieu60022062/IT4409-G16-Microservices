-- Mã tham chiếu gửi sang VNPay (vnp_TxnRef) của lần thanh toán gần nhất; mỗi lần bấm thanh toán sinh mã mới.
ALTER TABLE payments ADD COLUMN gateway_txn_ref VARCHAR(100);
CREATE UNIQUE INDEX uq_payments_gateway_txn_ref ON payments(gateway_txn_ref) WHERE gateway_txn_ref IS NOT NULL;
