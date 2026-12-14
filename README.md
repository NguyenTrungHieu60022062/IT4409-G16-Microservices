
# IT4409-G16 — G16-Mart Microservices

## 1. Introduction

G16-Mart is a full-stack e-commerce application built using a microservices architecture.

The system supports user authentication, product management, shopping carts, order processing, payments, shipping, and notifications.

### Technology Stack

- **Backend:** Spring Boot 3.5, Java 21
- **Frontend:** React, Vite
- **Database:** PostgreSQL
- **Authentication:** JWT RS256, JWKS
- **Deployment:** Docker, Docker Compose
- **Backend Architecture:** Microservices, Database per Service

---

## 2. System Architecture

The system consists of 9 backend services and 1 frontend application.

| Service | Port | Database | Responsibility |
|---|---:|---|---|
| Gateway Service | 8080 | - | API routing and request forwarding |
| Auth Service | 8081 | auth | Authentication, JWT and authorization |
| User Service | 8082 | users | User profiles and addresses |
| Notification Service | 8083 | notification | User and admin notifications |
| Payment Service | 8084 | payment | Payments and refunds |
| Shipping Service | 8085 | shipping | Shipment and delivery tracking |
| Product Service | 8086 | product | Products, categories and inventory |
| Cart Service | 8087 | cart_db | Shopping cart management |
| Order Service | 8088 | order_db | Order processing and management |
| Frontend | 5173 | - | React web application |

### 2.1. Request Flow

The application uses the following communication flow:

1. Users access the application through the React frontend.
2. The frontend sends API requests to the Gateway using `/api/**`.
3. The Gateway routes requests to the appropriate backend service.
4. Each service validates authentication and processes business logic.
5. The service accesses its own database and returns the response.

The browser communicates only with the frontend and API Gateway. Backend services and databases remain inside the Docker network.

### 2.2. Security

The system implements several security mechanisms:

- JWT authentication using RS256.
- JWKS for public key distribution and token verification.
- Role-Based Access Control (RBAC).
- Internal service authentication using `X-Internal-Service-Token`.
- AES-256-GCM encryption for phone numbers in User Service.
- Separate databases for each microservice.

The Gateway removes client-provided `X-Internal-Service-Token` headers. Internal endpoints under `/internal/**` are not exposed through external Gateway routes.

Each backend service independently validates access tokens using Auth Service JWKS.

---

## 3. Main Features

### 3.1. Authentication and User Management

- User registration and login.
- Access Token and Refresh Token management.
- Automatic token refresh with token rotation.
- Role-based authorization.
- User profile management.
- Address book management.

### 3.2. Product Management

- Product category management.
- Product creation, updating and deletion.
- Inventory management.
- Stock adjustments.
- Inventory reservation during order creation.

### 3.3. Shopping Cart

- Add products to cart.
- Update product quantities.
- Remove products from cart.
- View shopping cart items.

### 3.4. Order Management

- Create orders from shopping carts or direct requests.
- Validate and reserve product inventory.
- Manage order statuses.
- Automatically expire pending orders.
- Automatically complete orders after successful delivery.

### 3.5. Payment Management

- Create payment transactions.
- Track payment statuses.
- Process refunds.
- Manage payment records.

### 3.6. Shipping Management

- Create shipments after order confirmation.
- Track shipment statuses.
- Synchronize delivery updates with Order Service.
- Handle successful and failed deliveries.

### 3.7. Notification Management

- Manage user notifications.
- Manage administrator notifications.

---

## 4. Business Workflows

### 4.1. User Authentication

1. The user registers an account.
2. Auth Service validates the account information.
3. After successful login, the service issues an Access Token and Refresh Token.
4. The frontend uses the Access Token to access protected APIs.
5. When the Access Token expires, the Refresh Token is used to obtain a new token.

JWT configuration:

| Property | Value |
|---|---|
| Algorithm | RS256 |
| Issuer | `g16-auth-service` |
| Audience | `g16-api` |

### 4.2. Order Processing

The order processing workflow consists of the following steps:

1. The customer adds products to the shopping cart.
2. Order Service retrieves the cart information.
3. Order Service requests Product Service to validate and reserve inventory.
4. Order Service calls Payment Service to create a payment transaction.
5. After order confirmation, Order Service requests Shipping Service to create a shipment.
6. Shipping Service sends delivery status updates back to Order Service.

Order status synchronization:

- When a shipment is picked up, the order changes to `SHIPPING`.
- When a shipment reaches `DELIVERED`, the order automatically changes to `COMPLETED`.
- For Cash on Delivery (COD), successful delivery also records the payment as collected.

Order Service includes a reconciliation job to synchronize shipment and order statuses if a status notification fails.

---

## 5. Running the Application

