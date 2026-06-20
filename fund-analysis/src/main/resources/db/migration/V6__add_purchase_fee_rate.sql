-- 添加申购费率字段
ALTER TABLE fund_info
  ADD COLUMN purchase_fee_rate DECIMAL(5,4) DEFAULT NULL COMMENT '申购费率（小数形式，如0.015表示1.5%）';
