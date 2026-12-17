import { defineConfig, loadEnv } from "vite";
import react from "@vitejs/plugin-react";

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), "");
  return {
    plugins: [react()],
    server: {
      // npm run dev: chuyển /api tới API Gateway để trình duyệt chỉ làm việc với một origin
      proxy: {
        "/api": {
          target: env.VITE_DEV_GATEWAY_URL || "http://localhost:8080",
          changeOrigin: false,
        },
      },
    },
  };
});
