# Notification Service

## 1. Introduction

Notification Service is a microservice in the G16-Mart e-commerce system. It manages notifications sent to users and provides APIs for viewing and tracking notification status.

Main functions:
- Create notifications for users.
- View notifications of the current user.
- Filter unread notifications.
- Mark notifications as read.
- View notification statistics.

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
| GET | `/api/notifications/me` | Get notifications of the current user |
| PATCH | `/api/notifications/me/{recipientId}/read` | Mark a notification as read |
| POST | `/api/admin/notifications` | Create a notification |
| GET | `/api/admin/notifications` | Get all notifications |
| GET | `/api/admin/notifications/summary` | Get notification statistics |

## 4. Notification Types

The service supports these notification types:

- `ORDER_CONFIRMATION`
- `PAYMENT_SUCCESS`
- `SHIPPING_UPDATE`
- `PROMOTION`

## 5. Notification Management

Administrators can create notifications with a title, content, type, and a list of recipient IDs.

The service inserts notification records for distinct recipients.

Customers can retrieve their own notifications. They can also use the `unreadOnly` query parameter to filter unread notifications.

Example:

`GET /api/notifications/me?unreadOnly=true`

Customers can mark a notification as read using the corresponding recipient ID.

## 6. Notification Statistics

Administrators can view notification statistics through:

`GET /api/admin/notifications/summary`

The summary includes:
- Total notifications
- Sent notifications
- Pending notifications
- Failed notifications

## 7. Database

The service uses PostgreSQL to store notification data and recipient information.

Database migration scripts are located at:

`src/main/resources/db/migration/`

## 8. Security

The service uses Spring Security and JWT-based authentication.

Customer APIs are designed to access notifications belonging to the current user. Administrative APIs are protected by configured access permissions.

## 9. Limitations

The current implementation manages notification records and their statuses within the system. The source code reviewed does not establish actual email or push notification delivery through an external provider.