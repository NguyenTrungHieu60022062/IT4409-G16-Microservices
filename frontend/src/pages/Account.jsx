import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import G16MartShell from "../components/G16MartShell.jsx";
import { authApi, describeUserAgent, evaluatePassword, userApi } from "../api/authClient.js";

const EMPTY_ADDRESS = {
  receiver: "",
  phone: "",
  line1: "",
  ward: "",
  district: "",
  province: "",
  isDefault: false,
};

function normalizeVnPhone(raw) {
  const cleaned = (raw || "").trim().replace(/[\s.\-()]/g, "");
  if (!cleaned) return "";
  if (cleaned.startsWith("+84")) return "0" + cleaned.slice(3);
  if (cleaned.startsWith("84") && cleaned.length === 11) return "0" + cleaned.slice(2);
  return cleaned;
}

function isValidVnPhone(raw) {
  const normalized = normalizeVnPhone(raw);
  return /^0[35789][0-9]{8}$/.test(normalized);
}

function formatDateTime(iso) {
  if (!iso) return "—";
  try {
    return new Intl.DateTimeFormat("vi-VN", {
      dateStyle: "short",
      timeStyle: "short",
    }).format(new Date(iso));
  } catch {
    return iso;
  }
}

function AlertBox({ alert, id }) {
  if (!alert) return null;
  return (
    <div id={id} className={`alert alert--${alert.type}`} role="alert">
      <div>{alert.message}</div>
      {alert.details?.length > 0 && (
        <ul className="alert-details">
          {alert.details.map((d, idx) => (
            <li key={idx}>{d}</li>
          ))}
        </ul>
      )}
    </div>
  );
}

