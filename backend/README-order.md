# Order Service (`:8088`)

Spring Boot 3 / Java 21 / PostgreSQL / Flyway, xác thực JWT RS256 qua JWKS của Auth Service (giống Payment/Shipping/Cart).

## Luồng đặt hàng

1. `POST /api/orders` – server đọc **giá và tồn kho từ Product Service** (client không gửi giá), tính tạm tính + phí vận chuyển.
2. Gọi `POST /internal/inventory/reservations` của Product Service (header `X-Internal-Service-Token` = `ORDER_SERVICE_TOKEN`) để **giữ hàng**. Nếu không đủ hàng thì **không lưu đơn** (409).
3. Lưu đơn `PENDING`. Hàng được giữ đến `reservationExpiresAt` (TTL do Product Service quy định, mặc định 15 phút – `RESERVATION_TTL_MINUTES`).
4. Tạo giao dịch `PENDING` ở Payment Service theo `paymentMethod` của đơn (mặc định `COD`). Nếu Payment Service lỗi, đơn vẫn được tạo và giao dịch sẽ được tạo lại khi xác nhận.
5. Xác nhận (đơn thanh toán trước: tự động khi thanh toán thành công; đơn COD: admin bấm) -> bắt buộc có giao dịch; đơn thanh toán trước (`E_WALLET`, `BANK_CARD`, `BANK_TRANSFER`) phải ở `SUCCESS`, nếu chưa thì trả 409 `PAYMENT_NOT_COMPLETED` -> `confirm` reservation (trừ kho thật) -> tạo đơn giao hàng ở Shipping Service -> `CONFIRMED`. Lỗi Shipping Service không chặn xác nhận.
6. `SHIPPING` bắt buộc đã có đơn giao hàng (chưa có thì tạo lại, lỗi thì 503/502). `COMPLETED` với đơn COD -> ghi nhận giao dịch `SUCCESS` (đã thu tiền).
7. Hủy -> `release` hàng; quá hạn -> tác vụ chạy mỗi phút chuyển `EXPIRED` và trả lại số hàng đã giữ. Cả hai đều hủy giao dịch (`PENDING` -> `FAILED`; nếu đã thu tiền thì tạo yêu cầu hoàn tiền `PENDING` để admin xử lý).

```
PENDING -> CONFIRMED -> SHIPPING -> COMPLETED
PENDING -> CANCELLED | EXPIRED
```

