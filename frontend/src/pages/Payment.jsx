import { useCallback, useEffect, useMemo, useState } from "react";
import { useNavigate } from "react-router-dom";
import G16MartShell from "../components/G16MartShell.jsx";
import { authApi, paymentApi } from "../api/authClient.js";

const METHODS = ["COD", "E_WALLET", "BANK_CARD", "BANK_TRANSFER"];
const STATUS_LABELS = { PENDING: "Đang chờ", SUCCESS: "Thành công", FAILED: "Thất bại", PARTIALLY_REFUNDED: "Hoàn một phần", REFUNDED: "Đã hoàn tiền" };
const METHOD_LABELS = { COD: "COD", E_WALLET: "Ví điện tử", BANK_CARD: "Thẻ ngân hàng", BANK_TRANSFER: "Chuyển khoản" };
const money = (value) => new Intl.NumberFormat("vi-VN", { style: "currency", currency: "VND" }).format(value || 0);
const date = (value) => value ? new Intl.DateTimeFormat("vi-VN", { dateStyle: "short", timeStyle: "short" }).format(new Date(value)) : "—";

export default function Payment() {
  const navigate = useNavigate();
  const [me, setMe] = useState(null);
  const [payments, setPayments] = useState([]);
  const [refunds, setRefunds] = useState([]);
  const [form, setForm] = useState({ orderId: "", customerId: "", amount: "", paymentMethod: METHODS[0] });
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  const [query, setQuery] = useState("");
  const [statusFilter, setStatusFilter] = useState("ALL");

  const load = useCallback(async (role = me?.role) => {
    setLoading(true); setError("");
    try {
      const data = role === "ADMIN"
        ? await Promise.all([paymentApi.adminList(), paymentApi.adminRefunds()])
        : [await paymentApi.mine(), []];
      setPayments(data[0] || []); setRefunds(data[1] || []);
    } catch (err) {
      if (err.status === 401) navigate("/login?next=%2Fpayments", { replace: true, state: { message: "Đăng nhập để xem giao dịch." } });
      else setError(err.message || "Không tải được giao dịch.");
    } finally { setLoading(false); }
  }, [me?.role, navigate]);

  useEffect(() => {
    let cancelled = false;
    authApi.me().then((user) => { if (!cancelled) { setMe(user); return load(user.role); } }).catch((err) => {
      if (cancelled) return;
      if (err.status === 401) navigate("/login?next=%2Fpayments", { replace: true, state: { message: "Đăng nhập để xem giao dịch." } });
      else setError(err.message || "Không xác thực được tài khoản.");
      setLoading(false);
    });
    return () => { cancelled = true; };
  }, [load, navigate]);

  const visible = useMemo(() => payments.filter((p) => {
    const matches = `${p.transactionCode} ${p.orderId} ${p.customerId}`.toLowerCase().includes(query.toLowerCase());
    return matches && (statusFilter === "ALL" || p.status === statusFilter);
  }), [payments, query, statusFilter]);

  async function create(e) {
    e.preventDefault(); setBusy(true); setError(""); setMessage("");
    try {
      await paymentApi.create({ ...form, amount: Number(form.amount) });
      setForm({ orderId: "", customerId: "", amount: "", paymentMethod: METHODS[0] });
      setMessage("Đã tạo giao dịch ở trạng thái đang chờ."); await load("ADMIN");
    } catch (err) { setError(err.message || "Không tạo được giao dịch."); }
    finally { setBusy(false); }
  }

  async function setStatus(payment, status) {
    setError(""); setMessage("");
    try { await paymentApi.updateStatus(payment.id, status, `Cập nhật từ giao diện quản trị: ${status}`); setMessage(`Đã cập nhật ${payment.transactionCode}.`); await load("ADMIN"); }
    catch (err) { setError(err.message || "Không cập nhật được trạng thái."); }
  }

  async function simulatePayment(payment, result) {
    setError(""); setMessage("");
    try {
      await paymentApi.simulate(payment.id, result);
      setMessage(result === "SUCCESS" ? "Thanh toán giả lập thành công." : "Giao dịch giả lập thất bại.");
      await load();
    } catch (err) { setError(err.message || "Không xử lý được giao dịch giả lập."); }
  }

  async function requestRefund(payment) {
    const raw = window.prompt(`Số tiền cần hoàn (tối đa ${money(payment.amount)}):`);
    if (raw === null || !raw.trim()) return;
    const reason = window.prompt("Lý do hoàn tiền:") || "";
    setError("");
    try { await paymentApi.requestRefund(payment.id, raw, reason); setMessage("Đã tạo yêu cầu hoàn tiền đang chờ."); await load("ADMIN"); }
    catch (err) { setError(err.message || "Không tạo được yêu cầu hoàn tiền."); }
  }

  async function finalizeRefund(refund, status) {
    try { await paymentApi.updateRefund(refund.id, status); setMessage(`Đã cập nhật yêu cầu ${refund.refundCode}.`); await load("ADMIN"); }
    catch (err) { setError(err.message || "Không cập nhật được yêu cầu hoàn tiền."); }
  }

  const admin = me?.role === "ADMIN";
  const count = (status) => payments.filter((p) => p.status === status).length;
  return <G16MartShell>
    <section className="page-head"><div className="container"><div className="crumbs"><span>Trang chủ</span><span className="sep">›</span><span>Thanh toán</span></div><h1>Giao dịch thanh toán</h1><p>{admin ? "Quản lý giao dịch và yêu cầu hoàn tiền." : "Lịch sử giao dịch trong tài khoản của bạn."}</p></div></section>
    <div className="container">
      {error && <div className="alert alert--error" role="alert">{error}</div>}{message && <div className="alert alert--success" role="status">{message}</div>}
      {admin && <div className="stats"><article><span>Tổng giao dịch</span><strong>{payments.length}</strong></article><article><span>Thành công</span><strong className="green">{count("SUCCESS")}</strong></article><article><span>Đang chờ</span><strong className="orange">{count("PENDING")}</strong></article><article><span>Đã hoàn tiền</span><strong>{count("REFUNDED")}</strong></article></div>}
      {admin && <section className="panel"><div className="panel-head"><div><h2>Tạo payment</h2><p>Chỉ quản trị viên mới được tạo giao dịch từ dữ liệu đơn hàng.</p></div></div>
        <form onSubmit={create}><div className="field-row"><div className="field"><label htmlFor="pay-order">Order UUID</label><input id="pay-order" required value={form.orderId} onChange={(e) => setForm({ ...form, orderId: e.target.value })} /></div><div className="field"><label htmlFor="pay-customer">Customer UUID</label><input id="pay-customer" required value={form.customerId} onChange={(e) => setForm({ ...form, customerId: e.target.value })} /></div></div>
        <div className="field-row"><div className="field"><label htmlFor="pay-amount">Số tiền (VND)</label><input id="pay-amount" type="number" min="1" step="0.01" required value={form.amount} onChange={(e) => setForm({ ...form, amount: e.target.value })} /></div><div className="field"><label htmlFor="pay-method">Phương thức</label><select id="pay-method" value={form.paymentMethod} onChange={(e) => setForm({ ...form, paymentMethod: e.target.value })}>{METHODS.map((m) => <option key={m} value={m}>{METHOD_LABELS[m]}</option>)}</select></div></div>
        <button className="btn btn--indigo" disabled={busy}>{busy ? "Đang tạo…" : "Tạo giao dịch"}</button></form>
      </section>}
      <section className="panel"><div className="panel-head"><div><h2>{admin ? "Danh sách giao dịch" : "Giao dịch của tôi"}</h2><p>{visible.length} giao dịch</p></div><button type="button" className="btn btn--ghost" onClick={() => load()} disabled={loading}>Tải lại</button></div>
        <div className="field-row"><div className="field"><label htmlFor="pay-search">Tìm mã giao dịch, order hoặc khách hàng</label><input id="pay-search" value={query} onChange={(e) => setQuery(e.target.value)} /></div><div className="field"><label htmlFor="pay-filter">Trạng thái</label><select id="pay-filter" value={statusFilter} onChange={(e) => setStatusFilter(e.target.value)}><option value="ALL">Tất cả</option>{Object.entries(STATUS_LABELS).map(([v,l]) => <option key={v} value={v}>{l}</option>)}</select></div></div>
        {loading ? <p role="status">Đang tải…</p> : <div style={{ overflowX: "auto" }}><table><thead><tr><th>Mã giao dịch</th><th>Order</th>{admin && <th>Khách hàng</th>}<th>Phương thức</th><th>Số tiền</th><th>Trạng thái</th><th>Thời gian</th><th>Thao tác</th></tr></thead><tbody>{visible.map((p) => <tr key={p.id}><td>{p.transactionCode}</td><td>{p.orderId}</td>{admin && <td>{p.customerId}</td>}<td>{METHOD_LABELS[p.paymentMethod] || p.paymentMethod}</td><td className="price">{money(p.amount)}</td><td><span className={`status ${p.status === "SUCCESS" ? "success" : p.status === "FAILED" ? "failed" : p.status === "PENDING" ? "waiting" : "moving"}`}>{STATUS_LABELS[p.status] || p.status}</span></td><td>{date(p.createdAt)}</td><td>{admin ? p.status === "PENDING" ? <div style={{ display: "flex", gap: 8 }}><button className="btn btn--ghost btn--sm" onClick={() => setStatus(p,"SUCCESS")}>Xác nhận</button><button className="btn btn--ghost btn--sm" onClick={() => setStatus(p,"FAILED")}>Thất bại</button></div> : p.status === "SUCCESS" || p.status === "PARTIALLY_REFUNDED" ? <button className="btn btn--ghost btn--sm" onClick={() => requestRefund(p)}>Hoàn tiền</button> : "—" : p.status === "PENDING" ? <div style={{ display: "flex", gap: 8 }}><button className="btn btn--ghost btn--sm" onClick={() => simulatePayment(p,"SUCCESS")}>Thanh toán thành công</button><button className="btn btn--ghost btn--sm" onClick={() => simulatePayment(p,"FAILED")}>Mô phỏng thất bại</button></div> : "—"}</td></tr>)}</tbody></table>{visible.length === 0 && <p>Không có giao dịch phù hợp.</p>}</div>}
      </section>
      {admin && <section className="panel"><div className="panel-head"><div><h2>Yêu cầu hoàn tiền</h2><p>Các yêu cầu đang chờ cần được xác nhận sau khi xử lý qua cổng thanh toán.</p></div></div>{refunds.length === 0 ? <p>Chưa có yêu cầu hoàn tiền.</p> : <div style={{ overflowX: "auto" }}><table><thead><tr><th>Mã hoàn</th><th>Payment</th><th>Số tiền</th><th>Lý do</th><th>Trạng thái</th><th>Thao tác</th></tr></thead><tbody>{refunds.map((r) => <tr key={r.id}><td>{r.refundCode}</td><td>{r.paymentId}</td><td>{money(r.amount)}</td><td>{r.reason || "—"}</td><td>{r.status}</td><td>{r.status === "PENDING" && <div style={{ display: "flex", gap: 8 }}><button className="btn btn--ghost btn--sm" onClick={() => finalizeRefund(r,"SUCCESS")}>Đã hoàn</button><button className="btn btn--ghost btn--sm" onClick={() => finalizeRefund(r,"FAILED")}>Thất bại</button></div>}</td></tr>)}</tbody></table></div>}</section>}
    </div>
  </G16MartShell>;
}
