# DỊCH VỤ THÔNG BÁO (NOTIFICATION SERVICE)

## 1. Giới thiệu

Notification Service là một dịch vụ vi mô (Microservice) trong hệ thống thương mại điện tử G16-Mart. Dịch vụ này chịu trách nhiệm quản lý các thông báo gửi đến người dùng, đồng thời cung cấp các API hỗ trợ xem và theo dõi trạng thái thông báo.

Các chức năng chính bao gồm:

- Tạo thông báo cho người dùng.
- Xem danh sách thông báo của người dùng hiện tại.
- Lọc các thông báo chưa đọc.
- Đánh dấu thông báo đã đọc.
- Xem thống kê thông báo.

## 2. Công nghệ sử dụng

- Java.
- Spring Boot.
- Spring Security.
- Xác thực bằng JWT (JSON Web Token).
- PostgreSQL.
- Maven.

## 3. Các API chính

| Phương thức | Endpoint | Mô tả |
|---|---|---|
| GET | `/api/notifications/me` | Lấy danh sách thông báo của người dùng hiện tại. |
| PATCH | `/api/notifications/me/{recipientId}/read` | Đánh dấu một thông báo là đã đọc. |
| POST | `/api/admin/notifications` | Tạo thông báo mới. |
| GET | `/api/admin/notifications` | Lấy danh sách tất cả thông báo. |
| GET | `/api/admin/notifications/summary` | Lấy thống kê thông báo. |

## 4. Các loại thông báo

Dịch vụ hỗ trợ các loại thông báo sau:

- `ORDER_CONFIRMATION`: Thông báo xác nhận đơn hàng.
- `PAYMENT_SUCCESS`: Thông báo thanh toán thành công.
- `SHIPPING_UPDATE`: Thông báo cập nhật trạng thái vận chuyển.
- `PROMOTION`: Thông báo chương trình khuyến mãi.

## 5. Quản lý thông báo

Quản trị viên có thể tạo thông báo với các thông tin bao gồm tiêu đề, nội dung, loại thông báo và danh sách mã định danh của người nhận.

Hệ thống tạo các bản ghi thông báo tương ứng với từng người nhận không trùng lặp, nhằm tránh việc một người nhận bị ghi nhận nhiều lần trong cùng một yêu cầu tạo thông báo.

Khách hàng có thể truy xuất danh sách thông báo của chính mình. Ngoài ra, hệ thống hỗ trợ tham số `unreadOnly` để lọc và chỉ hiển thị những thông báo chưa được đọc.

Ví dụ:

`GET /api/notifications/me?unreadOnly=true`

Khách hàng có thể đánh dấu một thông báo là đã đọc thông qua mã định danh người nhận tương ứng (`recipientId`).

## 6. Thống kê thông báo

Quản trị viên có thể xem thống kê thông báo thông qua API:

`GET /api/admin/notifications/summary`

Kết quả thống kê bao gồm:

- **Total notifications:** Tổng số thông báo trong hệ thống.
- **Sent notifications:** Số lượng thông báo có trạng thái đã gửi.
- **Pending notifications:** Số lượng thông báo đang chờ xử lý.
- **Failed notifications:** Số lượng thông báo gửi thất bại.

Các số liệu này hỗ trợ quản trị viên theo dõi tình trạng xử lý thông báo trong hệ thống.

## 7. Cơ sở dữ liệu

Notification Service sử dụng hệ quản trị cơ sở dữ liệu PostgreSQL để lưu trữ thông tin thông báo và dữ liệu người nhận.

Các tập lệnh khởi tạo và cập nhật cấu trúc cơ sở dữ liệu (Database Migration Scripts) được lưu trữ tại thư mục:

`src/main/resources/db/migration/`

Việc sử dụng các tập lệnh Migration giúp quản lý sự thay đổi cấu trúc cơ sở dữ liệu theo từng phiên bản của dịch vụ.

## 8. Bảo mật

Notification Service sử dụng Spring Security kết hợp với cơ chế xác thực JWT (JSON Web Token) để bảo vệ các API.

Đối với API dành cho khách hàng, hệ thống được thiết kế để chỉ cho phép người dùng truy cập các thông báo thuộc về tài khoản của chính mình. Các API quản trị được bảo vệ bằng cơ chế phân quyền đã được cấu hình, nhằm giới hạn quyền truy cập đối với những tài khoản có thẩm quyền phù hợp.

## 9. Hạn chế

Phiên bản hiện tại tập trung vào việc quản lý các bản ghi thông báo và trạng thái xử lý thông báo bên trong hệ thống.

Qua phạm vi mã nguồn được xem xét, chưa có đủ căn cứ để xác nhận hệ thống đã tích hợp chức năng gửi thông báo thực tế thông qua các nhà cung cấp bên ngoài, chẳng hạn như dịch vụ gửi email hoặc thông báo đẩy (Push Notification).

Do đó, việc tích hợp các dịch vụ gửi email và thông báo đẩy có thể được xem là hướng phát triển tiếp theo của Notification Service.
