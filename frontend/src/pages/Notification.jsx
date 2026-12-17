import { useCallback, useEffect, useState } from "react";
import { useNavigate } from "react-router-dom";
import G16MartShell from "../components/G16MartShell.jsx";
import { authApi, notificationApi } from "../api/authClient.js";

const TYPES = ["ORDER_CONFIRMATION", "PAYMENT_SUCCESS", "SHIPPING_UPDATE", "PROMOTION"];
const TYPE_LABELS = {
  ORDER_CONFIRMATION: "Xác nhận đơn hàng",
  PAYMENT_SUCCESS: "Thanh toán thành công",
  SHIPPING_UPDATE: "Cập nhật vận chuyển",
  PROMOTION: "Khuyến mãi",
  // Hai loại dưới chỉ do hệ thống tự tạo theo sự kiện đơn hàng / thanh toán
  ORDER_UPDATE: "Cập nhật đơn hàng",
  PAYMENT_FAILED: "Thanh toán chưa thành công",
};

function date(value) {
  return value ? new Intl.DateTimeFormat("vi-VN", { dateStyle: "short", timeStyle: "short" }).format(new Date(value)) : "—";
}

export default function Notification() {
  const navigate = useNavigate();
  const [me, setMe] = useState(null);
  const [items, setItems] = useState([]);
  const [summary, setSummary] = useState({ total: 0, sent: 0, pending: 0, failed: 0 });
  const [unreadOnly, setUnreadOnly] = useState(false);
  const [form, setForm] = useState({ type: TYPES[0], recipientIds: "", title: "", content: "" });
  const [busy, setBusy] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");

  const load = useCallback(async (role = me?.role) => {
    setLoading(true);
    setError("");
    try {
      const data = role === "ADMIN"
        ? await Promise.all([notificationApi.adminList(), notificationApi.summary()])
        : [await notificationApi.mine(unreadOnly), null];
      setItems(data[0] || []);
      if (data[1]) setSummary(data[1]);
    } catch (err) {
      if (err.status === 401) navigate("/login?next=%2Fnotifications", { replace: true, state: { message: "Đăng nhập để xem thông báo." } });
      else setError(err.message || "Không tải được thông báo.");
    } finally {
      setLoading(false);
    }
  }, [me?.role, navigate, unreadOnly]);

  useEffect(() => {
    let cancelled = false;
    authApi.me().then((user) => {
      if (cancelled) return;
      setMe(user);
      return load(user.role);
    }).catch((err) => {
      if (cancelled) return;
      if (err.status === 401) navigate("/login?next=%2Fnotifications", { replace: true, state: { message: "Đăng nhập để xem thông báo." } });
      else setError(err.message || "Không xác thực được tài khoản.");
      setLoading(false);
    });
    return () => { cancelled = true; };
  }, [load, navigate]);

  async function submit(e) {
    e.preventDefault();
    setBusy(true); setError(""); setMessage("");
    try {
      const recipientIds = form.recipientIds.split(/[\s,;]+/).map((id) => id.trim()).filter(Boolean);
      await notificationApi.create({ ...form, recipientIds });
      setForm((old) => ({ ...old, recipientIds: "", title: "", content: "" }));
      setMessage("Đã tạo thông báo. Trạng thái gửi đang chờ xử lý.");
      await load("ADMIN");
    } catch (err) { setError(err.message || "Không tạo được thông báo."); }
    finally { setBusy(false); }
  }

  async function markRead(item) {
    try {
      await notificationApi.markRead(item.id);
      window.dispatchEvent(new Event("g16:notifications-changed"));
      await load("CUSTOMER");
    }
    catch (err) { setError(err.message || "Không cập nhật được thông báo."); }
  }

  const admin = me?.role === "ADMIN";
  return (
    <G16MartShell>
      <section className="page-head"><div className="container"><div className="crumbs"><span>Trang chủ</span><span className="sep">›</span><span>Thông báo</span></div><h1>Thông báo</h1><p>{admin ? "Quản lý và theo dõi hàng đợi thông báo." : "Các thông báo gửi đến tài khoản của bạn."}</p></div></section>
      <div className="container">
        {error && <div className="alert alert--error" role="alert">{error}</div>}
        {message && <div className="alert alert--success" role="status">{message}</div>}
        {admin && <>
          <div className="stats">
            <article><span>Tổng người nhận</span><strong>{summary.total}</strong></article>
            <article><span>Đã gửi</span><strong className="green">{summary.sent}</strong></article>
            <article><span>Đang chờ</span><strong className="orange">{summary.pending}</strong></article>
            <article><span>Thất bại</span><strong className="red">{summary.failed}</strong></article>
          </div>
          <section className="panel"><div className="panel-head"><div><h2>Tạo thông báo</h2><p>Nhập UUID người nhận, phân tách bằng dấu phẩy hoặc xuống dòng.</p></div></div>
            <form onSubmit={submit}>
              <div className="field-row">
                <div className="field"><label htmlFor="notice-type">Loại thông báo</label><select id="notice-type" value={form.type} onChange={(e) => setForm({ ...form, type: e.target.value })}>{TYPES.map((type) => <option key={type} value={type}>{TYPE_LABELS[type]}</option>)}</select></div>
                <div className="field"><label htmlFor="notice-recipients">UUID người nhận</label><input id="notice-recipients" required value={form.recipientIds} onChange={(e) => setForm({ ...form, recipientIds: e.target.value })} placeholder="UUID người dùng" /></div>
              </div>
              <div className="field"><label htmlFor="notice-title">Tiêu đề</label><input id="notice-title" maxLength={255} required value={form.title} onChange={(e) => setForm({ ...form, title: e.target.value })} /></div>
              <div className="field"><label htmlFor="notice-content">Nội dung</label><textarea id="notice-content" required value={form.content} onChange={(e) => setForm({ ...form, content: e.target.value })} /></div>
              <button className="btn btn--indigo" disabled={busy}>{busy ? "Đang tạo…" : "Tạo thông báo"}</button>
            </form>
          </section>
        </>}
        {!admin && <section className="panel"><label className="check"><input type="checkbox" checked={unreadOnly} onChange={(e) => setUnreadOnly(e.target.checked)} /> Chỉ xem thông báo chưa đọc</label></section>}
        <section className="panel"><div className="panel-head"><div><h2>{admin ? "Lịch sử thông báo" : "Thông báo của tôi"}</h2><p>{items.length} mục</p></div><button className="btn btn--ghost" onClick={() => load()} disabled={loading}>Tải lại</button></div>
          {loading ? <p role="status">Đang tải…</p> : items.length === 0 ? <p>Chưa có thông báo.</p> : items.map((item) => (
            <article className={`notice${!admin && !item.read ? " is-unread" : ""}`} key={item.id}>
              <span className="notice-icon">{item.read ? "✓" : "•"}</span>
              <div className="notice-body"><b>{item.title}</b>{item.deliveryStatus && <span className={`status ${item.deliveryStatus === "SENT" ? "success" : item.deliveryStatus === "FAILED" ? "failed" : "waiting"}`}>{item.deliveryStatus}</span>}<p>{item.content}</p><small>{TYPE_LABELS[item.type] || item.type} · {date(item.createdAt)}{admin ? ` · ${item.userId}` : ""}</small></div>
              {!admin && !item.read && <button className="btn btn--ghost btn--sm" onClick={() => markRead(item)}>Đánh dấu đã đọc</button>}
            </article>
          ))}
        </section>
      </div>
    </G16MartShell>
  );
}