### 5.1. Prerequisites

Make sure the following tools are installed:

- Docker
- Docker Compose
- Git

### 5.2. Clone the Repository

```bash
git clone <repository-url>
cd IT4409-G16-Microservices
```

### 5.3. Environment Configuration

Create the environment configuration file:

```bash
cp .env.example .env
```

Generate secure random values:

```bash
openssl rand -base64 24
openssl rand -base64 32
```

Configure the generated values in `.env`:

- Database passwords.
- `ORDER_SERVICE_TOKEN`.
- `USER_PII_KEY`.

Do not commit the `.env` file or expose sensitive credentials.

### 5.4. Start the Application

Build and start all services:

```bash
docker compose up -d --build
```

Check container status:

```bash
docker compose ps
```

Access the application:

| Component | URL |
|---|---|
| Frontend | http://localhost:5173 |
| API Gateway | http://localhost:8080 |

Only the frontend and API Gateway are exposed to the host machine. Other backend services and databases run inside the Docker network.

### 5.5. Stop the Application

```bash
docker compose down
```

To remove containers and database volumes:

```bash
docker compose down -v
```

**Warning:** The `-v` option permanently removes the data stored in Docker volumes.

---

## 6. Initial Administrator Setup

To create the first administrator account:

1. Start the application.
2. Register a normal user account through the frontend.
3. Open `.env` and configure:

```env
AUTH_BOOTSTRAP_ADMIN_EMAIL=your-email@example.com
```

4. Restart Auth Service:

```bash
docker compose up -d auth-service
```

5. Remove the `AUTH_BOOTSTRAP_ADMIN_EMAIL` value from `.env` after the administrator account has been created.

This bootstrap mechanism only works when the system does not already have an ADMIN account.

Administrators can access `/products` to manage product categories, products and inventory.

---

## 7. Local Development

For individual service development, install:

- Java 21
- Maven
- Node.js and npm
- PostgreSQL

### 7.1. Run a Backend Service

Navigate to the service directory:

```bash
cd backend/<service-name>
mvn spring-boot:run
```

Configure the required database environment variables:

```env
DB_URL=
DB_USER=
DB_PASSWORD=
```

Each service must connect to its own PostgreSQL database.

### 7.2. Run API Gateway

```bash
cd backend/gateway-service
mvn spring-boot:run
```

Gateway URL:

```text
http://localhost:8080
```

Backend service addresses can be configured using the corresponding `*_SERVICE_URL` environment variables.

### 7.3. Run Frontend

```bash
cd frontend
npm install
npm run dev
```

Frontend URL:

```text
http://localhost:5173
```

The frontend sends API requests through `/api/**`, which are proxied to the Gateway at port 8080.

To use a different Gateway address, configure `VITE_API_BASE_URL` in the frontend environment file.

---

## 8. Testing and CI

### 8.1. Backend Testing

Run the following command inside each backend service directory:

```bash
mvn verify
```

Testing implementation:

- Gateway routing tests use MockWebServer.
- Payment, Shipping and Notification repository/service tests use embedded PostgreSQL.
- Backend services include tests for business logic and data access.

### 8.2. Frontend Build

Run the following commands inside the frontend directory:

```bash
npm install
npm run build
```

### 8.3. GitHub Actions

The project uses GitHub Actions to automatically:

- Build and test the Gateway.
- Build and test all 8 backend services.
- Build the frontend application.
- Validate the `docker-compose.yml` configuration.

Maven dependencies are cached separately for each service.

---

## 9. Project Documentation

Additional technical documentation is available in the following files:

| File | Description |
|---|---|
| `backend/README-auth-user.md` | Authentication, User Service and JWT |
| `backend/README-order.md` | Order processing and business logic |
| `backend/README-notification-payment-shipping.md` | Notification, Payment and Shipping |
| `database/README.md` | Reference SQL scripts |
| `frontend/README.md` | Frontend structure and instructions |

Database schemas are managed using Flyway migrations within each service.

---

## 10. Future Improvements

The following improvements are planned:

- Automatically confirm prepaid orders when payment status changes to `SUCCESS`.
- Automatically handle orders when shipments reach `DELIVERY_FAILED` or `RETURNED`.
- Integrate Notification Service with other services to send automatic order status notifications.
- Add global rate limiting to API Gateway.
- Implement early JWT validation at API Gateway.
- Add Maven Wrapper to Order, Payment, Shipping and Notification services.

---

## 11. Conclusion

G16-Mart demonstrates the implementation of a microservices-based e-commerce application.

The project focuses on service independence, database isolation, secure service-to-service communication and automated order processing.

It provides practical experience with Spring Boot, React, PostgreSQL, Docker, JWT authentication and distributed system design.
