# Order Service (`:8088`)

Spring Boot 3 / Java 21 / PostgreSQL / Flyway, xác thực JWT RS256 qua JWKS của Auth Service (giống Payment/Shipping/Cart).

## Luồng đặt hàng

1. `POST /api/orders` – server đọc **giá và tồn kho từ Product Service** (client không gửi giá), tính tạm tính + phí vận chuyển.
2. Gọi `POST /internal/inventory/reservations` của Product Service (header `X-Internal-Service-Token` = `ORDER_SERVICE_TOKEN`) để **giữ hàng**. Nếu không đủ hàng thì **không lưu đơn** (409).
3. Lưu đơn `PENDING`. Hàng được giữ đến `reservationExpiresAt` (TTL do Product Service quy định, mặc định 15 phút – `RESERVATION_TTL_MINUTES`).
4. Admin xác nhận -> `confirm` reservation (trừ kho thật) -> `CONFIRMED`. Hủy -> `release`. Quá hạn -> job quét mỗi phút chuyển `EXPIRED` và nhả hàng.

```
PENDING -> CONFIRMED -> SHIPPING -> COMPLETED
PENDING -> CANCELLED | EXPIRED
```

Đơn đã `CONFIRMED` không hủy được vì Product Service đã trừ kho thật và chưa có API hoàn kho.

## API

Khách hàng (cần đăng nhập, chỉ thấy đơn của mình; đơn người khác trả 404):

- `POST /api/orders` — tạo đơn. Header tùy chọn `Idempotency-Key` (gửi lại cùng khoá sẽ trả đúng đơn cũ, không tạo trùng).
- `GET /api/orders/me?status=&limit=` — danh sách đơn của tôi.
- `GET /api/orders/me/{id}` — chi tiết (kèm sản phẩm và lịch sử trạng thái).
- `POST /api/orders/me/{id}/cancel` — hủy đơn `PENDING`. Body tùy chọn `{"reason":"..."}`.

Quản trị (role ADMIN):

- `GET /api/admin/orders?status=&limit=` — danh sách mọi đơn.
- `GET /api/admin/orders/{id}` — chi tiết.
- `PATCH /api/admin/orders/{id}/status` — body `{"status":"CONFIRMED|SHIPPING|COMPLETED|CANCELLED","reason":"..."}`.

Body tạo đơn:

```json
{
  "receiverName": "Nguyễn Văn A",
  "receiverPhone": "0912345678",
  "shippingAddress": "Số 1 Đại Cồ Việt, Hà Nội",
  "note": "Giao giờ hành chính",
  "items": [{ "productId": "<product-uuid>", "quantity": 2 }]
}
```

Bỏ trống `items` để đặt **toàn bộ giỏ hàng**: Order Service gọi `GET /api/cart` của Cart Service bằng chính token của người dùng, và làm trống giỏ (`DELETE /api/cart/items`) sau khi tạo đơn thành công.

Phí vận chuyển mặc định 30.000₫, miễn phí khi tạm tính ≥ 500.000₫ (`ORDER_SHIPPING_FEE`, `ORDER_FREE_SHIPPING_THRESHOLD`).

## Chạy

Thêm vào `.env` (xem `.env.example`): `ORDER_DB_PASSWORD`, `ORDER_SERVICE_TOKEN` (cùng giá trị product-service đang dùng), rồi `docker compose up -d --build`. Flyway tự tạo schema.

Chạy riêng để dev: `PRODUCT_SERVICE_URL`, `CART_SERVICE_URL`, `AUTH_JWKS_URI`, `ORDER_SERVICE_TOKEN`, `DB_URL`, `DB_USER`, `DB_PASSWORD` (xem `application.yml`).

## Tích hợp với Payment / Shipping

Hai service này vẫn do ADMIN tạo thủ công (không có thay đổi). Dùng `id` (orderId), `userId` (customerId), `totalAmount` (amount) và thông tin người nhận từ đơn hàng để điền vào `POST /api/admin/payments` và `POST /api/admin/shipments`.
