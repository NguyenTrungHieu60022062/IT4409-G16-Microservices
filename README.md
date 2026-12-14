# IT4409-G16 — Sprylo Microservices

Ứng dụng mua sắm full-stack với backend microservices (Spring Boot 3.5 / Java 21), mỗi service có PostgreSQL riêng (database-per-service) và một SPA React + Vite.

## Kiến trúc

| Service | Cổng | Database | Vai trò |
|---|---:|---|---|
| `auth-service` | 8081 | `auth` | Đăng ký/đăng nhập, JWT RS256 + JWKS, refresh token xoay vòng, RBAC, audit |
| `user-service` | 8082 | `users` | Hồ sơ, sổ địa chỉ, mã hoá SĐT (AES-256-GCM) |
| `notification-service` | 8083 | `notification` | Thông báo cho người dùng / quản trị |
| `payment-service` | 8084 | `payment` | Giao dịch thanh toán và hoàn tiền |
| `shipping-service` | 8085 | `shipping` | Vận đơn và theo dõi vận chuyển |
| `product-service` | 8086 | `product` | Danh mục, sản phẩm, tồn kho, giữ hàng (reservation) |
| `cart-service` | 8087 | `cart_db` | Giỏ hàng theo người dùng |
| `order-service` | 8088 | `order_db` | Đặt hàng từ giỏ/tay, giữ hàng, tự hết hạn đơn PENDING |
| `frontend` | 5173 | — | React SPA (nginx khi chạy bằng Docker) |

Các service xác thực access token qua JWKS của auth-service (`iss=g16-auth-service`, `aud=g16-api`, chỉ RS256). Order-service gọi product, payment và shipping-service bằng token nội bộ (`X-Internal-Service-Token`) và gọi cart-service bằng chính token của người dùng: đặt đơn tự tạo giao dịch thanh toán, xác nhận đơn tự tạo vận đơn (xem `backend/README-order.md`).

## Chạy toàn bộ hệ thống

Yêu cầu: Docker + Docker Compose.

```bash
cp .env.example .env
# Điền các mật khẩu ngẫu nhiên, ORDER_SERVICE_TOKEN và USER_PII_KEY:
openssl rand -base64 24   # mật khẩu DB / token
openssl rand -base64 32   # USER_PII_KEY
docker compose up -d --build
```

Mở http://localhost:5173. Các API chỉ bind `127.0.0.1`.

### Tạo quản trị viên đầu tiên
1. Đăng ký một tài khoản bình thường trên giao diện.
2. Đặt `AUTH_BOOTSTRAP_ADMIN_EMAIL=<email đó>` trong `.env`, chạy `docker compose up -d auth-service`.
3. Xoá giá trị đó khỏi `.env` (chỉ có tác dụng khi hệ thống chưa có ADMIN).

Admin tạo danh mục/sản phẩm ở `/products`, nhập kho bằng “Điều chỉnh kho”; khách thêm vào giỏ ở `/cart` rồi đặt hàng ở `/orders`.

## Phát triển cục bộ

```bash
# Backend (mỗi service): cần Java 21 + Maven, Postgres và biến DB_URL/DB_USER/DB_PASSWORD
cd backend/<service> && mvn spring-boot:run

# Frontend
cd frontend && npm install && npm run dev      # http://localhost:5173
```

Frontend gọi các service theo `VITE_*_API_URL` (xem `frontend/.env.example`).

## Kiểm thử và CI

`mvn verify` trong từng service; GitHub Actions (`.github/workflows/ci.yml`) build & test cả 8 service, build frontend và kiểm tra cú pháp `docker-compose.yml`. Hiện auth, user, product, cart, order có test; payment và shipping mới có test cho API nội bộ; notification chưa có (xem “Việc còn lại”).

## Tài liệu

- `backend/README-auth-user.md` — Auth & User, hợp đồng JWT
- `backend/README-order.md` — Order
- `backend/README-notification-payment-shipping.md` — Notification, Payment, Shipping
- `database/README.md` — script SQL tham chiếu (schema thật do Flyway quản lý trong từng service)
- `frontend/README.md` — Frontend

## Việc còn lại

- Thêm test cho notification và cho API công khai/admin của payment, shipping; tách logic SQL trong controller của 3 service này thành service/repository.
- Thêm API Gateway để chỉ gateway lộ ra ngoài, rồi bỏ publish port từng service.
- Đồng bộ ngược từ payment/shipping về order: đơn chưa tự chuyển `SHIPPING`/`COMPLETED` khi vận đơn đổi trạng thái, và đơn trả trước chưa tự xác nhận khi giao dịch `SUCCESS` (cần webhook hoặc sự kiện).
- Thêm Maven wrapper (`mvn wrapper:wrapper`) cho order, payment, shipping, notification.
