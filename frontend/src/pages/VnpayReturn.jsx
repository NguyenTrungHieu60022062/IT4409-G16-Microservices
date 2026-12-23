import { useEffect, useState } from "react";
import { Link, useLocation } from "react-router-dom";
import G16MartShell from "../components/G16MartShell.jsx";
import { paymentApi } from "../api/authClient.js";

const money = (value) => new Intl.NumberFormat("vi-VN", { style: "currency", currency: "VND" }).format(value || 0);

// VNPay chuyển trình duyệt về đây kèm kết quả; backend kiểm chữ ký rồi mới tin kết quả.
export default function VnpayReturn() {
  const { search } = useLocation();
  const [result, setResult] = useState(null);
  const [error, setError] = useState("");

  useEffect(() => {
    let cancelled = false;
    if (!search.includes("vnp_")) { setError("Không có dữ liệu trả về từ VNPay."); return undefined; }
    paymentApi.vnpayReturn(search)
      .then((data) => { if (!cancelled) setResult(data); })
      .catch((err) => { if (!cancelled) setError(err.message || "Không kiểm tra được kết quả thanh toán."); });
    return () => { cancelled = true; };
  }, [search]);

  const ok = result?.valid && result?.paid;
  return <G16MartShell>
    <section className="page-head"><div className="container"><div className="crumbs"><span>Trang chủ</span><span className="sep">›</span><span>Thanh toán</span></div><h1>Kết quả thanh toán VNPay</h1></div></section>
    <div className="container">
      <section className="panel">
        {error && <div className="alert alert--error" role="alert">{error}</div>}
        {!error && !result && <p role="status">Đang kiểm tra kết quả với hệ thống…</p>}
        {result && !result.valid && <div className="alert alert--error" role="alert">Kết quả không hợp lệ: {result.message}. Giao dịch chưa được ghi nhận.</div>}
        {result?.valid && <>
          <div className={`alert ${ok ? "alert--success" : "alert--error"}`} role="status">
            {ok ? result.refunding
              ? "Đã nhận tiền, nhưng đơn hàng đã bị hủy hoặc hết hạn trước khi bạn thanh toán xong. Hệ thống đã tạo yêu cầu hoàn lại toàn bộ số tiền."
              : "Thanh toán thành công." : `Thanh toán không thành công: ${result.message}. Bạn có thể thanh toán lại ở trang Thanh toán.`}
          </div>
          <table><tbody>
            <tr><th>Mã giao dịch</th><td>{result.transactionCode}</td></tr>
            <tr><th>Đơn hàng</th><td>{result.orderId}</td></tr>
            <tr><th>Số tiền</th><td className="price">{money(result.amount)}</td></tr>
            <tr><th>Mã phản hồi VNPay</th><td>{result.responseCode}</td></tr>
          </tbody></table>
        </>}
        <div style={{ display: "flex", gap: 8, marginTop: 16 }}>
          <Link className="btn btn--indigo" to="/payments">Về trang thanh toán</Link>
          <Link className="btn btn--ghost" to="/orders">Xem đơn hàng</Link>
        </div>
      </section>
    </div>
  </G16MartShell>;
}
