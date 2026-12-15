import { useEffect, useMemo, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import G16MartShell, { GoogleSignInButton } from "../components/G16MartShell.jsx";
import { authApi, evaluatePassword, userApi } from "../api/authClient.js";

const ACCOUNT_RE = /^[a-zA-Z0-9._@+\-]{3,254}$/;
const NAME_RE = /^[\p{L}\p{M}][\p{L}\p{M} .'\-]*$/u;
const ADDRESS_RE = /^[\p{L}\p{M}\p{N} ,./#()'\-]+$/u;

function normalizeVnPhone(raw) {
  const cleaned = (raw || "").trim().replace(/[\s.\-()]/g, "");
  if (!cleaned) return "";
  if (cleaned.startsWith("+84")) return "0" + cleaned.slice(3);
  if (cleaned.startsWith("84") && cleaned.length === 11) return "0" + cleaned.slice(2);
  return cleaned;
}

function isValidVnPhone(raw) {
  return /^0[35789][0-9]{8}$/.test(normalizeVnPhone(raw));
}

export default function Register() {
  const navigate = useNavigate();
  const maxBirthYear = new Date().getFullYear() - 13;

  // Thông tin đăng nhập
  const [account, setAccount] = useState("");
  const [password, setPassword] = useState("");
  const [confirm, setConfirm] = useState("");

  // 5 thông tin cá nhân bắt buộc
  const [fullName, setFullName] = useState("");
  const [birthYear, setBirthYear] = useState("");
  const [gender, setGender] = useState("");
  const [phone, setPhone] = useState("");
  const [address, setAddress] = useState("");

  const [terms, setTerms] = useState(false);
  const [showPassword, setShowPassword] = useState(false);
  const [showConfirm, setShowConfirm] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const [fieldErrors, setFieldErrors] = useState({});
  const [alert, setAlert] = useState(null);

  useEffect(() => {
    document.title = "Đăng ký | G16-Mart";
  }, []);

  const pwStrength = useMemo(() => evaluatePassword(password, account), [password, account]);

  function clearError(key) {
    if (fieldErrors[key]) {
      setFieldErrors((prev) => ({ ...prev, [key]: "" }));
    }
  }

  function validate() {
    const errors = {};
    const trimmedAccount = account.trim();
    const trimmedName = fullName.trim();
    const trimmedYear = String(birthYear).trim();
    const trimmedPhone = phone.trim();
    const trimmedAddress = address.trim();

    if (!trimmedAccount) {
      errors.account = "Vui lòng nhập tên tài khoản.";
    } else if (trimmedAccount.length < 3) {
      errors.account = "Tên tài khoản phải có ít nhất 3 ký tự.";
    } else if (!ACCOUNT_RE.test(trimmedAccount)) {
      errors.account = "Tên tài khoản chỉ gồm chữ không dấu, số và các ký tự . _ - @ (không có khoảng trắng).";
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

    if (!trimmedName) {
      errors.fullName = "Vui lòng nhập họ và tên.";
    } else if (!NAME_RE.test(trimmedName)) {
      errors.fullName = "Họ và tên chỉ gồm chữ cái và khoảng trắng.";
    }

    const yearNum = Number.parseInt(trimmedYear, 10);
    if (!trimmedYear) {
      errors.birthYear = "Vui lòng nhập năm sinh.";
    } else if (!/^\d{4}$/.test(trimmedYear) || yearNum < 1900 || yearNum > maxBirthYear) {
      errors.birthYear = `Năm sinh phải từ 1900 đến ${maxBirthYear} (đủ 13 tuổi).`;
    }

    if (!gender) {
      errors.gender = "Vui lòng chọn giới tính.";
    }

    if (!trimmedPhone) {
      errors.phone = "Vui lòng nhập số điện thoại.";
    } else if (!isValidVnPhone(trimmedPhone)) {
      errors.phone = "Số điện thoại không hợp lệ (VD: 0912345678).";
    }

    if (!trimmedAddress) {
      errors.address = "Vui lòng nhập địa chỉ.";
    } else if (!ADDRESS_RE.test(trimmedAddress)) {
      errors.address = "Địa chỉ chứa ký tự không hợp lệ.";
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

    const normalizedAccount = account.trim();
    setSubmitting(true);
    try {
      await authApi.register(normalizedAccount, password);

      try {
        await authApi.login(normalizedAccount, password, false);
      } catch (loginErr) {
        if (loginErr?.status === 401) {
          setFieldErrors((prev) => ({
            ...prev,
            account: "Tên tài khoản này đã được sử dụng. Vui lòng chọn tên khác.",
          }));
          setAlert({
            type: "error",
            message: "Tên tài khoản đã tồn tại trên hệ thống. Vui lòng chọn tên tài khoản khác hoặc chuyển sang Đăng nhập.",
            details: [],
          });
          return;
        }
        throw loginErr;
      }

      try {
        await userApi.updateProfile({
          fullName: fullName.trim(),
          phone: normalizeVnPhone(phone),
          birthYear: Number.parseInt(String(birthYear).trim(), 10),
          gender,
          address: address.trim(),
        });
      } catch (profileErr) {
        if (profileErr?.code === "NETWORK_ERROR" || profileErr?.status >= 500) {
          navigate("/account", {
            replace: true,
            state: {
              message:
                "Tài khoản đã được tạo! Hãy kiểm tra User Service (:8082) đã chạy chưa rồi lưu lại hồ sơ cá nhân.",
            },
          });
          return;
        }
        throw profileErr;
      }

      navigate("/products", { replace: true });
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
                <h2>Tạo tài khoản, mua sắm ngay.</h2>
                <p>
                  Đăng ký nhanh một chạm bằng Google (Gmail) hoặc tự tạo tài khoản với tên bất kỳ cùng đầy đủ thông tin cá nhân để đặt hàng ngay lập tức.
                </p>
              </div>
              <ul className="perk-list">
                <li>
                  <span className="ic">⚡</span>
                  <span>
                    <strong>Đăng ký xong mua hàng luôn</strong>
                    <span className="sub">Tự động đăng nhập và điền sẵn thông tin nhận hàng</span>
                  </span>
                </li>
                <li>
                  <span className="ic">✉️</span>
                  <span>
                    <strong>Hỗ trợ cả Gmail &amp; Tên tài khoản riêng</strong>
                    <span className="sub">Xác thực Google nhanh hoặc tự đặt tên đăng nhập tuỳ ý</span>
                  </span>
                </li>
                <li>
                  <span className="ic">🛡</span>
                  <span>
                    <strong>Bảo vệ thông tin cá nhân</strong>
                    <span className="sub">Mật khẩu băm Argon2id, số điện thoại mã hoá AES-256-GCM</span>
                  </span>
                </li>
              </ul>
            </aside>

            <div className="auth-main">
              <div className="crumbs">
                <Link to="/products">Trang chủ</Link> <span className="sep">›</span>{" "}
                <span>Đăng ký</span>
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

              <GoogleSignInButton
                label="Đăng ký nhanh bằng Google (Gmail)"
                disabled={submitting}
                onSuccess={() => navigate("/products", { replace: true })}
                onError={(msg) => setAlert({ type: "info", message: msg, details: [] })}
              />

              <div className="auth-divider">
                <span>hoặc tự tạo tài khoản mới</span>
              </div>

              <form id="register-form" noValidate onSubmit={handleSubmit}>
                <div className={`field${fieldErrors.account ? " has-error" : ""}`}>
                  <label htmlFor="reg-account">Tên tài khoản *</label>
                  <input
                    id="reg-account"
                    name="account"
                    type="text"
                    autoComplete="username"
                    maxLength={254}
                    required
                    value={account}
                    onChange={(e) => {
                      setAccount(e.target.value);
                      clearError("account");
                    }}
                    placeholder="Tên bất kỳ (VD: nguyenvana, danh_162...)"
                  />
                  {fieldErrors.account && <span className="error">{fieldErrors.account}</span>}
                </div>

                <div className="field-row">
                  <div className={`field${fieldErrors.password ? " has-error" : ""}`}>
                    <label htmlFor="reg-password">Mật khẩu *</label>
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
                          clearError("password");
                        }}
                        placeholder="Tối thiểu 8 ký tự"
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
                  </div>

                  <div className={`field${fieldErrors.confirm ? " has-error" : ""}`}>
                    <label htmlFor="reg-confirm">Nhập lại mật khẩu *</label>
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
                          clearError("confirm");
                        }}
                        placeholder="Nhập khớp mật khẩu"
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
                  </div>
                </div>

                <div className={`field${fieldErrors.password || fieldErrors.confirm ? " has-error" : ""}`} style={{ marginTop: "-8px" }}>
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
                  {fieldErrors.confirm && <span className="error">{fieldErrors.confirm}</span>}
                </div>

                <div className={`field${fieldErrors.fullName ? " has-error" : ""}`}>
                  <label htmlFor="reg-fullname">Họ và tên *</label>
                  <input
                    id="reg-fullname"
                    name="fullName"
                    type="text"
                    autoComplete="name"
                    maxLength={100}
                    required
                    value={fullName}
                    onChange={(e) => {
                      setFullName(e.target.value);
                      clearError("fullName");
                    }}
                    placeholder="Nguyễn Văn A"
                  />
                  {fieldErrors.fullName && <span className="error">{fieldErrors.fullName}</span>}
                </div>

                <div className="field-row">
                  <div className={`field${fieldErrors.birthYear ? " has-error" : ""}`}>
                    <label htmlFor="reg-birthyear">Năm sinh *</label>
                    <input
                      id="reg-birthyear"
                      name="birthYear"
                      type="number"
                      inputMode="numeric"
                      min={1900}
                      max={maxBirthYear}
                      required
                      value={birthYear}
                      onChange={(e) => {
                        setBirthYear(e.target.value);
                        clearError("birthYear");
                      }}
                      placeholder="VD: 2004"
                    />
                    {fieldErrors.birthYear && <span className="error">{fieldErrors.birthYear}</span>}
                  </div>

                  <div className={`field${fieldErrors.gender ? " has-error" : ""}`}>
                    <label htmlFor="reg-gender">Giới tính *</label>
                    <select
                      id="reg-gender"
                      name="gender"
                      required
                      value={gender}
                      onChange={(e) => {
                        setGender(e.target.value);
                        clearError("gender");
                      }}
                    >
                      <option value="">— Chọn giới tính —</option>
                      <option value="MALE">Nam</option>
                      <option value="FEMALE">Nữ</option>
                      <option value="OTHER">Khác</option>
                    </select>
                    {fieldErrors.gender && <span className="error">{fieldErrors.gender}</span>}
                  </div>
                </div>

                <div className={`field${fieldErrors.phone ? " has-error" : ""}`}>
                  <label htmlFor="reg-phone">Số điện thoại *</label>
                  <input
                    id="reg-phone"
                    name="phone"
                    type="tel"
                    inputMode="tel"
                    autoComplete="tel"
                    maxLength={16}
                    required
                    value={phone}
                    onChange={(e) => {
                      setPhone(e.target.value);
                      clearError("phone");
                    }}
                    placeholder="0912345678"
                  />
                  {fieldErrors.phone && <span className="error">{fieldErrors.phone}</span>}
                </div>

                <div className={`field${fieldErrors.address ? " has-error" : ""}`}>
                  <label htmlFor="reg-address">Địa chỉ *</label>
                  <input
                    id="reg-address"
                    name="address"
                    type="text"
                    autoComplete="street-address"
                    maxLength={255}
                    required
                    value={address}
                    onChange={(e) => {
                      setAddress(e.target.value);
                      clearError("address");
                    }}
                    placeholder="Số nhà, đường, phường/xã, quận/huyện, tỉnh/thành phố"
                  />
                  {fieldErrors.address && <span className="error">{fieldErrors.address}</span>}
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
                        clearError("terms");
                      }}
                    />{" "}
                    <span>
                      Tôi đồng ý với <strong>Điều khoản sử dụng</strong> và{" "}
                      <strong>Chính sách quyền riêng tư</strong> của G16-Mart. *
                    </span>
                  </label>
                  {fieldErrors.terms && <span className="error">{fieldErrors.terms}</span>}
                </div>

                <button
                  className="btn btn--indigo btn--block btn--submit"
                  type="submit"
                  disabled={submitting}
                >
                  {submitting ? "Đang tạo tài khoản…" : "Tạo tài khoản & Mua sắm ngay →"}
                </button>
              </form>

              <p className="secure-note">
                Tất cả các trường có dấu (*) là thông tin bắt buộc.
              </p>
            </div>
          </div>
        </div>
      </section>
    </G16MartShell>
  );
}
