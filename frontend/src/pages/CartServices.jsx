import { useCallback, useEffect, useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import G16MartShell from "../components/G16MartShell.jsx";
import { cartApi } from "../api/authClient.js";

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
      <h1>Giỏ hàng của bạn</h1><p>Thêm, sửa, xoá sản phẩm trước khi đặt hàng.</p>
    </div></section>
    <div className="container">
      {error && <div className="alert alert--error" role="alert">{error}</div>}
      {message && <div className="alert alert--success" role="status">{message}</div>}
      <section className="panel">
        <div className="panel-head"><div><h2>Sản phẩm</h2><p>{cart?.totalQuantity || 0} sản phẩm trong giỏ</p></div>
          {items.length > 0 && <button type="button" className="btn btn--ghost" onClick={clearAll}>Xoá tất cả</button>}</div>
        {loading ? <p role="status">Đang tải…</p> : items.length === 0
          ? <p>Giỏ hàng trống. <Link to="/products">Tiếp tục mua sắm</Link></p>
          : <div style={{ overflowX: "auto" }}><table>
            <thead><tr><th>Sản phẩm</th><th>Đơn giá</th><th>Số lượng</th><th>Thành tiền</th><th /></tr></thead>
            <tbody>{items.map((it) => <tr key={it.id}>
              <td>{it.available ? <>{it.name}<br /><small>{it.sku}</small></> : <em>Sản phẩm không còn được bán</em>}
                {it.available && it.exceedsStock && <><br /><small className="orange">Chỉ còn {it.availableQuantity} sản phẩm</small></>}
                {it.available && !it.inStock && <><br /><small className="orange">Hết hàng</small></>}</td>
              <td className="price">{it.available ? money(it.unitPrice) : "—"}</td>
              <td><div style={{ display: "flex", gap: 6, alignItems: "center" }}>
                <button className="btn btn--ghost btn--sm" aria-label="Giảm" disabled={it.quantity <= 1} onClick={() => changeQty(it, it.quantity - 1)}>−</button>
                <span aria-live="polite">{it.quantity}</span>
                <button className="btn btn--ghost btn--sm" aria-label="Tăng" disabled={it.quantity >= 999} onClick={() => changeQty(it, it.quantity + 1)}>+</button></div></td>
              <td className="price">{it.available ? money(it.lineTotal) : "—"}</td>
              <td><button className="btn btn--ghost btn--sm" onClick={() => remove(it)}>Xoá</button></td>
            </tr>)}</tbody></table></div>}
      </section>
      {items.length > 0 && <section className="panel">
        <div className="panel-head"><div><h2>Tạm tính</h2><p>Phí vận chuyển được tính khi đặt hàng.</p></div><strong className="price">{money(cart?.subtotal)}</strong></div>
        {cart?.hasIssues && <div className="alert alert--error" role="alert">Giỏ có sản phẩm hết hàng hoặc vượt tồn kho. Hãy điều chỉnh trước khi đặt hàng.</div>}
        <button className="btn btn--indigo" disabled={cart?.hasIssues} onClick={() => navigate("/orders")}>Tiến hành đặt hàng</button>
      </section>}
    </div>
  </G16MartShell>;
}
