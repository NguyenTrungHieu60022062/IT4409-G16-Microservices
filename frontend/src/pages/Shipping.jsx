import { useCallback, useEffect, useState } from "react";
import { useNavigate } from "react-router-dom";
import G16MartShell from "../components/G16MartShell.jsx";
import { authApi, shippingApi } from "../api/authClient.js";

const LABELS = { WAITING_PICKUP: "Chờ lấy hàng", PICKED_UP: "Đã lấy hàng", IN_TRANSIT: "Đang vận chuyển", OUT_FOR_DELIVERY: "Đang giao", DELIVERED: "Đã giao", DELIVERY_FAILED: "Giao thất bại", RETURNED: "Đã hoàn về" };
const NEXT = { WAITING_PICKUP: ["PICKED_UP", "DELIVERY_FAILED", "RETURNED"], PICKED_UP: ["IN_TRANSIT", "DELIVERY_FAILED", "RETURNED"], IN_TRANSIT: ["OUT_FOR_DELIVERY", "DELIVERY_FAILED", "RETURNED"], OUT_FOR_DELIVERY: ["DELIVERED", "DELIVERY_FAILED", "RETURNED"], DELIVERY_FAILED: ["OUT_FOR_DELIVERY", "RETURNED"], DELIVERED: [], RETURNED: [] };
const date = (value) => value ? new Intl.DateTimeFormat("vi-VN", { dateStyle: "short", timeStyle: "short" }).format(new Date(value)) : "—";

