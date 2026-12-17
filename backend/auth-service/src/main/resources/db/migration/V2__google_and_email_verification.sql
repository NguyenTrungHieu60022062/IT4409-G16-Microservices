-- Mở rộng bảng users cho đăng nhập Google OIDC và mã OTP xác thực Gmail (không cần sinh thêm bảng phụ).
ALTER TABLE users ALTER COLUMN password_hash DROP NOT NULL;

ALTER TABLE users ADD COLUMN email_verified BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE users ADD COLUMN email_verified_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE users ADD COLUMN google_sub VARCHAR(64);
ALTER TABLE users ADD CONSTRAINT uq_users_google_sub UNIQUE (google_sub);

ALTER TABLE users ADD COLUMN verification_code_hash VARCHAR(64);
ALTER TABLE users ADD COLUMN verification_attempts INT NOT NULL DEFAULT 0;
ALTER TABLE users ADD COLUMN verification_sent_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE users ADD COLUMN verification_expires_at TIMESTAMP WITH TIME ZONE;

UPDATE users SET email_verified = TRUE, email_verified_at = CURRENT_TIMESTAMP WHERE role = 'ADMIN';
