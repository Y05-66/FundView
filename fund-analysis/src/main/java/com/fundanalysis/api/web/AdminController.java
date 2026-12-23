package com.fundanalysis.api.web;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fundanalysis.api.dto.ApiResponse;
import com.fundanalysis.application.port.FundDataSourcePort;
import com.fundanalysis.application.service.DataCollectionService;
import com.fundanalysis.application.service.DataSchedulerService;
import com.fundanalysis.application.service.FundClassificationService;
import com.fundanalysis.application.service.SectorClassificationService;
import com.fundanalysis.config.FundAnalysisProperties;
import com.fundanalysis.infrastructure.persistence.entity.FundInfoEntity;
import com.fundanalysis.infrastructure.persistence.mapper.SysUserRoleMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 管理后台控制器
 *
 * <p>提供系统管理相关的 REST 接口，仅管理员可访问。</p>
 *
 * <p>主要职责：</p>
 * <ul>
 *   <li>数据采集管理：触发基金信息、净值、持仓数据的采集</li>
 *   <li>基金分类管理：基金分类统计、板块标签、板块行情</li>
 *   <li>Redis 缓存管理：查看缓存键、清理非项目数据、清空项目缓存</li>
 *   <li>系统统计：查看采集状态和系统统计数据</li>
 *   <li>股票 Logo 获取：根据股票代码获取公司官网 favicon</li>
 * </ul>
 *
 * <p>权限说明：写操作（POST/PUT/DELETE）需要管理员权限（ADMIN 角色），
 * 读操作（GET）部分公开，部分需要管理员权限。</p>
 *
 * @see DataCollectionService 数据采集服务
 * @see DataSchedulerService 数据调度服务
 * @see FundClassificationService 基金分类服务
 * @see SectorClassificationService 板块分类服务
 */
