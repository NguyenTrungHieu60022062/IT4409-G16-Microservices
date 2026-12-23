import { useCallback, useEffect, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import G16MartShell from "../components/G16MartShell.jsx";
import { cartApi } from "../api/authClient.js";
import { thumbColor } from "../utils/thumb.js";

const money = (v) => new Intl.NumberFormat("vi-VN", { style: "currency", currency: "VND" }).format(v || 0);

export default function CartService() {
  const navigate = useNavigate();
  const [cart, setCart] = useState(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");

  useEffect(() => { document.title = "Giỏ hàng | G16-Mart"; }, []);

  const handleError = useCallback((err, fallback) => {
    if (err.status === 401) navigate("/login?next=%2Fcart", { replace: true, state: { message: "Đăng nhập để xem giỏ hàng." } });
    else setError(err.message || fallback);
  }, [navigate]);

  const load = useCallback(async () => {
    setLoading(true); setError("");
    try { setCart(await cartApi.get()); }
    catch (err) { handleError(err, "Không tải được giỏ hàng."); }
    finally { setLoading(false); }
  }, [handleError]);

  useEffect(() => { load(); }, [load]);

  async function run(action, okMessage, fallback) {
    setError(""); setMessage("");
    try { setCart(await action()); if (okMessage) setMessage(okMessage); }
    catch (err) { handleError(err, fallback); }
  }

  async function changeQty(item, qty) {
    if (!Number.isInteger(qty) || qty < 1 || qty > 999) return;
    await run(() => cartApi.update(item.id, qty), "", "Không cập nhật được số lượng.");
  }

  async function remove(item) {
    setError(""); setMessage("");
    try { await cartApi.remove(item.id); setMessage("Đã xoá sản phẩm khỏi giỏ."); await load(); }
    catch (err) { handleError(err, "Không xoá được sản phẩm."); }
  }

  async function clearAll() {
    if (!window.confirm("Xoá toàn bộ giỏ hàng?")) return;
    setError(""); setMessage("");
    try { await cartApi.clear(); setMessage("Đã làm trống giỏ hàng."); await load(); }
    catch (err) { handleError(err, "Không làm trống được giỏ hàng."); }
  }

  const items = cart?.items || [];
  return <G16MartShell>
    <section className="page-head"><div className="container">
      <div className="crumbs"><span>Trang chủ</span><span className="sep">›</span><span>Giỏ hàng</span></div>
      <h1>Giỏ hàng của bạn</h1><p>Kiểm tra sản phẩm và số lượng trước khi đặt hàng.</p>
    </div></section>
    <div className="container">
      {error && <div className="alert alert--error" role="alert">{error}</div>}
      {message && <div className="alert alert--success" role="status">{message}</div>}
      {loading ? <p role="status" className="muted">Đang tải giỏ hàng…</p> : items.length === 0
        ? <section className="panel empty"><div className="empty-icon">🛒</div><h3>Giỏ hàng đang trống</h3><p>Hãy chọn vài món đồ công nghệ bạn thích.</p><Link to="/products" className="btn btn--indigo">Tiếp tục mua sắm</Link></section>
        : <div className="cart-layout">
          <section className="cart-list">
            <div className="cart-list-head"><h2>{cart?.totalQuantity || 0} sản phẩm</h2><button type="button" className="btn btn--ghost btn--sm" onClick={clearAll}>Xoá tất cả</button></div>
            {items.map((it) => <div className="cart-row" key={it.id}>
              <div className="pic" style={{ background: thumbColor(it.name) }} aria-hidden="true">{(it.name || "?").trim()[0].toUpperCase()}</div>
              <div className="info">
                {it.available ? <><div className="name">{it.name}</div><div className="variant">Mã sản phẩm {it.sku} · {money(it.unitPrice)}</div></> : <div className="name"><em>Sản phẩm không còn được bán</em></div>}
                {it.available && it.exceedsStock && <small className="orange">Chỉ còn {it.availableQuantity} sản phẩm</small>}
                {it.available && !it.inStock && <small className="red">Hết hàng</small>}
              </div>
              <div className="qty">
                <button aria-label="Giảm" disabled={it.quantity <= 1} onClick={() => changeQty(it, it.quantity - 1)}>−</button>
                <span aria-live="polite">{it.quantity}</span>
                <button aria-label="Tăng" disabled={it.quantity >= 999} onClick={() => changeQty(it, it.quantity + 1)}>+</button>
              </div>
              <div className="subtotal">{it.available ? money(it.lineTotal) : "—"}</div>
              <button className="remove" aria-label={`Xoá ${it.name || "sản phẩm"}`} onClick={() => remove(it)}>✕</button>
            </div>)}
          </section>
          <aside className="cart-summary">
            <h3>Tóm tắt đơn hàng</h3>
            <div className="cart-line"><span>Tạm tính ({cart?.totalQuantity || 0} sản phẩm)</span><span>{money(cart?.subtotal)}</span></div>
            <div className="cart-line"><span>Phí vận chuyển</span><span>Tính khi đặt hàng</span></div>
            <div className="cart-line is-total"><span>Tổng</span><span>{money(cart?.subtotal)}</span></div>
            {cart?.hasIssues && <div className="alert alert--error" role="alert">Giỏ có sản phẩm hết hàng hoặc vượt tồn kho. Hãy điều chỉnh trước khi đặt hàng.</div>}
            <button className="btn btn--indigo" disabled={cart?.hasIssues} onClick={() => navigate("/orders?from=cart")}>Tiến hành đặt hàng</button>
            <Link to="/products" className="btn btn--ghost">Tiếp tục mua sắm</Link>
          </aside>
        </div>}
    </div>
  </G16MartShell>;
}
