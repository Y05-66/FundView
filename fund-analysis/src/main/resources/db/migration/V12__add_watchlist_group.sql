-- 自选基金分组功能
-- 用户可以创建多个分组来管理自选基金（如：长期持有、短线操作、观察中等）

CREATE TABLE IF NOT EXISTS user_watchlist_group (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id BIGINT NOT NULL COMMENT '用户ID',
    group_name VARCHAR(50) NOT NULL COMMENT '分组名称',
    sort_order INT DEFAULT 0 COMMENT '排序顺序',
    created_at DATETIME DEFAULT CURRENT_TIMESTAMP,
    updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    INDEX idx_user_id (user_id),
    UNIQUE KEY uk_user_group (user_id, group_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='自选基金分组';

-- 给 user_watchlist 表添加 group_id 字段
ALTER TABLE user_watchlist ADD COLUMN group_id BIGINT DEFAULT NULL COMMENT '分组ID' AFTER user_id;
ALTER TABLE user_watchlist ADD INDEX idx_group_id (group_id);
