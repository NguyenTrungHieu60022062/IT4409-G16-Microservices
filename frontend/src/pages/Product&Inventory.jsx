import { useCallback, useEffect, useState } from "react";
import { Link, useNavigate, useSearchParams } from "react-router-dom";
import G16MartShell from "../components/G16MartShell.jsx";
import { authApi, cartApi, productApi } from "../api/authClient.js";
import { thumbColor } from "../utils/thumb.js";

const money = (v) => new Intl.NumberFormat("vi-VN", { style: "currency", currency: "VND" }).format(v || 0);
const EMPTY_PRODUCT = { categoryId: "", name: "", sku: "", price: "", originalPrice: "", description: "" };

export default function ProductInventory() {
  const navigate = useNavigate();
  const [params, setParams] = useSearchParams();
  const keyword = params.get("q") || "";
  const categoryId = params.get("category") || "";
  const sort = params.get("sort") || "createdAt:desc";
  const page = Number(params.get("page") || 0);

  const [me, setMe] = useState(null);
  const [categories, setCategories] = useState([]);
  const [data, setData] = useState({ items: [], page: 0, size: 12, total: 0, totalPages: 0 });
  const [stock, setStock] = useState({});
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [message, setMessage] = useState("");
  const [searchText, setSearchText] = useState(keyword);
  const [form, setForm] = useState(EMPTY_PRODUCT);
  const [catForm, setCatForm] = useState({ name: "", description: "" });
  const [busy, setBusy] = useState(false);

  const admin = me?.role === "ADMIN";

  useEffect(() => { document.title = "Sản phẩm & tồn kho | G16-Mart"; }, []);
  useEffect(() => { setSearchText(keyword); }, [keyword]);

  useEffect(() => {
    let cancelled = false;
    authApi.me().then((u) => { if (!cancelled) setMe(u); }).catch(() => {});
    productApi.categories().then((r) => { if (!cancelled) setCategories(r?.items || []); }).catch(() => {});
    return () => { cancelled = true; };
  }, []);

  const load = useCallback(async () => {
    setLoading(true); setError("");
    try {
      const [sortBy, direction] = sort.split(":");
      const res = await productApi.list({ keyword, categoryId, page, size: 12, sortBy, direction });
      setData(res);
      const batch = await productApi.batch((res.items || []).map((p) => p.id)).catch(() => []);
      setStock(Object.fromEntries(batch.map((b) => [b.id, b])));
    } catch (err) {
      setError(err.message || "Không tải được danh sách sản phẩm.");
    } finally { setLoading(false); }
  }, [keyword, categoryId, sort, page]);

  useEffect(() => { load(); }, [load]);

  function updateParams(next) {
    const merged = { q: keyword, category: categoryId, sort, page: 0, ...next };
    const clean = {};
    Object.entries(merged).forEach(([k, v]) => { if (v !== "" && v !== undefined && v !== null && !(k === "page" && Number(v) === 0)) clean[k] = String(v); });
    setParams(clean);
  }

  async function addToCart(product) {
    setError(""); setMessage("");
    try {
      await cartApi.add(product.id, 1);
      setMessage(`Đã thêm "${product.name}" vào giỏ hàng.`);
    } catch (err) {
      if (err.status === 401) navigate("/login?next=%2Fproducts", { state: { message: "Đăng nhập để thêm vào giỏ hàng." } });
      else setError(err.message || "Không thêm được vào giỏ hàng.");
    }
  }

  async function createProduct(e) {
    e.preventDefault(); setBusy(true); setError(""); setMessage("");
    try {
      await productApi.create({
        categoryId: form.categoryId, name: form.name.trim(), sku: form.sku.trim(),
        description: form.description.trim() || null, price: Number(form.price),
        originalPrice: form.originalPrice === "" ? null : Number(form.originalPrice),
      });
      setForm(EMPTY_PRODUCT); setMessage("Đã tạo sản phẩm."); await load();
    } catch (err) { setError(err.message || "Không tạo được sản phẩm."); }
    finally { setBusy(false); }
  }

  async function createCategory(e) {
    e.preventDefault(); setBusy(true); setError(""); setMessage("");
    try {
      await productApi.createCategory({ name: catForm.name.trim(), description: catForm.description.trim() || null });
      setCatForm({ name: "", description: "" }); setMessage("Đã tạo danh mục.");
      const r = await productApi.categories(); setCategories(r?.items || []);
    } catch (err) { setError(err.message || "Không tạo được danh mục."); }
    finally { setBusy(false); }
  }

  async function adjust(product) {
    const raw = window.prompt(`Điều chỉnh tồn kho "${product.name}" (số dương để nhập, số âm để xuất):`);
    if (raw === null || raw.trim() === "") return;
    const n = Number(raw);
    if (!Number.isInteger(n) || n === 0) { setError("Số lượng điều chỉnh phải là số nguyên khác 0."); return; }
    const reason = window.prompt("Lý do điều chỉnh:") || "";
    setError(""); setMessage("");
    try { await productApi.adjustInventory(product.id, n, reason); setMessage("Đã cập nhật tồn kho."); await load(); }
    catch (err) { setError(err.message || "Không điều chỉnh được tồn kho."); }
  }

  async function archive(product) {
    if (!window.confirm(`Ngừng bán sản phẩm "${product.name}"? Khách sẽ không còn thấy và mua được sản phẩm này.`)) return;
    setError(""); setMessage("");
    try { await productApi.archive(product.id); setMessage("Đã ngừng bán sản phẩm."); await load(); }
    catch (err) { setError(err.message || "Không ngừng bán được sản phẩm."); }
  }

  const totalPages = data.totalPages || Math.ceil((data.total || 0) / (data.size || 12));

  return <G16MartShell>
    <section className="page-head"><div className="container">
      <div className="crumbs"><span>Trang chủ</span><span className="sep">›</span><span>Cửa hàng</span></div>
      <h1>{admin ? "Sản phẩm & tồn kho" : <>Cửa hàng <span className="nowrap">G16-Mart</span></>}</h1>
      <p>{admin ? "Quản lý danh mục, sản phẩm và tồn kho." : "Đồ công nghệ chính hãng, giá tốt, giao nhanh tận nhà."}</p>
    </div></section>
    <div className="container">
      {error && <div className="alert alert--error" role="alert">{error}</div>}
      {message && <div className="alert alert--success" role="status">{message} <Link to="/cart">Xem giỏ hàng</Link></div>}

      {!admin && <section className="shop-hero">
        <div>
          <span className="eyebrow">G16-Mart · Ưu đãi tháng 12</span>
          <h2>Công nghệ chính hãng cho mọi nhu cầu</h2>
          <p>Laptop, tai nghe, đồng hồ thông minh và phụ kiện. Đặt hàng trong vài bước, theo dõi đơn đến tận tay.</p>
        </div>
        <div className="perks">
          <div><strong>Miễn phí</strong>giao từ 500.000₫</div>
          <div><strong>30 ngày</strong>đổi trả dễ dàng</div>
        </div>
      </section>}

      {admin && <details className="panel">
        <summary>Thêm danh mục / sản phẩm</summary>
        <h3>Danh mục mới</h3>
        <form onSubmit={createCategory}><div className="field-row">
          <div className="field"><label htmlFor="cat-name">Tên danh mục</label><input id="cat-name" required maxLength={120} value={catForm.name} onChange={(e) => setCatForm({ ...catForm, name: e.target.value })} /></div>
          <div className="field"><label htmlFor="cat-desc">Mô tả</label><input id="cat-desc" maxLength={1000} value={catForm.description} onChange={(e) => setCatForm({ ...catForm, description: e.target.value })} /></div>
        </div><button className="btn btn--ghost" disabled={busy}>Tạo danh mục</button></form>

        <h3>Sản phẩm mới</h3>
        <p className="muted">Tồn kho ban đầu là 0, dùng “Điều chỉnh kho” trên thẻ sản phẩm để nhập hàng.</p>
        <form onSubmit={createProduct}>
          <div className="field-row">
            <div className="field"><label htmlFor="p-cat">Danh mục</label><select id="p-cat" required value={form.categoryId} onChange={(e) => setForm({ ...form, categoryId: e.target.value })}><option value="">— Chọn —</option>{categories.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}</select></div>
            <div className="field"><label htmlFor="p-name">Tên sản phẩm</label><input id="p-name" required maxLength={200} value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} /></div>
            <div className="field"><label htmlFor="p-sku">Mã sản phẩm</label><input id="p-sku" required maxLength={64} value={form.sku} onChange={(e) => setForm({ ...form, sku: e.target.value })} /></div>
          </div>
          <div className="field-row">
            <div className="field"><label htmlFor="p-price">Giá bán (VND)</label><input id="p-price" type="number" min="0" step="1" required value={form.price} onChange={(e) => setForm({ ...form, price: e.target.value })} /></div>
            <div className="field"><label htmlFor="p-orig">Giá gốc (VND)</label><input id="p-orig" type="number" min="0" step="1" value={form.originalPrice} onChange={(e) => setForm({ ...form, originalPrice: e.target.value })} /></div>
            <div className="field"><label htmlFor="p-desc">Mô tả</label><input id="p-desc" maxLength={5000} value={form.description} onChange={(e) => setForm({ ...form, description: e.target.value })} /></div>
          </div>
          <button className="btn btn--indigo" disabled={busy}>{busy ? "Đang tạo…" : "Tạo sản phẩm"}</button>
        </form>
      </details>}

      <section>
        <form className="shop-toolbar" role="search" onSubmit={(e) => { e.preventDefault(); updateParams({ q: searchText.trim() }); }}>
          <div className="search-box">
            <input id="f-q" aria-label="Tìm kiếm sản phẩm" placeholder="Tìm theo tên sản phẩm…" value={searchText} onChange={(e) => setSearchText(e.target.value)} maxLength={100} />
            <button className="btn btn--ink">Tìm</button>
          </div>
          <select id="f-sort" aria-label="Sắp xếp" value={sort} onChange={(e) => updateParams({ sort: e.target.value })}>
            <option value="createdAt:desc">Mới nhất</option><option value="price:asc">Giá tăng dần</option><option value="price:desc">Giá giảm dần</option><option value="name:asc">Tên A–Z</option></select>
          <span className="muted">{data.total || 0} sản phẩm</span>
        </form>
        {categories.length > 0 && <div className="chips" role="group" aria-label="Danh mục">
          <button type="button" className={`chip${categoryId ? "" : " is-active"}`} aria-pressed={!categoryId} onClick={() => updateParams({ category: "" })}>Tất cả</button>
          {categories.map((c) => <button type="button" key={c.id} className={`chip${categoryId === c.id ? " is-active" : ""}`} aria-pressed={categoryId === c.id} onClick={() => updateParams({ category: c.id })}>{c.name}</button>)}
        </div>}

        {loading ? <p role="status" className="muted">Đang tải sản phẩm…</p>
          : (data.items || []).length === 0 ? <div className="panel empty"><div className="empty-icon">⌕</div><h3>Không có sản phẩm phù hợp</h3><p>Thử từ khoá khác hoặc chọn danh mục khác.</p></div>
          : <div className="products products--shop">{(data.items || []).map((p) => {
            const s = stock[p.id]; const inStock = s ? s.inStock : null;
            const discount = p.originalPrice && Number(p.originalPrice) > Number(p.price) ? Math.round((1 - Number(p.price) / Number(p.originalPrice)) * 100) : 0;
            return <article className="product-card" key={p.id}>
              <div className="thumb" style={{ background: thumbColor(p.categoryName || p.name) }} aria-hidden="true">
                {discount > 0 && <span className="badge badge--sale">-{discount}%</span>}
                {(p.name || "?").trim()[0].toUpperCase()}
              </div>
              <span className="cat">{p.categoryName}</span>
              <h3 className="name">{p.name}</h3>
              {p.description && <p className="desc">{p.description}</p>}
              <div className="price"><span className="now">{money(p.price)}</span>{discount > 0 && <span className="was">{money(p.originalPrice)}</span>}</div>
              <span className={`stock${inStock === false ? " is-out" : ""}`}><span className="dot" />{s ? (inStock ? `Còn ${s.availableQuantity} sản phẩm` : "Hết hàng") : `Mã sản phẩm ${p.sku}`}</span>
              <div className="card-actions">
                <button className="btn" disabled={inStock === false} onClick={() => addToCart(p)}>{inStock === false ? "Tạm hết hàng" : "Thêm vào giỏ"}</button>
                {admin && <div className="admin-actions"><button className="btn" onClick={() => adjust(p)}>Điều chỉnh kho</button><button className="btn" onClick={() => archive(p)}>Ngừng bán</button></div>}
              </div>
            </article>; })}</div>}
        {totalPages > 1 && <div className="pager">
          <button className="btn btn--ghost btn--sm" disabled={page <= 0} onClick={() => updateParams({ page: page - 1 })}>‹ Trước</button>
          <span>Trang {page + 1} / {totalPages}</span>
          <button className="btn btn--ghost btn--sm" disabled={page + 1 >= totalPages} onClick={() => updateParams({ page: page + 1 })}>Sau ›</button>
        </div>}
      </section>
    </div>
  </G16MartShell>;
}
