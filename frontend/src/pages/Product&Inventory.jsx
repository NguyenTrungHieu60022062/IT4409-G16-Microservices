import { useCallback, useEffect, useState } from "react";
import { Link, useNavigate, useSearchParams } from "react-router-dom";
import G16MartShell from "../components/G16MartShell.jsx";
import { authApi, cartApi, productApi } from "../api/authClient.js";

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
    if (!window.confirm(`Lưu trữ sản phẩm "${product.name}"? Sản phẩm sẽ không còn được bán.`)) return;
    setError(""); setMessage("");
    try { await productApi.archive(product.id); setMessage("Đã lưu trữ sản phẩm."); await load(); }
    catch (err) { setError(err.message || "Không lưu trữ được sản phẩm."); }
  }

  const totalPages = data.totalPages || Math.ceil((data.total || 0) / (data.size || 12));

  return <G16MartShell>
    <section className="page-head"><div className="container">
      <div className="crumbs"><span>Trang chủ</span><span className="sep">›</span><span>Sản phẩm</span></div>
      <h1>Sản phẩm &amp; tồn kho</h1>
      <p>{admin ? "Quản lý danh mục, sản phẩm và tồn kho." : "Duyệt sản phẩm và thêm vào giỏ hàng."}</p>
    </div></section>
    <div className="container">
      {error && <div className="alert alert--error" role="alert">{error}</div>}
      {message && <div className="alert alert--success" role="status">{message} <Link to="/cart">Xem giỏ hàng</Link></div>}

      {admin && <section className="panel"><div className="panel-head"><div><h2>Thêm danh mục</h2></div></div>
        <form onSubmit={createCategory}><div className="field-row">
          <div className="field"><label htmlFor="cat-name">Tên danh mục</label><input id="cat-name" required maxLength={120} value={catForm.name} onChange={(e) => setCatForm({ ...catForm, name: e.target.value })} /></div>
          <div className="field"><label htmlFor="cat-desc">Mô tả</label><input id="cat-desc" maxLength={1000} value={catForm.description} onChange={(e) => setCatForm({ ...catForm, description: e.target.value })} /></div>
        </div><button className="btn btn--indigo" disabled={busy}>Tạo danh mục</button></form></section>}

      {admin && <section className="panel"><div className="panel-head"><div><h2>Thêm sản phẩm</h2><p>Tồn kho ban đầu là 0, dùng “Điều chỉnh kho” để nhập hàng.</p></div></div>
        <form onSubmit={createProduct}>
          <div className="field-row">
            <div className="field"><label htmlFor="p-cat">Danh mục</label><select id="p-cat" required value={form.categoryId} onChange={(e) => setForm({ ...form, categoryId: e.target.value })}><option value="">— Chọn —</option>{categories.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}</select></div>
            <div className="field"><label htmlFor="p-name">Tên sản phẩm</label><input id="p-name" required maxLength={200} value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} /></div>
            <div className="field"><label htmlFor="p-sku">SKU</label><input id="p-sku" required maxLength={64} value={form.sku} onChange={(e) => setForm({ ...form, sku: e.target.value })} /></div>
          </div>
          <div className="field-row">
            <div className="field"><label htmlFor="p-price">Giá bán (VND)</label><input id="p-price" type="number" min="0" step="1" required value={form.price} onChange={(e) => setForm({ ...form, price: e.target.value })} /></div>
            <div className="field"><label htmlFor="p-orig">Giá gốc (VND)</label><input id="p-orig" type="number" min="0" step="1" value={form.originalPrice} onChange={(e) => setForm({ ...form, originalPrice: e.target.value })} /></div>
            <div className="field"><label htmlFor="p-desc">Mô tả</label><input id="p-desc" maxLength={5000} value={form.description} onChange={(e) => setForm({ ...form, description: e.target.value })} /></div>
          </div>
          <button className="btn btn--indigo" disabled={busy}>{busy ? "Đang tạo…" : "Tạo sản phẩm"}</button>
        </form></section>}

      <section className="panel">
        <div className="panel-head"><div><h2>Danh sách sản phẩm</h2><p>{data.total || 0} sản phẩm</p></div><button type="button" className="btn btn--ghost" onClick={load} disabled={loading}>Tải lại</button></div>
        <form onSubmit={(e) => { e.preventDefault(); updateParams({ q: searchText.trim() }); }}>
          <div className="field-row">
            <div className="field"><label htmlFor="f-q">Tìm kiếm</label><input id="f-q" value={searchText} onChange={(e) => setSearchText(e.target.value)} maxLength={100} /></div>
            <div className="field"><label htmlFor="f-cat">Danh mục</label><select id="f-cat" value={categoryId} onChange={(e) => updateParams({ category: e.target.value })}><option value="">Tất cả</option>{categories.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}</select></div>
            <div className="field"><label htmlFor="f-sort">Sắp xếp</label><select id="f-sort" value={sort} onChange={(e) => updateParams({ sort: e.target.value })}>
              <option value="createdAt:desc">Mới nhất</option><option value="price:asc">Giá tăng dần</option><option value="price:desc">Giá giảm dần</option><option value="name:asc">Tên A–Z</option></select></div>
          </div>
          <button className="btn btn--ghost">Tìm</button>
        </form>
        {loading ? <p role="status">Đang tải…</p> : <div style={{ overflowX: "auto" }}>
          <table><thead><tr><th>Sản phẩm</th><th>SKU</th><th>Danh mục</th><th>Giá</th><th>Còn hàng</th><th>Thao tác</th></tr></thead>
            <tbody>{(data.items || []).map((p) => { const s = stock[p.id]; const inStock = s ? s.inStock : null; return <tr key={p.id}>
              <td>{p.name}</td><td>{p.sku}</td><td>{p.categoryName}</td>
              <td className="price">{money(p.price)}{p.originalPrice && Number(p.originalPrice) > Number(p.price) && <><br /><s>{money(p.originalPrice)}</s></>}</td>
              <td>{s ? (inStock ? `${s.availableQuantity}` : "Hết hàng") : "—"}</td>
              <td><div style={{ display: "flex", gap: 8, flexWrap: "wrap" }}>
                <button className="btn btn--ghost btn--sm" disabled={inStock === false} onClick={() => addToCart(p)}>Thêm vào giỏ</button>
                {admin && <><button className="btn btn--ghost btn--sm" onClick={() => adjust(p)}>Điều chỉnh kho</button><button className="btn btn--ghost btn--sm" onClick={() => archive(p)}>Lưu trữ</button></>}
              </div></td></tr>; })}</tbody></table>
          {(data.items || []).length === 0 && <p>Không có sản phẩm phù hợp.</p>}
        </div>}
        {totalPages > 1 && <div style={{ display: "flex", gap: 8, alignItems: "center", marginTop: 12 }}>
          <button className="btn btn--ghost btn--sm" disabled={page <= 0} onClick={() => updateParams({ page: page - 1 })}>‹ Trước</button>
          <span>Trang {page + 1} / {totalPages}</span>
          <button className="btn btn--ghost btn--sm" disabled={page + 1 >= totalPages} onClick={() => updateParams({ page: page + 1 })}>Sau ›</button>
        </div>}
      </section>
    </div>
  </G16MartShell>;
}
