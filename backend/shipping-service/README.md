# Shipping Service

## 1. Introduction

Shipping Service is a microservice in the G16-Mart e-commerce system. It manages shipment information, delivery status, and shipment tracking.

Main functions:
- Create shipment records.
- View shipments.
- Track shipments using tracking codes.
- Update shipment delivery status.
- Store shipment status history.

## 2. Technologies

- Java
- Spring Boot
- Spring Security
- JWT authentication
- PostgreSQL
- Maven

## 3. Main APIs

| Method | Endpoint | Description |
|---|---|---|
| GET | `/api/shipping/me` | Get shipments of the current customer |
| GET | `/api/admin/shipments` | Get all shipments |
| GET | `/api/shipping/me/{id}` | Get a shipment by ID |
| GET | `/api/shipping/track/{trackingCode}` | Track a shipment |
| POST | `/api/admin/shipments` | Create a shipment |
| PATCH | `/api/admin/shipments/{id}/status` | Update shipment status |

## 4. Shipment Status

The service supports the following shipment statuses:

- `WAITING_PICKUP`
- `PICKED_UP`
- `IN_TRANSIT`
- `OUT_FOR_DELIVERY`
- `DELIVERED`
- `DELIVERY_FAILED`
- `RETURNED`

Shipment status changes follow predefined transition rules. For example, a shipment can move from `WAITING_PICKUP` to `PICKED_UP`.

`DELIVERED` and `RETURNED` are terminal statuses and cannot be changed to another status.

## 5. Tracking

When a shipment is created, the service generates a tracking code with the `SP-` prefix.

Customers can use the tracking code through:

`GET /api/shipping/track/{trackingCode}`

The service also records shipment status events to maintain delivery history.

## 6. Database

The service uses PostgreSQL to store shipment information and tracking events.

Database migration scripts are located at:

`src/main/resources/db/migration/`

## 7. Security

The service uses Spring Security and JWT-based authentication.

Customer APIs provide access to the current customer's shipments. Administrative APIs are protected by configured access permissions.

## 8. Limitations

The current implementation manages shipment records and status tracking inside the system. It does not establish an integration with an external shipping carrier.