
# G16-Mart Frontend – React + Vite

Frontend prototype được chuyển từ các file HTML ban đầu sang React Single Page Application (SPA).

## 1. Công nghệ

- React
- Vite
- React Router DOM

## 2. Chạy project

Cài Node.js (khuyến nghị bản LTS), sau đó mở terminal tại thư mục `frontend`:

```bash
npm install
npm run dev
```

Mở URL local mà Vite hiển thị trong terminal. Mọi API được gọi qua đường dẫn `/api/...` cùng origin;
Vite dev server chuyển tiếp `/api` tới API Gateway ở `http://localhost:8080` (đổi bằng `VITE_DEV_GATEWAY_URL`,
xem `.env.example`). Khi chạy bằng Docker, nginx của frontend làm việc này.

Tạo bản build để kiểm tra:

```bash
npm run build
```

## 3. Cấu trúc thư mục

```text
frontend/
├── index.html
├── package.json
├── src/
│   ├── main.jsx
│   ├── App.jsx
│   ├── components/
│   ├── pages/
│   │   ├── Account.jsx
│   │   ├── CartService.jsx
│   │   ├── Login.jsx
│   │   ├── Notification.jsx
│   │   ├── Order.jsx
│   │   ├── Payment.jsx
│   │   ├── ProductInventory.jsx
│   │   ├── Register.jsx
│   │   └── Shipping.jsx
│   └── styles/
│       └── global.css
```

## 4. Các route SPA

| URL | Component |
|---|---|
| `/account` | Account |
| `/cart` | CartService (cart-service) |
| `/login` | Login |
| `/register` | Register |
| `/notifications` | Notification |
| `/orders` | Order |
| `/payments` | Payment |
| `/products` | ProductInventory (product-service) |
| `/shipping` | Shipping |

Điều hướng giữa các route được React Router xử lý ở phía client, không tải lại toàn bộ document.

## 5. Quy ước code

- Tên component và file JSX: `PascalCase`.
- Tên biến và hàm: `camelCase`.
- Tên CSS class: `kebab-case`.
- CSS dùng `className`, label dùng `htmlFor`.
- Mỗi trang là một component độc lập trong `src/pages`.
- Thành phần dùng chung đặt trong `src/components`.
- CSS dùng chung đặt trong `src/styles`; CSS riêng từng trang có thể đặt tại `src/styles/pages`.
- Logic gọi API nên được tách vào `src/services`, không viết lẫn vào JSX.

## 6. Nguồn gốc

Giao diện được chuyển từ các file HTML tĩnh ban đầu (đã xoá khỏi repo sau khi chuyển xong sang React).

## 7. Việc làm tiếp theo

1. Bổ sung CSS gốc và chuẩn hóa thành `global.css`, `components.css`, cùng CSS riêng từng trang.
2. Tách Header, Navigation, Footer, Button, Table và Form thành component dùng chung khi xác định được cấu trúc giao diện chung.
3. Bổ sung xử lý form, sự kiện và state React.
4. Tích hợp API/backend microservices khi có source hoặc đặc tả endpoint.
5. Chạy kiểm thử từng route và kiểm tra responsive.
