# Cổng thanh toán giả lập

## Mục đích

Cổng giả lập mô phỏng quy trình thanh toán cho đồ án. Người dùng tạo giao dịch với phương thức ví điện tử, thẻ ngân hàng hoặc chuyển khoản; hệ thống trả kết quả thành công/thất bại để minh họa. Đây không phải cổng ngân hàng thật và không chuyển tiền thật.

## Công nghệ và ngôn ngữ

- Java 21: ngôn ngữ xây dựng backend.
- Spring Boot: tạo REST API và xử lý yêu cầu HTTP.
- Spring Security và JWT: xác thực người dùng và kiểm tra quyền.
- JDBC: đọc, ghi dữ liệu giao dịch.
- PostgreSQL: lưu giao dịch và lịch sử trạng thái.
- Maven: quản lý thư viện và biên dịch.
- React, JavaScript, HTML và CSS: giao diện web hiện có.

Các công nghệ này đã được dùng trong dự án; phần giả lập không cần thêm thư viện hay dịch vụ bên ngoài.

## Luồng hoạt động

1. Backend tạo giao dịch ở trạng thái `PENDING`.
2. Người dùng chọn kết quả mô phỏng thành công hoặc thất bại; backend sinh mã tham chiếu giả.
3. Kết quả đổi trạng thái thành `SUCCESS` hoặc `FAILED`.
4. Payment Service lưu trạng thái và lịch sử vào PostgreSQL.
5. Giao diện hiển thị kết quả cho người dùng.

Người dùng đã đăng nhập có thể mô phỏng giao dịch đang chờ bằng API `POST /api/payments/me/{id}/simulate`, gửi `{"result":"SUCCESS"}` hoặc `{"result":"FAILED"}`. JWT xác định chủ giao dịch; người dùng không thể mô phỏng giao dịch của tài khoản khác. API chỉ nhận kết quả trên giao dịch `PENDING`.

Ví dụ với `curl` (thay token và UUID bằng giá trị của phiên demo):

```sh
curl -X POST http://localhost:8080/api/payments/me/PAYMENT_UUID/simulate \
  -H "Authorization: Bearer ACCESS_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"result":"SUCCESS"}'
```

Kết quả trả về là giao dịch đã cập nhật; `providerReference` có tiền tố `SIM-`. Quản trị viên vẫn có thể dùng API cập nhật trạng thái hiện có để hỗ trợ demo.

## Chạy

Chạy các service theo hướng dẫn ở README gốc của dự án (Docker Compose). Payment Service chạy ở cổng `8084` trong mạng Docker nội bộ và không mở ra máy host; giao diện web và `curl` gọi qua API Gateway `http://localhost:8080` (route `/api/payments/**`).

## Giới hạn

Giao dịch, mã tham chiếu và kết quả đều là dữ liệu giả lập. Không nhập số thẻ, CVV, mã PIN, mật khẩu ngân hàng hoặc thông tin thanh toán thật. Không dùng cổng này cho giao dịch thực tế.
