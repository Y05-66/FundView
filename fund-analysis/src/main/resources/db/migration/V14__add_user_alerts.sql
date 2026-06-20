-- 用户自定义预警表
CREATE TABLE IF NOT EXISTS user_alert (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL COMMENT '用户ID',
    fund_code VARCHAR(10) COMMENT '关联基金代码(可为null表示全局预警)',
    alert_type VARCHAR(30) NOT NULL COMMENT '预警类型: price_above/price_below/return_above/return_below/drawdown/rating_change/style_drift',
    threshold_value DECIMAL(15,4) COMMENT '阈值',
    is_active TINYINT DEFAULT 1 COMMENT '是否启用',
    last_triggered_at DATETIME COMMENT '上次触发时间',
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_user_id (user_id),
    INDEX idx_fund_code (fund_code),
    INDEX idx_is_active (is_active)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='用户自定义预警';

-- 预警触发记录表
CREATE TABLE IF NOT EXISTS user_alert_log (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    alert_id BIGINT NOT NULL COMMENT '预警ID',
    user_id BIGINT NOT NULL COMMENT '用户ID',
    fund_code VARCHAR(10) COMMENT '基金代码',
    trigger_value DECIMAL(15,4) COMMENT '触发时的实际值',
    message VARCHAR(500) NOT NULL COMMENT '预警消息',
    is_read TINYINT DEFAULT 0 COMMENT '是否已读',
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_user_id (user_id),
    INDEX idx_is_read (is_read),
    INDEX idx_alert_id (alert_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='预警触发记录';
