# ---- build ----
FROM node:22-alpine AS build
WORKDIR /app
COPY package.json package-lock.json ./
RUN npm ci
COPY . .
# URL backend mà TRÌNH DUYỆT gọi tới (mặc định: các port đã publish trên localhost)
ARG VITE_AUTH_API_URL=http://localhost:8081
ARG VITE_USER_API_URL=http://localhost:8082
ARG VITE_NOTIFICATION_API_URL=http://localhost:8083
ARG VITE_PAYMENT_API_URL=http://localhost:8084
ARG VITE_SHIPPING_API_URL=http://localhost:8085
ARG VITE_PRODUCT_API_URL=http://localhost:8086
ARG VITE_CART_API_URL=http://localhost:8087
ARG VITE_ORDER_API_URL=http://localhost:8088
ENV VITE_AUTH_API_URL=$VITE_AUTH_API_URL VITE_USER_API_URL=$VITE_USER_API_URL \
    VITE_NOTIFICATION_API_URL=$VITE_NOTIFICATION_API_URL VITE_PAYMENT_API_URL=$VITE_PAYMENT_API_URL \
    VITE_SHIPPING_API_URL=$VITE_SHIPPING_API_URL VITE_PRODUCT_API_URL=$VITE_PRODUCT_API_URL \
    VITE_CART_API_URL=$VITE_CART_API_URL VITE_ORDER_API_URL=$VITE_ORDER_API_URL
RUN npm run build

# ---- runtime ----
FROM nginxinc/nginx-unprivileged:alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=build /app/dist /usr/share/nginx/html
EXPOSE 8080
