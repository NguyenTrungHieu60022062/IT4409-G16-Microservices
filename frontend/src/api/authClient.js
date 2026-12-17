/**
 * Tầng gọi API tới các service, qua API Gateway.
 *
 * Nguyên tắc bảo mật:
 * - Access token (JWT RS256, hạn 15 phút) CHỈ giữ trong bộ nhớ RAM của module, KHÔNG lưu vào
 *   localStorage / sessionStorage để tránh bị đánh cắp nếu có lỗ hổng XSS.
 * - Refresh token nằm trong cookie HttpOnly (Path=/api/auth, SameSite=Strict) do trình duyệt tự giữ.
 * - Khi F5 trang hoặc khi access token hết hạn (401), client tự gọi /api/auth/refresh theo cơ chế
 *   single-flight (nhiều request song song dùng chung 1 lần refresh) và tự xử lý mã 409 trong
 *   khoảng ân hạn (refresh-reuse-grace) khi mở nhiều tab.
 */

// Mọi API đi qua API Gateway. Mặc định gọi cùng origin với trang (đường dẫn /api/...):
// nginx của frontend (Docker) và Vite dev server (npm run dev) chuyển /api tới gateway :8080.
// Đặt VITE_API_BASE_URL nếu gateway ở địa chỉ khác (vd http://localhost:8080).
const API_BASE = (import.meta.env.VITE_API_BASE_URL ?? "").replace(/\/$/, "");
const AUTH_BASE = API_BASE;
const USER_BASE = API_BASE;
const NOTIFICATION_BASE = API_BASE;
const PAYMENT_BASE = API_BASE;
const SHIPPING_BASE = API_BASE;
const PRODUCT_BASE = API_BASE;
const CART_BASE = API_BASE;
const ORDER_BASE = API_BASE;

let accessToken = null;
let refreshPromise = null;
let cachedUser = null;
let sessionChecked = false;
let mePromise = null;
const authListeners = new Set();

function notifyAuthListeners() {
  authListeners.forEach((fn) => {
    try {
      fn(cachedUser);
    } catch {
      // ignore listener errors
    }
  });
}

export function subscribeAuth(listener) {
  authListeners.add(listener);
  return () => authListeners.delete(listener);
}

export function getCachedUser() {
  return cachedUser;
}

export function isSessionChecked() {
  return sessionChecked;
}

export async function ensureAuthUser() {
  if (cachedUser && accessToken) return cachedUser;
  if (sessionChecked && !accessToken) return null;
  if (mePromise) return mePromise;

  mePromise = authApi
    .me()
    .catch((err) => {
      if (err?.status === 401) {
        cachedUser = null;
        sessionChecked = true;
        notifyAuthListeners();
        return null;
      }
      throw err;
    })
    .finally(() => {
      mePromise = null;
    });
  return mePromise;
}

export class ApiError extends Error {
  constructor(status, code, message, details = [], retryAfter = null) {
    super(message);
    this.name = "ApiError";
    this.status = status;
    this.code = code;
    this.details = Array.isArray(details) ? details : [];
    this.retryAfter = retryAfter;
  }
}

export function getAccessToken() {
  return accessToken;
}

export function setAccessToken(token) {
  accessToken = token || null;
}

export function clearAccessToken() {
  accessToken = null;
  cachedUser = null;
  sessionChecked = true;
  notifyAuthListeners();
}

