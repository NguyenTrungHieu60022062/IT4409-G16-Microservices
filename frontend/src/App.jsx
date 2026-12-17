import { useEffect, useState } from "react";
import { Navigate, Route, Routes, NavLink, useLocation } from "react-router-dom";

import Account from "./pages/Account.jsx";
import CartService from "./pages/CartServices.jsx";
import Login from "./pages/Login.jsx";
import Notification from "./pages/Notification.jsx";
import Order from "./pages/Order.jsx";
import Payment from "./pages/Payment.jsx";
import VnpayReturn from "./pages/VnpayReturn.jsx";
import ProductInventory from "./pages/Product&Inventory.jsx";
import Register from "./pages/Register.jsx";
import Shipping from "./pages/Shipping.jsx";
import G16MartShell from "./components/G16MartShell.jsx";
import {
  ensureAuthUser,
  getAccessToken,
  getCachedUser,
  isSessionChecked,
  subscribeAuth,
} from "./api/authClient.js";

function RequireAuth({ children }) {
  const location = useLocation();
  const [user, setUser] = useState(() => getCachedUser());
  const [checking, setChecking] = useState(
    () => !getCachedUser() && (!isSessionChecked() || Boolean(getAccessToken()))
  );

  useEffect(() => {
    let cancelled = false;
    const unsubscribe = subscribeAuth((nextUser) => {
      if (!cancelled) setUser(nextUser);
    });

    if (!getCachedUser() && (!isSessionChecked() || getAccessToken())) {
      setChecking(true);
      ensureAuthUser()
        .then((u) => {
          if (!cancelled) setUser(u);
        })
        .catch(() => {
          if (!cancelled) setUser(null);
        })
        .finally(() => {
          if (!cancelled) setChecking(false);
        });
    } else {
      setChecking(false);
    }

    return () => {
      cancelled = true;
      unsubscribe();
    };
  }, [location.pathname]);

  if (checking) {
    return (
      <G16MartShell>
        <div className="container">
          <p className="loading" role="status">Đang kiểm tra phiên đăng nhập…</p>
        </div>
      </G16MartShell>
    );
  }

  if (!user) {
    const nextTarget = `${location.pathname}${location.search}`;
    return (
      <Navigate
        to={`/login?next=${encodeURIComponent(nextTarget)}`}
        replace
        state={{
          message:
            "Vui lòng đăng nhập để sử dụng dịch vụ này. Khách chưa đăng nhập chỉ có thể xem danh sách hàng hóa.",
          alertType: "info",
        }}
      />
    );
  }

  return children;
}

function AppLayout() {
  return (
    <Routes>
      <Route path="/" element={<Navigate to="/products" replace />} />
      <Route path="/products" element={<ProductInventory />} />
      <Route path="/login" element={<Login />} />
      <Route path="/register" element={<Register />} />
      <Route path="/account" element={<RequireAuth><Account /></RequireAuth>} />
      <Route path="/cart" element={<RequireAuth><CartService /></RequireAuth>} />
      <Route path="/orders" element={<RequireAuth><Order /></RequireAuth>} />
      <Route path="/payments" element={<RequireAuth><Payment /></RequireAuth>} />
      <Route path="/payments/vnpay-return" element={<VnpayReturn />} />
      <Route path="/shipping" element={<RequireAuth><Shipping /></RequireAuth>} />
      <Route path="/notifications" element={<RequireAuth><Notification /></RequireAuth>} />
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
