-- V19: 删除重复索引
-- V8 创建的 idx_fund_nav_date_return 与 V15 创建的 idx_fund_nav_date_estimate_return 完全相同
-- 删除 V8 的旧索引，保留 V15 的新索引
DROP INDEX idx_fund_nav_date_return ON fund_nav;

-- 添加覆盖索引优化 fetchDailyReturns 查询
-- 覆盖 (fund_code, nav_date, is_estimate, daily_return) 避免回表
CREATE INDEX idx_fund_nav_code_date_est_ret ON fund_nav (fund_code, nav_date, is_estimate, daily_return);
