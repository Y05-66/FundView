-- V17: 交易模拟系统
-- 虚拟交易账户
CREATE TABLE IF NOT EXISTS sim_account (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    account_name VARCHAR(50) DEFAULT '模拟账户',
    initial_balance DECIMAL(20,2) NOT NULL DEFAULT 1000000.00,
    cash_balance DECIMAL(20,2) NOT NULL DEFAULT 1000000.00,
    total_assets DECIMAL(20,2) NOT NULL DEFAULT 1000000.00,
    total_profit DECIMAL(20,2) NOT NULL DEFAULT 0.00,
    total_return_rate DECIMAL(10,4) NOT NULL DEFAULT 0.00,
    status TINYINT DEFAULT 1 COMMENT '1=active 2=archived',
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 交易记录
CREATE TABLE IF NOT EXISTS sim_trade (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    fund_code VARCHAR(10) NOT NULL,
    fund_name VARCHAR(100),
    trade_type VARCHAR(10) NOT NULL COMMENT 'buy/sell',
    trade_amount DECIMAL(20,2) NOT NULL COMMENT '交易金额(含手续费)',
    trade_shares DECIMAL(20,4) NOT NULL COMMENT '交易份额',
    trade_nav DECIMAL(10,4) NOT NULL COMMENT '成交净值',
    fee DECIMAL(10,2) NOT NULL DEFAULT 0.00 COMMENT '手续费',
    fee_rate DECIMAL(5,4) NOT NULL DEFAULT 0.00,
    trade_time DATETIME NOT NULL,
    trade_date DATE NOT NULL,
    status VARCHAR(20) DEFAULT 'confirmed' COMMENT 'pending/confirmed/cancelled',
    confirm_date DATE,
    note VARCHAR(200),
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_user_date (user_id, trade_date DESC),
    INDEX idx_user_fund (user_id, fund_code),
    INDEX idx_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 持仓
CREATE TABLE IF NOT EXISTS sim_position (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    fund_code VARCHAR(10) NOT NULL,
    fund_name VARCHAR(100),
    total_shares DECIMAL(20,4) NOT NULL DEFAULT 0.00 COMMENT '总份额',
    avg_cost_nav DECIMAL(10,4) NOT NULL COMMENT '持仓成本净值',
    latest_nav DECIMAL(10,4),
    market_value DECIMAL(20,2) NOT NULL DEFAULT 0.00 COMMENT '市值',
    unrealized_profit DECIMAL(20,2) DEFAULT 0.00 COMMENT '未实现盈亏',
    unrealized_return_rate DECIMAL(10,4) DEFAULT 0.00,
    realized_profit DECIMAL(20,2) DEFAULT 0.00 COMMENT '已实现盈亏',
    buy_amount DECIMAL(20,2) DEFAULT 0.00 COMMENT '累计买入金额',
    sell_amount DECIMAL(20,2) DEFAULT 0.00 COMMENT '累计卖出金额',
    first_buy_date DATE,
    last_trade_date DATE,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    UNIQUE KEY uk_user_fund (user_id, fund_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

-- 每日账户快照
CREATE TABLE IF NOT EXISTS sim_account_snapshot (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL,
    snapshot_date DATE NOT NULL,
    total_assets DECIMAL(20,2) NOT NULL,
    cash_balance DECIMAL(20,2) NOT NULL,
    position_value DECIMAL(20,2) NOT NULL,
    daily_profit DECIMAL(20,2) DEFAULT 0.00,
    daily_return_rate DECIMAL(10,4) DEFAULT 0.00,
    cumulative_return_rate DECIMAL(10,4) DEFAULT 0.00,
    benchmark_return_rate DECIMAL(10,4) DEFAULT 0.00 COMMENT '基准(沪深300)同期收益',
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_user_date (user_id, snapshot_date),
    INDEX idx_user_date (user_id, snapshot_date)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
