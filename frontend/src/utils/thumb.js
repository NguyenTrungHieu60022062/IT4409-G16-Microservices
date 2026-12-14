// Màu nền ô ảnh sản phẩm (API chưa có ảnh): chọn ổn định theo tên danh mục/sản phẩm.
const THUMB_COLORS = [
  "linear-gradient(135deg, #4F46E5, #7C3AED)", "linear-gradient(135deg, #0EA5E9, #2563EB)",
  "linear-gradient(135deg, #F97316, #E11D48)", "linear-gradient(135deg, #10B981, #0D9488)",
  "linear-gradient(135deg, #0F172A, #334155)", "linear-gradient(135deg, #EC4899, #8B5CF6)",
];
export const thumbColor = (key) => THUMB_COLORS[[...(key || "")].reduce((h, c) => (h * 31 + c.codePointAt(0)) >>> 0, 7) % THUMB_COLORS.length];
