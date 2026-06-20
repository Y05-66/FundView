-- 性能优化索引
-- 为 fund_nav 表添加复合索引，优化列表查询和日收益率排序

-- 1. 覆盖索引：优化 fetchDailyReturns 查询
-- WHERE fund_code IN (...) AND nav_date = ? AND is_estimate = ?
CREATE INDEX idx_fund_nav_code_date_estimate ON fund_nav (fund_code, nav_date, is_estimate);

-- 2. 优化按日期和估值类型查询
-- WHERE nav_date = ? AND is_estimate = ?
CREATE INDEX idx_fund_nav_date_estimate ON fund_nav (nav_date, is_estimate, fund_code);

-- 3. 优化排行榜查询（按日收益率排序）
-- 需要关联 fund_nav 表获取 daily_return
CREATE INDEX idx_fund_nav_date_return ON fund_nav (nav_date, is_estimate, daily_return);
