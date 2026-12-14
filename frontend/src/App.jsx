import { Navigate, Route, Routes, NavLink } from "react-router-dom";

import Account from "./pages/Account.jsx";
import CartService from "./pages/CartServices.jsx";
import Login from "./pages/Login.jsx";
import Notification from "./pages/Notification.jsx";
import Order from "./pages/Order.jsx";
import Payment from "./pages/Payment.jsx";
import ProductInventory from "./pages/Product&Inventory.jsx";
import Register from "./pages/Register.jsx";
import Shipping from "./pages/Shipping.jsx";
import G16MartShell from "./components/G16MartShell.jsx";

function AppLayout() {
  return (
    <Routes>
      <Route path="/" element={<Navigate to="/products" replace />} />
      <Route path="/account" element={<Account />} />
      <Route path="/cart" element={<CartService />} />
      <Route path="/orders" element={<Order />} />
      <Route path="/products" element={<ProductInventory />} />
      <Route path="/payments" element={<Payment />} />
      <Route path="/shipping" element={<Shipping />} />
      <Route path="/notifications" element={<Notification />} />
      <Route path="/login" element={<Login />} />
      <Route path="/register" element={<Register />} />
      <Route path="*" element={<NotFound />} />
    </Routes>
  );
}

function NotFound() {
  return (
    <G16MartShell>
      <div className="container not-found">
        <div className="code">404</div>
        <h1>Không tìm thấy trang</h1>
        <p>Đường dẫn này không tồn tại hoặc đã được chuyển đi.</p>
        <NavLink to="/products" className="btn btn--indigo">Về cửa hàng</NavLink>
      </div>
    </G16MartShell>
  );
}

export default function App() {
  return <AppLayout />;
}