-- 添加基金投资区域字段
-- 用于根据持仓股票市场分类QDII基金（美股/港股/欧洲等）
-- 由 FundMarketRegionService 根据最新一期持仓数据自动判断

ALTER TABLE fund_info ADD COLUMN market_region VARCHAR(20) DEFAULT NULL COMMENT '投资区域：US=美股, HK=港股, EU=欧洲, MIXED=混合, NULL=未分类';