export default function Shipping() {
  const navigate = useNavigate();
  const [me, setMe] = useState(null);
  const [shipments, setShipments] = useState([]);
  const [form, setForm] = useState({ orderId: "", customerId: "", carrier: "", receiverName: "", receiverPhone: "", shippingAddress: "" });
  const [trackingCode, setTrackingCode] = useState("");
  const [tracking, setTracking] = useState(null);
  const [nextStatus, setNextStatus] = useState({});
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");

  const load = useCallback(async (role = me?.role) => {
    if (!role) { setLoading(false); return; }
    setLoading(true); setError("");
    try { setShipments(role === "ADMIN" ? await shippingApi.adminList() : await shippingApi.mine()); }
    catch (err) {
      if (err.status === 401) navigate("/login?next=%2Fshipping", { replace: true, state: { message: "Đăng nhập để xem vận đơn." } });
      else setError(err.message || "Không tải được danh sách vận đơn.");
    } finally { setLoading(false); }
  }, [me?.role, navigate]);

  useEffect(() => {
    let cancelled = false;
    authApi.me().then((user) => { if (!cancelled) { setMe(user); return load(user.role); } }).catch((err) => {
      if (cancelled) return;
      if (err.status !== 401) setError(err.message || "Không xác thực được tài khoản.");
      setLoading(false); // Tra cứu tracking công khai vẫn dùng được khi chưa đăng nhập.
    });
    return () => { cancelled = true; };
  }, [load]);

  async function searchTracking(e) {
    e.preventDefault(); setError(""); setTracking(null);
    if (!trackingCode.trim()) { setError("Nhập mã vận đơn để tra cứu."); return; }
    try { setTracking(await shippingApi.track(trackingCode.trim())); }
    catch (err) { setError(err.message || "Không tìm thấy vận đơn."); }
  }

  async function create(e) {
    e.preventDefault(); setBusy(true); setError(""); setMessage("");
    try { await shippingApi.create(form); setForm({ orderId: "", customerId: "", carrier: "", receiverName: "", receiverPhone: "", shippingAddress: "" }); setMessage("Đã tạo vận đơn."); await load("ADMIN"); }
    catch (err) { setError(err.message || "Không tạo được vận đơn."); }
    finally { setBusy(false); }
  }

  async function update(shipment) {
    const status = nextStatus[shipment.id];
    if (!status) return;
    const location = window.prompt("Vị trí cập nhật:") || "";
    const description = window.prompt("Ghi chú hành trình:") || "";
    setError("");
    try { await shippingApi.updateStatus(shipment.id, status, location, description); setMessage(`Đã cập nhật ${shipment.trackingCode}.`); setNextStatus((old) => ({ ...old, [shipment.id]: "" })); await load("ADMIN"); }
    catch (err) { setError(err.message || "Không cập nhật được vận đơn."); }
  }

  const admin = me?.role === "ADMIN";
  return <G16MartShell>
    <section className="page-head"><div className="container"><div className="crumbs"><span>Trang chủ</span><span className="sep">›</span><span>Vận chuyển</span></div><h1>Vận chuyển</h1><p>{admin ? "Quản lý vận đơn và cập nhật hành trình." : "Theo dõi vận đơn của bạn."}</p></div></section>
    <div className="container">
      {error && <div className="alert alert--error" role="alert">{error}</div>}{message && <div className="alert alert--success" role="status">{message}</div>}
      <section className="panel"><div className="panel-head"><div><h2>Tra cứu vận đơn</h2><p>Mã vận đơn có trên thông tin xác nhận giao hàng.</p></div></div><form onSubmit={searchTracking} className="field-row"><div className="field"><label htmlFor="tracking-code">Mã vận đơn</label><input id="tracking-code" value={trackingCode} onChange={(e) => setTrackingCode(e.target.value)} /></div><div className="form-actions"><button className="btn btn--indigo">Tra cứu</button></div></form>
        {tracking && <div className="shipping-timeline"><h3>{tracking.trackingCode} · {LABELS[tracking.status] || tracking.status}</h3>{tracking.events.map((event, index) => <div key={`${event.createdAt}-${index}`} className={`timeline-item ${index === tracking.events.length - 1 ? "active" : "completed"}`}><span className="timeline-dot">{index === tracking.events.length - 1 ? "•" : "✓"}</span><div><strong>{LABELS[event.status] || event.status}</strong><small>{date(event.createdAt)}{event.location ? ` · ${event.location}` : ""}</small>{event.description && <p>{event.description}</p>}</div></div>)}</div>}
      </section>
      {admin && <section className="panel"><div className="panel-head"><div><h2>Tạo vận đơn</h2><p>Nhập thông tin nhận hàng từ đơn hàng đã xác thực.</p></div></div><form onSubmit={create}>
        <div className="field-row"><div className="field"><label htmlFor="ship-order">Order UUID</label><input id="ship-order" required value={form.orderId} onChange={(e) => setForm({ ...form, orderId: e.target.value })} /></div><div className="field"><label htmlFor="ship-customer">Customer UUID</label><input id="ship-customer" required value={form.customerId} onChange={(e) => setForm({ ...form, customerId: e.target.value })} /></div></div>
        <div className="field-row"><div className="field"><label htmlFor="ship-carrier">Đơn vị vận chuyển</label><input id="ship-carrier" required maxLength={100} value={form.carrier} onChange={(e) => setForm({ ...form, carrier: e.target.value })} /></div><div className="field"><label htmlFor="ship-receiver">Người nhận</label><input id="ship-receiver" required maxLength={150} value={form.receiverName} onChange={(e) => setForm({ ...form, receiverName: e.target.value })} /></div></div>
        <div className="field-row"><div className="field"><label htmlFor="ship-phone">Điện thoại</label><input id="ship-phone" required maxLength={30} value={form.receiverPhone} onChange={(e) => setForm({ ...form, receiverPhone: e.target.value })} /></div><div className="field"><label htmlFor="ship-address">Địa chỉ</label><input id="ship-address" required value={form.shippingAddress} onChange={(e) => setForm({ ...form, shippingAddress: e.target.value })} /></div></div>
        <button className="btn btn--indigo" disabled={busy}>{busy ? "Đang tạo…" : "Tạo vận đơn"}</button></form></section>}
      {me && <section className="panel"><div className="panel-head"><div><h2>{admin ? "Danh sách vận đơn" : "Vận đơn của tôi"}</h2><p>{shipments.length} vận đơn</p></div><button type="button" className="btn btn--ghost" onClick={() => load()} disabled={loading}>Tải lại</button></div>
        {loading ? <p role="status">Đang tải…</p> : shipments.length === 0 ? <p>Chưa có vận đơn.</p> : <div style={{ overflowX: "auto" }}><table><thead><tr><th>Mã vận đơn</th><th>Order</th>{admin && <><th>Người nhận</th><th>Địa chỉ</th></>}<th>Đơn vị</th><th>Trạng thái</th><th>Cập nhật</th>{admin && <th>Thao tác</th>}</tr></thead><tbody>{shipments.map((s) => <tr key={s.id}><td>{s.trackingCode}</td><td>{s.orderId}</td>{admin && <><td>{s.receiverName}<br />{s.receiverPhone}</td><td>{s.shippingAddress}</td></>}<td>{s.carrier}</td><td><span className={`status ${s.status === "DELIVERED" ? "success" : s.status === "DELIVERY_FAILED" || s.status === "RETURNED" ? "failed" : "moving"}`}>{LABELS[s.status] || s.status}</span></td><td>{date(s.updatedAt)}</td>{admin && <td>{NEXT[s.status]?.length ? <div style={{ display: "flex", gap: 8 }}><select aria-label={`Trạng thái tiếp theo ${s.trackingCode}`} value={nextStatus[s.id] || ""} onChange={(e) => setNextStatus({ ...nextStatus, [s.id]: e.target.value })}><option value="">Chọn trạng thái</option>{NEXT[s.status].map((x) => <option key={x} value={x}>{LABELS[x]}</option>)}</select><button className="btn btn--ghost btn--sm" disabled={!nextStatus[s.id]} onClick={() => update(s)}>Lưu</button></div> : "Hoàn tất"}</td>}</tr>)}</tbody></table></div>}
      </section>}
    </div>
  </G16MartShell>;
}
