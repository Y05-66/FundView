-- V15: 性能优化索引
-- 温度计查询优化：按日期+估算类型查询
CREATE INDEX idx_fund_nav_date_estimate_return ON fund_nav (nav_date, is_estimate, daily_return);

-- 排行榜查询优化：按日期+估算类型+基金代码
CREATE INDEX idx_fund_nav_date_code ON fund_nav (nav_date, fund_code);

-- 基金信息表：基金类型+基金代码（覆盖索引）
CREATE INDEX idx_fund_info_type_code ON fund_info (fund_type, fund_code);

-- 用户自选表：按用户ID查询优化
CREATE INDEX idx_watchlist_user ON user_watchlist (user_id);

-- 预警表：按用户ID查询优化
CREATE INDEX idx_alert_user ON user_alert (user_id);
