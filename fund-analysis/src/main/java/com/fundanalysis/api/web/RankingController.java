package com.fundanalysis.api.web;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fundanalysis.api.dto.ApiResponse;
import com.fundanalysis.api.dto.PageResult;
import com.fundanalysis.api.dto.RankingDto;
import com.fundanalysis.application.service.FundMarketRegionService;
import com.fundanalysis.common.util.RedisCacheService;
import com.fundanalysis.common.util.TradingDayUtil;
import com.fundanalysis.config.FundAnalysisProperties;
import com.fundanalysis.domain.model.FundNav;
import com.fundanalysis.infrastructure.dataprovider.TiantianFundDataSourceAdapter;
import com.fundanalysis.infrastructure.persistence.entity.FundInfoEntity;
import com.fundanalysis.infrastructure.persistence.entity.FundNavEntity;
import com.fundanalysis.infrastructure.persistence.mapper.FundInfoMapper;
import com.fundanalysis.infrastructure.persistence.mapper.FundNavMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.Set;
import java.util.stream.Collectors;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 基金排行控制器
 *
 * <p>提供基金排行的 REST 查询接口，支持多种排行维度和筛选条件。</p>
 *
 * <p>主要职责：</p>
 * <ul>
 *   <li>日涨幅排行：优先从东方财富 API 获取，支持 A 股和 QDII/海外基金混合排行</li>
 *   <li>周期收益排行：近 1 周/1 月/3 月/6 月/1 年收益排行</li>
 *   <li>规模/费率排行：按净资产规模或管理费率排序（本地数据库）</li>
 *   <li>基金类型筛选：支持按股票型、混合型、债券型等类型过滤</li>
 * </ul>
 *
 * <p>数据来源策略：日涨幅和周期收益排行优先从东方财富 API 拉取全量数据，
 * 失败时回退到本地数据库。规模和费率排行仅支持本地数据库查询。</p>
 *
 * <p>缓存策略：排行数据使用 Redis 缓存，交易时段 2 分钟过期，非交易时段 10 分钟过期。
 * 启动时自动预热常用排行缓存。</p>
 *
 * @see TiantianFundDataSourceAdapter 天天基金数据源适配器
 * @see FundMarketRegionService 基金市场区域分析服务
 */
@Slf4j
@Tag(name = "基金排行", description = "基金排行接口")
@RestController
@RequestMapping("/api/v1/rankings")
@RequiredArgsConstructor
public class RankingController {

    /** 基金信息 Mapper */
    private final FundInfoMapper fundInfoMapper;

    /** 基金净值 Mapper */
    private final FundNavMapper fundNavMapper;

    /** 天天基金数据源适配器，用于从东方财富 API 获取排行数据 */
    private final TiantianFundDataSourceAdapter dataSource;

    /** 交易日工具类，用于计算上一个交易日等 */
    private final TradingDayUtil tradingDayUtil;

    /** 基金市场区域分析服务，用于判断基金是否为美股/欧洲基金 */
    private final FundMarketRegionService fundMarketRegionService;

    /** Redis 缓存服务 */
    private final RedisCacheService redisCacheService;

    /** 外部配置（排行预热字段、海外基金关键词等，代码不写死业务数据） */
    private final FundAnalysisProperties fundAnalysisProperties;

    /** 从东方财富 API 拉取的最大记录数（用于内存分页） */
    private static final int API_MAX_SIZE = 300;

    /** 缓存有效期：5分钟（交易时段可接受的实时性；定期刷新任务保证缓存常热） */
    private static final long CACHE_TTL_MINUTES = 5;

    /** 本地 DB 今日实际净值记录数达到该阈值，即视为排行数据可独立支撑，跳过东财 API */
    private static final long MIN_TODAY_ACTUAL_RECORDS = 50;

    /** 常用排行排序维度（用于预热与定时刷新，来自外部配置 fund.analysis.ranking.preheat-sort-fields） */
    private List<String> preheatSortFields() {
        return fundAnalysisProperties.getRanking().getPreheatSortFields();
    }

