import { useEffect, useState } from "react";
import { Link, NavLink, useNavigate } from "react-router-dom";
import {
  authApi,
  ensureAuthUser,
  getAccessToken,
  getCachedUser,
  isSessionChecked,
  subscribeAuth,
} from "../api/authClient.js";
import "../styles/g16mart.css";
import "../styles/auth.css";
import "../styles/pages.css";

export default function G16MartShell({ children, currentAccountPage = false }) {
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [searchQuery, setSearchQuery] = useState("");
  const [currentUser, setCurrentUser] = useState(() => getCachedUser());
  const navigate = useNavigate();

  useEffect(() => {
    const unsubscribe = subscribeAuth((u) => setCurrentUser(u));
    if (!getCachedUser() && (!isSessionChecked() || getAccessToken())) {
      ensureAuthUser().catch(() => {});
    }
    return unsubscribe;
  }, []);

  function handleSearch(e) {
    e.preventDefault();
    const q = searchQuery.trim();
    navigate(q ? `/products?q=${encodeURIComponent(q)}` : "/products");
  }

  async function handleQuickLogout() {
    setDrawerOpen(false);
    const email = currentUser?.email || "";
    await authApi.logout();
    navigate("/login", {
      replace: true,
      state: {
        email,
        message: "Bạn đã đăng xuất khỏi hệ thống.",
        alertType: "info",
      },
    });
  }

  return (
    <div className="g16mart">
      <a className="skip-link" href="#main">Bỏ qua tới nội dung</a>

      <div className="utility">
        <div className="container">
          <span className="promo">
            <span className="tag">SALE</span>
            Miễn phí vận chuyển cho đơn từ 500.000₫ · Đổi trả trong 30 ngày
          </span>
          <span className="links">
            <Link to="/shipping">Tra cứu vận đơn</Link>
            {currentUser ? (
              <>
                <Link to="/account">
                  {currentUser.email} ({currentUser.role})
                </Link>
                <button type="button" className="utility-logout" onClick={handleQuickLogout}>
                  Đăng xuất
                </button>
              </>
            ) : (
              <>
                <Link to="/login">Đăng nhập</Link>
                <Link to="/register">Đăng ký</Link>
              </>
            )}
          </span>
        </div>
      </div>

      <header className="site-header">
        <div className="container">
          <Link to="/products" className="brand">
            <span className="brand-mark">G</span> G16-Mart
          </Link>

          <form className="search" role="search" onSubmit={handleSearch}>
            <input
              type="search"
              name="q"
              maxLength={100}
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Tìm sản phẩm, thương hiệu, danh mục…"
              aria-label="Tìm kiếm sản phẩm"
            />
            <button type="submit" aria-label="Tìm kiếm">
              <svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round">
                <circle cx="11" cy="11" r="7"></circle>
                <path d="M21 21l-4.3-4.3"></path>
              </svg>
            </button>
          </form>

          <div className="icon-row">
            {currentUser ? (
              <>
                <Link
                  to="/account"
                  className="header-user-pill"
                  aria-current={currentAccountPage ? "page" : undefined}
                  title="Quản lý tài khoản"
                >
                  <span className="header-user-avatar">
                    {currentUser.email[0].toUpperCase()}
                  </span>
                  <span className="header-user-info">
                    <span className="header-user-email">{currentUser.email.split("@")[0]}</span>
                    <span className="header-user-role">{currentUser.role}</span>
                  </span>
                </Link>
                <Link to="/notifications" className="icon-btn" aria-label="Thông báo" title="Thông báo">
                  <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                    <path d="M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9"></path>
                    <path d="M13.73 21a2 2 0 0 1-3.46 0"></path>
                  </svg>
                </Link>
                <Link to="/cart" className="icon-btn icon-btn--cart" aria-label="Giỏ hàng" title="Giỏ hàng">
                  <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                    <path d="M6 2l-2 5v13a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7l-2-5z"></path>
                    <path d="M4 7h16"></path>
                    <path d="M16 11a4 4 0 0 1-8 0"></path>
                  </svg>
                </Link>
              </>
            ) : (
              <div className="header-auth-actions">
                <Link to="/login" className="btn btn--ghost header-auth-btn">
                  Đăng nhập
                </Link>
                <Link to="/register" className="btn btn--indigo header-auth-btn">
                  Đăng ký
                </Link>
              </div>
            )}

            <button
              type="button"
              className="nav-toggle"
              aria-label="Mở menu"
              aria-expanded={drawerOpen}
              onClick={() => setDrawerOpen(true)}
            >
              ≡
            </button>
          </div>
        </div>
      </header>

      <nav className="nav-bar" aria-label="Điều hướng chính">
        <div className="container">
          <Link to="/products" className="all-cats">
            <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2.4" strokeLinecap="round">
              <line x1="3" y1="6" x2="21" y2="6"></line>
              <line x1="3" y1="12" x2="21" y2="12"></line>
              <line x1="3" y1="18" x2="21" y2="18"></line>
            </svg>
            Tất cả danh mục
          </Link>
          <div className="main-nav">
            <NavLink to="/products">Cửa hàng</NavLink>
            <NavLink to="/shipping">Tra cứu vận đơn</NavLink>
            {currentUser && (
              <>
                <NavLink to="/cart">Giỏ hàng</NavLink>
                <NavLink to="/orders">Đơn hàng</NavLink>
                <NavLink to="/payments">Thanh toán</NavLink>
                <NavLink to="/notifications">Thông báo</NavLink>
              </>
            )}
          </div>
          <span className="nav-cta">
            GIẢM ĐẾN <strong>60%</strong> MỌI SẢN PHẨM
          </span>
        </div>
      </nav>

      <div
        className={`drawer${drawerOpen ? " is-open" : ""}`}
        id="drawer"
        aria-hidden={!drawerOpen}
      >
        <div className="drawer-head">
          <Link to="/products" className="brand" onClick={() => setDrawerOpen(false)}>
            <span className="brand-mark">G</span> G16-Mart
          </Link>
          <button type="button" className="drawer-close" onClick={() => setDrawerOpen(false)}>
            Đóng ✕
          </button>
        </div>
        <Link to="/products" onClick={() => setDrawerOpen(false)}>Cửa hàng sản phẩm</Link>
        <Link to="/shipping" onClick={() => setDrawerOpen(false)}>Tra cứu vận đơn</Link>
        {currentUser ? (
          <>
            <Link to="/cart" onClick={() => setDrawerOpen(false)}>Giỏ hàng</Link>
            <Link to="/orders" onClick={() => setDrawerOpen(false)}>Đơn hàng</Link>
            <Link to="/payments" onClick={() => setDrawerOpen(false)}>Thanh toán</Link>
            <Link to="/notifications" onClick={() => setDrawerOpen(false)}>Thông báo</Link>
            <Link to="/account" onClick={() => setDrawerOpen(false)}>Tài khoản ({currentUser.role})</Link>
            <button type="button" className="drawer-logout" onClick={handleQuickLogout}>
              Đăng xuất ({currentUser.email})
            </button>
          </>
        ) : (
          <>
            <Link to="/login" onClick={() => setDrawerOpen(false)}>Đăng nhập</Link>
            <Link to="/register" onClick={() => setDrawerOpen(false)}>Đăng ký tài khoản</Link>
          </>
        )}
      </div>

      <main id="main">{children}</main>

      <footer className="site-footer">
        <div className="container">
          <div className="footer-grid">
            <div className="footer-brand">
              <div className="mark">
                <span className="brand-mark">G</span> G16-Mart
              </div>
              <p>Đồ công nghệ chính hãng — giao nhanh, hỗ trợ tận tâm.</p>
            </div>
            <div className="footer-col">
              <h4>Danh mục nổi bật</h4>
              <ul>
                <li><Link to="/products">Laptop &amp; PC</Link></li>
                <li><Link to="/products">Nhà thông minh</Link></li>
                <li><Link to="/products">Đồng hồ thông minh</Link></li>
                <li><Link to="/products">Tai nghe</Link></li>
              </ul>
            </div>
            <div className="footer-col">
              <h4>Hỗ trợ khách hàng</h4>
              <ul>
                <li><Link to="/account">Tài khoản của tôi</Link></li>
                <li><Link to="/orders">Đơn hàng của tôi</Link></li>
                <li><Link to="/shipping">Chính sách vận chuyển</Link></li>
                <li><Link to="/payments">Thanh toán</Link></li>
              </ul>
            </div>
            <div className="footer-col">
              <h4>Tài khoản</h4>
              <ul>
                <li><Link to="/login">Đăng nhập</Link></li>
                <li><Link to="/register">Đăng ký thành viên</Link></li>
                <li><Link to="/account">Sổ địa chỉ</Link></li>
                <li><Link to="/account">Bảo mật &amp; phiên</Link></li>
              </ul>
            </div>
            <div className="footer-col">
              <h4>Về chúng tôi</h4>
              <ul>
                <li><Link to="/products">Giới thiệu</Link></li>
                <li><Link to="/notifications">Thông báo hệ thống</Link></li>
              </ul>
            </div>
          </div>
          <div className="footer-bottom">
            <span>© 2026 G16-Mart · IT4409 — Nhóm 16</span>
            <span>Microservices · Spring Boot</span>
          </div>
        </div>
      </footer>
    </div>
  );
}
