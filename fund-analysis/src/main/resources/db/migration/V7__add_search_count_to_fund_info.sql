-- 基金信息表增加搜索计数字段，用于热门基金排序
ALTER TABLE fund_info ADD COLUMN search_count INT DEFAULT 0 COMMENT '被搜索次数' AFTER tags;
ALTER TABLE fund_info ADD INDEX idx_search_count (search_count);
