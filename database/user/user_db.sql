-- =====================================================================
-- G16-Mart – User Service database (hồ sơ cá nhân, sổ địa chỉ)
-- DBMS: PostgreSQL 13+
--
-- Cách chạy (database rỗng, tên "users" như trong docker-compose.yml):
--   CREATE DATABASE users;
--   psql -U postgres -d users -f user/user_db.sql
--
-- LƯU Ý QUAN TRỌNG
-- * Đây là bản tổng hợp, chỉ để xem / chạy tay. Nguồn chuẩn là migration Flyway trong
--   backend/user-service/src/main/resources/db/ (migration/V1__init.sql +
--   vendor/postgresql/V2__one_default_address.sql). Sửa schema thì viết migration mới bên
--   backend, rồi cập nhật file này cho khớp.
-- * KHÔNG chạy file này vào database mà user-service sẽ dùng: service tự tạo bảng bằng Flyway.
-- * user_id = claim "sub" trong JWT do Auth Service cấp. Không có khoá ngoại sang database của
--   Auth vì mỗi service sở hữu database riêng (database-per-service).
-- =====================================================================

BEGIN;

CREATE TABLE profiles (
    user_id     UUID         PRIMARY KEY,
    full_name   VARCHAR(100),
    -- Số điện thoại MÃ HOÁ AES-256-GCM ở tầng ứng dụng: "v1:<base64(iv|ciphertext|tag)>".
    phone_enc   VARCHAR(255),
    dob         DATE,
    birth_year  INT,
    gender      VARCHAR(10),
    address     VARCHAR(255),
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    -- Optimistic locking: 2 request sửa cùng lúc -> request sau bị từ chối thay vì ghi đè.
    version     BIGINT       NOT NULL,
    CONSTRAINT ck_profiles_gender CHECK (gender IS NULL OR gender IN ('MALE', 'FEMALE', 'OTHER'))
);

CREATE TABLE addresses (
    id          UUID         PRIMARY KEY,
    user_id     UUID         NOT NULL REFERENCES profiles (user_id) ON DELETE CASCADE,
    receiver    VARCHAR(100) NOT NULL,
    phone_enc   VARCHAR(255) NOT NULL,
    line1       VARCHAR(200) NOT NULL,
    ward        VARCHAR(100) NOT NULL,
    district    VARCHAR(100) NOT NULL,
    province    VARCHAR(100) NOT NULL,
    is_default  BOOLEAN      NOT NULL,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    version     BIGINT       NOT NULL
);
-- Mọi truy vấn địa chỉ đều lọc theo user_id (chống IDOR) -> cần index.
CREATE INDEX idx_addresses_user ON addresses (user_id);

-- Mỗi người dùng có TỐI ĐA MỘT địa chỉ mặc định (partial unique index, chỉ PostgreSQL có).
CREATE UNIQUE INDEX uq_addresses_one_default ON addresses (user_id) WHERE is_default;

COMMIT;

-- Kiểm tra nhanh:
--   SELECT table_name FROM information_schema.tables
--   WHERE table_schema = 'public' AND table_type = 'BASE TABLE' ORDER BY table_name;
--   -> addresses, profiles
