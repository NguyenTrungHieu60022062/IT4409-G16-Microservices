# Notification Service

## 1. Introduction

Notification Service is a microservice in the G16-Mart e-commerce system. It manages notifications sent to users and provides APIs for viewing and tracking notification status.

Main functions:
- Create notifications for users.
- View notifications of the current user.
- Filter unread notifications.
- Mark notifications as read.
- View notification statistics.

## 2. Technologies

- Java
- Spring Boot
- Spring Security
- JWT authentication
- PostgreSQL
- Maven

## 3. Main APIs

| Method | Endpoint | Description |
|---|---|---|
| GET | `/api/notifications/me` | Get notifications of the current user |
| PATCH | `/api/notifications/me/{recipientId}/read` | Mark a notification as read |
| POST | `/api/admin/notifications` | Create a notification |
| GET | `/api/admin/notifications` | Get all notifications |
| GET | `/api/admin/notifications/summary` | Get notification statistics |
| POST | `/internal/notifications` | (Nội bộ) order/payment/shipping-service tự tạo thông báo theo sự kiện, header `X-Internal-Service-Token` |

## 4. Notification Types

The service supports these notification types:

- `ORDER_CONFIRMATION`
- `ORDER_UPDATE`
- `PAYMENT_SUCCESS`
- `PAYMENT_FAILED`
- `SHIPPING_UPDATE`
- `PROMOTION`

## 4b. Thông báo tự động theo sự kiện

Các service khác gọi `POST /internal/notifications` sau khi thay đổi đã được commit
(`@TransactionalEventListener(AFTER_COMMIT)`), nên đơn/giao dịch bị rollback thì không có thông báo.
Lỗi gọi notification-service chỉ ghi log, không làm hỏng nghiệp vụ chính.

| Service | Sự kiện | Loại | Tiêu đề |
|---|---|---|---|
| order-service | Đặt đơn mới | `ORDER_CONFIRMATION` | Đặt hàng thành công |
| order-service | Đơn CONFIRMED | `ORDER_CONFIRMATION` | Đơn hàng đã được xác nhận |
| order-service | Đơn SHIPPING | `SHIPPING_UPDATE` | Đơn hàng đang được giao |
| order-service | Đơn COMPLETED | `ORDER_UPDATE` | Đơn hàng đã hoàn tất |
| order-service | Đơn CANCELLED / EXPIRED | `ORDER_UPDATE` | Đơn hàng đã bị hủy / hết hạn |
| payment-service | Thanh toán thành công (VNPay, admin) | `PAYMENT_SUCCESS` | Thanh toán thành công |
| payment-service | VNPay thất bại/hủy, admin đánh dấu FAILED | `PAYMENT_FAILED` | Thanh toán chưa thành công |
| shipping-service | Đơn giao hàng OUT_FOR_DELIVERY | `SHIPPING_UPDATE` | Đơn hàng sắp được giao |
| shipping-service | Đơn giao hàng DELIVERY_FAILED / RETURNED | `SHIPPING_UPDATE` | Giao hàng không thành công / bị hoàn trả |

Mỗi yêu cầu có `eventKey` (vd. `order:{id}:CONFIRMED`, `payment:{id}:SUCCESS`), cột `event_key` là UNIQUE,
nên gửi lại cùng sự kiện (tác vụ kiểm tra lại, VNPay gọi cả IPN lẫn return) không tạo thông báo trùng.
Thông báo tự động được lưu với `delivery_status = SENT` vì nằm ngay trong hộp thư của khách.

Cấu hình: notification-service nhận `ORDER_SERVICE_TOKEN`; order/payment/shipping-service cần
`NOTIFICATION_SERVICE_URL` (trong docker-compose là `http://notification-service:8083`). Bỏ trống URL = tắt.

## 5. Notification Management

Administrators can create notifications with a title, content, type, and a list of recipient IDs.

The service inserts notification records for distinct recipients.

Customers can retrieve their own notifications. They can also use the `unreadOnly` query parameter to filter unread notifications.

Example:

`GET /api/notifications/me?unreadOnly=true`

Customers can mark a notification as read using the corresponding recipient ID.

## 6. Notification Statistics

Administrators can view notification statistics through:

`GET /api/admin/notifications/summary`

The summary includes:
- Total notifications
- Sent notifications
- Pending notifications
- Failed notifications

## 7. Database

The service uses PostgreSQL to store notification data and recipient information.

Database migration scripts are located at:

`src/main/resources/db/migration/`

## 8. Security

The service uses Spring Security and JWT-based authentication.

Customer APIs are designed to access notifications belonging to the current user. Administrative APIs are protected by configured access permissions.

## 9. Limitations

The current implementation manages notification records and their statuses within the system. The source code reviewed does not establish actual email or push notification delivery through an external provider.