-- Run once on existing databases: stop the old backend, run this, then start the new one.
-- Hibernate ddl-auto=update never drops columns, and the old NOT NULL column blocks new OTP inserts.
ALTER TABLE IF EXISTS parent_otps DROP COLUMN IF EXISTS failed_attempts;
ALTER TABLE IF EXISTS child_otps DROP COLUMN IF EXISTS failed_attempts;