function sleep(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

async function parseJsonSafe(res) {
  const text = await res.text();
  if (!text) return null;
  try {
    return JSON.parse(text);
  } catch {
    return null;
  }
}

function toApiError(res, payload) {
  const retryHeader = res.headers.get("Retry-After");
  const retryAfter = retryHeader ? Number.parseInt(retryHeader, 10) : null;

  if (res.status === 429) {
    const waitMsg =
      Number.isFinite(retryAfter) && retryAfter > 0
        ? ` Vui lòng thử lại sau ${retryAfter} giây.`
        : " Vui lòng đợi ít phút rồi thử lại.";
    return new ApiError(
      429,
      payload?.code || "TOO_MANY_REQUESTS",
      (payload?.message || "Bạn thao tác quá nhiều lần.") + waitMsg,
      payload?.details,
      retryAfter
    );
  }

  if (res.status >= 500 && !payload?.code) {
    return new ApiError(
      res.status,
      "SERVICE_UNAVAILABLE",
      `Máy chủ tạm thời không phản hồi (HTTP ${res.status}). Hệ thống có thể đang khởi động, vui lòng thử lại sau ít phút.`
    );
  }

  return new ApiError(
    res.status,
    payload?.code || `HTTP_${res.status}`,
    payload?.message || "Yêu cầu không thành công. Vui lòng thử lại.",
    payload?.details,
    retryAfter
  );
}

async function rawFetch(url, options) {
  try {
    return await fetch(url, options);
  } catch {
    throw new ApiError(
      0,
      "NETWORK_ERROR",
      "Không thể kết nối tới máy chủ. Vui lòng kiểm tra kết nối mạng, hoặc kiểm tra frontend và API Gateway (:8080) đã chạy chưa."
    );
  }
}

/**
 * Làm mới access token từ cookie HttpOnly refresh_token.
 * Gộp các lời gọi đồng thời vào chung một Promise; nếu gặp 409 (tab khác vừa xoay token) thì thử lại 1 lần.
 */
export async function refreshSession() {
  if (refreshPromise) return refreshPromise;

  refreshPromise = (async () => {
    for (let attempt = 0; attempt < 2; attempt++) {
      const res = await rawFetch(`${AUTH_BASE}/api/auth/refresh`, {
        method: "POST",
        credentials: "include",
        headers: { Accept: "application/json" },
      });

      if (res.ok) {
        const data = await parseJsonSafe(res);
        setAccessToken(data?.accessToken || null);
        return data?.accessToken || null;
      }

      if (res.status === 409 && attempt === 0) {
        await sleep(250);
        continue;
      }

      clearAccessToken();
      return null;
    }
    clearAccessToken();
    return null;
  })().finally(() => {
    refreshPromise = null;
  });

  return refreshPromise;
}

async function request(baseUrl, path, { method = "GET", body, auth = true, includeCredentials = false, headers: extraHeaders } = {}) {
  let token = accessToken;
  if (auth && !token) {
    token = await refreshSession();
  }
  if (auth && !token) {
    throw new ApiError(401, "UNAUTHORIZED", "Vui lòng đăng nhập để sử dụng dịch vụ này.");
  }

  const doCall = async (bearerToken) => {
    const headers = { Accept: "application/json", ...(extraHeaders || {}) };
    if (body !== undefined) {
      headers["Content-Type"] = "application/json";
    }
    if (auth && bearerToken) {
      headers.Authorization = `Bearer ${bearerToken}`;
    }
    return rawFetch(`${baseUrl}${path}`, {
      method,
      headers,
      credentials: includeCredentials ? "include" : "same-origin",
      body: body !== undefined ? JSON.stringify(body) : undefined,
    });
  };

  let res = await doCall(token);

  // Token vừa hết hạn 15 phút -> tự xoay vòng refresh token và gọi lại đúng 1 lần
  if (auth && res.status === 401) {
    const refreshed = await refreshSession();
    if (refreshed) {
      res = await doCall(refreshed);
    }
  }

  if (res.status === 204) return null;

  const payload = await parseJsonSafe(res);
  if (!res.ok) {
    throw toApiError(res, payload);
  }
  return payload;
}

// ===================================================================== Auth API (/api/auth)

export const authApi = {
  providers() {
    return request(AUTH_BASE, "/api/auth/providers", {
      method: "GET",
      auth: false,
    });
  },

  register(email, password) {
    return request(AUTH_BASE, "/api/auth/register", {
      method: "POST",
      body: { email, password },
      auth: false,
      includeCredentials: true,
    });
  },

  sendGmailCode(email) {
    return request(AUTH_BASE, "/api/auth/gmail/send-code", {
      method: "POST",
      body: { email },
      auth: false,
      includeCredentials: true,
    });
  },

  async loginWithGmailCode(email, code, rememberMe) {
    const data = await request(AUTH_BASE, "/api/auth/gmail/verify-code", {
      method: "POST",
      body: { email, code, rememberMe: Boolean(rememberMe) },
      auth: false,
      includeCredentials: true,
    });
    setAccessToken(data?.accessToken || null);
    await this.me().catch(() => null);
    return data;
  },

  verifyEmail(email, code) {
    return request(AUTH_BASE, "/api/auth/verify-email", {
      method: "POST",
      body: { email, code },
      auth: false,
      includeCredentials: true,
    });
  },

  resendVerification(email) {
    return request(AUTH_BASE, "/api/auth/resend-verification", {
      method: "POST",
      body: { email },
      auth: false,
      includeCredentials: true,
    });
  },

  async login(email, password, rememberMe) {
    const data = await request(AUTH_BASE, "/api/auth/login", {
      method: "POST",
      body: { email, password, rememberMe: Boolean(rememberMe) },
      auth: false,
      includeCredentials: true,
    });
    setAccessToken(data?.accessToken || null);
    await this.me().catch(() => null);
    return data;
  },

  async loginWithGoogle(credential, rememberMe) {
    const data = await request(AUTH_BASE, "/api/auth/google", {
      method: "POST",
      body: { credential, rememberMe: Boolean(rememberMe) },
      auth: false,
      includeCredentials: true,
    });
    setAccessToken(data?.accessToken || null);
    await this.me().catch(() => null);
    return data;
  },

  async logout() {
    try {
      await request(AUTH_BASE, "/api/auth/logout", {
        method: "POST",
        auth: false,
        includeCredentials: true,
      });
    } finally {
      clearAccessToken();
    }
  },

  async logoutAll() {
    try {
      await request(AUTH_BASE, "/api/auth/logout-all", {
        method: "POST",
        auth: true,
        includeCredentials: true,
      });
    } finally {
      clearAccessToken();
    }
  },

  async me() {
    const user = await request(AUTH_BASE, "/api/auth/me", {
      method: "GET",
      auth: true,
      includeCredentials: true,
    });
    cachedUser = user || null;
    sessionChecked = true;
    notifyAuthListeners();
    return user;
  },

  async changePassword(currentPassword, newPassword) {
    await request(AUTH_BASE, "/api/auth/change-password", {
      method: "POST",
      body: { currentPassword, newPassword },
      auth: true,
      includeCredentials: true,
    });
    clearAccessToken();
  },

  sessions() {
    return request(AUTH_BASE, "/api/auth/sessions", {
      method: "GET",
      auth: true,
      includeCredentials: true,
    });
  },

  revokeSession(sessionId) {
    return request(AUTH_BASE, `/api/auth/sessions/${encodeURIComponent(sessionId)}`, {
      method: "DELETE",
      auth: true,
      includeCredentials: true,
    });
  },
};

// ===================================================================== User API (/api/users)

export const userApi = {
  getProfile() {
    return request(USER_BASE, "/api/users/me", { method: "GET", auth: true });
  },

  updateProfile({ fullName, phone, dob, birthYear, gender, address }) {
    const parsedYear =
      birthYear !== undefined && birthYear !== null && String(birthYear).trim() !== ""
        ? Number.parseInt(String(birthYear), 10)
        : null;
    return request(USER_BASE, "/api/users/me", {
      method: "PUT",
      body: {
        fullName: fullName?.trim() ? fullName.trim() : null,
        phone: phone?.trim() ? phone.trim() : null,
        dob: dob || null,
        birthYear: Number.isFinite(parsedYear) ? parsedYear : null,
        gender: gender || null,
        address: address?.trim() ? address.trim() : null,
      },
      auth: true,
    });
  },

  listAddresses() {
    return request(USER_BASE, "/api/users/me/addresses", { method: "GET", auth: true });
  },

  createAddress(address) {
    return request(USER_BASE, "/api/users/me/addresses", {
      method: "POST",
      body: address,
      auth: true,
    });
  },

  updateAddress(id, address) {
    return request(USER_BASE, `/api/users/me/addresses/${encodeURIComponent(id)}`, {
      method: "PUT",
      body: address,
      auth: true,
    });
  },

  setDefaultAddress(id) {
    return request(USER_BASE, `/api/users/me/addresses/${encodeURIComponent(id)}/default`, {
      method: "PATCH",
      auth: true,
    });
  },

  deleteAddress(id) {
    return request(USER_BASE, `/api/users/me/addresses/${encodeURIComponent(id)}`, {
      method: "DELETE",
      auth: true,
    });
  },
};

// ===================================================================== Notification, Payment & Shipping APIs

export const notificationApi = {
  mine(unreadOnly = false) {
    return request(NOTIFICATION_BASE, `/api/notifications/me?unreadOnly=${unreadOnly}`, { auth: true });
  },
  markRead(recipientId) {
    return request(NOTIFICATION_BASE, `/api/notifications/me/${encodeURIComponent(recipientId)}/read`, { method: "PATCH", auth: true });
  },
  adminList() {
    return request(NOTIFICATION_BASE, "/api/admin/notifications", { auth: true });
  },
  summary() {
    return request(NOTIFICATION_BASE, "/api/admin/notifications/summary", { auth: true });
  },
  create({ title, content, type, recipientIds }) {
    return request(NOTIFICATION_BASE, "/api/admin/notifications", {
      method: "POST", body: { title, content, type, recipientIds }, auth: true,
    });
  },
};

export const paymentApi = {
  mine() {
    return request(PAYMENT_BASE, "/api/payments/me", { auth: true });
  },
  // VNPay Sandbox: backend tạo URL thanh toán có chữ ký; VNPay trả về trang /payments/vnpay-return của origin này
  vnpayUrl(id) {
    return request(PAYMENT_BASE, `/api/payments/me/${encodeURIComponent(id)}/vnpay`, {
      method: "POST", body: { returnOrigin: window.location.origin }, auth: true,
    });
  },
  // Gửi nguyên query string VNPay trả về để backend kiểm chữ ký và ghi nhận kết quả
  vnpayReturn(search) {
    return request(PAYMENT_BASE, `/api/payments/vnpay/return${search}`, { auth: false });
  },
  adminList() {
    return request(PAYMENT_BASE, "/api/admin/payments", { auth: true });
  },
  adminRefunds(paymentId) {
    const query = paymentId ? `?paymentId=${encodeURIComponent(paymentId)}` : "";
    return request(PAYMENT_BASE, `/api/admin/refunds${query}`, { auth: true });
  },
  create(data) {
    return request(PAYMENT_BASE, "/api/admin/payments", { method: "POST", body: data, auth: true });
  },
  updateStatus(id, status, description = "") {
    return request(PAYMENT_BASE, `/api/admin/payments/${encodeURIComponent(id)}/status`, {
      method: "POST", body: { status, description }, auth: true,
    });
  },
  requestRefund(id, amount, reason = "") {
    return request(PAYMENT_BASE, `/api/admin/payments/${encodeURIComponent(id)}/refunds`, {
      method: "POST", body: { amount: Number(amount), reason }, auth: true,
    });
  },
  updateRefund(refundId, status) {
    return request(PAYMENT_BASE, `/api/admin/refunds/${encodeURIComponent(refundId)}/status`, {
      method: "PATCH", body: { status }, auth: true,
    });
  },
};

export const shippingApi = {
  mine() {
    return request(SHIPPING_BASE, "/api/shipping/me", { auth: true });
  },
  adminList() {
    return request(SHIPPING_BASE, "/api/admin/shipments", { auth: true });
  },
  track(trackingCode) {
    return request(SHIPPING_BASE, `/api/shipping/track/${encodeURIComponent(trackingCode)}`, { auth: false });
  },
  create(data) {
    return request(SHIPPING_BASE, "/api/admin/shipments", { method: "POST", body: data, auth: true });
  },
  updateStatus(id, status, location = "", description = "") {
    return request(SHIPPING_BASE, `/api/admin/shipments/${encodeURIComponent(id)}/status`, {
      method: "PATCH", body: { status, location, description }, auth: true,
    });
  },
};

export const productApi = {
  list({ keyword, categoryId, minPrice, maxPrice, page = 0, size = 12, sortBy, direction } = {}) {
    const q = new URLSearchParams();
    if (keyword) q.set("keyword", keyword);
    if (categoryId) q.set("categoryId", categoryId);
    if (minPrice !== undefined && minPrice !== "") q.set("minPrice", minPrice);
    if (maxPrice !== undefined && maxPrice !== "") q.set("maxPrice", maxPrice);
    if (sortBy) q.set("sortBy", sortBy);
    if (direction) q.set("direction", direction);
    q.set("page", page);
    q.set("size", size);
    return request(PRODUCT_BASE, `/api/products?${q}`, { auth: false });
  },
  batch(ids) {
    if (!ids || ids.length === 0) return Promise.resolve([]);
    const q = ids.map((id) => `ids=${encodeURIComponent(id)}`).join("&");
    return request(PRODUCT_BASE, `/api/products/batch?${q}`, { auth: false });
  },
  categories() {
    return request(PRODUCT_BASE, "/api/categories?page=0&size=50", { auth: false });
  },
  create(data) {
    return request(PRODUCT_BASE, "/api/products", { method: "POST", body: data, auth: true });
  },
  archive(id) {
    return request(PRODUCT_BASE, `/api/products/${encodeURIComponent(id)}`, { method: "DELETE", auth: true });
  },
  createCategory(data) {
    return request(PRODUCT_BASE, "/api/categories", { method: "POST", body: data, auth: true });
  },
  inventory(id) {
    return request(PRODUCT_BASE, `/api/products/${encodeURIComponent(id)}/inventory`, { auth: true });
  },
  adjustInventory(id, quantityChange, description = "") {
    const idempotencyKey = globalThis.crypto?.randomUUID?.() ?? `adj-${Date.now()}-${Math.random()}`;
    return request(PRODUCT_BASE, `/api/products/${encodeURIComponent(id)}/inventory/adjustments`, {
      method: "POST", body: { quantityChange: Number(quantityChange), idempotencyKey, description }, auth: true,
    });
  },
};

export const cartApi = {
  get() {
    return request(CART_BASE, "/api/cart", { auth: true });
  },
  add(productId, quantity = 1) {
    return request(CART_BASE, "/api/cart/items", { method: "POST", body: { productId, quantity }, auth: true });
  },
  update(itemId, quantity) {
    return request(CART_BASE, `/api/cart/items/${encodeURIComponent(itemId)}`, { method: "PATCH", body: { quantity }, auth: true });
  },
  remove(itemId) {
    return request(CART_BASE, `/api/cart/items/${encodeURIComponent(itemId)}`, { method: "DELETE", auth: true });
  },
  clear() {
    return request(CART_BASE, "/api/cart/items", { method: "DELETE", auth: true });
  },
};

export const orderApi = {
  mine(status) {
    const query = status && status !== "ALL" ? `?status=${encodeURIComponent(status)}` : "";
    return request(ORDER_BASE, `/api/orders/me${query}`, { auth: true });
  },
  get(id) {
    return request(ORDER_BASE, `/api/orders/me/${encodeURIComponent(id)}`, { auth: true });
  },
  /**
   * items bỏ trống/undefined -> đặt toàn bộ giỏ hàng. idempotencyKey giữ nguyên khi bấm đặt lại
   * để không tạo đơn trùng.
   */
  create({ receiverName, receiverPhone, shippingAddress, note, paymentMethod, items }, idempotencyKey) {
    const body = { receiverName, receiverPhone, shippingAddress, note: note || null, paymentMethod: paymentMethod || null };
    if (items && items.length > 0) body.items = items;
    return request(ORDER_BASE, "/api/orders", {
      method: "POST",
      body,
      auth: true,
      headers: idempotencyKey ? { "Idempotency-Key": idempotencyKey } : undefined,
    });
  },
  cancel(id, reason = "") {
    return request(ORDER_BASE, `/api/orders/me/${encodeURIComponent(id)}/cancel`, {
      method: "POST",
      body: { reason: reason || null },
      auth: true,
    });
  },
  adminList(status) {
    const query = status && status !== "ALL" ? `?status=${encodeURIComponent(status)}` : "";
    return request(ORDER_BASE, `/api/admin/orders${query}`, { auth: true });
  },
  adminGet(id) {
    return request(ORDER_BASE, `/api/admin/orders/${encodeURIComponent(id)}`, { auth: true });
  },
  updateStatus(id, status, reason = "") {
    return request(ORDER_BASE, `/api/admin/orders/${encodeURIComponent(id)}/status`, {
      method: "PATCH",
      body: { status, reason: reason || null },
      auth: true,
    });
  },
};

// ===================================================================== Password & Session Helpers

const COMMON_WEAK = new Set([
  "12345678",
  "123456789",
  "1234567890",
  "password",
  "password1",
  "password123",
  "qwerty123",
  "qwertyuiop",
  "abc12345",
  "abcd1234",
  "iloveyou",
  "admin123",
  "letmein1",
  "welcome1",
  "matkhau123",
]);

export function evaluatePassword(rawPassword, rawEmail = "") {
  const pw = (rawPassword || "").normalize("NFKC");
  if (!pw) return { score: 0, label: "", valid: false };

  const chars = Array.from(pw);
  const len = chars.length;
  const lower = pw.toLowerCase();
  const distinct = new Set(chars).size;

  if (len < 8) {
    return { score: 1, label: `Cần thêm ${8 - len} ký tự nữa (tối thiểu 8 ký tự).`, valid: false };
  }
  if (len > 128) {
    return { score: 1, label: "Mật khẩu không được dài quá 128 ký tự.", valid: false };
  }
  if (distinct <= 2) {
    return { score: 1, label: "Mật khẩu không được chỉ lặp lại một vài ký tự.", valid: false };
  }
  if (COMMON_WEAK.has(lower)) {
    return { score: 1, label: "Mật khẩu này quá phổ biến và dễ bị đoán.", valid: false };
  }

  const normalizedEmail = (rawEmail || "").trim().toLowerCase();
  if (normalizedEmail) {
    const atIdx = normalizedEmail.indexOf("@");
    const localPart = atIdx >= 0 ? normalizedEmail.slice(0, atIdx) : normalizedEmail;
    if (lower === normalizedEmail || (localPart.length >= 4 && lower.includes(localPart))) {
      return { score: 1, label: "Mật khẩu không được chứa tên tài khoản của bạn.", valid: false };
    }
  }

  let variety = 0;
  if (/\p{Ll}/u.test(pw)) variety++;
  if (/\p{Lu}/u.test(pw)) variety++;
  if (/\p{N}/u.test(pw)) variety++;
  if (/[^\p{L}\p{N}]/u.test(pw)) variety++;

  if (len >= 16 || (len >= 12 && variety >= 3)) {
    return { score: 4, label: "Độ mạnh: Rất tốt", valid: true };
  }
  if (len >= 12 || (len >= 10 && variety >= 2)) {
    return { score: 3, label: "Độ mạnh: Khá mạnh", valid: true };
  }
  return { score: 2, label: "Độ mạnh: Đạt yêu cầu (nên dài từ 12 ký tự để an toàn hơn)", valid: true };
}

export function describeUserAgent(ua) {
  if (!ua) return "Thiết bị không xác định";
  let browser = "Trình duyệt";
  if (/Edg\//i.test(ua)) browser = "Microsoft Edge";
  else if (/OPR\/|Opera/i.test(ua)) browser = "Opera";
  else if (/Chrome\//i.test(ua)) browser = "Google Chrome";
  else if (/Firefox\//i.test(ua)) browser = "Mozilla Firefox";
  else if (/Safari\//i.test(ua)) browser = "Safari";

  let os = "";
  if (/Windows/i.test(ua)) os = "Windows";
  else if (/Android/i.test(ua)) os = "Android";
  else if (/iPhone|iPad|iOS/i.test(ua)) os = "iOS";
  else if (/Mac OS X|Macintosh/i.test(ua)) os = "macOS";
  else if (/Linux/i.test(ua)) os = "Linux";

  return os ? `${browser} trên ${os}` : browser;
}
