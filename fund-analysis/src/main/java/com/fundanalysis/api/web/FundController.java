package com.fundanalysis.api.web;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fundanalysis.api.dto.*;
import com.fundanalysis.application.service.*;
import com.fundanalysis.common.util.RedisCacheService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 基金数据控制器
 *
 * <p>提供基金基础数据的 REST 查询接口，是基金分析系统的核心数据入口。</p>
 *
 * <p>主要职责：</p>
 * <ul>
 *   <li>基金列表查询（支持分页、筛选、排序）</li>
 *   <li>基金详情查询（含自动数据补全机制）</li>
 *   <li>基金净值历史数据查询（含数据不足时自动采集）</li>
 *   <li>基金搜索、持仓查询、实时估值查询</li>
 *   <li>热门基金和新发基金推荐</li>
 * </ul>
 *
 * <p>数据自动补全机制：当数据库中基金数据不完整或不足时，控制器会自动触发
 * {@link DataCollectionService} 从东方财富数据源抓取补充数据，对调用方透明。</p>
 *
 * @see FundDataService 基金数据业务服务
 * @see DataCollectionService 数据采集服务
 */
@Slf4j
@Tag(name = "基金数据", description = "基金基础数据查询接口")
@RestController
@RequestMapping("/api/v1/funds")
@RequiredArgsConstructor
public class FundController {

    /** 基金数据业务服务，负责基金数据的查询和处理 */
    private final FundDataService fundDataService;

    /** 数据采集服务，负责从东方财富等外部数据源抓取基金数据 */
    private final DataCollectionService dataCollectionService;

    /** 风格漂移检测服务 */
    private final StyleDriftService styleDriftService;

    /** 智能定投回测服务 */
    private final SmartDcaService smartDcaService;

    /** 持仓穿透分析服务 */
    private final PositionPenetrationService positionPenetrationService;

    /** 业绩归因分析服务 */
    private final AttributionService attributionService;

    /** Redis 缓存服务 */
    private final RedisCacheService redisCacheService;

