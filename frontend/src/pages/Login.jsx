import { useEffect, useState } from "react";
import { Link, useLocation, useNavigate, useSearchParams } from "react-router-dom";
import G16MartShell, { GoogleSignInButton } from "../components/G16MartShell.jsx";
import { authApi, getAccessToken, refreshSession } from "../api/authClient.js";

function resolveSafeRedirect(rawNext) {
  if (typeof rawNext === "string" && rawNext.startsWith("/") && !rawNext.startsWith("//")) {
    return rawNext;
  }
  return "/products";
}

export default function Login() {
  const navigate = useNavigate();
  const location = useLocation();
  const [searchParams, setSearchParams] = useSearchParams();
  const nextPath = resolveSafeRedirect(searchParams.get("next"));

  const [email, setEmail] = useState(
    () => searchParams.get("email") || location.state?.email || ""
  );
  const [password, setPassword] = useState("");
  const [rememberMe, setRememberMe] = useState(false);
  const [showPassword, setShowPassword] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [fieldErrors, setFieldErrors] = useState({});

  const [needsVerification, setNeedsVerification] = useState(false);
  const [otpCode, setOtpCode] = useState("");
  const [verifyingOtp, setVerifyingOtp] = useState(false);
  const [resendCooldown, setResendCooldown] = useState(0);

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

  useEffect(() => {
    if (resendCooldown <= 0) return undefined;
    const timer = setInterval(() => {
      setResendCooldown((s) => (s > 1 ? s - 1 : 0));
    }, 1000);
    return () => clearInterval(timer);
  }, [resendCooldown]);

  useEffect(() => {
    const verifyFlag = searchParams.get("verify");
    const verifyEmail = searchParams.get("email");
    const verifyCode = searchParams.get("code");
    if (verifyFlag !== "1" || !verifyEmail || !verifyCode) return;

    let cancelled = false;
    (async () => {
      try {
        await authApi.verifyEmail(verifyEmail, verifyCode);
        if (cancelled) return;
        setEmail(verifyEmail);
        setNeedsVerification(false);
        setAlert({
          type: "success",
          message: "Xác nhận địa chỉ email thành công! Mời bạn đăng nhập để sử dụng các dịch vụ.",
          details: [],
        });
      } catch (err) {
        if (cancelled) return;
        setEmail(verifyEmail);
        setNeedsVerification(true);
        setAlert({
          type: "error",
          message:
            err?.message ||
            "Liên kết xác nhận không hợp lệ hoặc đã hết hạn. Vui lòng nhập mã mới hoặc bấm gửi lại.",
          details: [],
        });
      } finally {
        if (!cancelled) {
          const clean = new URLSearchParams(searchParams);
          clean.delete("verify");
          clean.delete("email");
          clean.delete("code");
          setSearchParams(clean, { replace: true });
        }
      }
    })();

    return () => {
      cancelled = true;
    };
  }, [searchParams, setSearchParams]);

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
        // Bỏ qua khi chưa có cookie phiên
      }
    }
    checkExistingSession();
    return () => {
      cancelled = true;
    };
  }, [navigate, nextPath]);

  function validate() {
    const errors = {};
    if (!email.trim()) {
      errors.email = "Vui lòng nhập tên tài khoản hoặc email.";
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
      if (err?.code === "EMAIL_NOT_VERIFIED") {
        setNeedsVerification(true);
        setOtpCode("");
        setAlert({
          type: "info",
          message:
            err?.message ||
            "Tài khoản chưa xác nhận email. Vui lòng nhập mã 6 chữ số đã gửi tới Gmail của bạn.",
          details: [],
        });
      } else {
        setAlert({
          type: "error",
          message: err?.message || "Đăng nhập không thành công. Vui lòng thử lại.",
          details: err?.details || [],
        });
      }
    } finally {
      setSubmitting(false);
    }
  }

  async function handleVerifyOtp(e) {
    e.preventDefault();
    const cleaned = otpCode.trim();
    if (!/^\d{6}$/.test(cleaned)) {
      setAlert({
        type: "error",
        message: "Vui lòng nhập đúng mã xác nhận gồm 6 chữ số từ email của bạn.",
        details: [],
      });
      return;
    }

    setVerifyingOtp(true);
    setAlert(null);
    try {
      await authApi.verifyEmail(email.trim(), cleaned);
      setNeedsVerification(false);
      if (password) {
        await authApi.login(email.trim(), password, rememberMe);
        navigate(nextPath, { replace: true });
        return;
      }
      setAlert({
        type: "success",
        message: "Xác nhận email thành công! Hãy nhập mật khẩu để đăng nhập.",
        details: [],
      });
    } catch (err) {
      setAlert({
        type: "error",
        message: err?.message || "Mã xác nhận không đúng hoặc đã hết hạn.",
        details: err?.details || [],
      });
    } finally {
      setVerifyingOtp(false);
    }
  }

  async function handleResendCode() {
    if (!email.trim() || resendCooldown > 0) return;
    setAlert(null);
    try {
      const res = await authApi.resendVerification(email.trim());
      setResendCooldown(60);
      setAlert({
        type: "success",
        message: res?.message || "Đã gửi mã xác nhận mới tới hộp thư của bạn.",
        details: [],
      });
    } catch (err) {
      if (err?.retryAfter) setResendCooldown(err.retryAfter);
      setAlert({
        type: "error",
        message: err?.message || "Không thể gửi lại mã xác nhận lúc này.",
        details: [],
      });
    }
  }

  function handleForgotPassword() {
    setAlert({
      type: "info",
      message:
        "Nếu tài khoản liên kết Gmail, bạn có thể bấm nút 'Đăng nhập bằng Google (Gmail)' để vào hệ thống rồi đổi mật khẩu mới trong Tài khoản › Bảo mật.",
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
                  Đăng nhập để thêm sản phẩm vào giỏ hàng, đặt hàng, thanh toán và theo dõi vận chuyển.
                </p>
              </div>
              <ul className="perk-list">
                <li>
                  <span className="ic">📦</span>
                  <span>
                    <strong>Đặt hàng &amp; Theo dõi đơn</strong>
                    <span className="sub">Khách chưa đăng nhập chỉ xem được danh sách hàng hóa</span>
                  </span>
                </li>
                <li>
                  <span className="ic">✉️</span>
                  <span>
                    <strong>Hỗ trợ Tên tài khoản &amp; Google</strong>
                    <span className="sub">Đăng nhập một chạm bằng Gmail hoặc tài khoản tự tạo</span>
                  </span>
                </li>
                <li>
                  <span className="ic">🔒</span>
                  <span>
                    <strong>Bảo mật chuẩn RS256</strong>
                    <span className="sub">Mật khẩu băm Argon2id, phiên đăng nhập xoay vòng an toàn</span>
                  </span>
                </li>
              </ul>
            </aside>

            <div className="auth-main">
              <div className="crumbs">
                <Link to="/products">Trang chủ</Link> <span className="sep">›</span>{" "}
                <span>Đăng nhập</span>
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

              {needsVerification ? (
                <form className="otp-box" onSubmit={handleVerifyOtp} noValidate>
                  <h3>Xác nhận địa chỉ Email</h3>
                  <p>
                    Nhập mã gồm 6 chữ số đã gửi tới <strong>{email}</strong> (hiệu lực 15 phút).
                  </p>
                  <div className="field">
                    <label htmlFor="login-otp">Mã xác nhận 6 chữ số</label>
                    <input
                      id="login-otp"
                      className="otp-input"
                      type="text"
                      inputMode="numeric"
                      autoComplete="one-time-code"
                      maxLength={6}
                      placeholder="000000"
                      value={otpCode}
                      onChange={(e) => setOtpCode(e.target.value.replace(/\D/g, "").slice(0, 6))}
                      required
                    />
                  </div>
                  <button
                    className="btn btn--indigo btn--block btn--submit"
                    type="submit"
                    disabled={verifyingOtp}
                  >
                    {verifyingOtp ? "Đang xác nhận…" : "Xác nhận & Đăng nhập →"}
                  </button>
                  <div className="otp-actions">
                    <button
                      type="button"
                      className="link"
                      onClick={handleResendCode}
                      disabled={resendCooldown > 0}
                    >
                      {resendCooldown > 0
                        ? `Gửi lại mã sau ${resendCooldown}s`
                        : "Gửi lại mã xác nhận"}
                    </button>
                    <button
                      type="button"
                      className="link"
                      onClick={() => setNeedsVerification(false)}
                    >
                      Quay lại đăng nhập
                    </button>
                  </div>
                </form>
              ) : (
                <>
                  <GoogleSignInButton
                    rememberMe={rememberMe}
                    label="Đăng nhập bằng Google (Gmail)"
                    disabled={submitting}
                    onSuccess={() => navigate(nextPath, { replace: true })}
                    onError={(msg) => setAlert({ type: "info", message: msg, details: [] })}
                  />

                  <div className="auth-divider">
                    <span>hoặc đăng nhập bằng tài khoản</span>
                  </div>

                  <form id="login-form" noValidate onSubmit={handleSubmit}>
                    <div className={`field${fieldErrors.email ? " has-error" : ""}`}>
                      <label htmlFor="login-email">Tên tài khoản / Email</label>
                      <input
                        id="login-email"
                        name="email"
                        type="text"
                        autoComplete="username"
                        maxLength={254}
                        required
                        value={email}
                        onChange={(e) => {
                          setEmail(e.target.value);
                          if (fieldErrors.email) setFieldErrors((prev) => ({ ...prev, email: "" }));
                        }}
                        placeholder="Nhập tên tài khoản hoặc Gmail"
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
                            if (fieldErrors.password)
                              setFieldErrors((prev) => ({ ...prev, password: "" }));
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
                </>
              )}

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
