-- 自选基金模拟买入信息
ALTER TABLE user_watchlist
  ADD COLUMN purchase_amount DECIMAL(15,2) DEFAULT NULL COMMENT '模拟买入金额（元）',
  ADD COLUMN purchase_nav DECIMAL(10,4) DEFAULT NULL COMMENT '买入时的单位净值',
  ADD COLUMN purchase_date DATE DEFAULT NULL COMMENT '模拟买入日期';