    /**
     * 异步预热所有常用排行缓存
     *
     * <p>先填充东方财富原始 API 数据缓存，再预取热门榜与周期收益榜的
     * 结果级缓存（默认常用分页参数），保证用户首次点击排行页即直接命中缓存。</p>
     */
    private void preheatAllRankingCaches() {
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            try {
                for (String sortField : preheatSortFields()) {
                    fetchWithCache(sortField, "desc", "all", API_MAX_SIZE);
                }
                // 预取热门榜结果级缓存（默认参数：全部类型、降序、第一页20条）
                getHotRankingFromApi(null, "desc", 1, 20);
                // 预取各周期收益榜结果级缓存（默认参数）
                for (String type : new String[]{"return1w", "return1m", "return1y", "return3m", "return6m"}) {
                    getPerformanceRankingFromApi(type, null, 1, 20);
                }
                log.info("排行缓存预取完成");
            } catch (Exception e) {
                log.warn("排行缓存预取失败: {}", e.getMessage());
            }
        });
    }

    /**
     * 启动时预热排行缓存
     *
     * <p>异步预取所有常用排行维度（日涨幅、近 1 周/1 月/3 月/6 月/1 年），
     * 避免首次点击触发实时的东方财富 API 拉取。</p>
     */
    @jakarta.annotation.PostConstruct
    public void warmupCache() {
        log.info("预热排行缓存...");
        preheatAllRankingCaches();
    }

    /**
     * 定时刷新排行缓存（每 2 分钟）。
     *
     * <p>排行榜数据来自东方财富 API，单次拉取约 300 条、耗时 2~6 秒。
     * 若仅依赖首次点击触发缓存，缓存过期后用户会感知明显卡顿。
     * 通过在后台周期性地预取常用排行数据，保证用户点击排行页时
     * 始终命中已预热的原始数据缓存，将接口延迟降到毫秒级。</p>
     */
    @org.springframework.scheduling.annotation.Scheduled(fixedRate = 120_000, initialDelay = 30_000)
    public void refreshRankingCaches() {
        try {
            preheatAllRankingCaches();
        } catch (Exception e) {
            log.warn("定时刷新排行缓存失败: {}", e.getMessage());
        }
    }

    /**
     * 获取基金排行
     *
     * <p>根据排行类型返回对应的排行数据。支持以下排行类型：</p>
     * <ul>
     *   <li>hot — 日涨幅排行（优先从东方财富 API 获取，支持 A 股 + QDII 混合排行）</li>
     *   <li>return1w/return1m/return3m/return6m/return1y — 周期收益排行</li>
     *   <li>scale — 规模排行（按净资产降序）</li>
     *   <li>fee — 费率排行（按管理费率升序）</li>
     * </ul>
     *
     * @param type      排行类型
     * @param fundType  基金类型筛选（可选）
     * @param sortOrder 排序方向：desc（涨）/asc（跌）
     * @param page      页码，从 1 开始
     * @param size      每页大小
     * @return 分页的排行数据
     */
    @Operation(summary = "基金排行", description = "按类型获取基金排行（日涨幅和周期收益优先从东方财富 API 获取全量数据）")
    @GetMapping("/{type}")
    public ApiResponse<PageResult<RankingDto>> getRanking(
            @Parameter(description = "排行类型: hot/return1w/return1m/return3m/return6m/return1y/scale/fee") @PathVariable String type,
            @Parameter(description = "基金类型") @RequestParam(required = false) Integer fundType,
            @Parameter(description = "排序方向: desc(涨)/asc(跌)") @RequestParam(defaultValue = "desc") String sortOrder,
            @Parameter(description = "页码") @RequestParam(defaultValue = "1") int page,
            @Parameter(description = "每页大小") @RequestParam(defaultValue = "20") int size) {

        // 日涨幅排行：优先从东方财富 API 获取
        if ("hot".equalsIgnoreCase(type)) {
            return getHotRankingFromApi(fundType, sortOrder, page, size);
        }

        // 周期收益排行：优先从东方财富 API 获取
        if (type.startsWith("return")) {
            return getPerformanceRankingFromApi(type, fundType, page, size);
        }

        // 规模/费率排行：从本地数据库获取（东方财富无对应 API）
        return getScaleOrFeeRanking(type, fundType, page, size);
    }

    // ========== 东方财富 API 全量获取 ==========

    /**
     * 从东方财富 API 获取排行数据。
     * 优化：使用 ft=all 一次性获取所有基金类型，避免多次请求
     */
    private List<Map<String, String>> fetchRankingFromApi(String sortField, String sortOrder, Integer fundType, int pageSize) {
        // 直接使用 ft=all 获取所有类型，或指定类型
        String ft = fundType != null ? mapFundTypeToEastMoney(fundType) : "all";
        return fetchWithCache(sortField, sortOrder, ft, pageSize);
    }

    /** 带缓存的API拉取（使用 Redis，交易时段感知） */
    private List<Map<String, String>> fetchWithCache(String sortField, String sortOrder, String ft, int pageSize) {
        String cacheKey = "ranking:api:" + sortField + ":" + ft + ":" + sortOrder + ":" + pageSize;

        // 尝试从 Redis 获取缓存
        List<Map<String, String>> cached = redisCacheService.get(cacheKey, new TypeReference<List<Map<String, String>>>() {});
        if (cached != null && !cached.isEmpty()) {
            return cached;
        }

        // 从 API 获取数据
        List<Map<String, String>> result = dataSource.fetchHotFunds(sortField, sortOrder, ft, pageSize);
        if (result != null && !result.isEmpty()) {
            // 存入 Redis（交易时段2分钟，非交易时段10分钟）
            redisCacheService.setWithTradingAware(cacheKey, result, CACHE_TTL_MINUTES, TimeUnit.MINUTES);
        }
        return result;
    }

    // ========== 日涨幅排行 ==========

    /**
     * 获取日涨幅排行
     *
     * <p>排行逻辑：</p>
     * <ul>
     *   <li>盘中（交易日 9:25-19:00，今日仅有估值时）按今日盘中估值（is_estimate=1）排行</li>
     *   <li>19:00 后今日实际净值（is_estimate=0）入库后自动切换为真实涨幅并重新排行</li>
     *   <li>非交易日/盘前无今日数据时，基准日期回退到上一个交易日的实际涨幅</li>
     *   <li>美股/欧洲基金因时差净值日期晚一天，参与排行的记录若与基准日不同，基金名后面标注净值日期（如"06/16"）</li>
     *   <li>亚洲市场基金（恒生/日经/中概/港股/日韩）与A股同一交易日，不需要标注日期</li>
     * </ul>
     */
    private ApiResponse<PageResult<RankingDto>> getHotRankingFromApi(Integer fundType, String sortOrder, int page, int size) {
        // 检查 Redis 缓存（key 带数据来源标识，避免 19:00 实际净值入库后仍命中盘中估值缓存；带版本号避免旧缓存污染）
        RankingSource source = resolveRankingSource(fundType);
        String cacheKey = "ranking:hot:v2:" + (fundType != null ? fundType : "all") + ":" + sortOrder + ":" + page + ":" + size
                + ":" + (source.estimate() ? "estimate" : "actual");
        ApiResponse<PageResult<RankingDto>> cached = redisCacheService.get(cacheKey, new TypeReference<ApiResponse<PageResult<RankingDto>>>() {});
        if (cached != null) {
            return cached;
        }

        // 数据源分流：
        // 1) 盘中估值模式（is_estimate=1）：直接走 DB 排行，东财 rankhandler 接口盘中仍返回上一净值日旧数据；
        // 2) 盘后实际模式（is_estimate=0，19:00 后）：今日实际净值已足量时同样走 DB 排行，
        //    东财 rzdf 接口在净值刚公布时段会混入上一交易日旧记录，不能直接作为今日排行依据；
        // 3) 仅当本地数据不足（如非交易日回退昨日、或首条净值刚公布）时才回退东财 API 兜底。
        List<Map<String, String>> apiFunds = null;
        boolean useDbRanking = source.estimate()
                || (source.date().equals(LocalDate.now())
                    && hasEnoughTodayActualRecords(source.date(), fundType, MIN_TODAY_ACTUAL_RECORDS));
        if (!useDbRanking) {
            try {
                apiFunds = fetchRankingFromApi("rzdf", sortOrder, fundType, API_MAX_SIZE);
            } catch (Exception e) {
                log.warn("东方财富日涨幅排行 API 调用失败: {}", e.getMessage());
            }
        }

        if (apiFunds != null && !apiFunds.isEmpty()) {
            // 东财 API 盘中的 rzdf 返回的是盘中估算涨幅，标记属性与时段保持一致
            boolean estimateApiMode = tradingDayUtil.isEstimateTimeWindow();
            String apiMetricName = estimateApiMode ? "估算涨幅(%)" : "日涨幅(%)";
            List<RankingDto> allDtos = new ArrayList<>();
            for (Map<String, String> fund : apiFunds) {
                allDtos.add(RankingDto.builder()
                        .fundCode(fund.getOrDefault("fundCode", ""))
                        .fundName(fund.getOrDefault("fundName", ""))
                        .fundTypeName(fund.getOrDefault("fundTypeName", ""))
                        .metricValue(parseBigDecimal(fund.getOrDefault("dailyReturn", "")))
                        .metricName(apiMetricName)
                        .dataDate(fund.getOrDefault("navDate", ""))
                        .isEstimate(estimateApiMode)
                        .build());
            }

            // 按涨幅排序（null-safe）：API 已按 rzdf 降序返回，这里对 asc 跌幅榜做兜底排序
            allDtos.sort((a, b) -> {
                BigDecimal va = a.getMetricValue();
                BigDecimal vb = b.getMetricValue();
                if (va == null && vb == null) return 0;
                if (va == null) return 1;
                if (vb == null) return -1;
                return "asc".equalsIgnoreCase(sortOrder) ? va.compareTo(vb) : vb.compareTo(va);
            });

            int rank = 1;
            for (RankingDto dto : allDtos) {
                dto.setRank(rank++);
            }

            fillPeriodReturns(allDtos);
            fillTags(allDtos);

            ApiResponse<PageResult<RankingDto>> result = paginate(allDtos, page, size);
            // 写入 Redis 缓存（交易时段2分钟，非交易时段10分钟）
            redisCacheService.setWithTradingAware(cacheKey, result, CACHE_TTL_MINUTES, TimeUnit.MINUTES);
            return result;
        }

        log.info("使用本地数据库作为日涨幅排行数据源（盘中估值 / 今日实际净值已足量 / API 未返回数据）");

        try {
            // 排行数据源：盘中按今日估值（is_estimate=1）排行，19:00 后实际净值入库自动切换为真实涨幅
            LocalDate rankingDate = source.date();
            boolean estimateMode = source.estimate();
            int estimateFlag = estimateMode ? 1 : 0;

            // 1. A 股（非 QDII）基金按基准日全量加载（盘中=今日估值，盘后=今日实际涨幅），最后统一内存排序分页，保证跨页排名连续
            List<FundNavEntity> allNavs = new ArrayList<>();
            if (fundType == null || fundType != 7) {
                QueryWrapper<FundNavEntity> aShareWrapper = new QueryWrapper<>();
                aShareWrapper.eq("nav_date", rankingDate)
                        .eq("is_estimate", estimateFlag)
                        .isNotNull("daily_return");

                // 如果指定了基金类型，只查询该类型
                if (fundType != null) {
                    aShareWrapper.inSql("fund_code", "SELECT fund_code FROM fund_info WHERE fund_type = " + fundType.intValue());
                } else {
                    // 默认不包含 QDII 基金（QDII 基金单独处理）
                    aShareWrapper.inSql("fund_code", "SELECT fund_code FROM fund_info WHERE fund_type != 7");
                }
                allNavs.addAll(fundNavMapper.selectList(aShareWrapper));
            }

            // 2. 补充 QDII/海外基金（每只基金只取最新的一条记录，与 A 股全局混排）
            // QDII 基金识别：fund_type=7、market_region=US/HK/EU、或名称包含 QDII/全球/海外 等关键词
            if (fundType == null || fundType == 7) {
                List<String> existingCodes = allNavs.stream()
                        .map(FundNavEntity::getFundCode)
                        .toList();

                // 获取 QDII/海外基金列表（海外基金关键词来自外部配置，不写死）
                String qdiiSubQuery = "SELECT fund_code FROM fund_info WHERE (fund_type = 7 "
                        + "OR market_region IN ('US', 'HK', 'EU') "
                        + "OR " + overseasFundNameCondition() + ")";

                // 获取每只 QDII 基金的数据日期
                // 与 A 股口径严格一致：只取基准日（rankingDate）当天有数据的记录参与排行。
                // 盘中估值模式取今日估值；盘后实际模式取今日实际净值。
                // 没有当日数据的基金不参与排行，避免把时差滞后的旧日期记录
                // （如美股 QDII 的 12-17 净值）顶进今日排行榜前列。
                com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<FundNavEntity> qdiiDateWrapper =
                        new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<FundNavEntity>()
                                .inSql("fund_code", qdiiSubQuery)
                                .eq("nav_date", rankingDate)
                                .eq("is_estimate", estimateFlag)
                                .isNotNull("daily_return")
                                .select("fund_code", "MAX(nav_date) as max_date")
                                .groupBy("fund_code");
                List<Map<String, Object>> latestDates = fundNavMapper.selectMaps(qdiiDateWrapper);

                // 批量获取这些记录
                for (Map<String, Object> row : latestDates) {
                    String code = (String) row.get("fund_code");
                    if (existingCodes.contains(code)) continue;

                    Object maxDate = row.get("max_date");
                    LocalDate navDate = null;
                    if (maxDate instanceof java.sql.Date) {
                        navDate = ((java.sql.Date) maxDate).toLocalDate();
                    } else if (maxDate instanceof LocalDate) {
                        navDate = (LocalDate) maxDate;
                    }
                    if (navDate == null) continue;

                    FundNavEntity nav = fundNavMapper.selectOne(
                            new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<FundNavEntity>()
                                    .eq("fund_code", code)
                                    .eq("nav_date", navDate)
                                    .eq("is_estimate", estimateFlag)
                                    .last("LIMIT 1"));
                    if (nav != null && nav.getDailyReturn() != null) {
                        allNavs.add(nav);
                    }
                }
            }

            // 3. 全量按涨幅排序（null-safe），A 股与 QDII 全局混排，跨页排名连续
            allNavs.sort((a, b) -> {
                BigDecimal da = a.getDailyReturn();
                BigDecimal db = b.getDailyReturn();
                if (da == null && db == null) return 0;
                if (da == null) return 1;
                if (db == null) return -1;
                return "asc".equalsIgnoreCase(sortOrder) ? da.compareTo(db) : db.compareTo(da);
            });

            long totalCount = allNavs.size();
            log.info("今日排行：日期={}, 模式={}, 第{}页, 每页{}条, 共{}条",
                    rankingDate, estimateMode ? "盘中估值" : "实际涨幅", page, size, totalCount);

            // 4. 内存分页（避免 SQL 分页 + 页尾补位导致的跨页排名断层）
            int offset = (page - 1) * size;
            int fromIndex = Math.min(offset, allNavs.size());
            int toIndex = Math.min(fromIndex + size, allNavs.size());
            List<FundNavEntity> paged = allNavs.subList(fromIndex, toIndex);

            // 批量查询基金信息
            List<String> pagedCodes = paged.stream().map(FundNavEntity::getFundCode).toList();
            Map<String, FundInfoEntity> infoMap = new HashMap<>();
            if (!pagedCodes.isEmpty()) {
                List<FundInfoEntity> infos = fundInfoMapper.selectList(
                        new QueryWrapper<FundInfoEntity>().in("fund_code", pagedCodes));
                for (FundInfoEntity info : infos) {
                    infoMap.put(info.getFundCode(), info);
                }
            }

            List<RankingDto> dtos = new ArrayList<>();
            int rank = offset + 1;
            String metricName = estimateMode ? "估算涨幅(%)" : "日涨幅(%)";
            for (FundNavEntity nav : paged) {
                FundInfoEntity info = infoMap.get(nav.getFundCode());
                String dataDateStr = nav.getNavDate() != null ? nav.getNavDate().toString() : rankingDate.toString();

                // QDII 基金净值日期可能滞后于 A 股基准日，与基准日不同的基金显示日期标签
                String navDateLabel = null;
                if (nav.getNavDate() != null && !nav.getNavDate().equals(rankingDate)) {
                    navDateLabel = String.format("%02d/%02d", nav.getNavDate().getMonthValue(), nav.getNavDate().getDayOfMonth());
                }

                dtos.add(RankingDto.builder()
                        .rank(rank++)
                        .fundCode(nav.getFundCode())
                        .fundName(info != null ? info.getFundName() : "")
                        .fundTypeName(getFundTypeName(info != null ? info.getFundType() : null))
                        .metricValue(nav.getDailyReturn())
                        .metricName(metricName)
                        .dataDate(dataDateStr)
                        .isEstimate(nav.getIsEstimate() != null && nav.getIsEstimate() == 1)
                        .navDateLabel(navDateLabel)
                        .build());
            }

            fillPeriodReturns(dtos);
            fillTags(dtos);
            ApiResponse<PageResult<RankingDto>> result = ApiResponse.ok(PageResult.<RankingDto>builder()
                    .records(dtos)
                    .total(totalCount)
                    .page(page)
                    .size(size)
                    .pages((int) Math.ceil((double) totalCount / size))
                    .build());

            // 写入 Redis 缓存（交易时段2分钟，非交易时段10分钟）
            redisCacheService.setWithTradingAware(cacheKey, result, CACHE_TTL_MINUTES, TimeUnit.MINUTES);

            return result;
        } catch (Exception e) {
            log.warn("日涨幅排行查询失败: {}", e.getMessage());
            // 回退路径与主路径保持同一数据源规则
            return queryDailyReturnFromDb(source.date(), source.estimate(), fundType, sortOrder, page, size);
        }
    }

    /**
     * 排行数据源：基准日 + 是否为估值数据。
     *
     * @param date     排行榜基准日期
     * @param estimate 是否为盘中估值（true=估值 is_estimate=1，false=实际涨幅 is_estimate=0）
     */
    private record RankingSource(LocalDate date, boolean estimate) {}

    /**
     * 解析涨幅榜数据源（盘中估值 / 盘后实际涨幅自动切换）：
     * <ul>
     *   <li>今日已入库实际净值（19:00 后陆续更新）→ 用今日实际涨幅，日期=今日</li>
     *   <li>今日已有估值数据（交易日 9:25-19:00）→ 用今日盘中估值，日期=今日</li>
     *   <li>以上都没有（非交易日/盘前）→ 回退到上一个交易日实际涨幅</li>
     * </ul>
     */
    private RankingSource resolveRankingSource(Integer fundType) {
        LocalDate today = LocalDate.now();
        QueryWrapper<FundNavEntity> estimateCheck = new QueryWrapper<>();
        estimateCheck.eq("nav_date", today).eq("is_estimate", 1).isNotNull("daily_return");
        if (fundType != null) {
            estimateCheck.inSql("fund_code", "SELECT fund_code FROM fund_info WHERE fund_type = " + fundType.intValue());
        }
        long todayEstimateCount = fundNavMapper.selectCount(estimateCheck);

        QueryWrapper<FundNavEntity> actualCheck = new QueryWrapper<>();
        actualCheck.eq("nav_date", today).eq("is_estimate", 0).isNotNull("daily_return");
        if (fundType != null) {
            actualCheck.inSql("fund_code", "SELECT fund_code FROM fund_info WHERE fund_type = " + fundType.intValue());
        }
        long todayActualCount = fundNavMapper.selectCount(actualCheck);

        // 盘中估值时间段（交易日 9:25-19:00）：强制使用今日估值数据。
        // 原因：盘中可能已出现零星 is_estimate=0 记录（如个别基金提前公布或误标），
        // 但此时东财排行榜 API 返回的仍是上一交易日的旧数据，不能据此切换到实际模式，
        // 否则排行榜会显示上一交易日的排行。
        if (tradingDayUtil.isEstimateTimeWindow()) {
            if (todayEstimateCount > 0) {
                return new RankingSource(today, true);
            }
            // 极端情况：盘中暂无估值数据，则回退今日零散实际数据或上一交易日
            if (todayActualCount > 0) {
                return new RankingSource(today, false);
            }
            return new RankingSource(tradingDayUtil.getPreviousTradingDay(today), false);
        }

        // 非估值时间段（19:00 后 / 非交易日）：今日实际净值为准
        if (todayActualCount > 0) {
            return new RankingSource(today, false);
        }
        if (todayEstimateCount > 0) {
            return new RankingSource(today, true);
        }
        return new RankingSource(tradingDayUtil.getPreviousTradingDay(today), false);
    }

    /**
     * 判断本地 DB 今日实际净值记录是否已足够支撑排行榜，从而跳过东财 API。
     *
     * <p>19:00 后净值是陆续入库的：记录数达到阈值即视为排行已可独立支撑；</p>
     * <p>指定基金类型时，阈值不超过该类型基金总数，避免小众类型（如仅几十只）永远依赖 API。</p>
     */
    private boolean hasEnoughTodayActualRecords(LocalDate date, Integer fundType, long minThreshold) {
        QueryWrapper<FundNavEntity> wrapper = new QueryWrapper<>();
        wrapper.eq("nav_date", date)
                .eq("is_estimate", 0)
                .isNotNull("daily_return");
        if (fundType != null) {
            wrapper.inSql("fund_code", "SELECT fund_code FROM fund_info WHERE fund_type = " + fundType.intValue());
        }
        long actualCount = fundNavMapper.selectCount(wrapper);
        if (fundType != null) {
            long totalFunds = fundInfoMapper.selectCount(new QueryWrapper<FundInfoEntity>().eq("fund_type", fundType));
            minThreshold = Math.min(minThreshold, totalFunds);
        }
        log.info("今日实际净值记录数: {}, 排行独立支撑阈值: {}", actualCount, minThreshold);
        return actualCount >= minThreshold;
    }

    /**
     * 香港/欧美等海外基金名称关键词（来自外部配置 fund.analysis.ranking.overseas-fund-name-keywords），
     * 用于构建海外基金子查询，与 DataSchedulerService 保持一致
     */
    private String overseasFundNameCondition() {
        StringBuilder condition = new StringBuilder();
        List<String> keywords = fundAnalysisProperties.getRanking().getOverseasFundNameKeywords();
        for (int i = 0; i < keywords.size(); i++) {
            if (i > 0) condition.append(" OR ");
            condition.append("fund_name LIKE '%").append(keywords.get(i)).append("%'");
        }
        return condition.toString();
    }

    /**
     * 构建海外基金子查询（与 DataSchedulerService 的 QDII 识别逻辑一致）
     */
    private String buildOverseasFundSubQuery() {
        return "SELECT fund_code FROM fund_info WHERE fund_type = 7 OR (" + overseasFundNameCondition() + ")";
    }

    /**
     * 基于持仓判断是否为美股/欧洲基金（持仓占比超过50%为美股/欧洲股票）
     * 只有美股和欧洲基金需要时差处理，其他海外市场（港股/日韩/亚洲）与A股同一交易日
     * <p>
     * 优先使用 market_region 字段，fallback 到持仓分析。
     */
    private boolean isUsEuFund(String fundCode) {
        // 优先查 market_region
        FundInfoEntity fund = fundInfoMapper.selectOne(
                new QueryWrapper<FundInfoEntity>()
                        .eq("fund_code", fundCode)
                        .select("market_region")
                        .last("LIMIT 1"));
        if (fund != null && fund.getMarketRegion() != null) {
            return "US".equals(fund.getMarketRegion()) || "EU".equals(fund.getMarketRegion());
        }
        // fallback：实时分析（复用 FundMarketRegionService 的持仓分析逻辑）
        String region = fundMarketRegionService.analyzeMarketRegion(fundCode);
        return "US".equals(region) || "EU".equals(region);
    }

    /**
     * 构建美股/欧洲基金子查询
     * <p>
     * 优先使用 market_region 字段，无数据时 fallback 到持仓分析。
     */
    private String buildUsEuFundByHoldingsSubQuery() {
        return "SELECT fund_code FROM fund_info WHERE market_region IN ('US', 'EU') "
                + "OR (market_region IS NULL AND fund_code IN ("
                + "SELECT fh.fund_code FROM fund_holding fh "
                + "WHERE fh.report_date = (SELECT MAX(report_date) FROM fund_holding WHERE fund_code = fh.fund_code) "
                + "GROUP BY fh.fund_code "
                + "HAVING SUM(CASE WHEN fh.stock_market IN ('US', 'EU', 'UK', 'DE', 'FR') THEN fh.holding_ratio ELSE 0 END) * 100 "
                + "/ NULLIF(SUM(fh.holding_ratio), 0) >= 70))";
    }



    private ApiResponse<PageResult<RankingDto>> queryDailyReturnFromDb(LocalDate date, boolean estimate, Integer fundType, String sortOrder, int page, int size) {
        int offset = (page - 1) * size;

        // 查询指定日期的涨幅数据（盘中=估值 is_estimate=1，盘后=实际涨幅 is_estimate=0）
        QueryWrapper<FundNavEntity> wrapper = new QueryWrapper<>();
        wrapper.eq("nav_date", date).eq("is_estimate", estimate ? 1 : 0).isNotNull("daily_return");
        if (fundType != null) {
            wrapper.inSql("fund_code", "SELECT fund_code FROM fund_info WHERE fund_type = " + fundType.intValue());
        }
        List<FundNavEntity> navList = fundNavMapper.selectList(wrapper);

        if (navList.isEmpty()) {
            return emptyPage(page, size);
        }

        // 按涨幅排序（null-safe）
        if ("asc".equalsIgnoreCase(sortOrder)) {
            navList.sort((a, b) -> {
                BigDecimal da = a.getDailyReturn();
                BigDecimal db = b.getDailyReturn();
                if (da == null && db == null) return 0;
                if (da == null) return 1;
                if (db == null) return -1;
                return da.compareTo(db);
            });
        } else {
            navList.sort((a, b) -> {
                BigDecimal da = a.getDailyReturn();
                BigDecimal db = b.getDailyReturn();
                if (da == null && db == null) return 0;
                if (da == null) return 1;
                if (db == null) return -1;
                return db.compareTo(da);
            });
        }

        // 分页
        int fromIndex = Math.min(offset, navList.size());
        int toIndex = Math.min(fromIndex + size, navList.size());
        List<FundNavEntity> paged = navList.subList(fromIndex, toIndex);

        // 批量查询基金信息，避免 N+1 查询
        List<String> pagedCodes = paged.stream().map(FundNavEntity::getFundCode).toList();
        Map<String, FundInfoEntity> infoMap = new HashMap<>();
        if (!pagedCodes.isEmpty()) {
            List<FundInfoEntity> infos = fundInfoMapper.selectList(
                    new QueryWrapper<FundInfoEntity>().in("fund_code", pagedCodes));
            for (FundInfoEntity info : infos) {
                infoMap.put(info.getFundCode(), info);
            }
        }

        List<RankingDto> dtos = new ArrayList<>();
        int rank = offset + 1;
        String metricName = estimate ? "估算涨幅(%)" : "日涨幅(%)";
        for (FundNavEntity nav : paged) {
            FundInfoEntity info = infoMap.get(nav.getFundCode());
            String dataDateStr = nav.getNavDate() != null ? nav.getNavDate().toString() : date.toString();
            dtos.add(RankingDto.builder()
                    .rank(rank++)
                    .fundCode(nav.getFundCode())
                    .fundName(info != null ? info.getFundName() : "")
                    .fundTypeName(getFundTypeName(info != null ? info.getFundType() : null))
                    .metricValue(nav.getDailyReturn())
                    .metricName(metricName)
                    .dataDate(dataDateStr)
                    .isEstimate(nav.getIsEstimate() != null && nav.getIsEstimate() == 1)
                    .build());
        }

        fillPeriodReturns(dtos);
        fillTags(dtos);
        return ApiResponse.ok(PageResult.<RankingDto>builder()
                .records(dtos)
                .total((long) navList.size())
                .page(page)
                .size(size)
                .pages((int) Math.ceil((double) navList.size() / size))
                .build());
    }

    // ========== 周期收益排行（东方财富 API） ==========

    private ApiResponse<PageResult<RankingDto>> getPerformanceRankingFromApi(String type, Integer fundType, int page, int size) {
        try {
            String sortField = switch (type.toLowerCase()) {
                case "return1w" -> "1z";
                case "return1m" -> "1y";
                case "return3m" -> "3y";
                case "return6m" -> "6y";
                case "return1y" -> "ln";
                default -> "1z";
            };
            String metricName = switch (type.toLowerCase()) {
                case "return1w" -> "近1周(%)";
                case "return1m" -> "近1月(%)";
                case "return3m" -> "近3月(%)";
                case "return6m" -> "近6月(%)";
                case "return1y" -> "近1年(%)";
                default -> "近1周(%)";
            };
            String fieldKey = switch (type.toLowerCase()) {
                case "return1w" -> "return1w";
                case "return1m" -> "return1m";
                case "return3m" -> "return3m";
                case "return6m" -> "return6m";
                case "return1y" -> "return1y";
                default -> "return1w";
            };

            // 结果级缓存：命中后直接返回，避免重复处理全量数据 + 数据库补充
            String resultCacheKey = "ranking:perf:" + type.toLowerCase() + ":"
                    + (fundType != null ? fundType : "all") + ":" + page + ":" + size;
            ApiResponse<PageResult<RankingDto>> cachedResult =
                    redisCacheService.get(resultCacheKey, new TypeReference<ApiResponse<PageResult<RankingDto>>>() {});
            if (cachedResult != null) {
                return cachedResult;
            }

            // 从东方财富拉取全量数据（含 QDII），按对应周期降序排列
            List<Map<String, String>> funds = fetchRankingFromApi(sortField, "desc", fundType, API_MAX_SIZE);

            List<RankingDto> allDtos = new ArrayList<>();
            for (Map<String, String> fund : funds) {
                allDtos.add(RankingDto.builder()
                        .fundCode(fund.getOrDefault("fundCode", ""))
                        .fundName(fund.getOrDefault("fundName", ""))
                        .fundTypeName(fund.getOrDefault("fundTypeName", ""))
                        .metricValue(parseBigDecimal(fund.getOrDefault(fieldKey, "")))
                        .metricName(metricName)
                        .return1w(parseBigDecimal(fund.getOrDefault("return1w", "")))
                        .return1m(parseBigDecimal(fund.getOrDefault("return1m", "")))
                        .return1y(parseBigDecimal(fund.getOrDefault("return1y", "")))
                        .build());
            }

            // 按指标值降序排列
            allDtos.sort((a, b) -> {
                BigDecimal va = a.getMetricValue();
                BigDecimal vb = b.getMetricValue();
                if (va == null && vb == null) return 0;
                if (va == null) return 1;
                if (vb == null) return -1;
                return vb.compareTo(va);
            });

            // 分配排名
            int rank = 1;
            for (RankingDto dto : allDtos) {
                dto.setRank(rank++);
            }

            fillTags(allDtos);
            ApiResponse<PageResult<RankingDto>> result = paginate(allDtos, page, size);
            // 结果级缓存（交易时段5分钟，非交易时段自动延长）
            redisCacheService.setWithTradingAware(resultCacheKey, result, CACHE_TTL_MINUTES, TimeUnit.MINUTES);
            return result;
        } catch (Exception e) {
            log.warn("东方财富周期收益排行 API 调用失败，回退到本地数据库: {}", e.getMessage());
            return getPeriodReturnRankingFromDb(type, fundType, page, size);
        }
    }

    /**
     * 周期收益排行本地数据库回退方案
     */
    private ApiResponse<PageResult<RankingDto>> getPeriodReturnRankingFromDb(String type, Integer fundType, int page, int size) {
        int days = switch (type.toLowerCase()) {
            case "return1w" -> 7;
            case "return1m" -> 30;
            case "return3m" -> 90;
            case "return6m" -> 180;
            case "return1y" -> 365;
            default -> 7;
        };
        String metricName = switch (type.toLowerCase()) {
            case "return1w" -> "近1周(%)";
            case "return1m" -> "近1月(%)";
            case "return3m" -> "近3月(%)";
            case "return6m" -> "近6月(%)";
            case "return1y" -> "近1年(%)";
            default -> "近1周(%)";
        };

        int offset = (page - 1) * size;
        long total = fundNavMapper.countByPeriodReturn(days, fundType);
        if (total == 0) {
            return emptyPage(page, size);
        }

        List<Map<String, Object>> rows = fundNavMapper.rankByPeriodReturn(days, fundType, offset, size);
        List<RankingDto> dtos = buildRankingDtos(rows, offset, metricName);
        return ApiResponse.ok(PageResult.<RankingDto>builder()
                .records(dtos).total(total).page(page).size(size)
                .pages((int) Math.ceil((double) total / size)).build());
    }

    // ========== 规模/费率排行（本地数据库） ==========

    private ApiResponse<PageResult<RankingDto>> getScaleOrFeeRanking(String type, Integer fundType, int page, int size) {
        // 结果级缓存：命中后直接返回，避免重复数据库分页 + 周期收益/标签补充
        String resultCacheKey = "ranking:local:" + type.toLowerCase() + ":"
                + (fundType != null ? fundType : "all") + ":" + page + ":" + size;
        ApiResponse<PageResult<RankingDto>> cachedResult =
                redisCacheService.get(resultCacheKey, new TypeReference<ApiResponse<PageResult<RankingDto>>>() {});
        if (cachedResult != null) {
            return cachedResult;
        }

        Page<FundInfoEntity> pageParam = new Page<>(page, size);
        QueryWrapper<FundInfoEntity> wrapper = new QueryWrapper<>();
        if (fundType != null) {
            wrapper.eq("fund_type", fundType);
        }
        switch (type.toLowerCase()) {
            case "scale" -> wrapper.orderByDesc("net_asset");
            case "fee" -> wrapper.orderByAsc("manage_fee_rate");
            default -> wrapper.orderByDesc("net_asset");
        }

        Page<FundInfoEntity> pageResult = fundInfoMapper.selectPage(pageParam, wrapper);
        AtomicInteger rank = new AtomicInteger((page - 1) * size + 1);

        List<RankingDto> dtos = pageResult.getRecords().stream()
                .map(e -> {
                    String mn;
                    BigDecimal mv;
                    if ("fee".equalsIgnoreCase(type)) {
                        mn = "管理费率";
                        mv = e.getManageFeeRate();
                        if (mv != null) mv = mv.multiply(new BigDecimal("100"));
                    } else {
                        mn = "净资产(亿元)";
                        mv = e.getNetAsset();
                    }
                    return RankingDto.builder()
                            .rank(rank.getAndIncrement())
                            .fundCode(e.getFundCode())
                            .fundName(e.getFundName())
                            .fundTypeName(getFundTypeName(e.getFundType()))
                            .metricValue(mv)
                            .metricName(mn)
                            .build();
                })
                .toList();

        fillPeriodReturns(dtos);
        fillTags(dtos);

        ApiResponse<PageResult<RankingDto>> result = ApiResponse.ok(PageResult.<RankingDto>builder()
                .records(dtos).total(pageResult.getTotal()).page(page).size(size)
                .pages((int) pageResult.getPages()).build());

        // 结果级缓存（交易时段5分钟，非交易时段自动延长）
        redisCacheService.setWithTradingAware(resultCacheKey, result, CACHE_TTL_MINUTES, TimeUnit.MINUTES);
        return result;
    }

    // ========== 通用工具方法 ==========

    /** 从本地数据库填充周期收益（补充 return1w/return1m/return1y 字段） */
    private void fillPeriodReturns(List<RankingDto> dtos) {
        if (dtos.isEmpty()) return;
        List<String> codes = dtos.stream().map(RankingDto::getFundCode).toList();
        try {
            List<Map<String, Object>> returns = fundNavMapper.getPeriodReturnsByFundCodes(codes);
            Map<String, Map<String, Object>> returnsMap = new java.util.HashMap<>();
            for (Map<String, Object> row : returns) {
                returnsMap.put((String) row.get("fundCode"), row);
            }

            for (RankingDto dto : dtos) {
                Map<String, Object> r = returnsMap.get(dto.getFundCode());
                if (r != null) {
                    if (r.get("return1w") != null) dto.setReturn1w(new BigDecimal(r.get("return1w").toString()));
                    if (r.get("return1m") != null) dto.setReturn1m(new BigDecimal(r.get("return1m").toString()));
                    if (r.get("return1y") != null) dto.setReturn1y(new BigDecimal(r.get("return1y").toString()));
                }
            }
        } catch (Exception e) {
            log.warn("Failed to fill period returns: {}", e.getMessage());
        }
    }

    /** 从本地数据库填充基金标签 */
    private void fillTags(List<RankingDto> dtos) {
        if (dtos.isEmpty()) return;
        List<String> codes = dtos.stream().map(RankingDto::getFundCode).toList();
        try {
            QueryWrapper<FundInfoEntity> wrapper = new QueryWrapper<>();
            wrapper.in("fund_code", codes).select("fund_code", "tags");
            List<FundInfoEntity> infos = fundInfoMapper.selectList(wrapper);
            Map<String, String> tagsMap = new java.util.HashMap<>();
            for (FundInfoEntity info : infos) {
                tagsMap.put(info.getFundCode(), info.getTags());
            }
            com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            for (RankingDto dto : dtos) {
                String tagsJson = tagsMap.get(dto.getFundCode());
                if (tagsJson != null && !tagsJson.isBlank()) {
                    try {
                        dto.setTags(mapper.readValue(tagsJson, new com.fasterxml.jackson.core.type.TypeReference<>() {}));
                    } catch (Exception e) { log.debug("解析标签JSON失败: {}", e.getMessage()); }
                }
            }
        } catch (Exception e) {
            log.warn("Failed to fill tags: {}", e.getMessage());
        }
    }

    /** 构建周期收益排名 DTO（从本地数据库查询结果） */
    private List<RankingDto> buildRankingDtos(List<Map<String, Object>> rows, int offset, String metricName) {
        List<RankingDto> dtos = new ArrayList<>();
        int rank = offset + 1;
        for (Map<String, Object> row : rows) {
            BigDecimal periodReturn = row.get("periodReturn") != null
                    ? new BigDecimal(row.get("periodReturn").toString()) : null;
            Integer fundType = row.get("fundType") != null
                    ? Integer.valueOf(row.get("fundType").toString()) : null;
            dtos.add(RankingDto.builder()
                    .rank(rank++)
                    .fundCode((String) row.get("fundCode"))
                    .fundName((String) row.get("fundName"))
                    .fundTypeName(getFundTypeName(fundType))
                    .metricValue(periodReturn)
                    .metricName(metricName)
                    .build());
        }
        fillPeriodReturns(dtos);
        fillTags(dtos);
        return dtos;
    }

    /** 将基金类型映射为东方财富 API 的 ft 参数 */
    private String mapFundTypeToEastMoney(Integer fundType) {
        if (fundType == null) return "all";
        return switch (fundType) {
            case 1 -> "gp";    // 股票型
            case 2 -> "hh";    // 混合型
            case 3 -> "zq";    // 债券型
            case 4 -> "hb";    // 货币型
            case 7 -> "qdii";  // QDII
            default -> "all";
        };
    }

    /** 按指标值排序 DTO 列表 */
    private void sortDtos(List<RankingDto> dtos, String sortOrder) {
        dtos.sort((a, b) -> {
            BigDecimal va = a.getMetricValue();
            BigDecimal vb = b.getMetricValue();
            if (va == null && vb == null) return 0;
            if (va == null) return 1;
            if (vb == null) return -1;
            int cmp = vb.compareTo(va); // 默认降序
            return "asc".equalsIgnoreCase(sortOrder) ? -cmp : cmp;
        });
    }

    /** 内存分页：从全量列表中截取当前页 */
    private ApiResponse<PageResult<RankingDto>> paginate(List<RankingDto> allDtos, int page, int size) {
        int start = (page - 1) * size;
        int end = Math.min(start + size, allDtos.size());
        List<RankingDto> pageData = start < allDtos.size() ? allDtos.subList(start, end) : new ArrayList<>();
        return ApiResponse.ok(PageResult.<RankingDto>builder()
                .records(pageData).total(allDtos.size()).page(page).size(size)
                .pages((int) Math.ceil((double) allDtos.size() / size)).build());
    }

    private ApiResponse<PageResult<RankingDto>> emptyPage(int page, int size) {
        return ApiResponse.ok(PageResult.<RankingDto>builder()
                .records(List.of()).total(0).page(page).size(size).pages(0).build());
    }

    private BigDecimal parseBigDecimal(String value) {
        if (value == null || value.isBlank() || value.equals("---") || value.equals("")) return null;
        try {
            return new BigDecimal(value.replace("%", "").trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String getFundTypeName(Integer type) {
        if (type == null) return "未知";
        return switch (type) {
            case 1 -> "股票型";
            case 2 -> "混合型";
            case 3 -> "债券型";
            case 4 -> "货币型";
            case 5 -> "另类";
            case 6 -> "FOF";
            case 7 -> "QDII";
            case 0 -> "未分类";
            default -> "未知";
        };
    }
}