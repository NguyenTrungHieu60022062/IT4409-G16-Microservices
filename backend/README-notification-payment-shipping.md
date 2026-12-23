# Notification, Payment, and Shipping Services

The three Spring Boot services follow the Auth/User layout: Java 21, PostgreSQL, Flyway migrations, stateless RS256 JWT validation through Auth Service JWKS, and role checks from the `roles` claim. Each service is split into `web` (controllers, request validation) → `service` (business rules, transactions) → `repository` (all SQL, via `JdbcTemplate`). In Docker Compose they are reached through the API Gateway (`/api/notifications`, `/api/payments`, `/api/shipping`, ...), not on their own published ports. Add the three database passwords from `.env.example` to `.env` before starting Compose.

## Notification Service (`:8083`)

- `GET /api/notifications/me?unreadOnly=false` — list the signed-in user's notifications.
- `PATCH /api/notifications/me/{recipientId}/read` — mark one of the signed-in user's notifications as read.
- `POST /api/admin/notifications` — create a notification for recipient UUIDs. Requires ADMIN.
- `GET /api/admin/notifications/summary` — delivery totals. Requires ADMIN.
- `GET /api/admin/notifications` — recent recipient delivery rows. Requires ADMIN.

Create body: `{"title":"Order confirmed","content":"Your order is confirmed.","type":"ORDER_CONFIRMATION","recipientIds":["<user-uuid>"]}`.

Creation queues recipients as `PENDING`; email/push delivery is not implemented, so the service does not claim that messages were sent.

## Payment Service (`:8084`)

- `POST /api/admin/payments` — create a pending payment from trusted order data. Requires ADMIN because this repository has no Order Service to verify the order owner or calculate the authoritative amount.
- `GET /api/payments/me` and `GET /api/payments/me/{id}` — list or read only the signed-in user's payments.
- `POST /api/admin/payments/{id}/status` — move a pending payment to `SUCCESS` or `FAILED`. Requires ADMIN.
- `GET /api/admin/payments` — recent payments. Requires ADMIN.
- `GET /api/admin/refunds` — recent refunds; optionally filter with `?paymentId=<uuid>`. Requires ADMIN.
- `POST /api/admin/payments/{id}/refunds` — request a refund. Requires ADMIN.
- `PATCH /api/admin/refunds/{refundId}/status` — finalize a pending refund. Requires ADMIN; successful refund totals are checked under a payment row lock.

- `POST /internal/payments`, `GET /internal/payments/orders/{orderId}`, `POST /internal/payments/orders/{orderId}/complete`, `POST /internal/payments/orders/{orderId}/cancel` — used by Order Service only, authenticated with the `X-Internal-Service-Token` header (`ORDER_SERVICE_TOKEN`), not a JWT. Idempotent per order; see `README-order.md`.

After a payment becomes `SUCCESS` (VNPay or admin), Payment Service calls `POST /internal/orders/{orderId}/payment-status` on `ORDER_SERVICE_URL` (same `ORDER_SERVICE_TOKEN`), so a prepaid order moves to `CONFIRMED` by itself. Failures are only logged; Order Service re-syncs periodically.

Payment creation body: `{"orderId":"<order-uuid>","customerId":"<user-uuid>","amount":125000,"paymentMethod":"BANK_TRANSFER"}`. No card credentials are accepted or stored. Payment provider integration is not included; status changes are administrative.

## Shipping Service (`:8085`)

- `GET /api/shipping/me` and `GET /api/shipping/me/{id}` — list or read the signed-in user's shipments.
- `GET /api/shipping/track/{trackingCode}` — public tracking timeline. The response excludes receiver contact details and address.
- `POST /api/admin/shipments` — create a shipment. Requires ADMIN.
- `GET /api/admin/shipments` — recent shipments. Requires ADMIN.
- `PATCH /api/admin/shipments/{id}/status` — advance the shipment through valid states and append an event. Requires ADMIN.

- `POST /internal/shipments`, `GET /internal/shipments/orders/{orderId}` — used by Order Service only (`X-Internal-Service-Token`); creating returns the existing shipment for the order if there is one.

After a status change commits, Shipping Service reports `PICKED_UP`, `IN_TRANSIT`, `OUT_FOR_DELIVERY` and `DELIVERED` to Order Service (`POST /internal/orders/{orderId}/shipment-status` on `ORDER_SERVICE_URL`, same `ORDER_SERVICE_TOKEN`), so the order moves to `SHIPPING` / `COMPLETED` by itself. Failures are only logged; Order Service re-syncs periodically.

Shipment creation body: `{"orderId":"<order-uuid>","customerId":"<user-uuid>","carrier":"Carrier","receiverName":"Name","receiverPhone":"0900000000","shippingAddress":"Address"}`. Carrier integration is not included. Shipment ownership uses `customer_id`, which is local to the Shipping database and has no cross-service foreign key.

## Running

Set unique values for `NOTIFICATION_DB_PASSWORD`, `PAYMENT_DB_PASSWORD`, and `SHIPPING_DB_PASSWORD` in `.env` (payment and shipping also need `ORDER_SERVICE_TOKEN`), then run `docker compose up -d --build`. Flyway initializes each service database on startup.

Tests: `mvn verify`. Repository/service tests run real SQL against an embedded PostgreSQL 17 (`io.zonky.test:embedded-postgres`), so no Docker or local database is needed.
