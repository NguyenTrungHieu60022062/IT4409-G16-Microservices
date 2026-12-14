# IT4409-G16 — G16-Mart Microservices

Ứng dụng mua sắm full-stack với backend microservices (Spring Boot 3.5 / Java 21), mỗi service có PostgreSQL riêng (database-per-service) và một SPA React + Vite.

## Kiến trúc

| Service | Cổng | Database | Vai trò |
|---|---:|---|---|
| `gateway-service` | 8080 | — | API Gateway (Spring Cloud Gateway): cổng vào duy nhất, định tuyến `/api/**` tới các service |
| `auth-service` | 8081 | `auth` | Đăng ký/đăng nhập, JWT RS256 + JWKS, refresh token xoay vòng, RBAC, audit |
| `user-service` | 8082 | `users` | Hồ sơ, sổ địa chỉ, mã hoá SĐT (AES-256-GCM) |
| `notification-service` | 8083 | `notification` | Thông báo cho người dùng / quản trị |
| `payment-service` | 8084 | `payment` | Giao dịch thanh toán và hoàn tiền |
| `shipping-service` | 8085 | `shipping` | Vận đơn và theo dõi vận chuyển |
| `product-service` | 8086 | `product` | Danh mục, sản phẩm, tồn kho, giữ hàng (reservation) |
| `cart-service` | 8087 | `cart_db` | Giỏ hàng theo người dùng |
| `order-service` | 8088 | `order_db` | Đặt hàng từ giỏ/tay, giữ hàng, tự hết hạn đơn PENDING, tự hoàn tất khi vận đơn đã giao |
| `frontend` | 5173 | — | React SPA (nginx khi chạy bằng Docker) |

Trình duyệt chỉ nói chuyện với frontend: nginx của frontend chuyển `/api/**` tới gateway, gateway định tuyến theo tiền tố (`/api/auth`, `/api/users`, `/api/products`, `/api/orders`...) tới từng service. `/internal/**` không có route nên không gọi được từ ngoài, và gateway xoá header `X-Internal-Service-Token` client gửi lên. Gateway không tự kiểm tra JWT: mỗi service vẫn xác thực access token qua JWKS của auth-service (`iss=g16-auth-service`, `aud=g16-api`, chỉ RS256).

Order-service gọi product, payment và shipping-service bằng token nội bộ (`X-Internal-Service-Token`) và gọi cart-service bằng chính token của người dùng: đặt đơn tự tạo giao dịch thanh toán, xác nhận đơn tự tạo vận đơn. Khi vận đơn đổi trạng thái, shipping-service báo ngược lại cho order-service: đã lấy hàng thì đơn chuyển `SHIPPING`, đã giao (`DELIVERED`) thì đơn tự `COMPLETED` (COD ghi nhận đã thu tiền). Một job đối soát trong order-service đồng bộ lại nếu lần báo bị lỗi (xem `backend/README-order.md`).

Payment, shipping và notification chia lớp `web` (controller) → `service` (nghiệp vụ, transaction) → `repository` (SQL qua `JdbcTemplate`).

## Chạy toàn bộ hệ thống

Yêu cầu: Docker + Docker Compose.

```bash
cp .env.example .env
# Điền các mật khẩu ngẫu nhiên, ORDER_SERVICE_TOKEN và USER_PII_KEY:
openssl rand -base64 24   # mật khẩu DB / token
openssl rand -base64 32   # USER_PII_KEY
docker compose up -d --build
```

Mở http://localhost:5173. Chỉ frontend (5173) và gateway (http://localhost:8080, để thử API bằng Postman/curl) được mở ra máy host, đều bind `127.0.0.1`; các service còn lại chỉ nằm trong mạng nội bộ Docker.

### Tạo quản trị viên đầu tiên
1. Đăng ký một tài khoản bình thường trên giao diện.
2. Đặt `AUTH_BOOTSTRAP_ADMIN_EMAIL=<email đó>` trong `.env`, chạy `docker compose up -d auth-service`.
3. Xoá giá trị đó khỏi `.env` (chỉ có tác dụng khi hệ thống chưa có ADMIN).

Admin tạo danh mục/sản phẩm ở `/products`, nhập kho bằng “Điều chỉnh kho”; khách thêm vào giỏ ở `/cart` rồi đặt hàng ở `/orders`.

## Phát triển cục bộ

```bash
# Backend (mỗi service): cần Java 21 + Maven, Postgres và biến DB_URL/DB_USER/DB_PASSWORD
cd backend/<service> && mvn spring-boot:run

# Gateway (định tuyến tới các service chạy ở localhost:8081..8088, đổi bằng biến *_SERVICE_URL)
cd backend/gateway-service && mvn spring-boot:run   # http://localhost:8080

# Frontend
cd frontend && npm install && npm run dev      # http://localhost:5173, /api chuyển tới gateway :8080
```

Frontend gọi API bằng đường dẫn `/api/...` cùng origin; muốn gọi thẳng gateway ở địa chỉ khác thì đặt `VITE_API_BASE_URL` (xem `frontend/.env.example`).

## Kiểm thử và CI

`mvn verify` trong từng service; GitHub Actions (`.github/workflows/ci.yml`) build & test gateway và 8 service, build frontend và kiểm tra cú pháp `docker-compose.yml`. Thư viện Maven được cache riêng theo từng service và Maven tự thử lại khi Maven Central trả 429/503.

Mọi service đều có test. Test repository/service của payment, shipping và notification chạy SQL thật trên PostgreSQL embedded (thư viện `io.zonky.test:embedded-postgres`, không cần Docker); gateway được test định tuyến bằng `MockWebServer`.

## Tài liệu

- `backend/README-auth-user.md` — Auth & User, hợp đồng JWT
- `backend/README-order.md` — Order
- `backend/README-notification-payment-shipping.md` — Notification, Payment, Shipping
- `database/README.md` — script SQL tham chiếu (schema thật do Flyway quản lý trong từng service)
- `frontend/README.md` — Frontend

## Việc còn lại

- Đơn trả trước chưa tự xác nhận khi giao dịch chuyển `SUCCESS` (admin vẫn xác nhận tay), và vận đơn `DELIVERY_FAILED`/`RETURNED` chưa tự xử lý đơn (admin xử lý).
- Notification chưa được các service khác gọi tự động (vd. báo khách khi đơn được xác nhận / đang giao).
- Gateway mới chỉ định tuyến; có thể thêm rate limit chung và kiểm tra JWT sớm ở gateway.
- Thêm Maven wrapper (`mvn wrapper:wrapper`) cho order, payment, shipping, notification, gateway.
