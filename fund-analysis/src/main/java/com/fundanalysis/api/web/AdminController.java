package com.fundanalysis.api.web;

import com.fundanalysis.api.dto.ApiResponse;
import com.fundanalysis.application.port.FundDataSourcePort;
import com.fundanalysis.application.service.DataCollectionService;
import com.fundanalysis.application.service.DataSchedulerService;
import com.fundanalysis.application.service.FundClassificationService;
import com.fundanalysis.application.service.SectorClassificationService;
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
            .build();
    // 缓存股票代码 -> 公司官网域名
    private final ConcurrentHashMap<String, String> companyWebsiteCache = new ConcurrentHashMap<>();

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
    public ApiResponse<List<FundInfoEntity>> getFundsBySector(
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

    /** 股票 Logo 缓存，key 为股票代码，value 为图片字节（null 表示已尝试但未找到） */
    private final ConcurrentHashMap<String, byte[]> logoBytesCache = new ConcurrentHashMap<>();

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
    @Operation(summary = "获取股票公司Logo", description = "根据股票代码获取公司官网favicon，返回图片二进制")
    @GetMapping("/stock-logo/{stockCode}")
    public org.springframework.http.ResponseEntity<byte[]> getStockLogo(
            @Parameter(description = "股票代码") @PathVariable String stockCode) {
        try {
            // 检查缓存（null表示已尝试过但没找到）
            if (logoBytesCache.containsKey(stockCode)) {
                byte[] cached = logoBytesCache.get(stockCode);
                if (cached != null) {
                    return org.springframework.http.ResponseEntity.ok()
                            .contentType(org.springframework.http.MediaType.IMAGE_PNG)
                            .cacheControl(org.springframework.http.CacheControl.maxAge(java.time.Duration.ofDays(7)))
                            .body(cached);
                }
                return org.springframework.http.ResponseEntity.notFound().build();
            }

            String website = companyWebsiteCache.get(stockCode);
            if (website == null) {
                website = fetchCompanyWebsite(stockCode);
                if (website != null) {
                    companyWebsiteCache.put(stockCode, website);
                }
            }

            byte[] logo = null;
            if (website != null) {
                // 1. 直接从公司官网获取favicon
                logo = fetchFavicon(website);
                // 2. 用icon.horse代理获取
                if (logo == null) {
                    logo = fetchFromIconHorse(website);
                }
            }

            // 3. 如果还是没有，尝试使用 favicon.im 服务
            if (logo == null && website != null) {
                logo = fetchFromFaviconIm(website);
            }

            // 4. 对于美股，尝试使用 Yahoo Finance 的 logo
            if (logo == null && stockCode.matches("^[A-Z]{1,5}$")) {
                logo = fetchFromYahooFinance(stockCode);
            }

            if (logo != null) {
                logoBytesCache.put(stockCode, logo);
                return org.springframework.http.ResponseEntity.ok()
                        .contentType(org.springframework.http.MediaType.IMAGE_PNG)
                        .cacheControl(org.springframework.http.CacheControl.maxAge(java.time.Duration.ofDays(7)))
                        .body(logo);
            } else {
                // 没有favicon，返回404，前端自行生成兜底
                logoBytesCache.put(stockCode, null);
                return org.springframework.http.ResponseEntity.notFound()
                        .cacheControl(org.springframework.http.CacheControl.maxAge(java.time.Duration.ofDays(1)))
                        .build();
            }
        } catch (Exception e) {
            log.debug("获取股票Logo失败: {} - {}", stockCode, e.getMessage());
            return org.springframework.http.ResponseEntity.notFound()
                    .cacheControl(org.springframework.http.CacheControl.maxAge(java.time.Duration.ofHours(1)))
                    .build();
        }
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
                if (website != null) {
                    return website;
                }
            } else if ("hk".equals(market)) {
                String website = getKnownHKCompanyWebsite(stockCode);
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
     * 获取已知美股公司的官方网站
     *
     * <p>维护了一份常见美股公司的网站映射表，用于获取公司 favicon。
     * 包括科技巨头（AAPL、MSFT、GOOGL）、半导体公司（TSM、NVDA、AMD）等。</p>
     *
     * @param stockCode 美股股票代码（如 AAPL、TSM）
     * @return 公司网站 URL，未找到返回 null
     */
    private String getKnownUSCompanyWebsite(String stockCode) {
        // 常见美股公司的网站映射
        Map<String, String> knownCompanies = Map.ofEntries(
                Map.entry("AAPL", "https://www.apple.com"),
                Map.entry("MSFT", "https://www.microsoft.com"),
                Map.entry("GOOGL", "https://www.google.com"),
                Map.entry("GOOG", "https://www.google.com"),
                Map.entry("AMZN", "https://www.amazon.com"),
                Map.entry("META", "https://www.meta.com"),
                Map.entry("TSLA", "https://www.tesla.com"),
                Map.entry("NVDA", "https://www.nvidia.com"),
                Map.entry("TSM", "https://www.tsmc.com"),
                Map.entry("AVGO", "https://www.broadcom.com"),
                Map.entry("ORCL", "https://www.oracle.com"),
                Map.entry("CSCO", "https://www.cisco.com"),
                Map.entry("ADBE", "https://www.adobe.com"),
                Map.entry("CRM", "https://www.salesforce.com"),
                Map.entry("AMD", "https://www.amd.com"),
                Map.entry("INTC", "https://www.intel.com"),
                Map.entry("QCOM", "https://www.qualcomm.com"),
                Map.entry("MU", "https://www.micron.com"),
                Map.entry("AMAT", "https://www.appliedmaterials.com"),
                Map.entry("LRCX", "https://www.lamresearch.com"),
                Map.entry("KLAC", "https://www.kla.com"),
                Map.entry("MRVL", "https://www.marvell.com"),
                Map.entry("SNPS", "https://www.synopsys.com"),
                Map.entry("CDNS", "https://www.cadence.com"),
                Map.entry("MELI", "https://www.mercadolibre.com"),
                Map.entry("PYPL", "https://www.paypal.com"),
                Map.entry("SQ", "https://squareup.com"),
                Map.entry("SHOP", "https://www.shopify.com"),
                Map.entry("SE", "https://www.sea.com"),
                Map.entry("GRAB", "https://www.grab.com"),
                Map.entry("BABA", "https://www.alibabagroup.com"),
                Map.entry("JD", "https://www.jd.com"),
                Map.entry("PDD", "https://www.pinduoduo.com"),
                Map.entry("BIDU", "https://www.baidu.com"),
                Map.entry("NIO", "https://www.nio.com"),
                Map.entry("LI", "https://www.lixiang.com"),
                Map.entry("XPEV", "https://www.xiaopeng.com"),
                Map.entry("CIEN", "https://www.ciena.com"),
                Map.entry("COHR", "https://www.coherent.com"),
                Map.entry("LITE", "https://www.lumentum.com"),
                Map.entry("GLW", "https://www.corning.com"),
                Map.entry("VIAV", "https://www.viavisolutions.com"),
                Map.entry("SNDK", "https://www.westerndigital.com"),
                Map.entry("TER", "https://www.teradyne.com"),
                Map.entry("AEIS", "https://www.advancedenergy.com")
        );

        return knownCompanies.get(stockCode.toUpperCase());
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
        // 常见港股公司的网站映射
        Map<String, String> knownCompanies = Map.ofEntries(
                Map.entry("09988", "https://www.alibabagroup.com"),
                Map.entry("09618", "https://www.jd.com"),
                Map.entry("03690", "https://www.meituan.com"),
                Map.entry("09999", "https://www.netease.com"),
                Map.entry("01810", "https://www.mi.com"),
                Map.entry("00700", "https://www.tencent.com"),
                Map.entry("09888", "https://www.baidu.com"),
                Map.entry("09961", "https://www.trip.com"),
                Map.entry("01024", "https://www.kuaishou.com"),
                Map.entry("09626", "https://www.bilibili.com"),
                Map.entry("02015", "https://www.lixiang.com"),
                Map.entry("09866", "https://www.nio.com"),
                Map.entry("09868", "https://www.xiaopeng.com"),
                Map.entry("00941", "https://www.chinamobile.com"),
                Map.entry("00883", "https://www.cnooc.com"),
                Map.entry("01398", "https://www.icbc.com.cn"),
                Map.entry("03988", "https://www.bank-of-china.com"),
                Map.entry("00939", "https://www.ccb.com"),
                Map.entry("01288", "https://www.abchina.com"),
                Map.entry("00388", "https://www.hkex.com.hk")
        );

        return knownCompanies.get(stockCode);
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
                    // 检查是否是真实图片（不是HTML错误页）
                    byte[] body = response.body();
                    if (!new String(body, 0, Math.min(20, body.length)).contains("<!")) {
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
                        if (!new String(body, 0, Math.min(20, body.length)).contains("<!")) {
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
     */
    private byte[] fetchFromIconHorse(String website) {
        try {
            String url = "https://icon.horse/icon/" + website;
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .timeout(Duration.ofSeconds(3))
                    .GET()
                    .build();
            HttpResponse<byte[]> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() == 200 && response.body() != null && response.body().length > 100) {
                log.info("icon.horse获取成功: {} ({} bytes)", website, response.body().length);
                return response.body();
            }
        } catch (Exception e) {
            log.debug("icon.horse获取失败: {} - {}", website, e.getMessage());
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

            String url = "https://favicon.im/" + domain + ".ico";
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .timeout(Duration.ofSeconds(2))
                    .GET()
                    .build();
            HttpResponse<byte[]> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() == 200 && response.body() != null && response.body().length > 100) {
                log.info("favicon.im获取成功: {} ({} bytes)", domain, response.body().length);
                return response.body();
            }
        } catch (Exception e) {
            log.debug("favicon.im获取失败: {} - {}", website, e.getMessage());
        }
        return null;
    }

    /**
     * 使用 Clearbit Logo 服务获取美股公司 logo
     *
     * <p>通过 Yahoo Finance 的公司页面获取 logo，适用于美股公司。</p>
     *
     * @param stockCode 美股股票代码
     * @return logo 数据，获取失败返回 null
     */
    private byte[] fetchFromYahooFinance(String stockCode) {
        try {
            String url = "https://logo.clearbit.com/https://finance.yahoo.com/quote/" + stockCode;
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .timeout(Duration.ofSeconds(2))
                    .GET()
                    .build();
            HttpResponse<byte[]> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() == 200 && response.body() != null && response.body().length > 100) {
                log.info("Yahoo Finance logo获取成功: {} ({} bytes)", stockCode, response.body().length);
                return response.body();
            }
        } catch (Exception e) {
            log.debug("Yahoo Finance logo获取失败: {} - {}", stockCode, e.getMessage());
        }
        return null;
    }
}
