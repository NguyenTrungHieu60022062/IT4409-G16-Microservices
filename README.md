
# IT4409-G16 — G16-Mart Microservices

## 1. Giới thiệu

G16-Mart là ứng dụng thương mại điện tử được xây dựng theo kiến trúc Microservices, sử dụng Spring Boot cho Backend và React cho Frontend.

Hệ thống hỗ trợ quản lý người dùng, sản phẩm, giỏ hàng, đơn hàng, thanh toán, vận chuyển và thông báo.

**Công nghệ sử dụng:**
- Backend: Spring Boot 3.5, Java 21.
- Frontend: React, Vite.
- Database: PostgreSQL.
- Authentication: JWT RS256, JWKS.
- Deployment: Docker, Docker Compose.

## 2. Kiến trúc hệ thống

Mỗi service hoạt động độc lập và sử dụng database riêng.

| Service | Port | Database | Chức năng |
|---|---:|---|---|
| Gateway | 8080 | - | Định tuyến API |
| Auth | 8081 | auth | Đăng nhập, đăng ký, phân quyền |
| User | 8082 | users | Quản lý người dùng |
| Notification | 8083 | notification | Quản lý thông báo |
| Payment | 8084 | payment | Thanh toán, hoàn tiền |
| Shipping | 8085 | shipping | Quản lý vận chuyển |
| Product | 8086 | product | Sản phẩm, tồn kho |
| Cart | 8087 | cart_db | Quản lý giỏ hàng |
| Order | 8088 | order_db | Quản lý đơn hàng |
| Frontend | 5173 | - | Giao diện người dùng |

**Luồng hoạt động:**

Frontend → API Gateway → Backend Services → PostgreSQL.

Các service giao tiếp với nhau thông qua API. Gateway định tuyến các request `/api/**`, trong khi các API nội bộ không được mở ra bên ngoài.

Hệ thống sử dụng JWT để xác thực, RBAC để phân quyền và Internal Service Token để bảo vệ giao tiếp nội bộ.

## 3. Chức năng chính

- **Tài khoản:** Đăng ký, đăng nhập, làm mới token và quản lý thông tin người dùng.
- **Sản phẩm:** Quản lý danh mục, sản phẩm và tồn kho.
- **Giỏ hàng:** Thêm, sửa, xóa sản phẩm trong giỏ.
- **Đơn hàng:** Tạo đơn, giữ hàng và theo dõi trạng thái.
- **Thanh toán:** Tạo giao dịch và xử lý hoàn tiền.
- **Vận chuyển:** Tạo đơn giao hàng và cập nhật trạng thái giao hàng.
- **Thông báo:** Quản lý thông báo người dùng và quản trị viên.

### Quy trình đặt hàng

1. Khách hàng thêm sản phẩm vào giỏ hàng.
2. Order Service tiếp nhận yêu cầu và kiểm tra tồn kho thông qua Product Service.
3. Hệ thống giữ hàng và tạo giao dịch thanh toán.
4. Đơn thanh toán trước tự động được xác nhận khi thanh toán thành công; đơn COD do quản trị viên xác nhận. Sau khi đơn hàng được xác nhận, Shipping Service tạo đơn giao hàng.
5. Trạng thái vận chuyển được đồng bộ về Order Service.
6. Khi giao hàng thành công, đơn hàng tự động chuyển sang `COMPLETED`.

## 4. Hướng dẫn chạy dự án

**Yêu cầu:** Docker và Docker Compose.

### Bước 1: Tải mã nguồn

```bash
git clone <repository-url>
cd IT4409-G16-Microservices
```

### Bước 2: Cấu hình môi trường

```bash
cp .env.example .env
```

Điền các thông tin cần thiết vào `.env`, bao gồm mật khẩu database, `ORDER_SERVICE_TOKEN` và `USER_PII_KEY`.

Các biến `MAIL_*` (Gmail SMTP) là tuỳ chọn. Nếu để trống, auth-service vẫn khởi động và healthy, chỉ là email xác nhận / mã OTP không được gửi thật mà được in ra log:

```bash
docker compose logs auth-service | grep DEV-MAIL
```

Muốn gửi mail thật thì điền `MAIL_USERNAME` (địa chỉ Gmail) và `MAIL_PASSWORD` (App Password 16 ký tự của Gmail).

Có thể tạo giá trị ngẫu nhiên bằng:

```bash
openssl rand -base64 24
openssl rand -base64 32
```

### Bước 3: Khởi chạy

```bash
docker compose up -d --build
```

Kiểm tra container:

```bash
docker compose ps
```

Truy cập:
- Frontend: http://localhost:5173
- API Gateway: http://localhost:8080

Cửa hàng có sẵn 57 sản phẩm linh kiện máy tính (CPU, mainboard, RAM, card màn hình, ổ cứng, nguồn, vỏ, tản nhiệt) kèm tồn kho. Dữ liệu được Flyway của product-service nạp một lần từ `V2__seed_computer_parts.sql`, không ghi đè dữ liệu đã có.

Dừng hệ thống:

```bash
docker compose down
```

## 5. Kiểm thử và phát triển

**Kiểm thử Backend:** Chạy trong thư mục từng service:

```bash
mvn verify
```

**Chạy Frontend ở chế độ phát triển:**

```bash
cd frontend
npm install
npm run dev
```

Dự án sử dụng GitHub Actions để tự động build và kiểm thử các backend service, frontend và cấu hình Docker Compose.

Các bài kiểm thử sử dụng MockWebServer và PostgreSQL embedded tùy theo service.

## 6. Tài liệu và hướng phát triển

**Tài liệu chi tiết:**
- `backend/README-auth-user.md`: Auth và User.
- `backend/README-order.md`: Order Service.
- `backend/README-notification-payment-shipping.md`: Notification, Payment và Shipping.
- `database/README.md`: Script SQL tham khảo.
- `frontend/README.md`: Hướng dẫn Frontend.

**Hướng phát triển:**
- Hoàn thiện xử lý đơn giao thất bại và hoàn hàng.
- Tích hợp gửi thông báo tự động giữa các service.
- Bổ sung Rate Limiting và xác thực JWT tại Gateway.
- Thêm Maven Wrapper cho các service còn thiếu.

---

**G16-Mart — Microservices-based E-commerce Application.**
