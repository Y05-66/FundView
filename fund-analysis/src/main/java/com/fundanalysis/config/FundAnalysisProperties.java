package com.fundanalysis.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 基金分析系统配置属性
 * <p>绑定以 {@code fund.analysis} 为前缀的外部配置项。
 * 所有行情/榜单/板块相关数据均通过外部配置文件维护，代码中不写死任何业务数据。</p>
 */
@Data
@Component
@ConfigurationProperties(prefix = "fund.analysis")
public class FundAnalysisProperties {

    private double riskFreeRate = 0.025;
    private DataSourceConfig dataSource = new DataSourceConfig();
    /** 美股市场配置（指数 secid、题材板块、兜底股票池均来自外部配置） */
    private UsMarketConfig usMarket = new UsMarketConfig();
    /** 全市场指数代码映射配置（东财 secid ↔ 腾讯/同花顺代码） */
    private IndexCodeConfig indexCode = new IndexCodeConfig();
    /** 市场区域配置 */
    private MarketRegionConfig marketRegion = new MarketRegionConfig();
    /** 上传文件类型白名单配置 */
    private FileStorageConfig fileStorage = new FileStorageConfig();
    /** AI 助手市场关键词配置 */
    private AiHelperConfig aiHelper = new AiHelperConfig();
    /** 基金排行业务配置（预热字段、海外基金关键词等） */
    private RankingConfig ranking = new RankingConfig();
    /** 板块分类配置（概念板块/行业板块/持仓穿透关键词等） */
    private SectorConfig sector = new SectorConfig();
    /** 基金分类配置（基金类型、子类型关键词等） */
    private FundClassifyConfig fundClassify = new FundClassifyConfig();
    /** 用户风险偏好等级配置（个人中心等级选项与标签样式） */
    private List<UserRiskLevel> userRiskLevels = new ArrayList<>();
    /** 基金筛选器配置（前端筛选预设选项） */
    private ScreenerConfig screener = new ScreenerConfig();
    /** 公司官网兜底映射配置（Yahoo 反查失败时使用） */
    private WebsiteConfig website = new WebsiteConfig();

    @Data
    public static class DataSourceConfig {
        private String primary = "tiantian";
        private String fallback = "eastmoney";
    }

    /**
     * 美股市场配置。
     * <p>三大指数、题材板块及成分股、兜底热门股票池全部由此处从外部配置加载，
     * 避免业务数据写死在代码中。</p>
     */
    @Data
    public static class UsMarketConfig {
        /** 美股指数 secid 白名单（从全市场指数中筛选展示） */
        private List<String> indexSecids = new ArrayList<>();
        /** 美股三大指数期货定义（新浪外盘期货代码 → 展示名称），用于期货涨跌展示 */
        private List<IndexMapping> indexFutures = new ArrayList<>();
        /** 题材板块定义列表 */
        private List<ThemeSector> themeSectors = new ArrayList<>();
        /** 兜底热门股票池（仅当自动发现失败时使用） */
        private List<String> fallbackHotStocks = new ArrayList<>();
    }

    /** 美股题材板块定义 */
    @Data
    public static class ThemeSector {
        /** 板块代码 */
        private String code;
        /** 板块中文名 */
        private String name;
        /** 板块英文名 */
        private String nameEn;
        /** 代表标的代码列表 */
        private List<String> stocks = new ArrayList<>();
    }

    /**
     * 全市场指数代码映射。
     * <p>东方财富 secid ↔ 腾讯代码 ↔ 同花顺代码 之间的跨市场转换表，
     * 来源为外部配置，代码中不再写死具体指数。</p>
     */
    @Data
    public static class IndexCodeConfig {
        /** 期望获取的全市场指数 secid 列表 */
        private List<String> expectedSecids = new ArrayList<>();
        /** A股成交额统计指数 secid 列表（用于沪深两市实时成交额汇总，前端按 cnAmount 标记过滤） */
        private List<String> cnAmountSecids = new ArrayList<>();
        /** 腾讯代码 → 东财 secid（含展示名称），用于解析腾讯行情响应 */
        private List<IndexMapping> tencentMappings = new ArrayList<>();
        /** 东财 secid → 腾讯代码，用于分时/分钟 API */
        private List<IndexMapping> secidToTencent = new ArrayList<>();
        /** 东财 secid → 同花顺指数代码（hs_ 前缀） */
        private List<IndexMapping> secidToThs = new ArrayList<>();
        /** 海外指数定义（新浪代码 → 东财 secid + 展示名称），用于新浪/东财补充获取 */
        private List<IndexMapping> overseasIndices = new ArrayList<>();
    }

    /** 单个指数映射项：code（源代码）↔ secid / name */
    @Data
    public static class IndexMapping {
        /** 源代码（如腾讯代码 sh000001 / 东财 secid 1.000001） */
        private String code;
        /** 目标代码（东财 secid / 腾讯代码 / 同花顺代码） */
        private String target;
        /** 展示名称（可选，用于腾讯行情解析） */
        private String name;
    }

