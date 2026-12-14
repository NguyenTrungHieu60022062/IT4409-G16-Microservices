import { useEffect, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import G16MartShell from "../components/G16MartShell.jsx";
import { authApi, evaluatePassword } from "../api/authClient.js";

export default function Register() {
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [confirm, setConfirm] = useState("");
  const [terms, setTerms] = useState(false);

  const [showPassword, setShowPassword] = useState(false);
  const [showConfirm, setShowConfirm] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [registeredEmail, setRegisteredEmail] = useState("");
  const [fieldErrors, setFieldErrors] = useState({});
  const [alert, setAlert] = useState(null);

  useEffect(() => {
    document.title = "Đăng ký | G16-Mart";
  }, []);

  const pwStrength = useMemo(() => evaluatePassword(password, email), [password, email]);

  function validate() {
    const errors = {};
    const trimmedEmail = email.trim();

    if (!trimmedEmail) {
      errors.email = "Vui lòng nhập địa chỉ email.";
    } else if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(trimmedEmail)) {
      errors.email = "Định dạng email không hợp lệ.";
    }

    if (!password) {
      errors.password = "Vui lòng nhập mật khẩu.";
    } else if (!pwStrength.valid) {
      errors.password = pwStrength.label;
    }

    if (!confirm) {
      errors.confirm = "Vui lòng nhập lại mật khẩu.";
    } else if (confirm !== password) {
      errors.confirm = "Mật khẩu nhập lại không khớp.";
    }

    if (!terms) {
      errors.terms = "Bạn cần đồng ý với Điều khoản sử dụng và Chính sách quyền riêng tư.";
    }

    setFieldErrors(errors);
    return Object.keys(errors).length === 0;
  }

  async function handleSubmit(e) {
    e.preventDefault();
    setAlert(null);
    if (!validate()) return;

    const normalizedEmail = email.trim();
    setSubmitting(true);
    try {
      const res = await authApi.register(normalizedEmail, password);
      setRegisteredEmail(normalizedEmail);
      setPassword("");
      setConfirm("");
      setAlert({
        type: "success",
        message:
          res?.message ||
          "Nếu email hợp lệ và chưa được sử dụng, tài khoản đã được tạo. Hãy đăng nhập để tiếp tục.",
        details: [],
      });
    } catch (err) {
      setAlert({
        type: "error",
        message: err?.message || "Không thể tạo tài khoản. Vui lòng kiểm tra lại thông tin.",
        details: err?.details || [],
      });
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <G16MartShell>
      <section className="auth-section">
        <div className="container">
          <div className="auth-shell">
            <aside className="auth-aside">
              <div>
                <span className="eyebrow">THÀNH VIÊN MỚI</span>
                <h2>Tạo tài khoản, mua sắm nhanh hơn.</h2>
                <p>
                  Chỉ cần email và mật khẩu. Thông tin cá nhân và địa chỉ có thể bổ sung sau trong trang tài khoản.
                </p>
              </div>
              <ul className="perk-list">
                <li>
                  <span className="ic">⚡</span>
                  <span>
                    <strong>Thanh toán nhanh</strong>
                    <span className="sub">Lưu sẵn địa chỉ, không phải nhập lại</span>
                  </span>
                </li>
                <li>
                  <span className="ic">🎁</span>
                  <span>
                    <strong>Ưu đãi thành viên</strong>
                    <span className="sub">Nhận mã giảm giá và thông báo khuyến mãi sớm</span>
                  </span>
                </li>
                <li>
                  <span className="ic">🛡</span>
                  <span>
                    <strong>Dữ liệu được bảo vệ</strong>
                    <span className="sub">Không bán hay chia sẻ dữ liệu cho bên thứ ba</span>
                  </span>
                </li>
              </ul>
            </aside>

            <div className="auth-main">
              <div className="crumbs">
                <Link to="/products">Trang chủ</Link> <span className="sep">›</span> <span>Đăng ký</span>
              </div>
              <h1>Tạo tài khoản</h1>
              <p className="lead">
                Đã có tài khoản?{" "}
                <Link className="link" to="/login">
                  Đăng nhập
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

              {registeredEmail && (
                <p id="after-register" className="auth-switch" style={{ marginBottom: "16px", marginTop: 0 }}>
                  <Link
                    to="/login"
                    state={{
                      email: registeredEmail,
                      message: "Bạn có thể đăng nhập bằng tài khoản vừa tạo.",
                      alertType: "success",
                    }}
                  >
                    Đi tới trang đăng nhập →
                  </Link>
                </p>
              )}

              <form id="register-form" noValidate onSubmit={handleSubmit}>
                <div className={`field${fieldErrors.email ? " has-error" : ""}`}>
                  <label htmlFor="reg-email">Email</label>
                  <input
                    id="reg-email"
                    name="email"
                    type="email"
                    inputMode="email"
                    autoComplete="email"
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
                  <label htmlFor="reg-password">Mật khẩu</label>
                  <div className="pw-wrap">
                    <input
                      id="reg-password"
                      name="password"
                      type={showPassword ? "text" : "password"}
                      autoComplete="new-password"
                      minLength={8}
                      maxLength={128}
                      required
                      aria-describedby="pw-hint"
                      value={password}
                      onChange={(e) => {
                        setPassword(e.target.value);
                        if (fieldErrors.password) setFieldErrors((prev) => ({ ...prev, password: "" }));
                      }}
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
                  <div className="meter" id="pw-meter" data-score={pwStrength.score} aria-hidden="true">
                    <span></span>
                    <span></span>
                    <span></span>
                    <span></span>
                  </div>
                  <span className="hint" id="pw-hint" aria-live="polite">
                    {pwStrength.label}
                  </span>
                  {fieldErrors.password && <span className="error">{fieldErrors.password}</span>}
                </div>

                <div className={`field${fieldErrors.confirm ? " has-error" : ""}`}>
                  <label htmlFor="reg-confirm">Nhập lại mật khẩu</label>
                  <div className="pw-wrap">
                    <input
                      id="reg-confirm"
                      name="confirm"
                      type={showConfirm ? "text" : "password"}
                      autoComplete="new-password"
                      maxLength={128}
                      required
                      value={confirm}
                      onChange={(e) => {
                        setConfirm(e.target.value);
                        if (fieldErrors.confirm) setFieldErrors((prev) => ({ ...prev, confirm: "" }));
                      }}
                    />
                    <button
                      type="button"
                      className="pw-toggle"
                      aria-label={showConfirm ? "Ẩn mật khẩu" : "Hiện mật khẩu"}
                      aria-pressed={showConfirm}
                      onClick={() => setShowConfirm((v) => !v)}
                    >
                      {showConfirm ? "ẨN" : "HIỆN"}
                    </button>
                  </div>
                  {fieldErrors.confirm && <span className="error">{fieldErrors.confirm}</span>}
                </div>

                <div className={`field${fieldErrors.terms ? " has-error" : ""}`}>
                  <label className="check" htmlFor="reg-terms">
                    <input
                      id="reg-terms"
                      name="terms"
                      type="checkbox"
                      required
                      checked={terms}
                      onChange={(e) => {
                        setTerms(e.target.checked);
                        if (fieldErrors.terms) setFieldErrors((prev) => ({ ...prev, terms: "" }));
                      }}
                    />{" "}
                    <span>
                      Tôi đồng ý với <strong>Điều khoản sử dụng</strong> và{" "}
                      <strong>Chính sách quyền riêng tư</strong> của G16-Mart.
                    </span>
                  </label>
                  {fieldErrors.terms && <span className="error">{fieldErrors.terms}</span>}
                </div>

                <button
                  className="btn btn--indigo btn--block btn--submit"
                  type="submit"
                  disabled={submitting}
                >
                  {submitting ? "Đang tạo tài khoản…" : "Tạo tài khoản →"}
                </button>
              </form>

              <p className="secure-note">
                Mẹo: dùng một cụm từ dài, dễ nhớ (VD: &quot;ca-phe-sang-thu-hai-2026&quot;) và không dùng lại mật khẩu của trang khác.
              </p>
            </div>
          </div>
        </div>
      </section>
    </G16MartShell>
  );
}
