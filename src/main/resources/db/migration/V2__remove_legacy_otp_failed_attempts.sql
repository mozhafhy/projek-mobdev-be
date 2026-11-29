-- Remove legacy OTP attempt counters.
-- Failed-attempt tracking is now handled by the OTP throttle tables.
ALTER TABLE IF EXISTS parent_otps
    DROP COLUMN IF EXISTS failed_attempts;

ALTER TABLE IF EXISTS child_otps
    DROP COLUMN IF EXISTS failed_attempts;