    /** 基金投资区域配置 */
    @Data
    public static class MarketRegionConfig {
        /** 欧美市场代码集合 */
        private List<String> usEuMarkets = new ArrayList<>();
        /** 港股市场代码集合 */
        private List<String> hkMarkets = new ArrayList<>();
    }

    /** 文件上传类型白名单 */
    @Data
    public static class FileStorageConfig {
        private List<String> allowedTypes = new ArrayList<>();
    }

    /** AI 助手市场关键词 */
    @Data
    public static class AiHelperConfig {
        private List<String> marketKeywords = new ArrayList<>();
    }

    /** 基金排行业务配置 */
    @Data
    public static class RankingConfig {
        /** 常用排行排序维度（用于预热与定时刷新） */
        private List<String> preheatSortFields = new ArrayList<>();
        /** 香港/欧美等海外基金名称关键词（用于构建海外基金子查询） */
        private List<String> overseasFundNameKeywords = new ArrayList<>();
        /** QDII 基金名称关键词（用于调度器识别需要专用更新的 QDII/海外基金） */
        private List<String> qdiiFundNameKeywords = new ArrayList<>();
        /** 排行类型公开名称映射：类型码 → 展示名称（前端导出文件名、页面标题等） */
        private Map<String, String> typeNames = new LinkedHashMap<>();
    }

    /**
     * 板块分类配置。
     * <p>概念板块、行业板块、持仓穿透的所有关键词映射均来自外部配置，
     * 代码中不写死任何板块数据。</p>
     */
    @Data
    public static class SectorConfig {
        /** 概念板块关键词映射：板块名 → 关键词列表 */
        private Map<String, List<String>> conceptKeywords = new LinkedHashMap<>();
        /** 行业板块关键词映射：板块名 → 关键词列表 */
        private Map<String, List<String>> industryKeywords = new LinkedHashMap<>();
        /** 子类型到板块映射：子类型 → 板块列表 */
        private Map<String, List<String>> subTypeToSector = new LinkedHashMap<>();
        /** 重仓股名称关键词 → 板块 映射（持仓穿透兜底） */
        private Map<String, List<String>> stockKeywords = new LinkedHashMap<>();
        /** 基金类型兜底名称映射：类型码 → 兜底名称 */
        private Map<Integer, String> fallbackTypeName = new LinkedHashMap<>();
        /** 基金类型兜底标签集合（用于过滤 tags 中的类型标签） */
        private Set<String> fallbackTypeLabels = new LinkedHashSet<>();
        /** 热门板块关键词（用于前端热门板块筛选与标记） */
        private List<String> hotKeywords = new ArrayList<>();
    }

    /** 基金分类配置（基金类型、子类型关键词） */
    @Data
    public static class FundClassifyConfig {
        /** 基金类型分类映射：类型码 → 分类信息 */
        private Map<Integer, FundTypeInfo> fundTypes = new LinkedHashMap<>();
        /** 子类型关键词映射：关键词 → 子类型 */
        private Map<String, String> subTypeKeywords = new LinkedHashMap<>();
        /** 美股基金兜底名称关键词（当市场区域字段缺失时的降级识别） */
        private List<String> usStockNameKeywords = new ArrayList<>();
        /** 美股基金热门搜索关键词（前端搜索框提示标签） */
        private List<String> usHotSearchKeywords = new ArrayList<>();
    }

    /** 基金分类信息 */
    @Data
    public static class FundTypeInfo {
        private int code;
        private String name;
        private String description;
        private String riskLevel;
    }

    /** 公司官网兜底映射配置 */
    @Data
    public static class WebsiteConfig {
        /** 已知A股公司官网映射：股票代码 → 官网地址 */
        private Map<String, String> aWebsites = new LinkedHashMap<>();
        /** 已知美股公司官网映射：股票代码 → 官网地址 */
        private Map<String, String> usWebsites = new LinkedHashMap<>();
        /** 已知港股公司官网映射：股票代码 → 官网地址 */
        private Map<String, String> hkWebsites = new LinkedHashMap<>();
    }

    /** 用户风险偏好等级定义（个人中心展示与下拉选项） */
    @Data
    public static class UserRiskLevel {
        /** 风险等级码（1-5） */
        private int level;
        /** 等级展示名称（如：保守型(R1)） */
        private String label;
        /** 等级标签样式（Element Plus tag 类型：info/success/warning/danger） */
        private String tag;
    }

    /** 基金筛选器配置（前端筛选预设选项） */
    @Data
    public static class ScreenerConfig {
        /** 风险等级筛选选项：value → 标签 */
        private Map<String, String> riskOptions = new LinkedHashMap<>();
    }
}