-- 添加定投功能字段到 user_watchlist 表
ALTER TABLE user_watchlist
  ADD COLUMN auto_invest_enabled TINYINT DEFAULT 0 COMMENT '定投开关（0=关闭 1=开启）',
  ADD COLUMN auto_invest_amount DECIMAL(15,2) DEFAULT NULL COMMENT '定投金额（元）',
  ADD COLUMN auto_invest_frequency VARCHAR(20) DEFAULT NULL COMMENT '定投频率（daily=每天, mon/tue/wed/thu/fri=每周几）',
  ADD COLUMN auto_invest_last_date DATE DEFAULT NULL COMMENT '上次定投执行日期';
