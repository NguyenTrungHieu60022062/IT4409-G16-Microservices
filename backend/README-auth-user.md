# G16-Mart — Auth Service (`:8081`) & User Service (`:8082`)

Tài liệu tích hợp nhanh cho 2 microservice phụ trách **Đăng ký, Đăng nhập, Tài khoản & Phân quyền RBAC**.

## 1. Kiến trúc & Cơ chế bảo mật

| Service | Cổng | Database | Chức năng chính |
|---|---:|---|---|
| `auth-service` | `8081` | `auth` | Đăng ký, đăng nhập, Argon2id, cấp JWT RS256 (15 phút) + JWKS, xoay vòng refresh token (`HttpOnly` cookie), chống brute-force, RBAC permissions, quản lý phiên thiết bị. |
| `user-service` | `8082` | `users` | Hồ sơ cá nhân (`fullName`, `phone`, `dob`) và sổ địa chỉ (tối đa 10 địa chỉ, đúng 1 mặc định), mã hoá số điện thoại bằng AES-256-GCM, chống IDOR. |

## 2. Hợp đồng xác thực JWT cho các Microservice khác trong nhóm

Các service khác (`product`, `order`, `cart`, `payment`, `shipping`, `notification`) xác thực Access Token trực tiếp qua JWKS của `auth-service` mà không cần chia sẻ khoá bí mật:

- **JWKS URI:** `http://localhost:8081/.well-known/jwks.json` (trong Docker: `http://auth-service:8081/.well-known/jwks.json`)
- **Thuật toán:** Chỉ chấp nhận `RS256`
- **Claims bắt buộc kiểm tra:** `iss = "g16-auth-service"`, `aud` chứa `"g16-api"`, `exp` còn hạn
- **Định danh người dùng (`userId`):** lấy từ claim `sub` (UUID) — không nhận `userId` từ body/query của client
- **Phân quyền:** kiểm theo claim `perms` (ví dụ `order:create`, `product:write`, `order:read:any`, `profile:read:any`) thông qua `hasAuthority(...)`

## 3. Danh mục API chính

### Auth Service (`:8081`)
- `POST /api/auth/register` — Đăng ký tài khoản (`{ email, password }`, trả `202 Accepted`)
- `POST /api/auth/login` — Đăng nhập (`{ email, password, rememberMe }`, trả `accessToken` + cookie `refresh_token`)
- `POST /api/auth/refresh` — Xoay vòng refresh token từ cookie `HttpOnly`
- `POST /api/auth/logout` / `POST /api/auth/logout-all` — Đăng xuất phiên hiện tại / mọi thiết bị
- `GET /api/auth/me` — Thông tin tài khoản & danh sách quyền hiện tại
- `POST /api/auth/change-password` — Đổi mật khẩu và thu hồi toàn bộ phiên cũ
- `GET /api/auth/sessions` & `DELETE /api/auth/sessions/{familyId}` — Quản lý phiên đăng nhập theo thiết bị
- `GET /api/admin/roles`, `GET /api/admin/accounts`, `PUT /api/admin/accounts/{id}/role|status` — Quản trị RBAC

### User Service (`:8082`)
- `GET /api/users/me` & `PUT /api/users/me` — Xem và cập nhật hồ sơ cá nhân
- `GET /api/users/me/addresses`, `POST /api/users/me/addresses` — Danh sách và thêm địa chỉ (tối đa 10)
- `PUT /api/users/me/addresses/{id}`, `PATCH /api/users/me/addresses/{id}/default`, `DELETE /api/users/me/addresses/{id}` — Sửa, đặt mặc định, xoá địa chỉ
- `GET /api/admin/users` — Quản trị xem danh sách hồ sơ (SĐT đã được che dạng `091****678`)

## 4. Chạy thử & Kiểm thử tự động

```powershell
# Chạy nhanh không cần Docker/PostgreSQL (profile local dùng H2 file):
cd backend/auth-service; .\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
cd backend/user-service; .\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"

# Hoặc chạy đầy đủ PostgreSQL bằng Docker Compose:
Copy-Item .env.example .env   # điền AUTH_DB_PASSWORD, USER_DB_PASSWORD, USER_PII_KEY
docker compose up -d --build

# Chạy toàn bộ bộ test bảo mật tự động:
cd backend/auth-service; .\mvnw.cmd test
cd backend/user-service; .\mvnw.cmd test
```
