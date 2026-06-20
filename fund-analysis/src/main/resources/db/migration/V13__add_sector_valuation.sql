-- 板块估值数据表
CREATE TABLE IF NOT EXISTS sector_valuation (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    sector_code VARCHAR(20) NOT NULL COMMENT '板块代码',
    sector_name VARCHAR(50) NOT NULL COMMENT '板块名称',
    sector_type VARCHAR(10) NOT NULL COMMENT '板块类型: concept/industry',
    pe_ratio DECIMAL(10,2) COMMENT '市盈率',
    pb_ratio DECIMAL(10,2) COMMENT '市净率',
    pe_percentile DECIMAL(5,4) COMMENT 'PE历史百分位(0-1)',
    pb_percentile DECIMAL(5,4) COMMENT 'PB历史百分位(0-1)',
    valuation_level VARCHAR(10) COMMENT '估值水平: low/mid/high',
    valuate_date DATE NOT NULL COMMENT '估值日期',
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_sector_date (sector_code, valuate_date),
    INDEX idx_valuate_date (valuate_date),
    INDEX idx_sector_type (sector_type),
    INDEX idx_valuation_level (valuation_level)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='板块估值数据';