@Slf4j
@Tag(name = "管理后台", description = "系统管理接口")
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminController {

    /** 数据采集服务，负责从东方财富抓取基金信息、净值、持仓等数据 */
    private final DataCollectionService dataCollectionService;

    /** 数据调度服务，负责定时任务和过期数据清理 */
    private final DataSchedulerService dataSchedulerService;

    /** 基金分类服务，负责基金类型分类和主题基金归类 */
    private final FundClassificationService classificationService;

    /** 板块分类服务，负责板块标签和板块行情计算 */
    private final SectorClassificationService sectorClassificationService;

    /** 数据源接口，用于获取板块行情等实时数据 */
    private final FundDataSourcePort dataSource;

    /** Redis 缓存服务 */
    private final com.fundanalysis.common.util.RedisCacheService redisCacheService;

    /** 交易日工具，管理交易日/节假日判断与节假日数据刷新 */
    private final com.fundanalysis.common.util.TradingDayUtil tradingDayUtil;

    /** 外部配置载体：公司官网兜底映射等业务配置均由此加载，代码不写死 */
    private final FundAnalysisProperties fundAnalysisProperties;

    /** 用户角色 Mapper，用于管理员权限校验 */
    private final SysUserRoleMapper sysUserRoleMapper;

    /**
     * 校验当前用户是否为管理员
     * @return 如果是管理员返回 null，否则返回错误响应
     */
    private ApiResponse<String> checkAdmin(HttpServletRequest request) {
        Object userIdObj = request.getAttribute("userId");
        if (userIdObj == null) {
            return ApiResponse.error(401, "未登录");
        }
        Long userId = Long.valueOf(userIdObj.toString());
        if (!sysUserRoleMapper.hasRole(userId, "ADMIN")) {
            return ApiResponse.error(403, "需要管理员权限");
        }
        return null;
    }

    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .version(HttpClient.Version.HTTP_1_1)
            .followRedirects(HttpClient.Redirect.NORMAL)
            .build();
    /** 公司官网域名缓存 TTL：7 天 */
    private static final long WEBSITE_CACHE_TTL_MILLIS = 7L * 24 * 60 * 60 * 1000;
    /** 股票 Logo 成功缓存 TTL：7 天 */
    private static final long LOGO_CACHE_TTL_MILLIS = 7L * 24 * 60 * 60 * 1000;
    /** 股票 Logo 未找到时的负面缓存 TTL：1 天（避免高频重试） */
    private static final long LOGO_FAIL_CACHE_TTL_MILLIS = 24 * 60 * 60 * 1000;
    /** 股票 Logo 磁盘持久化缓存目录：跨重启、跨进程复用，避免每次重启重新请求外部源 */
    private static final java.nio.file.Path STOCK_LOGO_CACHE_DIR =
            java.nio.file.Paths.get(System.getProperty("user.home"), ".fund-analysis", "stock-logos");
    /** 股票 Logo 外部源并发获取线程池 */
    private static final java.util.concurrent.ExecutorService LOGO_FETCH_POOL =
            java.util.concurrent.Executors.newFixedThreadPool(4, r -> {
                Thread t = new Thread(r, "stock-logo-fetch");
                t.setDaemon(true);
                return t;
            });
    // 缓存股票代码 -> 公司官网域名（带过期）
    private final ConcurrentHashMap<String, ExpiringValue<String>> companyWebsiteCache = new ConcurrentHashMap<>();

    /** 已知A股公司官网映射：来自外部配置 fund.analysis.website.a-websites */
    private Map<String, String> knownAWebsites() {
        return fundAnalysisProperties.getWebsite().getAWebsites();
    }

    /** 已知美股公司官网映射：来自外部配置 fund.analysis.website.us-websites */
    private Map<String, String> knownUsWebsites() {
        return fundAnalysisProperties.getWebsite().getUsWebsites();
    }

    /** 已知港股公司官网映射：来自外部配置 fund.analysis.website.hk-websites */
    private Map<String, String> knownHkWebsites() {
        return fundAnalysisProperties.getWebsite().getHkWebsites();
    }

    /**
     * 触发全量基金信息采集
     *
     * <p>异步从东方财富采集所有基金的基本信息，采集完成后自动执行基金分类。</p>
     *
     * @param request HTTP 请求（需管理员权限）
     * @return 任务启动状态
     */
    @Operation(summary = "触发全量基金信息采集")
    @PostMapping("/collect/fund-info")
    public ApiResponse<String> triggerFundInfoCollection(HttpServletRequest request) {
        ApiResponse<String> authErr = checkAdmin(request);
        if (authErr != null) return authErr;
        if (dataCollectionService.isCollecting()) {
            return ApiResponse.ok("采集任务正在进行中", "RUNNING");
        }

        CompletableFuture.runAsync(() -> {
            try {
                int count = dataCollectionService.collectAllFundInfo();
                log.info("Fund info collection completed, {} records processed", count);
                // Auto-classify after collection
                classificationService.classifyAllFunds();
            } catch (Exception e) {
                log.error("Fund info collection failed", e);
            }
        });

        return ApiResponse.ok("基金信息采集任务已启动", "STARTED");
    }

    /**
     * 触发净值数据采集
     *
     * <p>异步采集排名靠前的基金净值数据。</p>
     *
     * @param request HTTP 请求（需管理员权限）
     * @param limit   采集数量限制，默认 100
     * @return 任务启动状态
     */
    @Operation(summary = "触发净值数据采集")
    @PostMapping("/collect/nav")
    public ApiResponse<String> triggerNavCollection(
            HttpServletRequest request,
            @Parameter(description = "采集数量限制") @RequestParam(defaultValue = "100") int limit) {
        ApiResponse<String> authErr = checkAdmin(request);
        if (authErr != null) return authErr;
        if (dataCollectionService.isCollecting()) {
            return ApiResponse.ok("采集任务正在进行中", "RUNNING");
        }

        CompletableFuture.runAsync(() -> {
            try {
                dataCollectionService.collectTopFundsNav(limit);
                log.info("NAV collection completed for top {} funds", limit);
            } catch (Exception e) {
                log.error("NAV collection failed", e);
            }
        });

        return ApiResponse.ok("净值数据采集任务已启动", "STARTED");
    }

    /**
     * 清理过期数据
     *
     * <p>删除与前一天数据相同的今日记录，解决东方财富API未更新时显示过期数据的问题。</p>
     *
     * @return 删除的记录数
     */
    @Operation(summary = "清理过期数据", description = "删除与前一天数据相同的今日记录")
    @PostMapping("/clear-stale-data")
    public ApiResponse<Integer> clearStaleData(HttpServletRequest request) {
        ApiResponse<String> authErr = checkAdmin(request);
        if (authErr != null) return (ApiResponse) authErr;
        int deleted = dataSchedulerService.clearStaleData();
        return ApiResponse.ok("清理完成", deleted);
    }

    /**
     * 手动刷新节假日数据
     *
     * <p>触发从远程 API（timor.tech）重新获取节假日数据，适用于国务院发布
     * 最新节假日安排后立即更新。默认刷新当年和次年，可通过 years 参数指定年份。
     * 刷新失败时不影响系统运行（自动回退到内置静态数据）。</p>
     *
     * @param request HTTP 请求（需管理员权限）
     * @param years   可选年份列表，为空时刷新当年及次年
     * @return 成功刷新的年份数量
     */
    @Operation(summary = "手动刷新节假日数据", description = "从远程 API 重新获取节假日数据")
    @PostMapping("/refresh-holidays")
    public ApiResponse<Integer> refreshHolidays(
            HttpServletRequest request,
            @Parameter(description = "要刷新的年份，为空时刷新当年及次年")
            @RequestParam(required = false) List<Integer> years) {
        ApiResponse<String> authErr = checkAdmin(request);
        if (authErr != null) return (ApiResponse) authErr;
        try {
            int[] yearArray = years == null || years.isEmpty()
                    ? new int[0]
                    : years.stream().mapToInt(Integer::intValue).toArray();
            int refreshed = tradingDayUtil.refreshHolidayData(yearArray);
            return ApiResponse.ok("节假日数据刷新完成，成功获取 " + refreshed + " 个年份", refreshed);
        } catch (Exception e) {
            log.error("节假日数据刷新失败", e);
            return ApiResponse.error(500, "节假日数据刷新失败: " + e.getMessage());
        }
    }

    /**
     * 查看 Redis 缓存键
     *
     * <p>列出所有 Redis 缓存键及其类型，用于缓存诊断。</p>
     *
     * @param request HTTP 请求（需管理员权限）
     * @return 缓存键统计信息
     */
    @Operation(summary = "查看 Redis 缓存键", description = "列出所有 Redis 缓存键及其类型")
    @GetMapping("/redis/keys")
    public ApiResponse<Map<String, Object>> getRedisKeys(HttpServletRequest request) {
        ApiResponse<String> authErr = checkAdmin(request);
        if (authErr != null) return (ApiResponse) authErr;
        try {
            var keys = redisCacheService.getAllKeys();
            long projectKeys = keys.stream().filter(k -> k.startsWith("fund:")).count();
            long otherKeys = keys.size() - projectKeys;

            Map<String, Object> result = new java.util.LinkedHashMap<>();
            result.put("totalKeys", keys.size());
            result.put("projectKeys", projectKeys);
            result.put("otherKeys", otherKeys);
            result.put("keys", keys);
            return ApiResponse.ok(result);
        } catch (Exception e) {
            return ApiResponse.error(500, "获取 Redis 键失败: " + e.getMessage());
        }
    }

    /**
     * 清理非项目 Redis 数据
     *
     * <p>删除不属于本项目（不以 fund: 为前缀）的 Redis 键。</p>
     *
     * @param request HTTP 请求（需管理员权限）
     * @return 清理结果，包含删除的键数量和列表
     */
    @Operation(summary = "清理非项目 Redis 数据", description = "删除不属于本项目的 Redis 键")
    @PostMapping("/redis/clean")
    public ApiResponse<Map<String, Object>> cleanNonProjectKeys(HttpServletRequest request) {
        ApiResponse<String> authErr = checkAdmin(request);
        if (authErr != null) return (ApiResponse) authErr;
        try {
            var allKeys = redisCacheService.getAllKeys();
            var nonProjectKeys = allKeys.stream()
                    .filter(k -> !k.startsWith("fund:"))
                    .toList();

            if (nonProjectKeys.isEmpty()) {
                return ApiResponse.ok("没有需要清理的键", Map.of("deleted", 0));
            }

            // 删除非项目键
            for (String key : nonProjectKeys) {
                redisCacheService.deleteRaw(key);
                log.info("删除非项目 Redis 键: {}", key);
            }

            Map<String, Object> result = new java.util.LinkedHashMap<>();
            result.put("deleted", nonProjectKeys.size());
            result.put("deletedKeys", nonProjectKeys);
            return ApiResponse.ok("清理完成", result);
        } catch (Exception e) {
            return ApiResponse.error(500, "清理 Redis 失败: " + e.getMessage());
        }
    }

    /**
     * 清空所有项目 Redis 缓存
     *
     * <p>删除所有以 fund: 为前缀的项目缓存数据。</p>
     *
     * @param request HTTP 请求（需管理员权限）
     * @return 操作结果
     */
    @Operation(summary = "清空所有 Redis 缓存", description = "删除所有 fund: 前缀的项目缓存")
    @PostMapping("/redis/flush")
    public ApiResponse<String> flushProjectCache(HttpServletRequest request) {
        ApiResponse<String> authErr = checkAdmin(request);
        if (authErr != null) return authErr;
        try {
            redisCacheService.deleteByPrefix("fund:");
            return ApiResponse.ok("项目缓存已清空", "OK");
        } catch (Exception e) {
            return ApiResponse.error(500, "清空缓存失败: " + e.getMessage());
        }
    }

    /**
     * 触发单只基金净值采集
     *
     * @param request HTTP 请求（需管理员权限）
     * @param code    基金代码
     * @return 采集的净值记录数
     */
    @Operation(summary = "触发单只基金净值采集")
    @PostMapping("/collect/nav/{code}")
    public ApiResponse<Integer> triggerSingleNavCollection(
            HttpServletRequest request,
            @Parameter(description = "基金代码") @PathVariable String code) {
        ApiResponse<String> authErr = checkAdmin(request);
        if (authErr != null) return (ApiResponse) authErr;
        int count = dataCollectionService.collectFundNav(code);
        return ApiResponse.ok("已采集 " + count + " 条净值数据", count);
    }

    /**
     * 获取当前数据采集状态
     *
     * @return 采集状态信息
     */
    @Operation(summary = "获取采集状态")
    @GetMapping("/collect/status")
    public ApiResponse<Map<String, String>> getCollectionStatus() {
        return ApiResponse.ok(dataCollectionService.getCollectionStatus());
    }

    /**
     * 获取系统统计数据
     *
     * @return 系统统计信息，包含基金数量、净值记录数等
     */
    @Operation(summary = "获取系统统计")
    @GetMapping("/statistics")
    public ApiResponse<Map<String, Object>> getStatistics() {
        return ApiResponse.ok(dataCollectionService.getStatistics());
    }

    /**
     * 获取基金分类统计
     *
     * <p>返回各基金类型的数量统计，缓存 30 分钟。</p>
     *
     * @return 基金类型 -> 数量的 Map
     */
    @Operation(summary = "获取基金分类统计")
    @GetMapping("/classification")
    public ApiResponse<Map<String, Long>> getClassification() {
        String cacheKey = "admin:classification";
        // 尝试从 Redis 获取缓存
        Map<String, Long> cached = redisCacheService.get(cacheKey, new com.fasterxml.jackson.core.type.TypeReference<Map<String, Long>>() {});
        if (cached != null) {
            return ApiResponse.ok(cached);
        }
        Map<String, Long> result = classificationService.getFundCountByType();
        // 缓存30分钟
        redisCacheService.set(cacheKey, result, 30, java.util.concurrent.TimeUnit.MINUTES);
        return ApiResponse.ok(result);
    }

    /**
     * 获取所有基金类别
     *
     * @return 基金类别列表
     */
    @Operation(summary = "获取所有基金类别")
    @GetMapping("/categories")
    public ApiResponse<List<FundClassificationService.FundCategory>> getCategories() {
        return ApiResponse.ok(classificationService.getAllCategories());
    }

    /**
     * 获取美股基金热门搜索关键词（前端搜索框提示标签）
     * <p>来自外部配置 fund.analysis.fund-classify.us-hot-search-keywords，代码不写死。</p>
     *
     * @return 热门搜索关键词列表
     */
    @Operation(summary = "获取美股基金热门搜索关键词")
    @GetMapping("/fund/hot-search-keywords")
    public ApiResponse<List<String>> getUsHotSearchKeywords() {
        List<String> keywords = fundAnalysisProperties.getFundClassify().getUsHotSearchKeywords();
        return ApiResponse.ok(keywords != null ? keywords : List.of());
    }

    /**
     * 获取用户风险偏好等级配置（前端个人中心等级选项与标签样式）
     * <p>来自外部配置 fund.analysis.user-risk-levels，代码不写死。</p>
     *
     * @return 用户风险等级列表
     */
    @Operation(summary = "获取用户风险偏好等级配置")
    @GetMapping("/config/user-risk-levels")
    public ApiResponse<List<FundAnalysisProperties.UserRiskLevel>> getUserRiskLevels() {
        return ApiResponse.ok(fundAnalysisProperties.getUserRiskLevels());
    }

    /**
     * 获取排行类型公开名称映射（前端导出文件名、页面标题等展示）
     * <p>来自外部配置 fund.analysis.ranking.type-names，代码不写死。</p>
     *
     * @return 排行类型码 → 展示名称 映射
     */
    @Operation(summary = "获取排行类型公开名称映射")
    @GetMapping("/config/ranking-type-names")
    public ApiResponse<Map<String, String>> getRankingTypeNames() {
        return ApiResponse.ok(fundAnalysisProperties.getRanking().getTypeNames());
    }

    /**
     * 获取基金筛选器风险等级选项（前端筛选预设选项）
     * <p>来自外部配置 fund.analysis.screener.risk-options，代码不写死。</p>
     *
     * @return 风险等级选项映射：value → 标签
     */
    @Operation(summary = "获取基金筛选器风险等级选项")
    @GetMapping("/config/screener-risk-options")
    public ApiResponse<Map<String, String>> getScreenerRiskOptions() {
        return ApiResponse.ok(fundAnalysisProperties.getScreener().getRiskOptions());
    }

    /**
     * 获取年度节假日与调休工作日数据（前端交易日判断）
     * <p>动态获取的节假日数据优先，缺失年份时合并内置静态数据兜底，代码中不写死节假日安排。</p>
     *
     * @param years 年份列表，为空时返回当年及次年
     * @return 各年度节假日数据
     */
    @Operation(summary = "获取年度节假日数据")
    @GetMapping("/config/holidays")
    public ApiResponse<List<com.fundanalysis.common.util.HolidayApiClient.YearHolidayData>> getHolidayData(
            @Parameter(description = "年份列表，为空时返回当年及次年")
            @RequestParam(required = false) List<Integer> years) {
        List<Integer> targets = years;
        if (targets == null || targets.isEmpty()) {
            int currentYear = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai")).getYear();
            targets = List.of(currentYear, currentYear + 1);
        }
        List<com.fundanalysis.common.util.HolidayApiClient.YearHolidayData> result = new java.util.ArrayList<>();
        for (Integer year : targets) {
            if (year == null) {
                continue;
            }
            result.add(tradingDayUtil.getYearHolidayData(year));
        }
        return ApiResponse.ok(result);
    }

    /**
     * 获取主题基金列表
     *
     * @return 主题 -> 基金列表的 Map
     */
    @Operation(summary = "获取主题基金")
    @GetMapping("/themes")
    public ApiResponse<Map<String, List<FundInfoEntity>>> getThemeFunds() {
        return ApiResponse.ok(classificationService.getThemeFunds());
    }

    /**
     * 触发全量基金分类
     *
     * @param request HTTP 请求（需管理员权限）
     * @return 分类结果消息
     */
    @Operation(summary = "触发基金分类")
    @PostMapping("/classify")
    public ApiResponse<String> triggerClassification(HttpServletRequest request) {
        ApiResponse<String> authErr = checkAdmin(request);
        if (authErr != null) return authErr;
        int count = classificationService.classifyAllFunds();
        return ApiResponse.ok("已分类 " + count + " 只基金", "SUCCESS");
    }

    /**
     * 获取所有板块列表
     *
     * @return 板块信息列表
     */
    @Operation(summary = "获取所有板块列表")
    @GetMapping("/sectors")
    public ApiResponse<List<SectorClassificationService.SectorInfo>> getAllSectors() {
        return ApiResponse.ok(sectorClassificationService.getAllSectors());
    }

    /**
     * 获取热门板块关键词（前端用于热门板块筛选与高亮标记）
     *
     * @return 热门板块关键词列表
     */
    @Operation(summary = "获取热门板块关键词")
    @GetMapping("/sectors/hot-keywords")
    public ApiResponse<List<String>> getHotSectorKeywords() {
        return ApiResponse.ok(sectorClassificationService.getHotKeywords());
    }

    /**
     * 获取板块统计数据
     *
     * @return 板块 -> 基金数量的 Map
     */
    @Operation(summary = "获取板块统计")
    @GetMapping("/sectors/statistics")
    public ApiResponse<Map<String, Integer>> getSectorStatistics() {
        return ApiResponse.ok(sectorClassificationService.getSectorStatistics());
    }

    /**
     * 获取指定板块的基金列表
     *
     * @param sector 板块名称
     * @return 该板块下的基金列表
     */
    @Operation(summary = "获取指定板块的基金列表")
    @GetMapping("/sectors/{sector}")
    public ApiResponse<List<Map<String, Object>>> getFundsBySector(
            @Parameter(description = "板块名称") @PathVariable String sector) {
        return ApiResponse.ok(sectorClassificationService.getFundsBySector(sector));
    }

    /**
     * 为所有基金打板块标签
     *
     * @param request HTTP 请求（需管理员权限）
     * @return 标签结果消息
     */
    @Operation(summary = "为所有基金打板块标签")
    @PostMapping("/tag-sectors")
    public ApiResponse<String> tagAllFunds(HttpServletRequest request) {
        ApiResponse<String> authErr = checkAdmin(request);
        if (authErr != null) return authErr;
        int count = sectorClassificationService.tagAllFunds();
        return ApiResponse.ok("已为 " + count + " 只基金打上板块标签", "SUCCESS");
    }

    /**
     * 触发单只基金持仓数据采集
     *
     * @param request HTTP 请求（需管理员权限）
     * @param code    基金代码
     * @return 采集的持仓记录数
     */
    @Operation(summary = "触发单只基金持仓采集")
    @PostMapping("/collect/holding/{code}")
    public ApiResponse<Integer> triggerHoldingCollection(
            HttpServletRequest request,
            @Parameter(description = "基金代码") @PathVariable String code) {
        ApiResponse<String> authErr = checkAdmin(request);
        if (authErr != null) return (ApiResponse) authErr;
        int count = dataCollectionService.collectFundHoldings(code);
        return ApiResponse.ok("已采集 " + count + " 条持仓数据", count);
    }



    /** 板块行情缓存（数据库计算结果），key 为板块类型（concept/industry） */
    private final ConcurrentHashMap<String, List<Map<String, String>>> sectorDbCache = new ConcurrentHashMap<>();

    /** 板块行情缓存时间戳 */
    private final ConcurrentHashMap<String, Long> sectorDbCacheTime = new ConcurrentHashMap<>();

    /** 板块行情数据库缓存有效期：10 分钟 */
    private static final long SECTOR_DB_CACHE_TTL_MS = 600_000;

    /**
     * 启动时预热板块缓存
     *
     * <p>异步预取概念板块和行业板块的行情数据，减少首次请求延迟。</p>
     */
    @jakarta.annotation.PostConstruct
    public void warmupSectorCache() {
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            try {
                log.info("预热板块缓存...");
                // 预取概念板块和行业板块
                for (String type : new String[]{"concept", "industry"}) {
                    List<Map<String, String>> result = dataSource.fetchSectorPerformance(type);
                    if (result.isEmpty()) {
                        result = sectorClassificationService.calculateSectorPerformanceFromDb(type);
                        if (result != null && !result.isEmpty()) {
                            sectorDbCache.put(type, result);
                            sectorDbCacheTime.put(type, System.currentTimeMillis());
                        }
                    }
                }
                log.info("板块缓存预热完成");
            } catch (Exception e) {
                log.warn("板块缓存预热失败: {}", e.getMessage());
            }
        });
    }

    /**
     * 获取板块实时行情
     *
     * <p>获取概念板块或行业板块的实时涨跌幅。优先从东方财富 API 获取，
     * 失败时从数据库计算（缓存 10 分钟）。结果缓存到 Redis（5 分钟）。</p>
     *
     * @param type 板块类型：concept（概念板块）或 industry（行业板块）
     * @return 板块行情数据列表
     */
    @Operation(summary = "获取板块行情", description = "获取概念板块或行业板块实时涨跌幅")
    @GetMapping("/sectors/performance")
    public ApiResponse<List<Map<String, String>>> getSectorPerformance(
            @Parameter(description = "板块类型: concept(概念板块) 或 industry(行业板块)")
            @RequestParam(defaultValue = "concept") String type) {
        String cacheKey = "admin:sectors:performance:" + type;
        // 尝试从 Redis 获取缓存
        List<Map<String, String>> cached = redisCacheService.get(cacheKey, new com.fasterxml.jackson.core.type.TypeReference<List<Map<String, String>>>() {});
        if (cached != null && !cached.isEmpty()) {
            return ApiResponse.ok(cached);
        }

        List<Map<String, String>> result = dataSource.fetchSectorPerformance(type);
        if (result.isEmpty()) {
            // 检查数据库计算结果缓存
            Long cachedTime = sectorDbCacheTime.get(type);
            List<Map<String, String>> cachedDb = sectorDbCache.get(type);
            if (cachedTime != null && cachedDb != null && !cachedDb.isEmpty()
                    && System.currentTimeMillis() - cachedTime < SECTOR_DB_CACHE_TTL_MS) {
                return ApiResponse.ok(cachedDb);
            }
            // 从数据库计算
            result = sectorClassificationService.calculateSectorPerformanceFromDb(type);
            if (result != null && !result.isEmpty()) {
                sectorDbCache.put(type, result);
                sectorDbCacheTime.put(type, System.currentTimeMillis());
            }
        }
        // 缓存到 Redis（5分钟）
        if (result != null && !result.isEmpty()) {
            redisCacheService.set(cacheKey, result, 5, java.util.concurrent.TimeUnit.MINUTES);
        }
        return ApiResponse.ok(result);
    }

    /** 股票 Logo 缓存，key 为股票代码，value 为图片字节 + 过期时间（null 表示已尝试但未找到） */
    private final ConcurrentHashMap<String, LogoCacheEntry> logoBytesCache = new ConcurrentHashMap<>();

    /**
     * 获取股票公司 Logo
     *
     * <p>根据股票代码获取公司官网 favicon，支持 A 股、港股、美股。
     * 获取策略：公司官网 favicon -> icon.horse 代理 -> favicon.im 服务 -> Yahoo Finance。
     * 结果缓存 7 天。</p>
     *
     * @param stockCode 股票代码
     * @return Logo 图片二进制数据，未找到返回 404
     */
    @Operation(summary = "获取股票公司Logo", description = "根据股票代码获取公司官网favicon，找不到时返回自动生成的首字SVG，前端始终能展示图标")
    @GetMapping("/stock-logo/{stockCode}")
    public org.springframework.http.ResponseEntity<byte[]> getStockLogo(
            @Parameter(description = "股票代码") @PathVariable String stockCode,
            @Parameter(description = "股票名称，用于生成兜底图标") @RequestParam(required = false, name = "name") String stockName) {
        try {
            // 0. 优先从磁盘持久化缓存读取（跨重启复用，避免每次重启重新请求外部源）
            byte[] diskCached = readLogoFromDisk(stockCode);
            if (diskCached != null) {
                logoBytesCache.put(stockCode, new LogoCacheEntry(diskCached));
                return imageResponse(diskCached);
            }

            // 检查内存缓存（缓存中为 null 表示已尝试过但没找到，此时直接生成兜底SVG）
            LogoCacheEntry cachedEntry = logoBytesCache.get(stockCode);
            if (cachedEntry != null && !cachedEntry.isExpired()) {
                byte[] cached = cachedEntry.bytes;
                if (cached != null) {
                    // 防御：若缓存中残留了非图片内容（官网防爬 JS / HTML）或第三方占位图标，视为未获取到
                    if (isRealImage(cached) && !isPlaceholderSvg(cached)) {
                        return imageResponse(cached);
                    }
                    logoBytesCache.remove(stockCode);
                } else {
                    // 已确认无真实favicon，返回生成的兜底SVG
                    return svgResponse(buildFallbackSvg(stockCode, stockName));
                }
            }
            // 缓存过期，重新获取
            if (cachedEntry != null) {
                logoBytesCache.remove(stockCode);
            }

            String website = null;
            java.util.List<String> candidateWebsites = new java.util.ArrayList<>();
            ExpiringValue<String> webEntry = companyWebsiteCache.get(stockCode);
            if (webEntry == null || webEntry.isExpired()) {
                website = fetchCompanyWebsite(stockCode);
                // 无论是否找到都缓存，过期后再重试
                companyWebsiteCache.put(stockCode, new ExpiringValue<>(website, WEBSITE_CACHE_TTL_MILLIS));
            } else {
                website = webEntry.value;
            }
            // 构造候选官网列表：主站 + 可能的备用域名（需要时补充，避免一条路走死）
            if (website != null) {
                candidateWebsites.add(website);
            }

            byte[] logo = null;
            // 1. 直接从公司官网获取favicon（逐个候选域名尝试）
            for (String candidate : candidateWebsites) {
                logo = fetchFavicon(candidate);
                if (isRealImage(logo) && !isPlaceholderSvg(logo)) {
                    break;
                }
                logo = null;
            }
            // 2. 并行尝试多个 favicon 代理服务（icon.horse / Google / DuckDuckGo / Statically / favicon.im）
            if (logo == null && !candidateWebsites.isEmpty()) {
                logo = fetchFromFaviconProxyServices(candidateWebsites);
            }

            // 3. 对于美股，尝试使用 Yahoo Finance 的 logo
            if (logo == null && stockCode.matches("^[A-Z]{1,5}$")) {
                logo = fetchFromYahooFinance(stockCode);
                if (!isRealImage(logo) || isPlaceholderSvg(logo)) {
                    logo = null;
                }
            }

            // 4. 兜底：尝试从公开商标 Logo CDN 获取（如 Clearbit 等）
            if (logo == null) {
                logo = fetchFromPublicLogoCdn(stockCode, candidateWebsites);
            }

            if (logo != null) {
                logoBytesCache.put(stockCode, new LogoCacheEntry(logo));
                writeLogoToDisk(stockCode, logo);
                return imageResponse(logo);
            } else {
                // 所有来源都失败，返回自动生成的首字SVG，保证前端始终能展示图标
                logoBytesCache.put(stockCode, new LogoCacheEntry(null));
                return svgResponse(buildFallbackSvg(stockCode, stockName));
            }
        } catch (Exception e) {
            log.debug("获取股票Logo失败: {} - {}", stockCode, e.getMessage());
            return svgResponse(buildFallbackSvg(stockCode, stockName));
        }
    }

    /**
     * 判断是否为图标服务返回的默认占位图标（icon.horse / favicon.im 对无 favicon 域名返回的灰色圆形 + 斜体字母 f）。
     *
     * <p>这些服务的占位图标结构固定，特征为灰色圆 + 小写斜体 f。若将其当作真实 favicon 返回，
     * 用户会看到一个莫名其妙的灰色 "f" 图标，而非该公司的首字彩色图标。</p>
     *
     * @param data 图片二进制数据
     * @return 是否为占位图标
     */
    private boolean isPlaceholderSvg(byte[] data) {
        if (data == null || data.length < 100) {
            return false;
        }
        try {
            String content = new String(data, java.nio.charset.StandardCharsets.UTF_8).trim().toLowerCase();
            if (!content.startsWith("<svg")) {
                return false;
            }
            // 占位图标包含灰色圆形(#808080)以及作为字母"f"的文本
            return content.contains("#808080") && content.contains(">f</text>");
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 校验字节内容是否为真实图片文件。
     *
     * <p>并非所有来源返回的都是图片：某些官网的 /favicon.png 路径返回的是防爬 JS 脚本或 HTML 页面，
     * 直接缓存会导致浏览器无法渲染。通过识别文件头魔数（PNG/JPEG/GIF/ICO/SVG）判断是否为真实图片。</p>
     *
     * @param data 待校验的二进制数据
     * @return 是真实图片返回 true
     */
    private boolean isRealImage(byte[] data) {
        if (data == null || data.length < 4) {
            return false;
        }
        // PNG: 89 50 4E 47
        if ((data[0] & 0xFF) == 0x89 && data[1] == 'P' && data[2] == 'N' && data[3] == 'G') {
            return true;
        }
        // JPEG: FF D8 FF
        if ((data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xD8 && (data[2] & 0xFF) == 0xFF) {
            return true;
        }
        // GIF: GIF87a / GIF89a
        if (data[0] == 'G' && data[1] == 'I' && data[2] == 'F' && (data[3] == '8' || data[3] == '9')) {
            return true;
        }
        // ICO: 00 00 01 00（Windows 图标）
        if (data[0] == 0 && data[1] == 0 && data[2] == 1 && data[3] == 0) {
            return true;
        }
        // WebP: RIFF....WEBP
        if (data.length >= 12 && data[0] == 'R' && data[1] == 'I' && data[2] == 'F' && data[3] == 'F'
                && data[8] == 'W' && data[9] == 'E' && data[10] == 'B' && data[11] == 'P') {
            return true;
        }
        // SVG: <svg 或 <?xml 声明开头（首字符可能带 BOM/空格，需容忍）
        String head = new String(data, 0, Math.min(data.length, 512), java.nio.charset.StandardCharsets.UTF_8)
                .replace("\uFEFF", "").trim().toLowerCase();
        return head.startsWith("<svg") || head.startsWith("<?xml") || head.startsWith("<!doctype svg");
    }

    /**
     * 构建返回 SVG 图片的响应
     *
     * @param svgBytes SVG 二进制数据
     * @return 响应实体
     */
    private org.springframework.http.ResponseEntity<byte[]> svgResponse(byte[] svgBytes) {
        return org.springframework.http.ResponseEntity.ok()
                .contentType(org.springframework.http.MediaType.parseMediaType("image/svg+xml"))
                .cacheControl(org.springframework.http.CacheControl.maxAge(java.time.Duration.ofDays(1)))
                .body(svgBytes);
    }

    /**
     * 构建返回通用图片的响应，根据字节内容自动检测真实图片格式（PNG/JPEG/GIF/ICO/SVG等）
     *
     * <p>favicon 来源多样（官网直接返回 / 代理服务返回），格式可能是 PNG、SVG、ICO，
     * 不能硬编码为 image/png，否则浏览器会因 Content-Type 与内容不符而拒绝渲染。</p>
     *
     * @param imageBytes 图片二进制数据
     * @return 响应实体
     */
    private org.springframework.http.ResponseEntity<byte[]> imageResponse(byte[] imageBytes) {
        return org.springframework.http.ResponseEntity.ok()
                .contentType(detectImageContentType(imageBytes))
                .cacheControl(org.springframework.http.CacheControl.maxAge(java.time.Duration.ofDays(7)))
                .body(imageBytes);
    }

    /**
     * 根据图片字节头检测真实的图片 Content-Type。
     *
     * @param data 图片二进制数据
     * @return 对应的 MediaType，无法识别时默认返回 image/png
     */
    private org.springframework.http.MediaType detectImageContentType(byte[] data) {
        if (data == null || data.length < 4) {
            return org.springframework.http.MediaType.IMAGE_PNG;
        }
        // PNG 魔数: 89 50 4E 47
        if ((data[0] & 0xFF) == 0x89 && data[1] == 'P' && data[2] == 'N' && data[3] == 'G') {
            return org.springframework.http.MediaType.IMAGE_PNG;
        }
        // JPEG 魔数: FF D8 FF
        if ((data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xD8 && (data[2] & 0xFF) == 0xFF) {
            return org.springframework.http.MediaType.IMAGE_JPEG;
        }
        // GIF 魔数
        if (data[0] == 'G' && data[1] == 'I' && data[2] == 'F' && data[3] == '8') {
            return org.springframework.http.MediaType.IMAGE_GIF;
        }
        // ICO: 00 00 01 00
        if (data[0] == 0 && data[1] == 0 && data[2] == 1 && data[3] == 0) {
            return org.springframework.http.MediaType.parseMediaType("image/x-icon");
        }
        // SVG: 可能是 <svg 或 XML 声明开头（首字符可能带 BOM/空格，需容忍）
        String head = new String(data, 0, Math.min(data.length, 512), java.nio.charset.StandardCharsets.UTF_8)
                .replace("\uFEFF", "").trim().toLowerCase();
        if (head.startsWith("<svg") || head.startsWith("<?xml")) {
            return org.springframework.http.MediaType.parseMediaType("image/svg+xml");
        }
        // 兜底
        return org.springframework.http.MediaType.IMAGE_PNG;
    }

    /**
     * 带过期时间的缓存条目。
     *
     * @param <T> 缓存值类型
     */
    private static final class ExpiringValue<T> {
        final T value;
        final long expireAtMillis;

        ExpiringValue(T value, long ttlMillis) {
            this.value = value;
            this.expireAtMillis = System.currentTimeMillis() + ttlMillis;
        }

        boolean isExpired() {
            return System.currentTimeMillis() > expireAtMillis;
        }
    }

    /** Logo 缓存条目：图片字节（null 表示已尝试但未找到）+ 过期时间 */
    private static final class LogoCacheEntry {
        final byte[] bytes;
        final long expireAtMillis;

        LogoCacheEntry(byte[] bytes) {
            this.bytes = bytes;
            this.expireAtMillis = System.currentTimeMillis()
                    + (bytes != null ? LOGO_CACHE_TTL_MILLIS : LOGO_FAIL_CACHE_TTL_MILLIS);
        }

        boolean isExpired() {
            return System.currentTimeMillis() > expireAtMillis;
        }
    }

    /**
     * 从磁盘持久化缓存读取股票 Logo。
     *
     * <p>缓存目录为用户主目录下的 .fund-analysis/stock-logos/，文件名 = 股票代码 + .img。
     * 读取时校验文件必须是真实图片，且修改时间在 TTL 内（正面缓存 7 天，负面不落盘）。
     * 上次进程崩溃/重启后图标依然可用，避免每次启动都重新请求外部图标服务。</p>
     *
     * @param stockCode 股票代码
     * @return 有效图标字节，不存在/过期返回 null
     */
    private byte[] readLogoFromDisk(String stockCode) {
        try {
            java.nio.file.Path file = STOCK_LOGO_CACHE_DIR.resolve(stockCode + ".img");
            if (!java.nio.file.Files.exists(file)) {
                return null;
            }
            long lastModified = java.nio.file.Files.getLastModifiedTime(file).toMillis();
            if (System.currentTimeMillis() - lastModified > LOGO_CACHE_TTL_MILLIS) {
                java.nio.file.Files.deleteIfExists(file);
                log.debug("磁盘Logo缓存过期，删除: {}", stockCode);
                return null;
            }
            byte[] bytes = java.nio.file.Files.readAllBytes(file);
            if (isRealImage(bytes) && !isPlaceholderSvg(bytes)) {
                log.info("磁盘Logo缓存命中: {} ({} bytes)", stockCode, bytes.length);
                return bytes;
            }
            java.nio.file.Files.deleteIfExists(file);
        } catch (Exception e) {
            log.debug("读取磁盘Logo缓存失败: {} - {}", stockCode, e.getMessage());
        }
        return null;
    }

    /**
     * 将成功获取的股票 Logo 写入磁盘持久化缓存。
     *
     * @param stockCode 股票代码
     * @param logo 真实图标字节
     */
    private void writeLogoToDisk(String stockCode, byte[] logo) {
        try {
            java.nio.file.Files.createDirectories(STOCK_LOGO_CACHE_DIR);
            java.nio.file.Path file = STOCK_LOGO_CACHE_DIR.resolve(stockCode + ".img");
            java.nio.file.Files.write(file, logo);
            log.info("磁盘Logo缓存已写入: {} ({} bytes)", stockCode, logo.length);
        } catch (Exception e) {
            log.debug("写入磁盘Logo缓存失败: {} - {}", stockCode, e.getMessage());
        }
    }

    /**
     * 生成股票首字彩色 SVG 图标（兜底方案）。
     *
     * <p>当无法从公司官网获取 favicon 时，根据股票名称或代码生成一个
     * 圆角矩形 + 首字文字的标准 SVG 图标，保证前端持仓列表始终能展示图标。</p>
     *
     * @param stockCode 股票代码
     * @param stockName 股票名称（可为 null，此时使用代码首字符）
     * @return SVG 图标的二进制数据
     */
    private byte[] buildFallbackSvg(String stockCode, String stockName) {
        String[] colors = {
                "#f5222d", "#faad14", "#52c41a", "#4f8eff", "#a855f7",
                "#ec4899", "#14b8a6", "#fa8c16", "#1890ff", "#722ed1"
        };
        // 优先使用股票名称首字符，否则使用代码首字符
        String text;
        if (stockName != null && !stockName.trim().isEmpty()) {
            text = stockName.trim().substring(0, 1);
        } else if (stockCode != null && !stockCode.trim().isEmpty()) {
            text = stockCode.trim().substring(0, 1);
        } else {
            text = "?";
        }
        int colorIdx = Math.floorMod(stockCode != null ? stockCode.hashCode() : 0, colors.length);
        String bg = colors[colorIdx];
        String svg = String.format(
                "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"32\" height=\"32\"><rect width=\"32\" height=\"32\" rx=\"6\" fill=\"%s\"/><text x=\"16\" y=\"22\" text-anchor=\"middle\" fill=\"#fff\" font-size=\"16\" font-weight=\"700\" font-family=\"Arial,Helvetica,sans-serif\">%s</text></svg>",
                bg, escapeXml(text));
        return svg.getBytes(java.nio.charset.StandardCharsets.UTF_8);
    }

    /**
     * 转义 XML 特殊字符，防止生成非法 SVG
     */
    private String escapeXml(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private String fetchCompanyWebsite(String stockCode) {
        try {
            // 判断市场类型
            String market;
            if (stockCode.matches("^[A-Z]{1,5}$")) {
                // 美股
                market = "us";
            } else if (stockCode.matches("^\\d{5}$")) {
                // 港股
                market = "hk";
            } else if (stockCode.matches("^\\d{6}$")) {
                // A 股
                market = stockCode.startsWith("6") ? "sh" : "sz";
            } else {
                return null;
            }

            // 对于美股和港股，尝试直接使用知名公司的域名
            if ("us".equals(market)) {
                String website = getKnownUSCompanyWebsite(stockCode);
                if (website == null) {
                    // 未收录的美股：通过 Yahoo Finance 反查公司官网，再交给 favicon 并行池
                    website = fetchUSCompanyWebsiteViaYahoo(stockCode);
                }
                if (website != null) {
                    return website;
                }
            } else if ("hk".equals(market)) {
                String website = getKnownHKCompanyWebsite(stockCode);
                if (website != null) {
                    return website;
                }
            } else if ("sh".equals(market) || "sz".equals(market)) {
                String website = getKnownACompanyWebsite(stockCode);
                if (website != null) {
                    return website;
                }
            }

            // A 股使用东方财富的公司信息 API
            String url = "https://emweb.eastmoney.com/PC_HSF10/CompanySurvey/CompanySurveyAjax?code=" + market + stockCode;
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .timeout(Duration.ofSeconds(2))
                    .GET()
                    .build();
            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            // 提取 gswz 字段（公司网站）
            Pattern pattern = Pattern.compile("\"gswz\":\"([^\"]+)\"");
            Matcher matcher = pattern.matcher(response.body());
            if (matcher.find()) {
                String website = matcher.group(1).trim();
                if (!website.isEmpty() && !website.equals("--")) {
                    // 补全协议
                    if (!website.startsWith("http")) {
                        website = "https://" + website;
                    }
                    log.info("获取公司官网成功: {} -> {}", stockCode, website);
                    return website;
                }
            }
        } catch (Exception e) {
            log.debug("获取公司官网失败: {} - {}", stockCode, e.getMessage());
        }
        return null;
    }

    /**
     * 通过 Yahoo Finance 反查美股公司官网域名。
     *
     * <p>Yahoo Finance quoteSummary.assetProfile.website 字段提供公司官网。
     * 仅用于未收录在本地映射表的冷门美股，为 favicon 并行池提供真实域名。</p>
     *
     * @param stockCode 美股股票代码
     * @return 公司官网 URL，获取失败返回 null
     */
    private String fetchUSCompanyWebsiteViaYahoo(String stockCode) {
        try {
            String url = "https://query1.finance.yahoo.com/v10/finance/quoteSummary/"
                    + stockCode + "?modules=assetProfile";
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .header("Accept", "application/json,text/plain,*/*")
                    .timeout(Duration.ofSeconds(3))
                    .GET()
                    .build();
            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200 && response.body() != null) {
                String body = response.body();
                Pattern pattern = Pattern.compile("\"website\":\\s*\"([^\"]+)\"");
                Matcher matcher = pattern.matcher(body);
                if (matcher.find()) {
                    String website = matcher.group(1).trim();
                    if (!website.isEmpty() && !website.equals("--") && !"null".equals(website)) {
                        if (!website.startsWith("http")) {
                            website = "https://" + website;
                        }
                        log.info("Yahoo反查官网成功: {} -> {}", stockCode, website);
                        return website;
                    }
                }
            }
        } catch (Exception e) {
            log.debug("Yahoo反查官网失败: {} - {}", stockCode, e.getMessage());
        }
        return null;
    }

    /**
     * 获取已知 A 股公司的官方网站
     *
     * <p>维护了一份常见 A 股公司的网站映射表，用于获取公司 favicon。
     * 优先于东方财富 API，避免接口波动导致获取失败。未收录的返回 null。</p>
     *
     * @param stockCode A 股股票代码（如 600519、000858）
     * @return 公司网站 URL，未找到返回 null
     */
    private String getKnownACompanyWebsite(String stockCode) {
        return knownAWebsites().get(stockCode);
    }

    /**
     * 获取已知美股公司的官方网站
     *
     * <p>维护了一份常见美股公司的网站映射表，用于获取公司 favicon。
     * 包括科技巨头（AAPL、MSFT、GOOGL）、半导体公司（TSM、NVDA、AMD）等。</p>
     *
     * @param stockCode 美股股票代码（如 AAPL、TSM）
     * @return 公司网站 URL，未找到返回 null
     */
    private String getKnownUSCompanyWebsite(String stockCode) {
        return knownUsWebsites().get(stockCode.toUpperCase());
    }

    /**
     * 获取已知港股公司的官方网站
     *
     * <p>维护了一份常见港股公司的网站映射表，用于获取公司 favicon。
     * 包括互联网巨头（00700 腾讯、09988 阿里）、新能源车企（02015 理想、09866 蔚来）等。</p>
     *
     * @param stockCode 港股股票代码（如 00700、09988）
     * @return 公司网站 URL，未找到返回 null
     */
    private String getKnownHKCompanyWebsite(String stockCode) {
        return knownHkWebsites().get(stockCode);
    }

    /**
     * 从公司官网获取favicon
     */
    private byte[] fetchFavicon(String website) {
        // 1. 尝试直接获取 /favicon.ico
        String[] paths = {"/favicon.ico", "/favicon.png", "/apple-touch-icon.png"};
        for (String path : paths) {
            try {
                String faviconUrl = website.endsWith("/") ? website + path.substring(1) : website + path;
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(faviconUrl))
                        .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                        .header("Accept", "image/*,*/*;q=0.8")
                        .timeout(Duration.ofSeconds(2))
                        .GET()
                        .build();
                HttpResponse<byte[]> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofByteArray());
                if (response.statusCode() == 200 && response.body() != null && response.body().length > 100) {
                    // 必须是真实图片（校验魔数），避免官网返回 HTML 错误页 / 防爬 JS 脚本被当成图标
                    byte[] body = response.body();
                    if (isRealImage(body)) {
                        log.info("获取favicon成功: {} ({} bytes)", faviconUrl, body.length);
                        return body;
                    }
                }
            } catch (Exception ignored) {}
        }
        // 2. 从HTML页面提取 <link rel="icon"> 标签
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(website))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                    .timeout(Duration.ofSeconds(2))
                    .GET()
                    .build();
            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200 && response.body() != null) {
                Pattern pattern = Pattern.compile("<link[^>]*rel=\"(?:shortcut )?icon\"[^>]*href=\"([^\"]+)\"", Pattern.CASE_INSENSITIVE);
                Matcher matcher = pattern.matcher(response.body());
                if (matcher.find()) {
                    String href = matcher.group(1);
                    if (href.startsWith("//")) href = "https:" + href;
                    else if (href.startsWith("/")) href = website + href;
                    else if (!href.startsWith("http")) href = website + "/" + href;
                    HttpRequest iconReq = HttpRequest.newBuilder()
                            .uri(URI.create(href))
                            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                            .timeout(Duration.ofSeconds(2))
                            .GET()
                            .build();
                    HttpResponse<byte[]> iconResp = HTTP_CLIENT.send(iconReq, HttpResponse.BodyHandlers.ofByteArray());
                    if (iconResp.statusCode() == 200 && iconResp.body() != null && iconResp.body().length > 100) {
                        byte[] body = iconResp.body();
                        // 同样校验真实图片格式
                        if (isRealImage(body)) {
                            log.info("从HTML提取favicon成功: {} ({} bytes)", href, body.length);
                            return body;
                        }
                    }
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    /**
     * 使用 icon.horse 代理服务获取favicon
     *
     * <p>icon.horse 对带 www. 前缀的域名返回 301 跳转到裸域名，为减少网络往返，
     * 直接剥离 www. 前缀请求裸域名。网络不稳定时自动重试一次。</p>
     */
    private byte[] fetchFromIconHorse(String website) {
        // icon.horse 接口只接受纯域名（不含协议前缀和路径），
        // 否则会返回 404/超时导致真实 favicon 获取失败
        String domain = website;
        int schemeIdx = domain.indexOf("://");
        if (schemeIdx >= 0) {
            domain = domain.substring(schemeIdx + 3);
        }
        int pathIdx = domain.indexOf("/");
        if (pathIdx >= 0) {
            domain = domain.substring(0, pathIdx);
        }
        // 剥离 www. 前缀，避免 icon.horse 的 301 重定向（额外一次网络往返）
        if (domain.startsWith("www.")) {
            domain = domain.substring(4);
        }

        for (int attempt = 1; attempt <= 2; attempt++) {
            try {
                String url = "https://icon.horse/icon/" + domain;
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                        .header("Accept", "image/*,*/*;q=0.8")
                        .timeout(Duration.ofSeconds(6))
                        .GET()
                        .build();
                HttpResponse<byte[]> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofByteArray());
                if (response.statusCode() == 200 && response.body() != null && response.body().length > 100) {
                    byte[] body = response.body();
                    if (isRealImage(body)) {
                        log.info("icon.horse获取成功: {} ({} bytes, attempt {})", domain, body.length, attempt);
                        return body;
                    }
                    log.debug("icon.horse返回非图片内容: {} ({} bytes)", domain, body.length);
                }
            } catch (Exception e) {
                log.debug("icon.horse获取失败: {} - {} (attempt {})", domain, e.getMessage(), attempt);
            }
        }
        return null;
    }

    /**
     * 使用 favicon.im 服务获取网站图标
     *
     * <p>favicon.im 是一个免费的 favicon 获取服务，支持任意网站。</p>
     *
     * @param website 网站 URL
     * @return 图标数据，获取失败返回 null
     */
    private byte[] fetchFromFaviconIm(String website) {
        try {
            // 提取域名
            String domain = website.replace("https://", "").replace("http://", "").replace("www.", "");
            if (domain.endsWith("/")) {
                domain = domain.substring(0, domain.length() - 1);
            }
            int pathIdx = domain.indexOf("/");
            if (pathIdx >= 0) {
                domain = domain.substring(0, pathIdx);
            }

            String url = "https://favicon.im/" + domain + ".ico";
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build();
            HttpResponse<byte[]> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() == 200 && response.body() != null && response.body().length > 100) {
                byte[] body = response.body();
                if (isRealImage(body)) {
                    log.info("favicon.im获取成功: {} ({} bytes)", domain, body.length);
                    return body;
                }
                log.debug("favicon.im返回非图片内容: {} ({} bytes)", domain, body.length);
            }
        } catch (Exception e) {
            log.debug("favicon.im获取失败: {} - {}", website, e.getMessage());
        }
        return null;
    }

    /**
     * 使用 Google Favicon 服务获取网站图标。
     *
     * <p>Google 的 favicon 搜索引擎覆盖极广，几乎对所有域名都有图标，
     * 是无额外域名映射时的可靠兜底。</p>
     *
     * @param domain 纯域名（不含协议前缀）
     * @return 图标数据，获取失败返回 null
     */
    private byte[] fetchFromGoogleFavicon(String domain) {
        try {
            String url = "https://www.google.com/s2/favicons?domain=" + domain + "&sz=128";
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .header("Accept", "image/*,*/*;q=0.8")
                    .timeout(Duration.ofSeconds(4))
                    .GET()
                    .build();
            HttpResponse<byte[]> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() == 200 && response.body() != null && response.body().length > 100) {
                byte[] body = response.body();
                if (isRealImage(body) && !isPlaceholderSvg(body)) {
                    log.info("Google Favicon获取成功: {} ({} bytes)", domain, body.length);
                    return body;
                }
                log.debug("Google Favicon返回非图片内容: {} ({} bytes)", domain, body.length);
            }
        } catch (Exception e) {
            log.debug("Google Favicon获取失败: {} - {}", domain, e.getMessage());
        }
        return null;
    }

    /**
     * 使用 Google faviconV2 接口获取网站图标（增强版）。
     *
     * <p>相比 s2/favicons，该接口支持 apple-touch-icon 等更大尺寸的图标源，
     * 图标质量更高，且官方标注可在不提供密钥时使用。</p>
     *
     * @param domain 纯域名（不含协议前缀）
     * @return 图标数据，获取失败返回 null
     */
    private byte[] fetchFromGoogleFaviconV2(String domain) {
        try {
            String url = "https://t3.gstatic.com/faviconV2?client=SOCIAL&type=FAVICON&fallback_opts=TYPE,SIZE,URL"
                    + "&url=https://" + domain + "/&size=128";
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .header("Accept", "image/*,*/*;q=0.8")
                    .timeout(Duration.ofSeconds(4))
                    .GET()
                    .build();
            HttpResponse<byte[]> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() == 200 && response.body() != null && response.body().length > 100) {
                byte[] body = response.body();
                if (isRealImage(body) && !isPlaceholderSvg(body)) {
                    log.info("Google faviconV2获取成功: {} ({} bytes)", domain, body.length);
                    return body;
                }
                log.debug("Google faviconV2返回非图片内容: {} ({} bytes)", domain, body.length);
            }
        } catch (Exception e) {
            log.debug("Google faviconV2获取失败: {} - {}", domain, e.getMessage());
        }
        return null;
    }

    /**
     * 使用 Yandex 图标服务获取网站图标。
     *
     * <p>Yandex 为俄罗斯搜索引擎，其 favicon CDN 独立于欧美 CDN 网络，
     * 在欧美源被墙/超时时可作为额外兜底。</p>
     *
     * @param domain 纯域名（不含协议前缀）
     * @return 图标数据，获取失败返回 null
     */
    private byte[] fetchFromYandexFavicon(String domain) {
        try {
            String url = "https://favicon.yandex.net/favicon/" + domain;
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .header("Accept", "image/*,*/*;q=0.8")
                    .timeout(Duration.ofSeconds(4))
                    .GET()
                    .build();
            HttpResponse<byte[]> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() == 200 && response.body() != null && response.body().length > 100) {
                byte[] body = response.body();
                if (isRealImage(body) && !isPlaceholderSvg(body)) {
                    log.info("Yandex Favicon获取成功: {} ({} bytes)", domain, body.length);
                    return body;
                }
                log.debug("Yandex Favicon返回非图片内容: {} ({} bytes)", domain, body.length);
            }
        } catch (Exception e) {
            log.debug("Yandex Favicon获取失败: {} - {}", domain, e.getMessage());
        }
        return null;
    }

    /**
     * 使用 Unavatar 聚合服务获取网站图标。
     *
     * <p>Unavatar 聚合并缓存了多个 favicon 数据源（Google、DuckDuckGo、besticon、
     * Apple Touch Icon 等），一次请求自动择优返回，是覆盖率最高的兜底源之一。</p>
     *
     * @param domain 纯域名（不含协议前缀）
     * @return 图标数据，获取失败返回 null
     */
    private byte[] fetchFromUnavatar(String domain) {
        try {
            String url = "https://unavatar.io/" + domain + "?fallback=false";
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .header("Accept", "image/*,*/*;q=0.8")
                    .timeout(Duration.ofSeconds(4))
                    .GET()
                    .build();
            HttpResponse<byte[]> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() == 200 && response.body() != null && response.body().length > 100) {
                byte[] body = response.body();
                if (isRealImage(body) && !isPlaceholderSvg(body)) {
                    log.info("Unavatar获取成功: {} ({} bytes)", domain, body.length);
                    return body;
                }
                log.debug("Unavatar返回非图片内容: {} ({} bytes)", domain, body.length);
            }
        } catch (Exception e) {
            log.debug("Unavatar获取失败: {} - {}", domain, e.getMessage());
        }
        return null;
    }

    /**
     * 使用 DuckDuckGo 图标服务获取网站图标。
     *
     * <p>DuckDuckGo 聚合了多个 favicon 数据源，覆盖率较高，是独立于 icon.horse 的服务。</p>
     *
     * @param domain 纯域名（不含协议前缀）
     * @return 图标数据，获取失败返回 null
     */
    private byte[] fetchFromDuckDuckGo(String domain) {
        try {
            String url = "https://icons.duckduckgo.com/ip3/" + domain + ".ico";
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .header("Accept", "image/*,*/*;q=0.8")
                    .timeout(Duration.ofSeconds(4))
                    .GET()
                    .build();
            HttpResponse<byte[]> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() == 200 && response.body() != null && response.body().length > 100) {
                byte[] body = response.body();
                if (isRealImage(body) && !isPlaceholderSvg(body)) {
                    log.info("DuckDuckGo获取成功: {} ({} bytes)", domain, body.length);
                    return body;
                }
                log.debug("DuckDuckGo返回非图片内容: {} ({} bytes)", domain, body.length);
            }
        } catch (Exception e) {
            log.debug("DuckDuckGo获取失败: {} - {}", domain, e.getMessage());
        }
        return null;
    }

    /**
     * 使用 Statically CDN 的 favicon 服务获取网站图标。
     *
     * <p>Statically 提供免费的 favicon CDN，可作为备选源。</p>
     *
     * @param domain 纯域名（不含协议前缀）
     * @return 图标数据，获取失败返回 null
     */
    private byte[] fetchFromStatically(String domain) {
        try {
            String url = "https://cdn.statically.io/icons/" + domain + "/" + domain + "-128.png";
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .header("Accept", "image/*,*/*;q=0.8")
                    .timeout(Duration.ofSeconds(4))
                    .GET()
                    .build();
            HttpResponse<byte[]> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() == 200 && response.body() != null && response.body().length > 100) {
                byte[] body = response.body();
                if (isRealImage(body) && !isPlaceholderSvg(body)) {
                    log.info("Statically获取成功: {} ({} bytes)", domain, body.length);
                    return body;
                }
                log.debug("Statically返回非图片内容: {} ({} bytes)", domain, body.length);
            }
        } catch (Exception e) {
            log.debug("Statically获取失败: {} - {}", domain, e.getMessage());
        }
        return null;
    }

    /**
     * 将网站 URL 归一化为纯域名（去除协议、路径、www 前缀）。
     *
     * @param website 网站 URL
     * @return 纯域名，无法解析返回 null
     */
    private String normalizeDomain(String website) {
        if (website == null || website.isEmpty()) {
            return null;
        }
        String domain = website;
        int schemeIdx = domain.indexOf("://");
        if (schemeIdx >= 0) {
            domain = domain.substring(schemeIdx + 3);
        }
        int pathIdx = domain.indexOf("/");
        if (pathIdx >= 0) {
            domain = domain.substring(0, pathIdx);
        }
        if (domain.startsWith("www.")) {
            domain = domain.substring(4);
        }
        return domain.isEmpty() ? null : domain;
    }

    /**
     * 并行尝试多个 favicon 代理服务获取图标。
     *
     * <p>将候选官网域名同时提交给 icon.horse / Google / DuckDuckGo / Statically / favicon.im，
     * 并行请求任一成功即返回，多个候选域名也并行探测，大幅提高成功率和响应速度。</p>
     *
     * @param candidateWebsites 候选官网 URL 列表
     * @return 图标数据，全部失败返回 null
     */
    private byte[] fetchFromFaviconProxyServices(List<String> candidateWebsites) {
        List<String> domains = new java.util.ArrayList<>();
        for (String website : candidateWebsites) {
            String domain = normalizeDomain(website);
            if (domain != null && !domain.isEmpty()) {
                domains.add(domain);
            }
        }
        if (domains.isEmpty()) {
            return null;
        }

        List<CompletableFuture<byte[]>> futures = new java.util.ArrayList<>();
        for (String domain : domains) {
            futures.add(CompletableFuture.supplyAsync(() -> fetchFromIconHorse(domain), LOGO_FETCH_POOL));
            futures.add(CompletableFuture.supplyAsync(() -> fetchFromGoogleFavicon(domain), LOGO_FETCH_POOL));
            futures.add(CompletableFuture.supplyAsync(() -> fetchFromGoogleFaviconV2(domain), LOGO_FETCH_POOL));
            futures.add(CompletableFuture.supplyAsync(() -> fetchFromDuckDuckGo(domain), LOGO_FETCH_POOL));
            futures.add(CompletableFuture.supplyAsync(() -> fetchFromStatically(domain), LOGO_FETCH_POOL));
            futures.add(CompletableFuture.supplyAsync(() -> fetchFromFaviconIm(domain), LOGO_FETCH_POOL));
            futures.add(CompletableFuture.supplyAsync(() -> fetchFromYandexFavicon(domain), LOGO_FETCH_POOL));
            futures.add(CompletableFuture.supplyAsync(() -> fetchFromUnavatar(domain), LOGO_FETCH_POOL));
        }
        // 并发等待，最多 10 秒（各服务内部已有 4~6 秒超时）
        try {
            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0]))
                    .get(10, java.util.concurrent.TimeUnit.SECONDS);
        } catch (Exception e) {
            log.debug("并行favicon获取提前结束: {}", e.getMessage());
        }
        for (CompletableFuture<byte[]> future : futures) {
            try {
                byte[] body = future.getNow(null);
                if (body != null && isRealImage(body) && !isPlaceholderSvg(body)) {
                    return body;
                }
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    /**
     * 从公开商标 Logo CDN 获取公司 Logo（最后一级网络兜底）。
     *
     * <p>Clearbit Logo 为知名公司的公开商标 Logo（非 favicon），
     * 对知名公司图标质量更好，未收录的域名返回 null。</p>
     *
     * @param stockCode 股票代码
     * @param candidateWebsites 候选官网 URL 列表
     * @return Logo 数据，获取失败返回 null
     */
    private byte[] fetchFromPublicLogoCdn(String stockCode, List<String> candidateWebsites) {
        // 美股：优先使用已知官网域名的 Clearbit Logo
        if (candidateWebsites.isEmpty() && stockCode.matches("^[A-Z]{1,5}$")) {
            String website = getKnownUSCompanyWebsite(stockCode);
            if (website != null) {
                String domain = normalizeDomain(website);
                byte[] logo = fetchClearbitLogo(domain);
                if (logo != null) {
                    return logo;
                }
            }
        }
        // 其余：遍历候选域名尝试 Clearbit
        for (String website : candidateWebsites) {
            String domain = normalizeDomain(website);
            byte[] logo = fetchClearbitLogo(domain);
            if (logo != null) {
                return logo;
            }
        }
        return null;
    }

    /**
     * 使用 Clearbit Logo 服务获取域名对应的公司 Logo。
     *
     * @param domain 纯域名
     * @return Logo 数据，获取失败返回 null
     */
    private byte[] fetchClearbitLogo(String domain) {
        if (domain == null || domain.isEmpty()) {
            return null;
        }
        try {
            String url = "https://logo.clearbit.com/" + domain + "?size=128";
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .header("Accept", "image/*,*/*;q=0.8")
                    .timeout(Duration.ofSeconds(4))
                    .GET()
                    .build();
            HttpResponse<byte[]> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() == 200 && response.body() != null && response.body().length > 100) {
                byte[] body = response.body();
                if (isRealImage(body) && !isPlaceholderSvg(body)) {
                    log.info("Clearbit Logo获取成功: {} ({} bytes)", domain, body.length);
                    return body;
                }
                log.debug("Clearbit Logo返回非图片内容: {} ({} bytes)", domain, body.length);
            }
        } catch (Exception e) {
            log.debug("Clearbit Logo获取失败: {} - {}", domain, e.getMessage());
        }
        return null;
    }

    /**
     * 使用 Yahoo Finance / Clearbit 服务获取美股公司 logo。
     *
     * <p>通过已知美股公司的官网域名调用 Clearbit Logo API 获取公司商标 Logo。
     * 适用于美股公司，未收录的返回 null。</p>
     *
     * @param stockCode 美股股票代码
     * @return logo 数据，获取失败返回 null
     */
    private byte[] fetchFromYahooFinance(String stockCode) {
        String website = getKnownUSCompanyWebsite(stockCode);
        if (website == null) {
            return null;
        }
        String domain = normalizeDomain(website);
        return fetchClearbitLogo(domain);
    }
}