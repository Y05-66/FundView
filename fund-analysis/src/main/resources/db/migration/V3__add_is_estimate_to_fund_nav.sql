-- Add is_estimate column to distinguish estimate vs actual NAV data
-- 0 = actual data (from official NAV publication)
-- 1 = estimate data (from real-time trading hours)
ALTER TABLE fund_nav ADD COLUMN is_estimate TINYINT DEFAULT 0 COMMENT '是否估值: 0-实际净值 1-实时估值' AFTER acc_return;
