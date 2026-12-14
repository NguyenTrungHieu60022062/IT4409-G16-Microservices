import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { useNavigate } from "react-router-dom";
import G16MartShell from "../components/G16MartShell.jsx";
import { authApi, orderApi } from "../api/authClient.js";

const STATUS_LABELS = {
  PENDING: "Chờ xác nhận",
  CONFIRMED: "Đã xác nhận",
  SHIPPING: "Đang giao",
  COMPLETED: "Hoàn tất",
  CANCELLED: "Đã hủy",
  EXPIRED: "Hết hạn giữ hàng",
};

const STATUS_CLASS = {
  PENDING: "waiting",
  CONFIRMED: "moving",
  SHIPPING: "moving",
  COMPLETED: "success",
  CANCELLED: "failed",
  EXPIRED: "failed",
};

const PAYMENT_LABELS = {
  COD: "Thanh toán khi nhận hàng (COD)",
  BANK_TRANSFER: "Chuyển khoản ngân hàng",
  E_WALLET: "Ví điện tử",
  BANK_CARD: "Thẻ ngân hàng",
};

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const EMPTY_FORM = { receiverName: "", receiverPhone: "", shippingAddress: "", note: "", paymentMethod: "COD" };

const money = (value) =>
  new Intl.NumberFormat("vi-VN", { style: "currency", currency: "VND" }).format(value || 0);
const date = (value) =>
  value ? new Intl.DateTimeFormat("vi-VN", { dateStyle: "short", timeStyle: "short" }).format(new Date(value)) : "—";
const newKey = () => (globalThis.crypto?.randomUUID ? globalThis.crypto.randomUUID() : `${Date.now()}-${Math.random()}`);

