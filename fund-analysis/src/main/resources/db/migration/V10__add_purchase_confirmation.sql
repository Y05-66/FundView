-- 添加买入确认相关字段
-- 支持交易规则：3点前买入下个交易日确认，3点后买入下下个交易日确认

-- 买入状态：pending=待确认, confirmed=已确认, cancelled=已取消
ALTER TABLE user_watchlist ADD COLUMN purchase_status VARCHAR(20) DEFAULT 'confirmed' COMMENT '买入状态：pending=待确认, confirmed=已确认, cancelled=已取消';

-- 预计确认日期
ALTER TABLE user_watchlist ADD COLUMN confirm_date DATE COMMENT '预计确认日期';

-- 买入时间（用于判断3点前/后）
ALTER TABLE user_watchlist ADD COLUMN purchase_time DATETIME COMMENT '买入时间';

-- 操作类型：manual=手动修改持仓, buy=买入, auto_invest=定投
ALTER TABLE user_watchlist ADD COLUMN operation_type VARCHAR(20) DEFAULT 'manual' COMMENT '操作类型：manual=手动修改持仓, buy=买入, auto_invest=定投';
