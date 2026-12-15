# DỊCH VỤ VẬN CHUYỂN (SHIPPING SERVICE)

## 1. Giới thiệu

Shipping Service là một dịch vụ vi mô (Microservice) trong hệ thống thương mại điện tử G16-Mart. Dịch vụ này chịu trách nhiệm quản lý thông tin vận chuyển, trạng thái giao hàng và hỗ trợ theo dõi quá trình vận chuyển đơn hàng.

Các chức năng chính bao gồm:

- Tạo thông tin vận chuyển cho đơn hàng.
- Xem danh sách các đơn vận chuyển.
- Theo dõi đơn hàng thông qua mã vận đơn.
- Cập nhật trạng thái giao hàng.
- Lưu trữ lịch sử thay đổi trạng thái vận chuyển.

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
| GET | `/api/shipping/me` | Lấy danh sách đơn vận chuyển của khách hàng hiện tại. |
| GET | `/api/admin/shipments` | Lấy danh sách tất cả đơn vận chuyển. |
| GET | `/api/shipping/me/{id}` | Lấy thông tin đơn vận chuyển theo mã định danh. |
| GET | `/api/shipping/track/{trackingCode}` | Theo dõi đơn vận chuyển thông qua mã vận đơn. |
| POST | `/api/admin/shipments` | Tạo đơn vận chuyển mới. |
| PATCH | `/api/admin/shipments/{id}/status` | Cập nhật trạng thái đơn vận chuyển. |

## 4. Trạng thái vận chuyển

Shipping Service hỗ trợ các trạng thái vận chuyển sau:

- `WAITING_PICKUP`: Chờ lấy hàng.
- `PICKED_UP`: Đã lấy hàng.
- `IN_TRANSIT`: Đang trong quá trình vận chuyển.
- `OUT_FOR_DELIVERY`: Đang được giao đến người nhận.
- `DELIVERED`: Đã giao hàng thành công.
- `DELIVERY_FAILED`: Giao hàng thất bại.
- `RETURNED`: Đã hoàn trả hàng.

Quá trình thay đổi trạng thái vận chuyển được kiểm soát theo các quy tắc chuyển trạng thái đã xác định trước. Ví dụ, một đơn vận chuyển có thể chuyển từ trạng thái `WAITING_PICKUP` sang `PICKED_UP`.

Hai trạng thái `DELIVERED` và `RETURNED` là các trạng thái kết thúc. Khi đơn vận chuyển đạt một trong hai trạng thái này, hệ thống không cho phép chuyển sang trạng thái khác.

Việc kiểm soát trạng thái giúp bảo đảm tính nhất quán của quá trình vận chuyển và hạn chế các thao tác cập nhật không hợp lệ.

## 5. Theo dõi vận chuyển

Khi một đơn vận chuyển được tạo, hệ thống tự động sinh mã vận đơn với tiền tố `SP-`. Mã này được sử dụng để tra cứu thông tin và theo dõi trạng thái giao hàng.

Khách hàng có thể sử dụng mã vận đơn để theo dõi quá trình vận chuyển thông qua API:

`GET /api/shipping/track/{trackingCode}`

Bên cạnh đó, hệ thống ghi nhận các sự kiện thay đổi trạng thái vận chuyển. Những sự kiện này được lưu trữ nhằm duy trì lịch sử giao hàng, giúp theo dõi quá trình xử lý của từng đơn vận chuyển.

## 6. Cơ sở dữ liệu

Shipping Service sử dụng hệ quản trị cơ sở dữ liệu PostgreSQL để lưu trữ thông tin đơn vận chuyển và lịch sử các sự kiện theo dõi.

Các tập lệnh khởi tạo và cập nhật cấu trúc cơ sở dữ liệu (Database Migration Scripts) được lưu trữ tại thư mục:

`src/main/resources/db/migration/`

Cơ chế Migration giúp quản lý các thay đổi về cấu trúc cơ sở dữ liệu trong quá trình phát triển và triển khai dịch vụ.

## 7. Bảo mật

Shipping Service sử dụng Spring Security kết hợp với cơ chế xác thực JWT (JSON Web Token) để bảo vệ các API.

Các API dành cho khách hàng được thiết kế để truy cập thông tin vận chuyển thuộc về tài khoản của khách hàng hiện tại. Trong khi đó, các API quản trị được bảo vệ bằng cơ chế phân quyền đã cấu hình, nhằm giới hạn quyền truy cập đối với những tài khoản có thẩm quyền phù hợp.

## 8. Hạn chế

Phiên bản hiện tại tập trung vào việc quản lý thông tin đơn vận chuyển, cập nhật trạng thái và theo dõi lịch sử giao hàng bên trong hệ thống G16-Mart.

Hệ thống chưa tích hợp với các đơn vị vận chuyển bên ngoài. Do đó, việc lấy thông tin giao hàng trực tiếp từ hệ thống của đơn vị vận chuyển hoặc đồng bộ trạng thái vận đơn tự động thông qua API của đối tác chưa được xác nhận là đã triển khai.

Trong tương lai, Shipping Service có thể được mở rộng bằng cách tích hợp API của các đơn vị vận chuyển nhằm tự động hóa quá trình lấy hàng, cập nhật trạng thái và theo dõi giao hàng.
