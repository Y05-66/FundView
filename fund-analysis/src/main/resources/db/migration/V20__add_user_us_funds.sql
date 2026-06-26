-- 用户自选美股基金表
CREATE TABLE IF NOT EXISTS `user_us_fund` (
    `id` BIGINT AUTO_INCREMENT PRIMARY KEY,
    `user_id` BIGINT NOT NULL COMMENT '用户ID',
    `fund_code` VARCHAR(20) NOT NULL COMMENT '基金代码',
    `fund_name` VARCHAR(200) DEFAULT '' COMMENT '基金名称',
    `created_at` DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '添加时间',
    UNIQUE KEY `uk_user_fund` (`user_id`, `fund_code`),
    INDEX `idx_user_id` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户自选美股基金';
