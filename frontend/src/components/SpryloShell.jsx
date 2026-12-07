import { useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import "../styles/sprylo.css";
import "../styles/auth.css";

export default function SpryloShell({ children, currentAccountPage = false }) {
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [searchQuery, setSearchQuery] = useState("");
  const navigate = useNavigate();

  function handleSearch(e) {
    e.preventDefault();
    const q = searchQuery.trim();
    navigate(q ? `/products?q=${encodeURIComponent(q)}` : "/products");
  }

  return (
    <div className="sprylo">
      <a className="skip-link" href="#main">Bỏ qua tới nội dung</a>

      <div className="utility">
        <div className="container">
          <span className="promo">
            <span className="tag">SALE</span>
            Miễn phí vận chuyển cho đơn từ 500.000₫ · Đổi trả trong 30 ngày
          </span>
          <span className="links">
            <Link to="/orders">Tra cứu đơn hàng</Link>
            <Link to="/notifications">Thông báo</Link>
            <span>VI · VND</span>
          </span>
        </div>
      </div>

      <header className="site-header">
        <div className="container">
          <Link to="/products" className="brand">
            <span className="brand-mark">S</span> Sprylo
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
            <Link
              to="/account"
              className="icon-btn"
              aria-label="Tài khoản"
              aria-current={currentAccountPage ? "page" : undefined}
            >
              <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round">
                <circle cx="12" cy="8" r="4"></circle>
                <path d="M4 21c0-4 4-7 8-7s8 3 8 7"></path>
              </svg>
            </Link>
            <Link to="/notifications" className="icon-btn" aria-label="Thông báo">
              <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                <path d="M20.84 4.61a5.5 5.5 0 0 0-7.78 0L12 5.67l-1.06-1.06a5.5 5.5 0 0 0-7.78 7.78l1.06 1.06L12 21.23l7.78-7.78 1.06-1.06a5.5 5.5 0 0 0 0-7.78z"></path>
              </svg>
            </Link>
            <Link to="/cart" className="icon-btn icon-btn--cart" aria-label="Giỏ hàng">
              <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                <path d="M6 2l-2 5v13a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7l-2-5z"></path>
                <path d="M4 7h16"></path>
                <path d="M16 11a4 4 0 0 1-8 0"></path>
              </svg>
            </Link>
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
            <Link to="/products">Cửa hàng</Link>
            <Link to="/cart">Giỏ hàng</Link>
            <Link to="/orders">Đơn hàng</Link>
            <Link to="/payments">Thanh toán</Link>
            <Link to="/shipping">Vận chuyển</Link>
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
            <span className="brand-mark">S</span> Sprylo
          </Link>
          <button type="button" className="drawer-close" onClick={() => setDrawerOpen(false)}>
            Đóng ✕
          </button>
        </div>
        <Link to="/products" onClick={() => setDrawerOpen(false)}>Sản phẩm</Link>
        <Link to="/cart" onClick={() => setDrawerOpen(false)}>Giỏ hàng</Link>
        <Link to="/orders" onClick={() => setDrawerOpen(false)}>Đơn hàng</Link>
        <Link to="/payments" onClick={() => setDrawerOpen(false)}>Thanh toán</Link>
        <Link to="/shipping" onClick={() => setDrawerOpen(false)}>Vận chuyển</Link>
        <Link to="/notifications" onClick={() => setDrawerOpen(false)}>Thông báo</Link>
        <Link to="/account" onClick={() => setDrawerOpen(false)}>Tài khoản</Link>
      </div>

      <main id="main">{children}</main>

      <footer className="site-footer">
        <div className="container">
          <div className="footer-grid">
            <div className="footer-brand">
              <div className="mark">
                <span className="brand-mark">S</span> Sprylo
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
            <span>© 2026 Sprylo · IT4409 — Nhóm 16</span>
            <span>Microservices · Spring Boot</span>
          </div>
        </div>
      </footer>
    </div>
  );
}
