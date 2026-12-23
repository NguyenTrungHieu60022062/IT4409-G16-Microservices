import { useEffect, useRef, useState } from "react";
import { Link, NavLink, useNavigate } from "react-router-dom";
import {
  authApi,
  ensureAuthUser,
  getAccessToken,
  getCachedUser,
  isSessionChecked,
  notificationApi,
  subscribeAuth,
} from "../api/authClient.js";
import "../styles/g16mart.css";
import "../styles/auth.css";
import "../styles/pages.css";

export default function G16MartShell({ children, currentAccountPage = false }) {
  const [drawerOpen, setDrawerOpen] = useState(false);
  const [searchQuery, setSearchQuery] = useState("");
  const [currentUser, setCurrentUser] = useState(() => getCachedUser());
  const [unread, setUnread] = useState(0);
  const navigate = useNavigate();

  // Số thông báo chưa đọc (đơn hàng, thanh toán, giao hàng được tạo tự động), làm mới mỗi 30 giây.
  useEffect(() => {
    if (!currentUser || currentUser.role === "ADMIN") { setUnread(0); return undefined; }
    let cancelled = false;
    const refresh = () => notificationApi.mine(true)
      .then((items) => { if (!cancelled) setUnread(Array.isArray(items) ? items.length : 0); })
      .catch(() => {});
    refresh();
    const timer = setInterval(refresh, 30000);
    window.addEventListener("g16:notifications-changed", refresh);
    return () => { cancelled = true; clearInterval(timer); window.removeEventListener("g16:notifications-changed", refresh); };
  }, [currentUser]);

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
            {/* Tài khoản, tra cứu đơn giao hàng, đăng nhập/đăng ký đã có ở header và thanh điều hướng; chỉ giữ Đăng xuất */}
            {currentUser && (
              <button type="button" className="utility-logout" onClick={handleQuickLogout}>
                Đăng xuất
              </button>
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
                <Link to="/notifications" className="icon-btn" aria-label={unread ? `Thông báo (${unread} chưa đọc)` : "Thông báo"} title="Thông báo">
                  <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
                    <path d="M18 8A6 6 0 0 0 6 8c0 7-3 9-3 9h18s-3-2-3-9"></path>
                    <path d="M13.73 21a2 2 0 0 1-3.46 0"></path>
                  </svg>
                  {unread > 0 && <span className="count">{unread > 99 ? "99+" : unread}</span>}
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
            {currentUser && (
              <>
                <NavLink to="/cart">Giỏ hàng</NavLink>
                <NavLink to="/orders">Đơn hàng</NavLink>
                <NavLink to="/payments">Thanh toán</NavLink>
                <NavLink to="/shipping">Tra cứu đơn giao hàng</NavLink>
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
        {currentUser ? (
          <>
            <Link to="/cart" onClick={() => setDrawerOpen(false)}>Giỏ hàng</Link>
            <Link to="/orders" onClick={() => setDrawerOpen(false)}>Đơn hàng</Link>
            <Link to="/payments" onClick={() => setDrawerOpen(false)}>Thanh toán</Link>
            <Link to="/shipping" onClick={() => setDrawerOpen(false)}>Tra cứu đơn giao hàng</Link>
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

// ---------------------------------------------------------------- Google & Gmail Quick Auth Button

const ENV_GOOGLE_CLIENT_ID = (import.meta.env.VITE_GOOGLE_CLIENT_ID ?? "").trim();
let gisScriptPromise = null;
let providersCachePromise = null;

function fetchProvidersOnce() {
  if (!providersCachePromise) {
    providersCachePromise = authApi
      .providers()
      .catch(() => ({ googleClientId: "", smtpConfigured: false }));
  }
  return providersCachePromise;
}

function loadGoogleIdentityScript() {
  if (typeof window === "undefined") return Promise.reject(new Error("SSR"));
  if (window.google?.accounts?.id) return Promise.resolve(window.google.accounts.id);
  if (gisScriptPromise) return gisScriptPromise;

  gisScriptPromise = new Promise((resolve, reject) => {
    const existing = document.querySelector('script[src="https://accounts.google.com/gsi/client"]');
    if (existing) {
      existing.addEventListener("load", () => resolve(window.google?.accounts?.id));
      existing.addEventListener("error", () => reject(new Error("Không tải được Google Identity Services.")));
      return;
    }
    const script = document.createElement("script");
    script.src = "https://accounts.google.com/gsi/client";
    script.async = true;
    script.defer = true;
    script.onload = () => {
      if (window.google?.accounts?.id) resolve(window.google.accounts.id);
      else reject(new Error("Không khởi tạo được Google Identity Services."));
    };
    script.onerror = () => {
      gisScriptPromise = null;
      reject(new Error("Không kết nối được tới dịch vụ đăng nhập Google."));
    };
    document.head.appendChild(script);
  });

  return gisScriptPromise;
}

export function GoogleSignInButton({
  rememberMe = false,
  onSuccess,
  onError,
  label = "Tiếp tục với Google (Gmail)",
  disabled = false,
}) {
  const containerRef = useRef(null);
  const rememberRef = useRef(rememberMe);
  const onSuccessRef = useRef(onSuccess);
  const onErrorRef = useRef(onError);

  const [googleClientId, setGoogleClientId] = useState(ENV_GOOGLE_CLIENT_ID);
  const [busy, setBusy] = useState(false);
  const [sdkReady, setSdkReady] = useState(false);

  // Luồng Đăng nhập / Đăng ký nhanh bằng mã xác nhận 6 số gửi tới Gmail (hoạt động ngay không cần OAuth Client ID)
  const [gmailOpen, setGmailOpen] = useState(false);
  const [gmailStep, setGmailStep] = useState("email"); // "email" | "code"
  const [gmailAddress, setGmailAddress] = useState("");
  const [gmailCode, setGmailCode] = useState("");
  const [gmailNotice, setGmailNotice] = useState("");
  const [gmailError, setGmailError] = useState("");
  const [cooldown, setCooldown] = useState(0);

  useEffect(() => { rememberRef.current = rememberMe; }, [rememberMe]);
  useEffect(() => {
    onSuccessRef.current = onSuccess;
    onErrorRef.current = onError;
  }, [onSuccess, onError]);

  useEffect(() => {
    if (cooldown <= 0) return undefined;
    const t = setInterval(() => setCooldown((s) => (s > 1 ? s - 1 : 0)), 1000);
    return () => clearInterval(t);
  }, [cooldown]);

  useEffect(() => {
    let cancelled = false;
    fetchProvidersOnce().then((info) => {
      if (!cancelled && !ENV_GOOGLE_CLIENT_ID && info?.googleClientId) {
        setGoogleClientId(info.googleClientId.trim());
      }
    });
    return () => { cancelled = true; };
  }, []);

  useEffect(() => {
    if (!googleClientId) return undefined;
    let cancelled = false;

    loadGoogleIdentityScript()
      .then((googleId) => {
        if (cancelled || !googleId || !containerRef.current) return;
        googleId.initialize({
          client_id: googleClientId,
          callback: async (response) => {
            if (!response?.credential) return;
            setBusy(true);
            try {
              await authApi.loginWithGoogle(response.credential, rememberRef.current);
              onSuccessRef.current?.();
            } catch (err) {
              onErrorRef.current?.(err?.message || "Đăng nhập bằng Google không thành công.");
            } finally {
              setBusy(false);
            }
          },
        });
        containerRef.current.innerHTML = "";
        googleId.renderButton(containerRef.current, {
          type: "standard",
          theme: "outline",
          size: "large",
          text: "continue_with",
          shape: "rectangular",
          width: Math.min(380, containerRef.current.parentElement?.clientWidth || 360),
          locale: "vi",
        });
        setSdkReady(true);
      })
      .catch(() => {
        if (!cancelled) setGoogleClientId("");
      });

    return () => { cancelled = true; };
  }, [googleClientId]);

  async function handleSendGmailCode(e) {
    if (e) e.preventDefault();
    setGmailError("");
    setGmailNotice("");
    const trimmed = gmailAddress.trim().toLowerCase();
    if (!/^[a-z0-9._%+\-]+@(gmail\.com|googlemail\.com)$/i.test(trimmed)) {
      setGmailError("Vui lòng nhập đúng địa chỉ @gmail.com của bạn.");
      return;
    }

    setBusy(true);
    try {
      const res = await authApi.sendGmailCode(trimmed);
      setGmailAddress(trimmed);
      setGmailCode("");
      setGmailStep("code");
      setCooldown(60);
      setGmailNotice(res?.message || "Đã gửi mã xác nhận 6 chữ số tới hộp thư Gmail của bạn.");
    } catch (err) {
      if (err?.retryAfter) {
        setCooldown(err.retryAfter);
        setGmailStep("code");
      }
      setGmailError(err?.message || "Không thể gửi mã xác nhận Gmail lúc này.");
    } finally {
      setBusy(false);
    }
  }

  async function handleVerifyGmailCode(e) {
    e.preventDefault();
    setGmailError("");
    const cleaned = gmailCode.trim();
    if (!/^\d{6}$/.test(cleaned)) {
      setGmailError("Vui lòng nhập đủ mã xác nhận gồm 6 chữ số.");
      return;
    }

    setBusy(true);
    try {
      await authApi.loginWithGmailCode(gmailAddress.trim(), cleaned, rememberRef.current);
      onSuccessRef.current?.();
    } catch (err) {
      setGmailError(err?.message || "Mã xác nhận không đúng hoặc đã hết hạn.");
    } finally {
      setBusy(false);
    }
  }

  if (gmailOpen) {
    return (
      <div className="otp-box">
        <div style={{ display: "flex", justifyContent: "space-between", alignItems: "center", marginBottom: "6px" }}>
          <h3 style={{ margin: 0, display: "flex", alignItems: "center", gap: "8px" }}>
            <svg width="18" height="18" viewBox="0 0 48 48" aria-hidden="true">
              <path fill="#EA4335" d="M24 9.5c3.54 0 6.71 1.22 9.21 3.6l6.85-6.85C35.9 2.38 30.47 0 24 0 14.62 0 6.51 5.38 2.56 13.22l7.98 6.19C12.43 13.72 17.74 9.5 24 9.5z" />
              <path fill="#4285F4" d="M46.98 24.55c0-1.57-.15-3.09-.38-4.55H24v9.02h12.94c-.58 2.96-2.26 5.48-4.78 7.18l7.73 6c4.51-4.18 7.09-10.36 7.09-17.65z" />
              <path fill="#FBBC05" d="M10.53 28.59c-.48-1.45-.76-2.99-.76-4.59s.27-3.14.76-4.59l-7.98-6.19C.92 16.46 0 20.12 0 24c0 3.88.92 7.54 2.56 10.78l7.97-6.19z" />
              <path fill="#34A853" d="M24 48c6.48 0 11.93-2.13 15.89-5.81l-7.73-6c-2.15 1.45-4.92 2.3-8.16 2.3-6.26 0-11.57-4.22-13.47-9.91l-7.98 6.19C6.51 42.62 14.62 48 24 48z" />
            </svg>
            <span>Tiếp tục nhanh bằng Gmail</span>
          </h3>
          <button
            type="button"
            className="link"
            onClick={() => {
              setGmailOpen(false);
              setGmailError("");
              setGmailNotice("");
            }}
          >
            Đóng ✕
          </button>
        </div>

        {gmailError && (
          <div className="alert alert--error" role="alert" style={{ marginBottom: "12px" }}>
            {gmailError}
          </div>
        )}
        {gmailNotice && (
          <div className="alert alert--info" role="status" style={{ marginBottom: "12px" }}>
            {gmailNotice}
          </div>
        )}

        {gmailStep === "email" ? (
          <form onSubmit={handleSendGmailCode} noValidate>
            <p>
              Nhập địa chỉ <strong>@gmail.com</strong> của bạn. Hệ thống sẽ gửi mã xác nhận 6 chữ số để đăng nhập hoặc tự động tạo tài khoản ngay (không cần mật khẩu).
            </p>
            <div className="field">
              <label htmlFor="quick-gmail-input">Địa chỉ Gmail</label>
              <input
                id="quick-gmail-input"
                type="email"
                inputMode="email"
                autoComplete="email"
                maxLength={254}
                placeholder="ten-cua-ban@gmail.com"
                value={gmailAddress}
                onChange={(e) => {
                  setGmailAddress(e.target.value);
                  if (gmailError) setGmailError("");
                }}
                autoFocus
                required
              />
            </div>
            <button type="submit" className="btn btn--indigo btn--block" disabled={busy}>
              {busy ? "Đang gửi mã xác nhận…" : "Nhận mã xác nhận qua Gmail →"}
            </button>
          </form>
        ) : (
          <form onSubmit={handleVerifyGmailCode} noValidate>
            <p>
              Nhập mã gồm 6 chữ số cho <strong>{gmailAddress}</strong>:
            </p>
            <div className="field">
              <label htmlFor="quick-gmail-otp">Mã xác nhận 6 chữ số</label>
              <input
                id="quick-gmail-otp"
                className="otp-input"
                type="text"
                inputMode="numeric"
                autoComplete="one-time-code"
                maxLength={6}
                placeholder="000000"
                value={gmailCode}
                onChange={(e) => {
                  setGmailCode(e.target.value.replace(/\D/g, "").slice(0, 6));
                  if (gmailError) setGmailError("");
                }}
                autoFocus
                required
              />
            </div>
            <button type="submit" className="btn btn--indigo btn--block" disabled={busy}>
              {busy ? "Đang xác nhận…" : "Xác nhận & Vào cửa hàng ngay →"}
            </button>
            <div className="otp-actions">
              <button
                type="button"
                className="link"
                disabled={busy || cooldown > 0}
                onClick={() => handleSendGmailCode()}
              >
                {cooldown > 0 ? `Gửi lại mã sau ${cooldown}s` : "Gửi lại mã mới"}
              </button>
              <button
                type="button"
                className="link"
                disabled={busy}
                onClick={() => {
                  setGmailStep("email");
                  setGmailError("");
                  setGmailNotice("");
                }}
              >
                Đổi Gmail khác
              </button>
            </div>
          </form>
        )}
      </div>
    );
  }

  if (googleClientId) {
    return (
      <div className="google-gis-wrap" aria-busy={busy}>
        <div ref={containerRef} className="google-gis-target" />
        {!sdkReady && (
          <button type="button" className="google-btn" disabled>
            Đang tải đăng nhập Google…
          </button>
        )}
        <button
          type="button"
          className="link"
          style={{ marginTop: "8px", fontSize: "12px" }}
          onClick={() => setGmailOpen(true)}
        >
          Hoặc nhận mã đăng nhập 6 chữ số qua Gmail
        </button>
      </div>
    );
  }

  return (
    <button
      type="button"
      className="google-btn"
      disabled={disabled || busy}
      onClick={() => setGmailOpen(true)}
    >
      <svg width="18" height="18" viewBox="0 0 48 48" aria-hidden="true">
        <path fill="#EA4335" d="M24 9.5c3.54 0 6.71 1.22 9.21 3.6l6.85-6.85C35.9 2.38 30.47 0 24 0 14.62 0 6.51 5.38 2.56 13.22l7.98 6.19C12.43 13.72 17.74 9.5 24 9.5z" />
        <path fill="#4285F4" d="M46.98 24.55c0-1.57-.15-3.09-.38-4.55H24v9.02h12.94c-.58 2.96-2.26 5.48-4.78 7.18l7.73 6c4.51-4.18 7.09-10.36 7.09-17.65z" />
        <path fill="#FBBC05" d="M10.53 28.59c-.48-1.45-.76-2.99-.76-4.59s.27-3.14.76-4.59l-7.98-6.19C.92 16.46 0 20.12 0 24c0 3.88.92 7.54 2.56 10.78l7.97-6.19z" />
        <path fill="#34A853" d="M24 48c6.48 0 11.93-2.13 15.89-5.81l-7.73-6c-2.15 1.45-4.92 2.3-8.16 2.3-6.26 0-11.57-4.22-13.47-9.91l-7.98 6.19C6.51 42.62 14.62 48 24 48z" />
      </svg>
      <span>{label}</span>
    </button>
  );
}