export default function Account() {
  const navigate = useNavigate();
  const dialogRef = useRef(null);

  const [loading, setLoading] = useState(true);
  const [pageError, setPageError] = useState(null);
  const [activeTab, setActiveTab] = useState("profile");

  // Dữ liệu tài khoản & hồ sơ
  const [me, setMe] = useState(null);
  const [savedProfile, setSavedProfile] = useState({ fullName: "", phone: "", dob: "" });
  const [profileForm, setProfileForm] = useState({ fullName: "", phone: "", dob: "" });
  const [profileAlert, setProfileAlert] = useState(null);
  const [savingProfile, setSavingProfile] = useState(false);

  // Sổ địa chỉ
  const [addresses, setAddresses] = useState([]);
  const [addressAlert, setAddressAlert] = useState(null);
  const [editingAddressId, setEditingAddressId] = useState(null);
  const [addressForm, setAddressForm] = useState(EMPTY_ADDRESS);
  const [dialogAlert, setDialogAlert] = useState(null);
  const [savingAddress, setSavingAddress] = useState(false);
  const [busyAddressId, setBusyAddressId] = useState(null);

  // Bảo mật & phiên đăng nhập
  const [sessions, setSessions] = useState([]);
  const [securityAlert, setSecurityAlert] = useState(null);
  const [pwForm, setPwForm] = useState({
    currentPassword: "",
    newPassword: "",
    confirmPassword: "",
  });
  const [showPw, setShowPw] = useState({ current: false, next: false, confirm: false });
  const [changingPassword, setChangingPassword] = useState(false);
  const [revokingSessionId, setRevokingSessionId] = useState(null);

  useEffect(() => {
    document.title = "Tài khoản | G16-Mart";
  }, []);

  const loadAccountData = useCallback(async () => {
    setLoading(true);
    setPageError(null);
    try {
      const accountMe = await authApi.me();
      setMe(accountMe);

      const [profileRes, addressesRes, sessionsRes] = await Promise.allSettled([
        userApi.getProfile(),
        userApi.listAddresses(),
        authApi.sessions(),
      ]);

      if (profileRes.status === "fulfilled" && profileRes.value) {
        const nextProfile = {
          fullName: profileRes.value.fullName || "",
          phone: profileRes.value.phone || "",
          dob: profileRes.value.dob || "",
        };
        setSavedProfile(nextProfile);
        setProfileForm(nextProfile);
      } else if (profileRes.status === "rejected") {
        setProfileAlert({
          type: "error",
          message:
            profileRes.reason?.message ||
            "Không tải được hồ sơ cá nhân từ User Service (:8082).",
        });
      }

      if (addressesRes.status === "fulfilled" && Array.isArray(addressesRes.value)) {
        setAddresses(addressesRes.value);
      } else if (addressesRes.status === "rejected") {
        setAddressAlert({
          type: "error",
          message:
            addressesRes.reason?.message ||
            "Không tải được sổ địa chỉ từ User Service (:8082).",
        });
      }

      if (sessionsRes.status === "fulfilled" && Array.isArray(sessionsRes.value)) {
        setSessions(sessionsRes.value);
      }
    } catch (err) {
      if (err?.status === 401) {
        navigate("/login?next=/account", {
          replace: true,
          state: {
            message: "Vui lòng đăng nhập để truy cập trang tài khoản.",
            alertType: "info",
          },
        });
        return;
      }
      setPageError(
        err?.message || "Không thể tải thông tin tài khoản. Vui lòng kiểm tra kết nối tới Backend."
      );
    } finally {
      setLoading(false);
    }
  }, [navigate]);

  useEffect(() => {
    loadAccountData();
  }, [loadAccountData]);

  const avatarInitial = useMemo(() => {
    const source = (savedProfile.fullName || me?.email || "?").trim();
    return source ? source[0].toUpperCase() : "?";
  }, [savedProfile.fullName, me?.email]);

  const newPwStrength = useMemo(
    () => evaluatePassword(pwForm.newPassword, me?.email || ""),
    [pwForm.newPassword, me?.email]
  );

  // ---------------------------------------------------------------- Hồ sơ cá nhân

  function handleProfileReset() {
    setProfileForm(savedProfile);
    setProfileAlert(null);
  }

  async function handleProfileSubmit(e) {
    e.preventDefault();
    setProfileAlert(null);

    if (profileForm.phone.trim() && !isValidVnPhone(profileForm.phone)) {
      setProfileAlert({
        type: "error",
        message: "Số điện thoại không hợp lệ (ví dụ: 0912345678 hoặc +84 912 345 678).",
      });
      return;
    }

    setSavingProfile(true);
    try {
      const updated = await userApi.updateProfile(profileForm);
      const next = {
        fullName: updated?.fullName || "",
        phone: updated?.phone || "",
        dob: updated?.dob || "",
      };
      setSavedProfile(next);
      setProfileForm(next);
      setProfileAlert({
        type: "success",
        message: "Đã lưu thông tin hồ sơ cá nhân.",
      });
    } catch (err) {
      setProfileAlert({
        type: "error",
        message: err?.message || "Không thể cập nhật hồ sơ.",
        details: err?.details,
      });
    } finally {
      setSavingProfile(false);
    }
  }

  // ---------------------------------------------------------------- Sổ địa chỉ

  function openAddAddressModal() {
    setEditingAddressId(null);
    setAddressForm({
      ...EMPTY_ADDRESS,
      receiver: savedProfile.fullName || "",
      phone: savedProfile.phone || "",
      isDefault: addresses.length === 0,
    });
    setDialogAlert(null);
    dialogRef.current?.showModal();
  }

  function openEditAddressModal(addr) {
    setEditingAddressId(addr.id);
    setAddressForm({
      receiver: addr.receiver || "",
      phone: addr.phone || "",
      line1: addr.line1 || "",
      ward: addr.ward || "",
      district: addr.district || "",
      province: addr.province || "",
      isDefault: Boolean(addr.isDefault),
    });
    setDialogAlert(null);
    dialogRef.current?.showModal();
  }

  function closeAddressModal() {
    dialogRef.current?.close();
  }

  async function handleAddressSubmit(e) {
    e.preventDefault();
    setDialogAlert(null);

    if (
      !addressForm.receiver.trim() ||
      !addressForm.phone.trim() ||
      !addressForm.line1.trim() ||
      !addressForm.ward.trim() ||
      !addressForm.district.trim() ||
      !addressForm.province.trim()
    ) {
      setDialogAlert({
        type: "error",
        message: "Vui lòng điền đầy đủ thông tin người nhận và địa chỉ giao hàng.",
      });
      return;
    }

    if (!isValidVnPhone(addressForm.phone)) {
      setDialogAlert({
        type: "error",
        message: "Số điện thoại người nhận không hợp lệ (VD: 0912345678).",
      });
      return;
    }

    setSavingAddress(true);
    try {
      const payload = {
        receiver: addressForm.receiver.trim(),
        phone: addressForm.phone.trim(),
        line1: addressForm.line1.trim(),
        ward: addressForm.ward.trim(),
        district: addressForm.district.trim(),
        province: addressForm.province.trim(),
        isDefault: Boolean(addressForm.isDefault),
      };

      if (editingAddressId) {
        await userApi.updateAddress(editingAddressId, payload);
      } else {
        await userApi.createAddress(payload);
      }

      const nextList = await userApi.listAddresses();
      setAddresses(nextList);
      closeAddressModal();
      setAddressAlert({
        type: "success",
        message: editingAddressId ? "Đã cập nhật địa chỉ giao hàng." : "Đã thêm địa chỉ giao hàng mới.",
      });
    } catch (err) {
      setDialogAlert({
        type: "error",
        message: err?.message || "Không lưu được địa chỉ.",
        details: err?.details,
      });
    } finally {
      setSavingAddress(false);
    }
  }

  async function handleSetDefaultAddress(id) {
    setAddressAlert(null);
    setBusyAddressId(id);
    try {
      await userApi.setDefaultAddress(id);
      const nextList = await userApi.listAddresses();
      setAddresses(nextList);
      setAddressAlert({ type: "success", message: "Đã đặt làm địa chỉ giao hàng mặc định." });
    } catch (err) {
      setAddressAlert({
        type: "error",
        message: err?.message || "Không thể đổi địa chỉ mặc định.",
      });
    } finally {
      setBusyAddressId(null);
    }
  }

  async function handleDeleteAddress(addr) {
    if (!window.confirm(`Bạn có chắc muốn xóa địa chỉ của "${addr.receiver}"?`)) return;
    setAddressAlert(null);
    setBusyAddressId(addr.id);
    try {
      await userApi.deleteAddress(addr.id);
      const nextList = await userApi.listAddresses();
      setAddresses(nextList);
      setAddressAlert({ type: "success", message: "Đã xóa địa chỉ khỏi sổ địa chỉ." });
    } catch (err) {
      setAddressAlert({
        type: "error",
        message: err?.message || "Không thể xóa địa chỉ.",
      });
    } finally {
      setBusyAddressId(null);
    }
  }

  // ---------------------------------------------------------------- Bảo mật & phiên

  async function handlePasswordChange(e) {
    e.preventDefault();
    setSecurityAlert(null);

    if (!pwForm.currentPassword) {
      setSecurityAlert({ type: "error", message: "Vui lòng nhập mật khẩu hiện tại." });
      return;
    }
    if (!newPwStrength.valid) {
      setSecurityAlert({
        type: "error",
        message: newPwStrength.label || "Mật khẩu mới chưa đạt yêu cầu bảo mật.",
      });
      return;
    }
    if (pwForm.newPassword === pwForm.currentPassword) {
      setSecurityAlert({
        type: "error",
        message: "Mật khẩu mới phải khác mật khẩu hiện tại.",
      });
      return;
    }
    if (pwForm.confirmPassword !== pwForm.newPassword) {
      setSecurityAlert({
        type: "error",
        message: "Mật khẩu mới nhập lại không khớp.",
      });
      return;
    }

    setChangingPassword(true);
    try {
      await authApi.changePassword(pwForm.currentPassword, pwForm.newPassword);
      navigate("/login", {
        replace: true,
        state: {
          email: me?.email || "",
          message:
            "Đổi mật khẩu thành công. Mọi phiên đăng nhập cũ đã được thu hồi, vui lòng đăng nhập lại.",
          alertType: "success",
        },
      });
    } catch (err) {
      setSecurityAlert({
        type: "error",
        message: err?.message || "Không thể đổi mật khẩu.",
        details: err?.details,
      });
    } finally {
      setChangingPassword(false);
    }
  }

  async function handleRevokeSession(session) {
    setSecurityAlert(null);
    setRevokingSessionId(session.id);
    try {
      await authApi.revokeSession(session.id);
      if (session.current) {
        await authApi.logout();
        navigate("/login", {
          replace: true,
          state: {
            email: me?.email || "",
            message: "Đã đăng xuất khỏi phiên hiện tại.",
            alertType: "info",
          },
        });
        return;
      }
      const nextSessions = await authApi.sessions();
      setSessions(nextSessions);
      setSecurityAlert({
        type: "success",
        message: "Đã thu hồi phiên đăng nhập trên thiết bị đã chọn.",
      });
    } catch (err) {
      setSecurityAlert({
        type: "error",
        message: err?.message || "Không thể thu hồi phiên đăng nhập.",
      });
    } finally {
      setRevokingSessionId(null);
    }
  }

  async function handleLogout() {
    await authApi.logout();
    navigate("/login", {
      replace: true,
      state: {
        email: me?.email || "",
        message: "Bạn đã đăng xuất thành công.",
        alertType: "info",
      },
    });
  }

  async function handleLogoutAll() {
    if (!window.confirm("Bạn muốn đăng xuất khỏi tất cả các thiết bị đang mở?")) return;
    setSecurityAlert(null);
    try {
      await authApi.logoutAll();
      navigate("/login", {
        replace: true,
        state: {
          email: me?.email || "",
          message: "Đã thu hồi toàn bộ phiên đăng nhập trên mọi thiết bị.",
          alertType: "success",
        },
      });
    } catch (err) {
      setSecurityAlert({
        type: "error",
        message: err?.message || "Không thể đăng xuất tất cả thiết bị.",
      });
    }
  }

  const editingCurrentDefault = Boolean(
    editingAddressId && addresses.find((a) => a.id === editingAddressId)?.isDefault
  );
  const lockDefaultCheckbox = addresses.length === 0 || editingCurrentDefault;

  return (
    <G16MartShell currentAccountPage>
      <section className="page-head">
        <div className="container">
          <div className="crumbs">
            <Link to="/products">Trang chủ</Link> <span className="sep">›</span>{" "}
            <span>Tài khoản của tôi</span>
          </div>
          <h1>Tài khoản của tôi</h1>
          <p>Quản lý thông tin cá nhân, địa chỉ giao hàng và cài đặt bảo mật.</p>
        </div>
      </section>

      <div className="container">
        {pageError && (
          <div id="page-alert" className="alert alert--error" role="alert" style={{ marginBottom: "32px" }}>
            <div style={{ marginBottom: "12px" }}>{pageError}</div>
            <div style={{ display: "flex", gap: "12px", flexWrap: "wrap" }}>
              <button type="button" className="btn btn--indigo" onClick={loadAccountData}>
                Thử tải lại
              </button>
              <Link to="/login" className="btn btn--ghost">
                Đi tới trang Đăng nhập
              </Link>
            </div>
          </div>
        )}

        {loading && (
          <p id="page-loading" className="loading">
            Đang tải thông tin tài khoản…
          </p>
        )}

        {!loading && me && (
          <div id="account-app" className="account-layout">
            {/* Sidebar */}
            <aside className="account-nav" aria-label="Menu tài khoản">
              <div className="account-user">
                <div className="avatar" id="avatar" aria-hidden="true">
                  {avatarInitial}
                </div>
                <div>
                  <div className="name" id="side-name">
                    {savedProfile.fullName || "Thành viên G16-Mart"}
                  </div>
                  <div className="email" id="side-email">
                    {me.email}
                  </div>
                  <span className="role-badge">
                    {me.role === "ADMIN" ? "ADMIN" : "CUSTOMER"}
                  </span>
                </div>
              </div>

              <div className="account-tabs" role="tablist" aria-orientation="vertical">
                <button
                  type="button"
                  role="tab"
                  id="tab-profile"
                  aria-selected={activeTab === "profile"}
                  aria-controls="panel-profile"
                  onClick={() => setActiveTab("profile")}
                >
                  <span className="ic">👤</span>Hồ sơ cá nhân
                </button>
                <button
                  type="button"
                  role="tab"
                  id="tab-addresses"
                  aria-selected={activeTab === "addresses"}
                  aria-controls="panel-addresses"
                  onClick={() => setActiveTab("addresses")}
                >
                  <span className="ic">📍</span>Sổ địa chỉ ({addresses.length}/10)
                </button>
                <button
                  type="button"
                  role="tab"
                  id="tab-security"
                  aria-selected={activeTab === "security"}
                  aria-controls="panel-security"
                  onClick={() => setActiveTab("security")}
                >
                  <span className="ic">🔒</span>Bảo mật
                </button>
              </div>

              <button type="button" className="logout" id="logout" onClick={handleLogout}>
                <span className="ic">⎋</span>Đăng xuất
              </button>
            </aside>

            <div>
              {/* Tab 1: Hồ sơ cá nhân */}
              <section
                className="panel"
                id="panel-profile"
                role="tabpanel"
                aria-labelledby="tab-profile"
                hidden={activeTab !== "profile"}
              >
                <div className="panel-head">
                  <div>
                    <h2>Hồ sơ cá nhân</h2>
                    <p>Thông tin này dùng để liên hệ và tự điền khi bạn đặt hàng.</p>
                  </div>
                </div>

                <AlertBox id="profile-alert" alert={profileAlert} />

                <form id="profile-form" noValidate onSubmit={handleProfileSubmit}>
                  <div className="field">
                    <label htmlFor="pf-email">Email đăng nhập</label>
                    <input id="pf-email" name="email" type="email" value={me.email} readOnly />
                    <span className="hint">
                      Email dùng để đăng nhập và không thể thay đổi tại đây.
                    </span>
                  </div>

                  <div className="field">
                    <label htmlFor="pf-name">Họ và tên</label>
                    <input
                      id="pf-name"
                      name="fullName"
                      type="text"
                      autoComplete="name"
                      maxLength={100}
                      value={profileForm.fullName}
                      onChange={(e) =>
                        setProfileForm((prev) => ({ ...prev, fullName: e.target.value }))
                      }
                      placeholder="Nguyễn Văn A"
                    />
                  </div>

                  <div className="field-row">
                    <div className="field">
                      <label htmlFor="pf-phone">Số điện thoại</label>
                      <input
                        id="pf-phone"
                        name="phone"
                        type="tel"
                        inputMode="tel"
                        autoComplete="tel"
                        maxLength={16}
                        value={profileForm.phone}
                        onChange={(e) =>
                          setProfileForm((prev) => ({ ...prev, phone: e.target.value }))
                        }
                        placeholder="0912345678"
                      />
                      <span className="hint">Được mã hóa AES-256-GCM khi lưu trữ.</span>
                    </div>

                    <div className="field">
                      <label htmlFor="pf-dob">Ngày sinh</label>
                      <input
                        id="pf-dob"
                        name="dob"
                        type="date"
                        min="1900-01-01"
                        autoComplete="bday"
                        value={profileForm.dob}
                        onChange={(e) =>
                          setProfileForm((prev) => ({ ...prev, dob: e.target.value }))
                        }
                      />
                    </div>
                  </div>

                  <div className="form-actions">
                    <button
                      type="button"
                      className="btn btn--ghost"
                      id="profile-reset"
                      onClick={handleProfileReset}
                      disabled={savingProfile}
                    >
                      Hủy thay đổi
                    </button>
                    <button type="submit" className="btn btn--indigo" disabled={savingProfile}>
                      {savingProfile ? "Đang lưu…" : "Lưu thay đổi"}
                    </button>
                  </div>
                </form>
              </section>

              {/* Tab 2: Sổ địa chỉ */}
              <section
                className="panel"
                id="panel-addresses"
                role="tabpanel"
                aria-labelledby="tab-addresses"
                hidden={activeTab !== "addresses"}
              >
                <div className="panel-head">
                  <div>
                    <h2>Sổ địa chỉ</h2>
                    <p id="address-count">{addresses.length}/10 địa chỉ đã lưu</p>
                  </div>
                  <button
                    type="button"
                    className="btn btn--indigo"
                    id="add-address"
                    onClick={openAddAddressModal}
                    disabled={addresses.length >= 10}
                  >
                    + Thêm địa chỉ
                  </button>
                </div>

                <AlertBox id="address-alert" alert={addressAlert} />

                <div className="address-grid" id="address-grid">
                  {addresses.length === 0 ? (
                    <div className="empty-state">
                      <div className="big">📍</div>
                      <p>Bạn chưa lưu địa chỉ giao hàng nào.</p>
                      <p>Thêm sẵn địa chỉ để thanh toán đơn hàng chỉ với một cú nhấp.</p>
                    </div>
                  ) : (
                    addresses.map((addr) => (
                      <article
                        key={addr.id}
                        className={`address-card${addr.isDefault ? " is-default" : ""}`}
                      >
                        {addr.isDefault && <span className="tag">MẶC ĐỊNH</span>}
                        <div className="who">{addr.receiver}</div>
                        <div className="phone">{addr.phone}</div>
                        <div className="addr">
                          <div>{addr.line1}</div>
                          <div>
                            {addr.ward}, {addr.district}, {addr.province}
                          </div>
                        </div>
                        <div className="actions">
                          <button
                            type="button"
                            className="btn btn--ghost"
                            onClick={() => openEditAddressModal(addr)}
                            disabled={busyAddressId === addr.id}
                          >
                            Sửa
                          </button>
                          {!addr.isDefault && (
                            <button
                              type="button"
                              className="btn btn--ghost"
                              onClick={() => handleSetDefaultAddress(addr.id)}
                              disabled={busyAddressId === addr.id}
                            >
                              Đặt mặc định
                            </button>
                          )}
                          <button
                            type="button"
                            className="btn btn--danger-ghost"
                            onClick={() => handleDeleteAddress(addr)}
                            disabled={busyAddressId === addr.id}
                          >
                            Xóa
                          </button>
                        </div>
                      </article>
                    ))
                  )}
                </div>
              </section>

              {/* Tab 3: Bảo mật */}
              <section
                className="panel"
                id="panel-security"
                role="tabpanel"
                aria-labelledby="tab-security"
                hidden={activeTab !== "security"}
              >
                <div className="panel-head">
                  <div>
                    <h2>Bảo mật</h2>
                    <p>
                      Đổi mật khẩu định kỳ hoặc khi nghi ngờ bị lộ. Sau khi đổi, mọi thiết bị sẽ cần đăng nhập lại.
                    </p>
                  </div>
                </div>

                <AlertBox id="security-alert" alert={securityAlert} />

                <h3 className="section-title">Đổi mật khẩu</h3>
                <form id="password-form" noValidate onSubmit={handlePasswordChange}>
                  <input type="email" name="username" autoComplete="username" value={me.email} readOnly hidden />

                  <div className="field">
                    <label htmlFor="sec-current">Mật khẩu hiện tại</label>
                    <div className="pw-wrap">
                      <input
                        id="sec-current"
                        name="currentPassword"
                        type={showPw.current ? "text" : "password"}
                        autoComplete="current-password"
                        maxLength={128}
                        required
                        value={pwForm.currentPassword}
                        onChange={(e) =>
                          setPwForm((prev) => ({ ...prev, currentPassword: e.target.value }))
                        }
                      />
                      <button
                        type="button"
                        className="pw-toggle"
                        aria-label={showPw.current ? "Ẩn mật khẩu" : "Hiện mật khẩu"}
                        aria-pressed={showPw.current}
                        onClick={() => setShowPw((prev) => ({ ...prev, current: !prev.current }))}
                      >
                        {showPw.current ? "ẨN" : "HIỆN"}
                      </button>
                    </div>
                  </div>

                  <div className="field-row">
                    <div className="field">
                      <label htmlFor="sec-new">Mật khẩu mới</label>
                      <div className="pw-wrap">
                        <input
                          id="sec-new"
                          name="newPassword"
                          type={showPw.next ? "text" : "password"}
                          autoComplete="new-password"
                          minLength={8}
                          maxLength={128}
                          required
                          value={pwForm.newPassword}
                          onChange={(e) =>
                            setPwForm((prev) => ({ ...prev, newPassword: e.target.value }))
                          }
                        />
                        <button
                          type="button"
                          className="pw-toggle"
                          aria-label={showPw.next ? "Ẩn mật khẩu" : "Hiện mật khẩu"}
                          aria-pressed={showPw.next}
                          onClick={() => setShowPw((prev) => ({ ...prev, next: !prev.next }))}
                        >
                          {showPw.next ? "ẨN" : "HIỆN"}
                        </button>
                      </div>
                      <div className="meter" id="np-meter" data-score={newPwStrength.score} aria-hidden="true">
                        <span></span>
                        <span></span>
                        <span></span>
                        <span></span>
                      </div>
                      <span className="hint" id="np-hint" aria-live="polite">
                        {newPwStrength.label}
                      </span>
                    </div>

                    <div className="field">
                      <label htmlFor="sec-confirm">Nhập lại mật khẩu mới</label>
                      <div className="pw-wrap">
                        <input
                          id="sec-confirm"
                          name="confirmPassword"
                          type={showPw.confirm ? "text" : "password"}
                          autoComplete="new-password"
                          maxLength={128}
                          required
                          value={pwForm.confirmPassword}
                          onChange={(e) =>
                            setPwForm((prev) => ({ ...prev, confirmPassword: e.target.value }))
                          }
                        />
                        <button
                          type="button"
                          className="pw-toggle"
                          aria-label={showPw.confirm ? "Ẩn mật khẩu" : "Hiện mật khẩu"}
                          aria-pressed={showPw.confirm}
                          onClick={() => setShowPw((prev) => ({ ...prev, confirm: !prev.confirm }))}
                        >
                          {showPw.confirm ? "ẨN" : "HIỆN"}
                        </button>
                      </div>
                    </div>
                  </div>

                  <div className="form-actions">
                    <button type="submit" className="btn btn--indigo" disabled={changingPassword}>
                      {changingPassword ? "Đang cập nhật…" : "Cập nhật mật khẩu"}
                    </button>
                  </div>
                </form>

                {/* Danh sách phiên đăng nhập đang hoạt động */}
                <div className="security-list">
                  <div>
                    <h3 className="section-title" style={{ marginBottom: "6px" }}>
                      Phiên đăng nhập đang hoạt động ({sessions.length})
                    </h3>
                    <p style={{ fontSize: "var(--text-sm)", color: "var(--fg-soft)" }}>
                      Kiểm tra các trình duyệt/thiết bị đang giữ phiên đăng nhập và thu hồi từ xa nếu thấy thiết bị lạ.
                    </p>
                    <div className="session-list">
                      {sessions.map((s) => (
                        <div
                          key={s.id}
                          className={`session-card${s.current ? " is-current" : ""}`}
                        >
                          <div>
                            <div className="session-title">
                              <span>{describeUserAgent(s.userAgent)}</span>
                              {s.current && <span className="session-tag">THIẾT BỊ NÀY</span>}
                            </div>
                            <div className="session-meta">
                              IP: {s.ip || "—"} · {s.rememberMe ? "Ghi nhớ 30 ngày" : "Phiên 24 giờ"}
                              <br />
                              Đăng nhập: {formatDateTime(s.startedAt)} · Hết hạn: {formatDateTime(s.expiresAt)}
                            </div>
                          </div>
                          <button
                            type="button"
                            className="btn btn--danger-ghost"
                            disabled={revokingSessionId === s.id}
                            onClick={() => handleRevokeSession(s)}
                          >
                            {s.current ? "Đăng xuất phiên này" : "Thu hồi"}
                          </button>
                        </div>
                      ))}
                    </div>
                  </div>

                  <div className="security-item">
                    <div>
                      <h3>Đăng xuất khỏi tất cả thiết bị</h3>
                      <p>
                        Thu hồi mọi phiên đăng nhập (máy tính, điện thoại…). Dùng khi bạn nghi ngờ tài khoản bị người khác sử dụng.
                      </p>
                    </div>
                    <button
                      type="button"
                      className="btn btn--danger-ghost"
                      id="logout-all"
                      onClick={handleLogoutAll}
                    >
                      Đăng xuất tất cả
                    </button>
                  </div>
                </div>
              </section>
            </div>
          </div>
        )}
      </div>

      {/* Hộp thoại thêm / sửa địa chỉ */}
      <dialog className="modal" id="address-dialog" ref={dialogRef} aria-labelledby="address-dialog-title">
        <form id="address-form" noValidate onSubmit={handleAddressSubmit}>
          <h2 id="address-dialog-title">
            {editingAddressId ? "Chỉnh sửa địa chỉ" : "Thêm địa chỉ mới"}
          </h2>

          <AlertBox id="dialog-alert" alert={dialogAlert} />

          <div className="field-row">
            <div className="field">
              <label htmlFor="ad-receiver">Người nhận</label>
              <input
                id="ad-receiver"
                name="receiver"
                type="text"
                autoComplete="shipping name"
                maxLength={100}
                required
                value={addressForm.receiver}
                onChange={(e) =>
                  setAddressForm((prev) => ({ ...prev, receiver: e.target.value }))
                }
              />
            </div>
            <div className="field">
              <label htmlFor="ad-phone">Số điện thoại</label>
              <input
                id="ad-phone"
                name="phone"
                type="tel"
                inputMode="tel"
                autoComplete="shipping tel"
                maxLength={16}
                required
                value={addressForm.phone}
                onChange={(e) =>
                  setAddressForm((prev) => ({ ...prev, phone: e.target.value }))
                }
                placeholder="0912345678"
              />
            </div>
          </div>

          <div className="field">
            <label htmlFor="ad-line1">Địa chỉ cụ thể</label>
            <input
              id="ad-line1"
              name="line1"
              type="text"
              autoComplete="shipping address-line1"
              maxLength={200}
              required
              value={addressForm.line1}
              onChange={(e) =>
                setAddressForm((prev) => ({ ...prev, line1: e.target.value }))
              }
              placeholder="Số nhà, tên đường"
            />
          </div>

          <div className="field-row">
            <div className="field">
              <label htmlFor="ad-ward">Phường / Xã</label>
              <input
                id="ad-ward"
                name="ward"
                type="text"
                maxLength={100}
                required
                value={addressForm.ward}
                onChange={(e) =>
                  setAddressForm((prev) => ({ ...prev, ward: e.target.value }))
                }
              />
            </div>
            <div className="field">
              <label htmlFor="ad-district">Quận / Huyện</label>
              <input
                id="ad-district"
                name="district"
                type="text"
                autoComplete="shipping address-level2"
                maxLength={100}
                required
                value={addressForm.district}
                onChange={(e) =>
                  setAddressForm((prev) => ({ ...prev, district: e.target.value }))
                }
              />
            </div>
          </div>

          <div className="field">
            <label htmlFor="ad-province">Tỉnh / Thành phố</label>
            <input
              id="ad-province"
              name="province"
              type="text"
              autoComplete="shipping address-level1"
              maxLength={100}
              required
              value={addressForm.province}
              onChange={(e) =>
                setAddressForm((prev) => ({ ...prev, province: e.target.value }))
              }
            />
          </div>

          <label className="check">
            <input
              type="checkbox"
              name="isDefault"
              checked={lockDefaultCheckbox ? true : addressForm.isDefault}
              disabled={lockDefaultCheckbox}
              onChange={(e) =>
                setAddressForm((prev) => ({ ...prev, isDefault: e.target.checked }))
              }
            />{" "}
            {editingCurrentDefault
              ? "Đang là địa chỉ mặc định"
              : addresses.length === 0
              ? "Địa chỉ đầu tiên tự động làm mặc định"
              : "Đặt làm địa chỉ mặc định"}
          </label>

          <div className="modal-actions">
            <button
              type="button"
              className="btn btn--ghost"
              id="address-cancel"
              onClick={closeAddressModal}
              disabled={savingAddress}
            >
              Hủy
            </button>
            <button type="submit" className="btn btn--indigo" disabled={savingAddress}>
              {savingAddress ? "Đang lưu…" : "Lưu địa chỉ"}
            </button>
          </div>
        </form>
      </dialog>
    </G16MartShell>
  );
}