Đơn đã `CONFIRMED` không hủy được vì Product Service đã trừ kho thật và chưa có API cộng hàng trở lại kho.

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
  "paymentMethod": "COD",
  "items": [{ "productId": "<product-uuid>", "quantity": 2 }]
}
```

`paymentMethod`: `COD` (mặc định khi bỏ trống), `E_WALLET`, `BANK_CARD`, `BANK_TRANSFER`. Chi tiết đơn trả thêm `paymentMethod`, `paymentId`, `shipmentId`, `trackingCode`.

Bỏ trống `items` để đặt **toàn bộ giỏ hàng**: Order Service gọi `GET /api/cart` của Cart Service bằng chính token của người dùng, và làm trống giỏ (`DELETE /api/cart/items`) sau khi tạo đơn thành công.

Phí vận chuyển mặc định 30.000₫, miễn phí khi tạm tính ≥ 500.000₫ (`ORDER_SHIPPING_FEE`, `ORDER_FREE_SHIPPING_THRESHOLD`).

## Chạy

Thêm vào `.env` (xem `.env.example`): `ORDER_DB_PASSWORD`, `ORDER_SERVICE_TOKEN` (dùng chung với product, payment, shipping-service), rồi `docker compose up -d --build`. Flyway tự tạo schema.

Chạy riêng để dev: `PRODUCT_SERVICE_URL`, `CART_SERVICE_URL`, `PAYMENT_SERVICE_URL`, `SHIPPING_SERVICE_URL`, `ORDER_SHIPPING_CARRIER`, `AUTH_JWKS_URI`, `ORDER_SERVICE_TOKEN`, `DB_URL`, `DB_USER`, `DB_PASSWORD` (xem `application.yml`).

## Tích hợp với Payment / Shipping

Order Service gọi API nội bộ của hai service (header `X-Internal-Service-Token` = `ORDER_SERVICE_TOKEN`), gọi lại nhiều lần với cùng `orderId` cũng không tạo trùng:

- `POST /internal/payments` — lấy hoặc tạo giao dịch của đơn; `POST /internal/payments/orders/{orderId}/complete` — ghi nhận đã thu tiền; `POST /internal/payments/orders/{orderId}/cancel` — hủy giao dịch / tạo yêu cầu hoàn tiền.
- `POST /internal/shipments` — lấy hoặc tạo đơn giao hàng (đơn vị vận chuyển lấy từ `ORDER_SHIPPING_CARRIER`, mặc định `G16-Mart Express`); `GET /internal/shipments/orders/{orderId}` — đọc đơn giao hàng (tác vụ kiểm tra lại).

## Đồng bộ từ thanh toán

Khi giao dịch chuyển `SUCCESS` (VNPay báo về hoặc admin đánh dấu ở trang Thanh toán), Payment Service gọi (sau khi commit) `POST /internal/orders/{orderId}/payment-status` của Order Service, body `{"status":"SUCCESS"}`, cùng header `X-Internal-Service-Token`:

- Đơn thanh toán trước đang `PENDING` -> Order Service đọc lại giao dịch, trừ kho, tạo đơn giao hàng và chuyển đơn sang `CONFIRMED`, không cần admin bấm.
- Đơn đã `CANCELLED`/`EXPIRED` -> gọi hủy giao dịch để Payment Service tạo yêu cầu hoàn tiền.
- Đơn COD hoặc trạng thái khác: bỏ qua. Gọi lại nhiều lần là an toàn.
- Nếu hàng đã hết hạn giữ đúng lúc đó: đơn chuyển `EXPIRED` và tạo yêu cầu hoàn tiền.

Lần báo bị lỗi chỉ ghi log ở Payment Service. `PaymentSyncJob` trong Order Service định kỳ (`ORDER_PAYMENT_SYNC_MS`, mặc định 1 phút) đọc `GET /internal/payments/orders/{orderId}` cho các đơn thanh toán trước còn trong hạn giữ hàng và xác nhận đơn đã trả tiền.

## Đồng bộ từ đơn giao hàng

Shipping Service báo trạng thái đơn giao hàng mới (sau khi commit) tới `POST /internal/orders/{orderId}/shipment-status` của Order Service, body `{"status":"DELIVERED"}`, cùng header `X-Internal-Service-Token`:

- `PICKED_UP`, `IN_TRANSIT`, `OUT_FOR_DELIVERY` -> đơn `CONFIRMED` chuyển `SHIPPING`.
- `DELIVERED` -> đơn chuyển `COMPLETED` (qua `SHIPPING` nếu đang `CONFIRMED`); đơn COD ghi nhận giao dịch `SUCCESS`. Nếu Payment Service lỗi, đơn giữ nguyên để lần sau thử lại.
- Trạng thái khác (`WAITING_PICKUP`, `DELIVERY_FAILED`, `RETURNED`) hoặc đơn đã ở trạng thái đích: bỏ qua. Gọi lại nhiều lần là an toàn.

Lần báo bị lỗi (order-service tắt, mạng chập chờn) chỉ ghi log ở Shipping Service. `ShipmentSyncJob` trong Order Service định kỳ (`ORDER_SHIPMENT_SYNC_MS`, mặc định 5 phút) đọc `GET /internal/shipments/orders/{orderId}` cho các đơn `CONFIRMED`/`SHIPPING` đã có đơn giao hàng và đồng bộ lại.