    /**
     * 获取基金列表
     *
     * <p>支持多维度筛选和排序的分页查询接口。可通过基金类型过滤、关键词搜索，
     * 并按指定字段和方向排序。默认按日收益率降序排列。</p>
     *
     * @param page     页码，从 1 开始，默认 1
     * @param size     每页记录数，默认 20
     * @param fundType 基金类型（1=股票型, 2=混合型, 3=债券型, 4=货币型, 5=另类, 6=FOF, 7=QDII），可选
     * @param keyword  搜索关键词（匹配基金名称或代码），可选
     * @param sortBy   排序字段（如 daily_return, nav, total_return 等），默认 daily_return
     * @param sortOrder 排序方向（asc 升序, desc 降序），默认 desc
     * @return 分页的基金信息列表
     */
    @Operation(summary = "基金列表", description = "获取基金列表，支持筛选、排序、分页")
    @GetMapping
    public ApiResponse<PageResult<FundInfoDto>> listFunds(
            @Parameter(description = "页码") @RequestParam(defaultValue = "1") int page,
            @Parameter(description = "每页大小") @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "基金类型") @RequestParam(required = false) Integer fundType,
            @Parameter(description = "关键词") @RequestParam(required = false) String keyword,
            @Parameter(description = "排序字段") @RequestParam(defaultValue = "daily_return") String sortBy,
            @Parameter(description = "排序方向") @RequestParam(defaultValue = "desc") String sortOrder) {

        // 只缓存首页默认查询（无筛选、无搜索、默认排序）
        boolean isDefaultQuery = page == 1 && keyword == null && "daily_return".equals(sortBy) && "desc".equals(sortOrder);
        if (isDefaultQuery) {
            String cacheKey = "funds:list:page1:size" + size + (fundType != null ? ":type" + fundType : "");
            PageResult<FundInfoDto> cached = redisCacheService.get(cacheKey, new com.fasterxml.jackson.core.type.TypeReference<PageResult<FundInfoDto>>() {});
            if (cached != null) {
                return ApiResponse.ok(cached);
            }
            PageResult<FundInfoDto> result = fundDataService.listFunds(page, size, fundType, keyword, sortBy, sortOrder);
            // 交易时段5分钟缓存，非交易时段自动延长（避免频繁冷查询触发多表JOIN排序）
            redisCacheService.setWithTradingAware(cacheKey, result, 5, TimeUnit.MINUTES);
            return ApiResponse.ok(result);
        }

        return ApiResponse.ok(fundDataService.listFunds(page, size, fundType, keyword, sortBy, sortOrder));
    }

    /**
     * 获取热门基金列表
     *
     * <p>从东方财富获取当前热门基金，按关注度或交易量排序。返回的数量由 limit 参数控制。</p>
     *
     * @param limit 返回的基金数量，默认 20
     * @return 热门基金信息列表
     */
    @Operation(summary = "热门基金", description = "获取东方财富热门基金")
    @GetMapping("/hot")
    public ApiResponse<List<FundInfoDto>> getHotFunds(
            @Parameter(description = "数量") @RequestParam(defaultValue = "20") int limit) {
        String cacheKey = "funds:hot:" + limit;

        // 尝试从 Redis 获取缓存
        List<FundInfoDto> cached = redisCacheService.get(cacheKey, new com.fasterxml.jackson.core.type.TypeReference<List<FundInfoDto>>() {});
        if (cached != null && !cached.isEmpty()) {
            return ApiResponse.ok(cached);
        }

        List<FundInfoDto> result = fundDataService.listHotFunds(limit);
        // 缓存5分钟
        redisCacheService.set(cacheKey, result, 5, TimeUnit.MINUTES);
        return ApiResponse.ok(result);
    }

    /**
     * 获取新发基金列表
     *
     * <p>查询最近指定天数内新成立的基金，支持分页。方便用户关注市场新发产品。</p>
     *
     * @param days 查询最近多少天内成立的基金，默认 30 天
     * @param page 页码，从 1 开始，默认 1
     * @param size 每页记录数，默认 10
     * @return 分页的新发基金列表
     */
    @Operation(summary = "新发基金", description = "获取最近新成立的基金列表")
    @GetMapping("/new")
    public ApiResponse<PageResult<FundInfoDto>> getNewFunds(
            @Parameter(description = "天数") @RequestParam(defaultValue = "30") int days,
            @Parameter(description = "页码") @RequestParam(defaultValue = "1") int page,
            @Parameter(description = "每页大小") @RequestParam(defaultValue = "10") int size) {

        // 只缓存首页默认查询
        if (page == 1 && days == 30) {
            String cacheKey = "funds:new:page1:size" + size;
            PageResult<FundInfoDto> cached = redisCacheService.get(cacheKey, new com.fasterxml.jackson.core.type.TypeReference<PageResult<FundInfoDto>>() {});
            if (cached != null) {
                return ApiResponse.ok(cached);
            }
            PageResult<FundInfoDto> result = fundDataService.listNewFunds(days, page, size);
            // 缓存30分钟（新发基金数据变化不频繁）
            redisCacheService.set(cacheKey, result, 30, TimeUnit.MINUTES);
            return ApiResponse.ok(result);
        }

        return ApiResponse.ok(fundDataService.listNewFunds(days, page, size));
    }

    /**
     * 搜索基金
     *
     * <p>根据关键词模糊搜索基金，匹配基金名称和基金代码。支持分页返回结果。</p>
     *
     * @param keyword 搜索关键词（不能为空）
     * @param page    页码，从 1 开始，默认 1
     * @param size    每页记录数，默认 20
     * @return 分页的搜索结果
     */
    @Operation(summary = "基金搜索", description = "根据关键词搜索基金")
    @GetMapping("/search")
    public ApiResponse<PageResult<FundInfoDto>> searchFunds(
            @Parameter(description = "搜索关键词") @RequestParam String keyword,
            @Parameter(description = "页码") @RequestParam(defaultValue = "1") int page,
            @Parameter(description = "每页大小") @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(fundDataService.searchFunds(keyword, page, size));
    }

    /**
     * 快速搜索（轻量级）
     *
     * <p>只返回基金代码、名称、类型，用于全局搜索弹窗等场景，减少传输量。</p>
     */
    @Operation(summary = "快速搜索", description = "轻量搜索接口，只返回代码、名称、类型")
    @GetMapping("/search/quick")
    public ApiResponse<List<Map<String, String>>> quickSearch(
            @Parameter(description = "搜索关键词") @RequestParam String keyword,
            @Parameter(description = "返回数量") @RequestParam(defaultValue = "10") int size) {
        PageResult<FundInfoDto> result = fundDataService.searchFunds(keyword, 1, size);
        List<Map<String, String>> items = result.getRecords().stream()
                .map(f -> {
                    Map<String, String> m = new java.util.LinkedHashMap<>();
                    m.put("fundCode", f.getFundCode());
                    m.put("fundName", f.getFundName());
                    m.put("fundType", f.getFundType() != null ? String.valueOf(f.getFundType()) : "");
                    return m;
                })
                .toList();
        return ApiResponse.ok(items);
    }

    /**
     * 获取搜索建议（热门基金）
     *
     * <p>返回东方财富当前热门基金。如果东方财富不可用，返回本地搜索次数最多的基金。
     * 用于搜索框获得焦点但未输入时展示。</p>
     *
     * @param limit 返回数量，默认 8
     * @return 热门基金列表
     */
    @Operation(summary = "搜索建议", description = "获取热门基金搜索建议（东方财富热门优先）")
    @GetMapping("/suggestions")
    public ApiResponse<List<FundInfoDto>> getSuggestions(
            @Parameter(description = "返回数量") @RequestParam(defaultValue = "8") int limit) {
        String cacheKey = "funds:suggestions:" + limit;

        // 尝试从 Redis 获取缓存
        List<FundInfoDto> cached = redisCacheService.get(cacheKey, new TypeReference<List<FundInfoDto>>() {});
        if (cached != null && !cached.isEmpty()) {
            return ApiResponse.ok(cached);
        }

        // 优先从东方财富获取当前热门基金
        List<FundInfoDto> hotFromApi = fundDataService.getHotFundsFromApi(limit);
        if (!hotFromApi.isEmpty()) {
            redisCacheService.set(cacheKey, hotFromApi, 5, TimeUnit.MINUTES);
            return ApiResponse.ok(hotFromApi);
        }
        // 东方财富不可用时，返回本地搜索次数最多的基金
        List<FundInfoDto> popular = fundDataService.getPopularFunds(limit);
        redisCacheService.set(cacheKey, popular, 5, TimeUnit.MINUTES);
        return ApiResponse.ok(popular);
    }

    /**
     * 获取基金详情
     *
     * <p>根据基金代码获取基金的详细信息。具有自动数据补全机制：
     * 当基金的基础字段（成立日期、管理公司、净资产）为空时，自动从东方财富
     * 抓取详情数据并更新数据库，确保返回完整信息。</p>
     *
     * <p>自动补全失败不会影响正常响应，仅记录警告日志。</p>
     *
     * @param code 基金代码（如 "000001"）
     * @return 基金详细信息
     */
    @Operation(summary = "基金详情", description = "根据基金代码获取基金详情")
    @GetMapping("/{code}")
    public ApiResponse<FundInfoDto> getFundDetail(
            @Parameter(description = "基金代码") @PathVariable String code) {
        String cacheKey = "fund:" + code + ":detail";

        // 尝试从 Redis 获取缓存
        FundInfoDto cached = redisCacheService.get(cacheKey, FundInfoDto.class);
        if (cached != null && cached.getSetupDate() != null) {
            return ApiResponse.ok(cached);
        }

        FundInfoDto dto = fundDataService.getFundByCode(code);
        // 当基金基础字段（成立日期、管理公司、净资产）为空时，自动从东方财富抓取详情数据
        if (dto.getSetupDate() == null || dto.getManageCompany() == null || dto.getNetAsset() == null) {
            try {
                dataCollectionService.collectFundDetail(code);
                // 重新查询以获取刚采集的最新数据
                dto = fundDataService.getFundByCode(code);
            } catch (Exception e) {
                log.warn("自动抓取基金详情失败 {}: {}", code, e.getMessage());
            }
        }

        // 缓存基金详情（5分钟）
        redisCacheService.set(cacheKey, dto, 5, TimeUnit.MINUTES);
        return ApiResponse.ok(dto);
    }

    /**
     * 获取基金净值历史数据
     *
     * <p>查询指定基金的历史净值，支持按日期范围和分页参数筛选。</p>
     *
     * <p>智能数据补全机制：系统会评估当前数据量是否满足请求的日期范围。
     * 通过计算期望的交易日数量（按 70% 比例估算，排除周末和节假日），
     * 当实际数据量不足时自动从东方财富采集补充数据。
     * 这确保了用户在查询历史净值时能获得充足的数据覆盖。</p>
     *
     * @param code      基金代码（如 "000001"）
     * @param page      页码，从 1 开始，默认 1
     * @param size      每页记录数，默认 20
     * @param startDate 起始日期（可选，默认查询最近 5 年）
     * @param endDate   结束日期（可选，默认为今天）
     * @return 分页的基金净值历史数据
     */
    @Operation(summary = "基金净值历史", description = "获取基金历史净值数据，数据不足时自动从数据源抓取")
    @GetMapping("/{code}/nav")
    public ApiResponse<PageResult<FundNavDto>> getNavHistory(
            @Parameter(description = "基金代码") @PathVariable String code,
            @Parameter(description = "页码") @RequestParam(defaultValue = "1") int page,
            @Parameter(description = "每页大小") @RequestParam(defaultValue = "20") int size,
            @Parameter(description = "开始日期") @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @Parameter(description = "结束日期") @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate) {

        // 净值历史接口缓存（交易时段5分钟，非交易时段自动延长）。
        // 注意：基金净值通常每日更新一次，5分钟级别的缓存不影响用户体验，
        // 却能避免每次进入详情页重复查库 + 新鲜度判断 + 可能的自动采集。
        String cacheKey = "fund:" + code + ":nav:" + page + ":" + size
                + (startDate != null ? ":" + startDate : "")
                + (endDate != null ? ":" + endDate : "");
        ApiResponse<PageResult<FundNavDto>> cached = redisCacheService.get(cacheKey,
                new com.fasterxml.jackson.core.type.TypeReference<ApiResponse<PageResult<FundNavDto>>>() {});
        if (cached != null) {
            return cached;
        }

        PageResult<FundNavDto> result = fundDataService.getNavHistory(code, page, size, startDate, endDate);

        // 按"数据新鲜度"判断是否需要自动采集：
        // 数据库已存在最近 10 天内的净值记录时直接返回，避免每次点击重复抓取全量历史；
        // 仅当该基金从未入库或已有数据明显滞后时才触发一次单请求抓取（pingzhongdata，约 0.3s）。
        FundNavDto latestNav = fundDataService.getLatestNav(code);
        long staleDays = latestNav == null
                ? Long.MAX_VALUE
                : java.time.temporal.ChronoUnit.DAYS.between(latestNav.getNavDate(), LocalDate.now());

        // 同一基金在 15 分钟内最多做一次同步采集，避免详情页反复点击时每次都卡在外部拉取上。
        // 即使本次被节流拦下，也直接返回现有数据（异步后台/下次请求会补齐）。
        if (staleDays > 10) {
            String throttleKey = "nav-collect-throttle:" + code;
            boolean canCollect = redisCacheService.setIfAbsent(throttleKey, "1", 15, TimeUnit.MINUTES);
            if (canCollect) {
                try {
                    // 从未采集过则从最近 5 年取；已有数据但滞后则从最新日期增量补齐
                    LocalDate fetchFrom;
                    if (latestNav == null) {
                        fetchFrom = startDate != null ? startDate.minusDays(5) : LocalDate.now().minusYears(5);
                    } else {
                        fetchFrom = latestNav.getNavDate().minusDays(5);
                    }
                    int collected = dataCollectionService.collectFundNav(code, fetchFrom);
                    // 只有实际采集到新数据时才重新查询
                    if (collected > 0) {
                        result = fundDataService.getNavHistory(code, page, size, startDate, endDate);
                    }
                } catch (Exception e) {
                    log.warn("自动采集净值数据失败 {}: {}", code, e.getMessage());
                }
            }
        }

        // 采集完成后缓存最终结果
        redisCacheService.setWithTradingAware(cacheKey, ApiResponse.ok(result), 5, TimeUnit.MINUTES);
        return ApiResponse.ok(result);
    }

    /**
     * 获取基金持仓信息
     *
     * <p>查询指定基金的股票持仓列表，包括持仓股票名称、持仓比例等基础信息。
     * 数据来源于基金的定期报告（季报/年报）。</p>
     *
     * @param code 基金代码（如 "000001"）
     * @return 持仓股票列表，每条记录包含股票代码、名称、持仓比例等信息
     */
    @Operation(summary = "基金持仓", description = "获取基金持仓股票")
    @GetMapping("/{code}/holding")
    public ApiResponse<List<Map<String, Object>>> getHoldings(
            @Parameter(description = "基金代码") @PathVariable String code) {
        return ApiResponse.ok(fundDataService.getHoldings(code));
    }

    /**
     * 采集基金持仓数据（无需管理员权限）
     *
     * <p>从东方财富抓取指定基金的最新持仓数据并存入数据库。
     * 采集成功后自动清除持仓缓存，确保下次获取到最新数据。</p>
     *
     * @param code 基金代码
     * @return 采集的持仓记录数
     */
    @Operation(summary = "采集持仓数据", description = "从东方财富采集基金持仓数据（无需管理员权限）")
    @PostMapping("/{code}/collect-holding")
    public ApiResponse<Integer> collectHoldings(
            @Parameter(description = "基金代码") @PathVariable String code) {
        int count = dataCollectionService.collectFundHoldings(code);
        return ApiResponse.ok("已采集 " + count + " 条持仓数据", count);
    }

    /**
     * 获取基金持仓信息（含实时行情）
     *
     * <p>在基础持仓信息的基础上，额外获取每只持仓股票的实时行情数据，
     * 包括当前价格、涨跌幅等。适合用于持仓分析和盈亏估算。</p>
     *
     * @param code 基金代码（如 "000001"）
     * @return 持仓股票列表，包含股票基础信息及实时行情数据
     */
    @Operation(summary = "基金持仓(含行情)", description = "获取基金持仓股票，包含实时涨跌幅")
    @GetMapping("/{code}/holding-quotes")
    public ApiResponse<List<Map<String, Object>>> getHoldingsWithQuotes(
            @Parameter(description = "基金代码") @PathVariable String code) {
        // 对外部行情源的调用做短缓存，降低外部数据源压力
        String cacheKey = "fund:" + code + ":holding-quotes";
        List<Map<String, Object>> cached = redisCacheService.get(cacheKey,
                new TypeReference<List<Map<String, Object>>>() {});
        if (cached != null) {
            return ApiResponse.ok(cached);
        }
        List<Map<String, Object>> result = fundDataService.getHoldingsWithQuotes(code);
        redisCacheService.set(cacheKey, result, 5, TimeUnit.MINUTES);
        return ApiResponse.ok(result);
    }

    /**
     * 获取基金当日涨幅
     *
     * <p>从数据库读取基金的当日涨幅数据。数据由定时任务每分钟更新，
     * 交易时段内为估值数据（is_estimate=1），收盘后为实际涨幅（is_estimate=0）。
     * 非交易日显示上一个交易日的实际涨幅。</p>
     *
     * @param code 基金代码（如 "000001"）
     * @return 包含涨幅百分比和数据日期的 Map
     */
    @Operation(summary = "当日涨幅", description = "获取基金当日涨幅（从数据库读取，每分钟更新）")
    @GetMapping("/{code}/estimate")
    public ApiResponse<Map<String, String>> getEstimate(
            @Parameter(description = "基金代码") @PathVariable String code) {
        return ApiResponse.ok(fundDataService.getRealTimeEstimate(code));
    }

    /**
     * 获取基金盘前/集合竞价估值
     *
     * <p>基于基金持仓股票的盘前（美股）或集合竞价（A股）价格，计算基金的盘前估值。
     * 数据源优先级：新浪财经 → 腾讯 → 东方财富。</p>
     *
     * @param code 基金代码
     * @return 盘前估值结果，包含 estimateReturn, sessionType, source, holdings
     */
    @Operation(summary = "盘前估值", description = "基于持仓股票盘前/集合竞价价格计算基金盘前估值")
    @GetMapping("/{code}/pre-market-estimate")
    public ApiResponse<Map<String, Object>> getPreMarketEstimate(
            @Parameter(description = "基金代码") @PathVariable String code) {
        String cacheKey = "fund:" + code + ":pre-market-estimate";
        Map<String, Object> cached = redisCacheService.get(cacheKey,
                new TypeReference<Map<String, Object>>() {});
        if (cached != null) {
            return ApiResponse.ok(cached);
        }
        Map<String, Object> result = fundDataService.calculatePreMarketEstimateFromHoldings(code);
        // 实时外部API调用较慢，缓存5分钟降低外部数据源压力
        redisCacheService.set(cacheKey, result, 5, TimeUnit.MINUTES);
        return ApiResponse.ok(result);
    }

    /**
     * 获取基金迷你走势图数据
     *
     * <p>返回最近 7 个交易日的净值数据，用于绘制迷你走势图（sparkline）。</p>
     *
     * @param code 基金代码
     * @return 迷你走势图数据列表
     */
    @Operation(summary = "迷你走势图数据", description = "获取基金最近7个交易日的净值数据，用于绘制迷你走势图")
    @GetMapping("/{code}/sparkline")
    public ApiResponse<List<Map<String, Object>>> getSparkline(
            @Parameter(description = "基金代码") @PathVariable String code) {
        String cacheKey = "fund:" + code + ":sparkline";
        List<Map<String, Object>> cached = redisCacheService.get(cacheKey,
                new TypeReference<List<Map<String, Object>>>() {});
        if (cached != null) {
            return ApiResponse.ok(cached);
        }
        List<Map<String, Object>> result = fundDataService.getSparklineData(code);
        redisCacheService.set(cacheKey, result, 30, TimeUnit.MINUTES);
        return ApiResponse.ok(result);
    }

    /**
     * 计算基金当前净值的历史分位数
     *
     * <p>计算当前净值在指定天数历史净值中的百分位，用于评估当前估值水平。</p>
     *
     * @param code 基金代码
     * @param days 统计天数，默认 1095（3 年）
     * @return 分位数分析结果
     */
    @Operation(summary = "基金历史分位数", description = "计算当前净值在历史净值中的百分位")
    @GetMapping("/{code}/percentile")
    public ApiResponse<Map<String, Object>> getPercentile(
            @Parameter(description = "基金代码") @PathVariable String code,
            @Parameter(description = "统计天数") @RequestParam(defaultValue = "1095") int days) {
        String cacheKey = "fund:" + code + ":percentile:" + days;
        Map<String, Object> cached = redisCacheService.get(cacheKey,
                new TypeReference<Map<String, Object>>() {});
        if (cached != null) {
            return ApiResponse.ok(cached);
        }
        Map<String, Object> result = fundDataService.getPercentile(code, days);
        redisCacheService.set(cacheKey, result, 30, TimeUnit.MINUTES);
        return ApiResponse.ok(result);
    }

    /**
     * 获取同类基金推荐
     *
     * <p>推荐同类型、相近规模的基金，便于用户发现相似投资标的。</p>
     *
     * @param code  基金代码
     * @param limit 返回数量，默认 5
     * @return 同类基金推荐列表
     */
    @Operation(summary = "同类基金推荐", description = "推荐同类型、相近规模的基金")
    @GetMapping("/{code}/similar")
    public ApiResponse<List<Map<String, Object>>> getSimilarFunds(
            @Parameter(description = "基金代码") @PathVariable String code,
            @Parameter(description = "返回数量") @RequestParam(defaultValue = "5") int limit) {
        String cacheKey = "fund:" + code + ":similar:" + limit;
        List<Map<String, Object>> cached = redisCacheService.get(cacheKey,
                new TypeReference<List<Map<String, Object>>>() {});
        if (cached != null) {
            return ApiResponse.ok(cached);
        }
        List<Map<String, Object>> result = fundDataService.getSimilarFunds(code, limit);
        redisCacheService.set(cacheKey, result, 30, TimeUnit.MINUTES);
        return ApiResponse.ok(result);
    }

    /**
     * 获取基金历史回撤数据
     *
     * @param code 基金代码
     * @param days 统计天数，默认 365
     * @return 回撤数据列表
     */
    @Operation(summary = "基金回撤数据", description = "获取基金历史回撤数据")
    @GetMapping("/{code}/drawdown")
    public ApiResponse<List<Map<String, Object>>> getDrawdown(
            @Parameter(description = "基金代码") @PathVariable String code,
            @Parameter(description = "统计天数") @RequestParam(defaultValue = "365") int days) {
        String cacheKey = "fund:" + code + ":drawdown:" + days;
        List<Map<String, Object>> cached = redisCacheService.get(cacheKey,
                new TypeReference<List<Map<String, Object>>>() {});
        if (cached != null) {
            return ApiResponse.ok(cached);
        }
        List<Map<String, Object>> result = fundDataService.getDrawdownData(code, days);
        redisCacheService.set(cacheKey, result, 30, TimeUnit.MINUTES);
        return ApiResponse.ok(result);
    }

    /**
     * 获取基金净值与基准指数的对比数据
     *
     * @param code   基金代码
     * @param period 时间周期（如 1m/3m/6m/1y/3y），默认 1m
     * @return 基准对比数据，包含基金和基准的收益曲线
     */
    @Operation(summary = "基准对比数据", description = "获取基金净值与基准指数的对比数据")
    @GetMapping("/{code}/benchmark")
    public ApiResponse<Map<String, Object>> getBenchmarkComparison(
            @Parameter(description = "基金代码") @PathVariable String code,
            @Parameter(description = "时间周期") @RequestParam(defaultValue = "1m") String period) {
        String cacheKey = "fund:" + code + ":benchmark:" + period;
        Map<String, Object> cached = redisCacheService.get(cacheKey,
                new TypeReference<Map<String, Object>>() {});
        if (cached != null) {
            return ApiResponse.ok(cached);
        }
        Map<String, Object> result = fundDataService.getBenchmarkComparison(code, period);
        redisCacheService.set(cacheKey, result, 30, TimeUnit.MINUTES);
        return ApiResponse.ok(result);
    }

    // ========== 风格漂移 ==========

    /**
     * 获取基金风格漂移检测历史记录
     *
     * <p>返回基金的风格漂移检测记录，缓存 1 小时。</p>
     *
     * @param code  基金代码
     * @param limit 返回数量，默认 10
     * @return 风格漂移记录列表
     */
    @Operation(summary = "获取风格漂移历史", description = "获取基金的风格漂移检测记录")
    @GetMapping("/{code}/style-drift")
    public ApiResponse<List<StyleDriftDto>> getStyleDriftHistory(
            @Parameter(description = "基金代码") @PathVariable String code,
            @Parameter(description = "返回数量") @RequestParam(defaultValue = "10") int limit) {
        String cacheKey = "fund:" + code + ":style-drift:" + limit;
        // 尝试从 Redis 获取缓存
        List<StyleDriftDto> cached = redisCacheService.get(cacheKey, new com.fasterxml.jackson.core.type.TypeReference<List<StyleDriftDto>>() {});
        if (cached != null) {
            return ApiResponse.ok(cached);
        }
        try {
            List<StyleDriftDto> result = styleDriftService.getStyleDriftHistory(code, limit);
            // 缓存1小时
            redisCacheService.set(cacheKey, result, 1, java.util.concurrent.TimeUnit.HOURS);
            return ApiResponse.ok(result);
        } catch (Exception e) {
            log.warn("获取风格漂移历史失败 {}: {}", code, e.getMessage());
            return ApiResponse.ok(List.of());
        }
    }

    /**
     * 触发基金风格漂移检测
     *
     * <p>对指定基金执行风格漂移检测，分析其投资风格是否发生偏移。</p>
     *
     * @param code 基金代码
     * @return 风格漂移检测结果
     */
    @Operation(summary = "触发风格漂移检测", description = "对基金进行风格漂移检测")
    @PostMapping("/{code}/style-drift/detect")
    public ApiResponse<StyleDriftDto> detectStyleDrift(
            @Parameter(description = "基金代码") @PathVariable String code) {
        try {
            return ApiResponse.ok(styleDriftService.detectStyleDrift(code));
        } catch (Exception e) {
            log.warn("风格漂移检测失败 {}: {}", code, e.getMessage());
            return ApiResponse.error(500, "检测失败: " + e.getMessage());
        }
    }

    // ========== 智能定投 ==========

    /**
     * 智能定投策略回测
     *
     * <p>对指定基金进行智能定投策略的历史回测，评估不同策略的收益表现。</p>
     *
     * @param code    基金代码
     * @param request 请求体，包含 strategy（策略名称）和 params（策略参数）
     * @return 回测结果
     */
    @Operation(summary = "智能定投回测", description = "对基金进行智能定投策略回测")
    @PostMapping("/{code}/smart-dca/backtest")
    public ApiResponse<Map<String, Object>> smartDcaBacktest(
            @Parameter(description = "基金代码") @PathVariable String code,
            @RequestBody Map<String, Object> request) {
        try {
            String strategy = (String) request.get("strategy");
            @SuppressWarnings("unchecked")
            Map<String, Object> params = (Map<String, Object>) request.getOrDefault("params", Map.of());
            return ApiResponse.ok(smartDcaService.backtestSmartDca(code, strategy, params));
        } catch (Exception e) {
            log.warn("智能定投回测失败 {}: {}", code, e.getMessage());
            return ApiResponse.error(500, "回测失败: " + e.getMessage());
        }
    }

    /**
     * 获取智能定投建议金额
     *
     * <p>基于市场温度计算智能定投金额，市场温度越低建议投入越多。</p>
     *
     * @param baseAmount  基础定投金额，默认 1000 元
     * @param temperature 市场温度（0-100）
     * @return 智能定投建议
     */
    @Operation(summary = "智能定投建议", description = "基于市场温度计算智能定投金额")
    @GetMapping("/smart-dca/suggestion")
    public ApiResponse<Map<String, Object>> getSmartDcaSuggestion(
            @Parameter(description = "基础定投金额") @RequestParam(defaultValue = "1000") BigDecimal baseAmount,
            @Parameter(description = "市场温度") @RequestParam int temperature) {
        return ApiResponse.ok(smartDcaService.getSmartDcaSuggestion(baseAmount, temperature));
    }

    // ========== 持仓穿透 ==========

    /**
     * 获取基金持仓穿透分析
     *
     * <p>穿透基金的持仓结构，分析底层资产的行业分布、个股集中度等。</p>
     *
     * @param code 基金代码
     * @return 持仓穿透分析结果
     */
    @Operation(summary = "基金持仓穿透", description = "获取基金的持仓穿透分析")
    @GetMapping("/{code}/holdings/penetration")
    public ApiResponse<Map<String, Object>> getHoldingsPenetration(
            @Parameter(description = "基金代码") @PathVariable String code) {
        try {
            return ApiResponse.ok(positionPenetrationService.getFundHoldingsPenetration(code));
        } catch (Exception e) {
            log.warn("持仓穿透分析失败 {}: {}", code, e.getMessage());
            return ApiResponse.error(500, "分析失败: " + e.getMessage());
        }
    }

    // ========== 业绩归因 ==========

    /**
     * 获取基金业绩归因分析
     *
     * <p>基于 Brinson 模型对基金进行业绩归因分析，分解收益来源
     * （资产配置效应、选股效应、交互效应）。</p>
     *
     * @param code   基金代码
     * @param period 分析周期（1y/3y/5y），默认 1y
     * @return 业绩归因分析结果
     */
    @Operation(summary = "业绩归因分析", description = "获取基金的Brinson业绩归因分析")
    @GetMapping("/{code}/attribution")
    public ApiResponse<Map<String, Object>> getAttribution(
            @Parameter(description = "基金代码") @PathVariable String code,
            @Parameter(description = "分析周期: 1y/3y/5y") @RequestParam(defaultValue = "1y") String period) {
        try {
            return ApiResponse.ok(attributionService.getAttribution(code, period));
        } catch (Exception e) {
            log.warn("业绩归因分析失败 {}: {}", code, e.getMessage());
            return ApiResponse.error(500, "分析失败: " + e.getMessage());
        }
    }
}