-- Bổ sung năm sinh, giới tính và địa chỉ liên hệ trên hồ sơ cá nhân.
ALTER TABLE profiles ADD COLUMN birth_year INT;
ALTER TABLE profiles ADD COLUMN gender VARCHAR(10);
ALTER TABLE profiles ADD COLUMN address VARCHAR(255);
ALTER TABLE profiles ADD CONSTRAINT ck_profiles_gender CHECK (gender IS NULL OR gender IN ('MALE', 'FEMALE', 'OTHER'));
