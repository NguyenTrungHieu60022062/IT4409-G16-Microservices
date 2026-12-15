# Payment Service

## 1. Giới thiệu

Payment Service là dịch vụ quản lý thanh toán trong hệ thống G16-Mart. Dịch vụ được xây dựng bằng Java và Spring Boot.

Các chức năng chính:
- Tạo giao dịch thanh toán.
- Xem danh sách thanh toán của khách hàng.
- Xem thông tin một giao dịch.
- Cập nhật trạng thái thanh toán.
- Tạo và cập nhật yêu cầu hoàn tiền.

## 2. Công nghệ sử dụng

- Java 21
- Spring Boot 3.5.16
- PostgreSQL
- Spring Security
- JWT
- Maven

## 3. Các API chính

| Phương thức | Đường dẫn | Chức năng |
|---|---|---|
| POST | `/api/admin/payments` | Tạo giao dịch thanh toán |
| GET | `/api/payments/me` | Xem các giao dịch của khách hàng |
| GET | `/api/payments/me/{id}` | Xem chi tiết giao dịch |
| GET | `/api/admin/payments` | Xem danh sách giao dịch |
| POST | `/api/admin/payments/{id}/status` | Cập nhật trạng thái thanh toán |
| POST | `/api/admin/payments/{id}/refunds` | Tạo yêu cầu hoàn tiền |
| GET | `/api/admin/refunds` | Xem danh sách hoàn tiền |
| PATCH | `/api/admin/refunds/{refundId}/status` | Cập nhật trạng thái hoàn tiền |

## 4. Phương thức thanh toán

Hệ thống hiện khai báo các phương thức:
- COD
- E_WALLET
- BANK_CARD
- BANK_TRANSFER

## 5. Trạng thái thanh toán

Các trạng thái được sử dụng:
- PENDING: Đang chờ xử lý.
- SUCCESS: Thanh toán thành công.
- FAILED: Thanh toán thất bại.
- REFUNDED: Đã hoàn tiền.
- PARTIALLY_REFUNDED: Đã hoàn một phần.

Một giao dịch đang ở trạng thái PENDING chỉ được chuyển sang SUCCESS hoặc FAILED thông qua API cập nhật trạng thái.

## 6. Chức năng hoàn tiền

Khách hàng có thể được xử lý hoàn tiền cho giao dịch đã thanh toán thành công hoặc đã hoàn một phần.

Hệ thống kiểm tra tổng số tiền hoàn thành công và đang chờ xử lý để tránh số tiền yêu cầu hoàn vượt quá số tiền thanh toán ban đầu.

## 7. Cơ sở dữ liệu

Payment Service sử dụng PostgreSQL để lưu thông tin thanh toán, lịch sử trạng thái và yêu cầu hoàn tiền.

File khởi tạo cấu trúc dữ liệu nằm tại:

`src/main/resources/db/migration/V1__init.sql`

## 8. Lưu ý

Các API quản trị sử dụng quyền truy cập tương ứng được cấu hình trong hệ thống. Các API của khách hàng sử dụng thông tin JWT để xác định người dùng.

Service hiện quản lý thông tin và trạng thái giao dịch; tài liệu này không khẳng định hệ thống đã tích hợp cổng thanh toán bên ngoài.