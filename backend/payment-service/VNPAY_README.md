# Thanh toán trực tuyến qua VNPay Sandbox

Payment Service tích hợp cổng VNPay theo đúng luồng chuẩn **VNPay 2.1.0** trên môi trường **Sandbox** (môi trường thử nghiệm của VNPay, không trừ tiền thật). Đơn COD vẫn thu tiền khi giao hàng như cũ.

## Luồng hoạt động

```
Khách ── bấm "Thanh toán qua VNPay" ─▶ Frontend ── POST /api/payments/me/{id}/vnpay ─▶ Payment Service
                                                                     (tạo vnp_TxnRef, ký HMAC-SHA512)
Frontend ◀──────────── { paymentUrl } ─────────────────────────────────────────┘
Trình duyệt ── chuyển sang sandbox.vnpayment.vn ─▶ khách nhập thẻ test + OTP
VNPay ── GET /api/payments/vnpay/ipn?vnp_...&vnp_SecureHash=... ─▶ Payment Service   (server-to-server)
        ◀── {"RspCode":"00","Message":"Confirm Success"}
VNPay ── chuyển trình duyệt về /payments/vnpay-return?vnp_... ─▶ Frontend
Frontend ── GET /api/payments/vnpay/return?vnp_... ─▶ Payment Service (kiểm chữ ký, trả kết quả để hiển thị)
```

1. **Tạo URL thanh toán.** Backend kiểm tra giao dịch thuộc người đang đăng nhập, đang `PENDING` và không phải COD. Mỗi lần bấm sinh một `vnp_TxnRef` mới (lưu ở cột `gateway_txn_ref`). Tham số được sắp xếp theo tên, URL-encode, ký **HMAC-SHA512** bằng `VNPAY_HASH_SECRET` rồi gắn vào `vnp_SecureHash`. Số tiền gửi đi là `amount × 100`, giờ theo múi GMT+7, URL hết hạn sau 15 phút.
2. **Khách thanh toán trên trang VNPay.** Hệ thống G16-Mart không bao giờ thấy số thẻ.
3. **IPN.** VNPay gọi `GET /api/payments/vnpay/ipn`. Backend lần lượt kiểm tra:
   | Kiểm tra | Sai thì trả `RspCode` |
   |---|---|
   | Chữ ký `vnp_SecureHash` | `97` Invalid Checksum |
   | Có giao dịch với `vnp_TxnRef` | `01` Order not found |
   | `vnp_Amount` khớp số tiền trong DB | `04` Invalid amount |
   | Giao dịch còn `PENDING` (hoặc `FAILED` mà VNPay báo đã trừ tiền, xem "Tiền về muộn") | `02` Order already confirmed |
   | Lỗi không lường trước | `99` Unknown error |

   Hợp lệ thì trả `00`. Nếu `vnp_ResponseCode = 00` và `vnp_TransactionStatus = 00` thì giao dịch sang `SUCCESS`, `providerReference = VNPAY-<vnp_TransactionNo>`. Nếu khách hủy hoặc thanh toán lỗi (vd. mã `24`, `51`), giao dịch **giữ `PENDING`** và ghi lịch sử để khách thanh toán lại.
4. **Return URL.** Trang `/payments/vnpay-return` gửi nguyên query string cho backend kiểm chữ ký rồi mới hiển thị kết quả. Không tin dữ liệu trên URL nếu chưa kiểm chữ ký.

IPN là nguồn chính để ghi nhận tiền. Khi chạy ở `localhost`, VNPay không gọi vào máy được nên **return URL (đã kiểm chữ ký) cũng ghi nhận kết quả** theo cùng logic. Cả hai đường đều idempotent: gọi cả hai không ghi trùng.

Sau khi giao dịch `SUCCESS`, Payment Service báo sang Order Service và đơn **tự chuyển sang `CONFIRMED`**, admin không cần bấm xác nhận (xem mục "Đồng bộ từ thanh toán" trong `backend/README-order.md`).

### Tiền về muộn

Khách có thể trả tiền xong khi đơn đã bị hủy hoặc hết hạn giữ hàng (giao dịch đã `FAILED`). Vì tiền đã bị trừ thật, giao dịch vẫn được ghi `SUCCESS` và hệ thống **tự tạo yêu cầu hoàn toàn bộ số tiền** (`PENDING`, admin xử lý ở trang Thanh toán); khách nhận thông báo và trang kết quả ghi rõ tiền sẽ được hoàn. VNPay báo lặp không tạo thêm yêu cầu.

## Cài đặt

1. Đăng ký tài khoản test (miễn phí) tại https://sandbox.vnpayment.vn/devreg/ . VNPay gửi email có **vnp_TmnCode** và **vnp_HashSecret**.
2. Điền vào `.env`:
   ```
   VNPAY_TMN_CODE=...
   VNPAY_HASH_SECRET=...
   ```
   rồi `docker compose up -d`. Không commit hash secret.
3. Trang kết quả tự lấy theo origin của trình duyệt (phải nằm trong `FRONTEND_ORIGIN`), nên dùng cả `http://localhost:5173` lẫn link Cloudflare Tunnel đều được.
4. (Tùy chọn) Để VNPay gọi được IPN: chạy Cloudflare Tunnel, rồi vào trang quản trị merchant sandbox (https://sandbox.vnpayment.vn/merchantv2/) khai báo IPN URL là `https://<link-tunnel>/api/payments/vnpay/ipn`. Không khai báo thì vẫn chạy được nhờ bước return.

## Thẻ test (Sandbox)

| Trường | Giá trị |
|---|---|
| Ngân hàng | NCB |
| Số thẻ | 9704198526191432198 |
| Tên chủ thẻ | NGUYEN VAN A |
| Ngày phát hành | 07/15 |
| Mã OTP | 123456 |

Danh sách thẻ test đầy đủ có trong email đăng ký và trang tài liệu https://sandbox.vnpayment.vn/apis/ .

## API

| Phương thức | Đường dẫn | Ai gọi |
|---|---|---|
| `POST` | `/api/payments/me/{id}/vnpay` body `{"returnOrigin":"http://localhost:5173"}` → `{"paymentUrl":"..."}` | Khách đã đăng nhập |
| `GET` | `/api/payments/vnpay/ipn?vnp_...` → `{"RspCode","Message"}` | VNPay (không JWT, bảo vệ bằng chữ ký) |
| `GET` | `/api/payments/vnpay/return?vnp_...` → kết quả đã kiểm chữ ký | Trang kết quả của frontend |

Code: `VnpaySigner` (ký và kiểm chữ ký), `VnpayService` (nghiệp vụ), `VnpayController`. Test: `VnpayServiceDbTest`, `VnpayControllerTest`. Cách ký đã được đối chiếu khớp từng byte với thư viện `vnpay` (npm).
