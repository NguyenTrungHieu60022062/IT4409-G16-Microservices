import { useEffect, useState } from "react";
import { Link, useLocation, useNavigate, useSearchParams } from "react-router-dom";
import G16MartShell from "../components/G16MartShell.jsx";
import { authApi, getAccessToken, refreshSession } from "../api/authClient.js";

function resolveSafeRedirect(rawNext) {
  if (typeof rawNext === "string" && rawNext.startsWith("/") && !rawNext.startsWith("//")) {
    return rawNext;
  }
  return "/account";
}

export default function Login() {
  const navigate = useNavigate();
  const location = useLocation();
  const [searchParams] = useSearchParams();
  const nextPath = resolveSafeRedirect(searchParams.get("next"));

  const [email, setEmail] = useState(location.state?.email || "");
  const [password, setPassword] = useState("");
  const [rememberMe, setRememberMe] = useState(false);
  const [showPassword, setShowPassword] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [fieldErrors, setFieldErrors] = useState({});
  const [alert, setAlert] = useState(() =>
    location.state?.message
      ? {
          type: location.state.alertType || "info",
          message: location.state.message,
          details: [],
        }
      : null
  );

  useEffect(() => {
    document.title = "Đăng nhập | G16-Mart";
  }, []);

  // Nếu đã có phiên đăng nhập hợp lệ thì chuyển thẳng sang trang đích
  useEffect(() => {
    let cancelled = false;
    async function checkExistingSession() {
      if (getAccessToken()) {
        navigate(nextPath, { replace: true });
        return;
      }
      try {
        const refreshed = await refreshSession();
        if (!cancelled && refreshed) {
          navigate(nextPath, { replace: true });
        }
      } catch {
        // Bỏ qua khi chưa bật backend hoặc chưa có cookie phiên
      }
    }
    checkExistingSession();
    return () => {
      cancelled = true;
    };
  }, [navigate, nextPath]);

  function validate() {
    const errors = {};
    const trimmed = email.trim();
    if (!trimmed) {
      errors.email = "Vui lòng nhập địa chỉ email.";
    } else if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(trimmed)) {
      errors.email = "Định dạng email không hợp lệ.";
    }
    if (!password) {
      errors.password = "Vui lòng nhập mật khẩu.";
    }
    setFieldErrors(errors);
    return Object.keys(errors).length === 0;
  }

  async function handleSubmit(e) {
    e.preventDefault();
    setAlert(null);
    if (!validate()) return;

    setSubmitting(true);
    try {
      await authApi.login(email.trim(), password, rememberMe);
      navigate(nextPath, { replace: true });
    } catch (err) {
      setAlert({
        type: "error",
        message: err?.message || "Đăng nhập không thành công. Vui lòng thử lại.",
        details: err?.details || [],
      });
    } finally {
      setSubmitting(false);
    }
  }

  function handleForgotPassword() {
    setAlert({
      type: "info",
      message:
        "Tính năng khôi phục mật khẩu qua email đang được tích hợp với Notification Service. Nếu bạn còn phiên trên thiết bị khác, hãy đổi mật khẩu trong mục Tài khoản › Bảo mật hoặc liên hệ Quản trị viên.",
      details: [],
    });
  }

  return (
    <G16MartShell>
      <section className="auth-section">
        <div className="container">
          <div className="auth-shell">
            <aside className="auth-aside">
              <div>
                <span className="eyebrow">TÀI KHOẢN G16-MART</span>
                <h2>Chào mừng bạn quay lại.</h2>
                <p>
                  Đăng nhập để theo dõi đơn hàng, lưu địa chỉ giao hàng và thanh toán chỉ với vài cú nhấp.
                </p>
              </div>
              <ul className="perk-list">
                <li>
                  <span className="ic">📦</span>
                  <span>
                    <strong>Theo dõi đơn hàng</strong>
                    <span className="sub">Cập nhật trạng thái giao hàng theo thời gian thực</span>
                  </span>
                </li>
                <li>
                  <span className="ic">📍</span>
                  <span>
                    <strong>Sổ địa chỉ</strong>
                    <span className="sub">Lưu tối đa 10 địa chỉ, chọn nhanh khi thanh toán</span>
                  </span>
                </li>
                <li>
                  <span className="ic">🔒</span>
                  <span>
                    <strong>Bảo mật</strong>
                    <span className="sub">Mật khẩu được băm Argon2id, phiên đăng nhập có thời hạn</span>
                  </span>
                </li>
              </ul>
            </aside>

            <div className="auth-main">
              <div className="crumbs">
                <Link to="/products">Trang chủ</Link> <span className="sep">›</span> <span>Đăng nhập</span>
              </div>
              <h1>Đăng nhập</h1>
              <p className="lead">
                Chưa có tài khoản?{" "}
                <Link className="link" to="/register">
                  Tạo tài khoản mới
                </Link>
              </p>

              {alert && (
                <div id="form-alert" className={`alert alert--${alert.type}`} role="alert">
                  <div>{alert.message}</div>
                  {alert.details?.length > 0 && (
                    <ul className="alert-details">
                      {alert.details.map((d, idx) => (
                        <li key={idx}>{d}</li>
                      ))}
                    </ul>
                  )}
                </div>
              )}

              <form id="login-form" noValidate onSubmit={handleSubmit}>
                <div className={`field${fieldErrors.email ? " has-error" : ""}`}>
                  <label htmlFor="login-email">Email</label>
                  <input
                    id="login-email"
                    name="email"
                    type="email"
                    inputMode="email"
                    autoComplete="username"
                    maxLength={254}
                    required
                    value={email}
                    onChange={(e) => {
                      setEmail(e.target.value);
                      if (fieldErrors.email) setFieldErrors((prev) => ({ ...prev, email: "" }));
                    }}
                    placeholder="ban@example.com"
                  />
                  {fieldErrors.email && <span className="error">{fieldErrors.email}</span>}
                </div>

                <div className={`field${fieldErrors.password ? " has-error" : ""}`}>
                  <label htmlFor="login-password">Mật khẩu</label>
                  <div className="pw-wrap">
                    <input
                      id="login-password"
                      name="password"
                      type={showPassword ? "text" : "password"}
                      autoComplete="current-password"
                      maxLength={128}
                      required
                      value={password}
                      onChange={(e) => {
                        setPassword(e.target.value);
                        if (fieldErrors.password) setFieldErrors((prev) => ({ ...prev, password: "" }));
                      }}
                      placeholder="••••••••"
                    />
                    <button
                      type="button"
                      className="pw-toggle"
                      aria-label={showPassword ? "Ẩn mật khẩu" : "Hiện mật khẩu"}
                      aria-pressed={showPassword}
                      onClick={() => setShowPassword((v) => !v)}
                    >
                      {showPassword ? "ẨN" : "HIỆN"}
                    </button>
                  </div>
                  {fieldErrors.password && <span className="error">{fieldErrors.password}</span>}
                </div>

                <div className="field-inline">
                  <label className="check">
                    <input
                      type="checkbox"
                      name="remember"
                      checked={rememberMe}
                      onChange={(e) => setRememberMe(e.target.checked)}
                    />{" "}
                    Ghi nhớ đăng nhập (30 ngày)
                  </label>
                  <button type="button" className="link" onClick={handleForgotPassword}>
                    Quên mật khẩu?
                  </button>
                </div>

                <button
                  className="btn btn--indigo btn--block btn--submit"
                  type="submit"
                  disabled={submitting}
                >
                  {submitting ? "Đang đăng nhập…" : "Đăng nhập →"}
                </button>
              </form>

              <p className="secure-note">
                Không chia sẻ mật khẩu với bất kỳ ai. G16-Mart không bao giờ hỏi mật khẩu qua email hay điện thoại.
              </p>
            </div>
          </div>
        </div>
      </section>
    </G16MartShell>
  );
}
