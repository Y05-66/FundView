-- V16: 基金组合管理功能
-- 用户自定义基金组合
CREATE TABLE IF NOT EXISTS user_portfolio (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL COMMENT '用户ID',
    portfolio_name VARCHAR(100) NOT NULL COMMENT '组合名称',
    description VARCHAR(500) COMMENT '组合描述',
    benchmark_code VARCHAR(20) DEFAULT '000300' COMMENT '基准指数代码（默认沪深300）',
    total_amount DECIMAL(20,2) DEFAULT 0 COMMENT '总投入金额',
    current_value DECIMAL(20,2) DEFAULT 0 COMMENT '当前市值',
    total_return DECIMAL(10,4) DEFAULT 0 COMMENT '总收益率(%)',
    status INT DEFAULT 1 COMMENT '状态: 1=正常, 2=已归档',
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_portfolio_user (user_id),
    INDEX idx_portfolio_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户基金组合';

-- 组合持仓明细
CREATE TABLE IF NOT EXISTS user_portfolio_item (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    portfolio_id BIGINT NOT NULL COMMENT '组合ID',
    fund_code VARCHAR(10) NOT NULL COMMENT '基金代码',
    fund_name VARCHAR(100) COMMENT '基金名称',
    weight DECIMAL(5,2) NOT NULL COMMENT '目标权重(%)',
    invested_amount DECIMAL(20,2) DEFAULT 0 COMMENT '已投入金额',
    current_shares DECIMAL(20,4) DEFAULT 0 COMMENT '当前持有份额',
    current_value DECIMAL(20,2) DEFAULT 0 COMMENT '当前市值',
    return_rate DECIMAL(10,4) DEFAULT 0 COMMENT '收益率(%)',
    buy_nav DECIMAL(10,4) COMMENT '买入净值',
    latest_nav DECIMAL(10,4) COMMENT '最新净值',
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_portfolio_fund (portfolio_id, fund_code),
    INDEX idx_item_portfolio (portfolio_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='组合持仓明细';