export default function Order() {
  const navigate = useNavigate();
  const [me, setMe] = useState(null);
  const [orders, setOrders] = useState([]);
  const [detail, setDetail] = useState(null);
  const [form, setForm] = useState(EMPTY_FORM);
  const [source, setSource] = useState("manual"); // "manual" | "cart"
  const [rows, setRows] = useState([{ productId: "", quantity: 1 }]);
  const [statusFilter, setStatusFilter] = useState("ALL");
  const [query, setQuery] = useState("");
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");

  // Cùng một lần "đặt hàng" luôn dùng 1 khoá: bấm lại/mạng chập chờn không tạo đơn trùng.
  const idempotencyKey = useRef(newKey());

  const admin = me?.role === "ADMIN";

  const goLogin = useCallback(() => {
    navigate("/login?next=%2Forders", {
      replace: true,
      state: { message: "Đăng nhập để xem đơn hàng." },
    });
  }, [navigate]);

  const load = useCallback(
    async (role = me?.role, filter = statusFilter) => {
      setLoading(true);
      setError("");
      try {
        const data = role === "ADMIN" ? await orderApi.adminList(filter) : await orderApi.mine(filter);
        setOrders(data || []);
      } catch (err) {
        if (err.status === 401) goLogin();
        else setError(err.message || "Không tải được danh sách đơn hàng.");
      } finally {
        setLoading(false);
      }
    },
    [me?.role, statusFilter, goLogin]
  );

  useEffect(() => {
    document.title = "Đơn hàng | G16-Mart";
    let cancelled = false;
    authApi
      .me()
      .then((user) => {
        if (cancelled) return undefined;
        setMe(user);
        return load(user.role, "ALL");
      })
      .catch((err) => {
        if (cancelled) return;
        if (err.status === 401) goLogin();
        else setError(err.message || "Không xác thực được tài khoản.");
        setLoading(false);
      });
    return () => {
      cancelled = true;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const visible = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) return orders;
    return orders.filter((o) =>
      `${o.orderCode} ${o.receiverName} ${o.userId}`.toLowerCase().includes(q)
    );
  }, [orders, query]);

  const count = (status) => orders.filter((o) => o.status === status).length;

  function updateRow(index, patch) {
    setRows((current) => current.map((row, i) => (i === index ? { ...row, ...patch } : row)));
  }

  async function submit(e) {
    e.preventDefault();
    setError("");
    setMessage("");

    let items;
    if (source === "manual") {
      items = rows
        .filter((row) => row.productId.trim() !== "")
        .map((row) => ({ productId: row.productId.trim(), quantity: Number(row.quantity) }));
      if (items.length === 0) {
        setError("Thêm ít nhất một sản phẩm, hoặc chọn đặt từ giỏ hàng.");
        return;
      }
      const bad = items.find((item) => !UUID_RE.test(item.productId));
      if (bad) {
        setError(`Mã sản phẩm không hợp lệ: ${bad.productId}`);
        return;
      }
      if (items.some((item) => !Number.isInteger(item.quantity) || item.quantity < 1)) {
        setError("Số lượng phải là số nguyên từ 1 trở lên.");
        return;
      }
    }

    setBusy(true);
    try {
      const created = await orderApi.create(
        {
          receiverName: form.receiverName.trim(),
          receiverPhone: form.receiverPhone.replace(/[\s.-]/g, ""),
          shippingAddress: form.shippingAddress.trim(),
          note: form.note.trim(),
          paymentMethod: form.paymentMethod,
          items,
        },
        idempotencyKey.current
      );
      idempotencyKey.current = newKey();
      setForm(EMPTY_FORM);
      setRows([{ productId: "", quantity: 1 }]);
      setMessage(
        `Đã tạo đơn ${created.orderCode}. Hàng được giữ đến ${date(created.reservationExpiresAt)}; ` +
          (created.paymentMethod === "COD"
            ? "đơn sẽ tự hết hạn nếu chưa được xác nhận."
            : "cần thanh toán trước khi đơn được xác nhận, nếu không đơn sẽ tự hết hạn.")
      );
      await load();
    } catch (err) {
      if (err.status === 401) goLogin();
      else setError([err.message, ...(err.details || [])].filter(Boolean).join(" "));
    } finally {
      setBusy(false);
    }
  }

  async function openDetail(order) {
    setError("");
    try {
      setDetail(admin ? await orderApi.adminGet(order.id) : await orderApi.get(order.id));
    } catch (err) {
      setError(err.message || "Không tải được chi tiết đơn hàng.");
    }
  }

  async function refreshAfter(updated, text) {
    setMessage(text);
    if (detail?.id === updated.id) setDetail(updated);
    await load();
  }

  async function cancelOrder(order) {
    const reason = window.prompt(`Hủy đơn ${order.orderCode}? Nhập lý do (có thể để trống):`);
    if (reason === null) return;
    setError("");
    setMessage("");
    try {
      const updated = admin
        ? await orderApi.updateStatus(order.id, "CANCELLED", reason)
        : await orderApi.cancel(order.id, reason);
      await refreshAfter(updated, `Đã hủy đơn ${order.orderCode}.`);
    } catch (err) {
      setError(err.message || "Không hủy được đơn hàng.");
      await load();
    }
  }

  async function changeStatus(order, status) {
    setError("");
    setMessage("");
    try {
      const updated = await orderApi.updateStatus(order.id, status, "");
      await refreshAfter(updated, `Đơn ${order.orderCode}: ${STATUS_LABELS[status]}.`);
    } catch (err) {
      setError(err.message || "Không cập nhật được trạng thái.");
      await load(); // đơn có thể đã tự hết hạn
    }
  }

  function actionsFor(order) {
    const buttons = [
      <button key="detail" type="button" className="btn btn--ghost btn--sm" onClick={() => openDetail(order)}>
        Chi tiết
      </button>,
    ];
    if (order.status === "PENDING") {
      if (admin) {
        buttons.push(
          <button key="confirm" type="button" className="btn btn--ghost btn--sm" onClick={() => changeStatus(order, "CONFIRMED")}>
            Xác nhận
          </button>
        );
      }
      buttons.push(
        <button key="cancel" type="button" className="btn btn--ghost btn--sm" onClick={() => cancelOrder(order)}>
          Hủy đơn
        </button>
      );
    }
    if (admin && order.status === "CONFIRMED") {
      buttons.push(
        <button key="ship" type="button" className="btn btn--ghost btn--sm" onClick={() => changeStatus(order, "SHIPPING")}>
          Giao hàng
        </button>
      );
    }
    if (admin && order.status === "SHIPPING") {
      buttons.push(
        <button key="done" type="button" className="btn btn--ghost btn--sm" onClick={() => changeStatus(order, "COMPLETED")}>
          Hoàn tất
        </button>
      );
    }
    return <div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>{buttons}</div>;
  }

  return (
    <G16MartShell>
      <section className="page-head">
        <div className="container">
          <div className="crumbs">
            <span>Trang chủ</span>
            <span className="sep">›</span>
            <span>Đơn hàng</span>
          </div>
          <h1>{admin ? "Quản lý đơn hàng" : "Đơn hàng của tôi"}</h1>
          <p>
            {admin
              ? "Xác nhận, giao hàng và theo dõi toàn bộ đơn hàng."
              : "Tạo, theo dõi và hủy đơn hàng của bạn."}
          </p>
        </div>
      </section>

      <div className="container">
        {error && <div className="alert alert--error" role="alert">{error}</div>}
        {message && <div className="alert alert--success" role="status">{message}</div>}

        {admin && (
          <div className="stats">
            <article><span>Tổng đơn</span><strong>{orders.length}</strong></article>
            <article><span>Chờ xác nhận</span><strong className="orange">{count("PENDING")}</strong></article>
            <article><span>Đang giao</span><strong>{count("SHIPPING")}</strong></article>
            <article><span>Hoàn tất</span><strong className="green">{count("COMPLETED")}</strong></article>
          </div>
        )}

        <section className="panel">
          <div className="panel-head">
            <div>
              <h2>Thông tin đặt hàng</h2>
              <p>Giá và tồn kho được kiểm tra lại ở máy chủ; hàng được giữ trong thời gian ngắn chờ xác nhận.</p>
            </div>
          </div>

          <form onSubmit={submit}>
            <div className="field-row">
              <div className="field">
                <label htmlFor="customer-name">Họ và tên người nhận</label>
                <input
                  id="customer-name"
                  required
                  maxLength={120}
                  placeholder="Nguyễn Văn A"
                  value={form.receiverName}
                  onChange={(e) => setForm({ ...form, receiverName: e.target.value })}
                />
              </div>
              <div className="field">
                <label htmlFor="phone">Số điện thoại</label>
                <input
                  id="phone"
                  type="tel"
                  required
                  placeholder="0912345678"
                  value={form.receiverPhone}
                  onChange={(e) => setForm({ ...form, receiverPhone: e.target.value })}
                />
              </div>
            </div>

            <div className="field">
              <label htmlFor="address">Địa chỉ giao hàng</label>
              <input
                id="address"
                required
                maxLength={500}
                placeholder="Nhập địa chỉ giao hàng"
                value={form.shippingAddress}
                onChange={(e) => setForm({ ...form, shippingAddress: e.target.value })}
              />
            </div>

            <div className="field">
              <label htmlFor="order-note">Ghi chú (không bắt buộc)</label>
              <input
                id="order-note"
                maxLength={500}
                value={form.note}
                onChange={(e) => setForm({ ...form, note: e.target.value })}
              />
            </div>

            <div className="field">
              <label htmlFor="order-payment">Phương thức thanh toán</label>
              <select
                id="order-payment"
                value={form.paymentMethod}
                onChange={(e) => setForm({ ...form, paymentMethod: e.target.value })}
              >
                {Object.entries(PAYMENT_LABELS).map(([value, label]) => (
                  <option key={value} value={value}>
                    {label}
                  </option>
                ))}
              </select>
            </div>

            <div className="field">
              <label htmlFor="order-source">Sản phẩm trong đơn</label>
              <select id="order-source" value={source} onChange={(e) => setSource(e.target.value)}>
                <option value="manual">Nhập mã sản phẩm</option>
                <option value="cart">Đặt toàn bộ giỏ hàng hiện tại</option>
              </select>
            </div>

            {source === "manual" &&
              rows.map((row, index) => (
                <div className="field-row" key={index}>
                  <div className="field">
                    <label htmlFor={`product-${index}`}>Mã sản phẩm (UUID)</label>
                    <input
                      id={`product-${index}`}
                      value={row.productId}
                      onChange={(e) => updateRow(index, { productId: e.target.value })}
                    />
                  </div>
                  <div className="field">
                    <label htmlFor={`qty-${index}`}>Số lượng</label>
                    <input
                      id={`qty-${index}`}
                      type="number"
                      min="1"
                      max="1000"
                      value={row.quantity}
                      onChange={(e) => updateRow(index, { quantity: e.target.value })}
                    />
                  </div>
                  {rows.length > 1 && (
                    <button
                      type="button"
                      className="btn btn--ghost btn--sm"
                      onClick={() => setRows((current) => current.filter((_, i) => i !== index))}
                    >
                      Xóa dòng
                    </button>
                  )}
                </div>
              ))}

            <div className="form-actions">
              {source === "manual" && rows.length < 50 && (
                <button
                  type="button"
                  className="btn btn--ghost"
                  onClick={() => setRows((current) => [...current, { productId: "", quantity: 1 }])}
                >
                  Thêm sản phẩm
                </button>
              )}
              <button
                type="button"
                className="btn btn--ghost"
                onClick={() => {
                  setForm(EMPTY_FORM);
                  setRows([{ productId: "", quantity: 1 }]);
                }}
              >
                Làm mới
              </button>
              <button type="submit" className="btn btn--indigo" disabled={busy}>
                {busy ? "Đang tạo…" : "Tạo đơn hàng"}
              </button>
            </div>
          </form>
        </section>

        {detail && (
          <section className="panel">
            <div className="panel-head">
              <div>
                <h2>Đơn {detail.orderCode}</h2>
                <p>
                  <span className={`status ${STATUS_CLASS[detail.status] || "moving"}`}>
                    {STATUS_LABELS[detail.status] || detail.status}
                  </span>{" "}
                  · tạo lúc {date(detail.createdAt)}
                  {detail.status === "PENDING" && ` · giữ hàng đến ${date(detail.reservationExpiresAt)}`}
                </p>
              </div>
              <button type="button" className="btn btn--ghost" onClick={() => setDetail(null)}>
                Đóng
              </button>
            </div>

            <p>
              <strong>{detail.receiverName}</strong> · {detail.receiverPhone}
              <br />
              {detail.shippingAddress}
              {detail.note && (
                <>
                  <br />
                  Ghi chú: {detail.note}
                </>
              )}
              <br />
              Thanh toán: {PAYMENT_LABELS[detail.paymentMethod] || detail.paymentMethod || "—"}
              {detail.trackingCode && (
                <>
                  <br />
                  Mã vận đơn: <strong>{detail.trackingCode}</strong> (tra cứu ở trang Vận chuyển)
                </>
              )}
              {detail.cancelReason && (
                <>
                  <br />
                  Lý do hủy: {detail.cancelReason}
                </>
              )}
            </p>

            <div style={{ overflowX: "auto" }}>
              <table>
                <thead>
                  <tr>
                    <th>Sản phẩm</th>
                    <th>SKU</th>
                    <th>Đơn giá</th>
                    <th>SL</th>
                    <th>Thành tiền</th>
                  </tr>
                </thead>
                <tbody>
                  {detail.items.map((item) => (
                    <tr key={item.productId}>
                      <td>{item.productName}</td>
                      <td>{item.sku || "—"}</td>
                      <td className="price">{money(item.unitPrice)}</td>
                      <td>{item.quantity}</td>
                      <td className="price">{money(item.lineTotal)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>

            <p>
              Tạm tính: {money(detail.subtotal)} · Phí vận chuyển: {money(detail.shippingFee)} ·{" "}
              <strong>Tổng: {money(detail.totalAmount)}</strong>
            </p>

            <h3>Lịch sử</h3>
            <div className="shipping-timeline">
              {detail.history.map((event, index) => (
                <div key={index} className={`timeline-item ${index === detail.history.length - 1 ? "active" : "completed"}`}>
                  <span className="timeline-dot">{index === detail.history.length - 1 ? "•" : "✓"}</span>
                  <div>
                    <strong>{STATUS_LABELS[event.toStatus] || event.toStatus}</strong>
                    <small>{date(event.createdAt)}</small>
                    {event.note && <p>{event.note}</p>}
                  </div>
                </div>
              ))}
            </div>
          </section>
        )}

        <section className="panel">
          <div className="panel-head">
            <div>
              <h2>Danh sách đơn hàng</h2>
              <p>{visible.length} đơn hàng</p>
            </div>
            <button type="button" className="btn btn--ghost" onClick={() => load()} disabled={loading}>
              Tải lại
            </button>
          </div>

          <div className="field-row">
            <div className="field">
              <label htmlFor="order-search">Tìm theo mã đơn, người nhận{admin ? " hoặc khách hàng" : ""}</label>
              <input id="order-search" value={query} onChange={(e) => setQuery(e.target.value)} />
            </div>
            <div className="field">
              <label htmlFor="order-filter">Trạng thái</label>
              <select
                id="order-filter"
                value={statusFilter}
                onChange={(e) => {
                  setStatusFilter(e.target.value);
                  load(me?.role, e.target.value);
                }}
              >
                <option value="ALL">Tất cả</option>
                {Object.entries(STATUS_LABELS).map(([value, label]) => (
                  <option key={value} value={value}>{label}</option>
                ))}
              </select>
            </div>
          </div>

          {loading ? (
            <p role="status">Đang tải…</p>
          ) : (
            <div style={{ overflowX: "auto" }}>
              <table>
                <thead>
                  <tr>
                    <th>Mã đơn</th>
                    <th>Người nhận</th>
                    {admin && <th>Khách hàng</th>}
                    <th>Tổng tiền</th>
                    <th>Trạng thái</th>
                    <th>Thời gian</th>
                    <th>Thao tác</th>
                  </tr>
                </thead>
                <tbody>
                  {visible.map((order) => (
                    <tr key={order.id}>
                      <td>{order.orderCode}</td>
                      <td>{order.receiverName}</td>
                      {admin && <td>{order.userId}</td>}
                      <td className="price">{money(order.totalAmount)}</td>
                      <td>
                        <span className={`status ${STATUS_CLASS[order.status] || "moving"}`}>
                          {STATUS_LABELS[order.status] || order.status}
                        </span>
                      </td>
                      <td>{date(order.createdAt)}</td>
                      <td>{actionsFor(order)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
              {visible.length === 0 && <p>Chưa có đơn hàng phù hợp.</p>}
            </div>
          )}
        </section>
      </div>
    </G16MartShell>
  );
}
