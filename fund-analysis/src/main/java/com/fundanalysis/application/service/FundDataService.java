package com.fundanalysis.application.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fundanalysis.api.dto.FundInfoDto;
import com.fundanalysis.api.dto.FundNavDto;
import com.fundanalysis.api.dto.PageResult;
import com.fundanalysis.application.port.FundDataSourcePort;
import com.fundanalysis.common.util.RedisCacheService;
import com.fundanalysis.common.util.TradingDayUtil;
import com.fundanalysis.common.util.TradingDayUtil.UsSession;
import com.fundanalysis.domain.model.FundInfo;
import com.fundanalysis.domain.model.FundNav;
import com.fundanalysis.domain.model.FundType;
import com.fundanalysis.domain.model.StockPreMarketQuote;
import com.fundanalysis.infrastructure.persistence.converter.FundEntityConverter;
import com.fundanalysis.infrastructure.persistence.entity.FundInfoEntity;
import com.fundanalysis.infrastructure.persistence.entity.FundNavEntity;
import com.fundanalysis.infrastructure.persistence.entity.FundHoldingEntity;
import com.fundanalysis.infrastructure.persistence.mapper.FundInfoMapper;
import com.fundanalysis.infrastructure.persistence.mapper.FundNavMapper;
import com.fundanalysis.infrastructure.persistence.mapper.FundHoldingMapper;
import com.fundanalysis.api.web.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.CompletableFuture;

/**
 * 基金数据服务（核心服务）
 * <p>
 * 负责基金相关数据的查询、存储和实时估算，是基金业务的核心服务类。
 * 主要职责包括：
 * <ul>
 *   <li>基金列表分页查询（支持按类型、关键词筛选，支持多字段排序）</li>
 *   <li>基金净值历史数据查询</li>
 *   <li>基金日涨幅实时估算（根据交易日/非交易日自动切换策略）</li>
 *   <li>基于股票持仓的基金收益估算</li>
 *   <li>热门基金和新发基金查询</li>
 *   <li>基金持仓信息查询（含实时行情）</li>
 *   <li>基金信息和净值数据的持久化存储</li>
 * </ul>
 * <p>
 * 数据来源优先级：本地数据库 > 东方财富API实时数据 > 基于持仓计算的估值
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FundDataService {

    /** 基金基本信息 Mapper */
    private final FundInfoMapper fundInfoMapper;
    /** 基金净值 Mapper */
    private final FundNavMapper fundNavMapper;
    /** 基金持仓 Mapper */
    private final FundHoldingMapper fundHoldingMapper;
    /** 领域对象与持久化实体之间的转换器 */
    private final FundEntityConverter converter;
    /** 数据源适配器列表（支持多数据源，按优先级选择） */
    private final List<FundDataSourcePort> dataSources;
    /** 数据调度服务 */
    private final DataSchedulerService dataSchedulerService;
    /** 交易日工具（判断是否交易日、获取上一交易日等） */
    private final TradingDayUtil tradingDayUtil;
    /** 基金投资区域分析服务 */
    private final FundMarketRegionService fundMarketRegionService;
    /** Redis 缓存服务 */
    private final RedisCacheService redisCacheService;

    /** 外部业务配置（美股关键词等均来自 application.yml，代码不写死） */
    private final com.fundanalysis.config.FundAnalysisProperties fundAnalysisProperties;

    /**
     * 分页查询基金列表（默认按日涨幅降序排列）
     *
     * @param page     页码（从1开始）
     * @param size     每页数量
     * @param fundType 基金类型（1=股票型,2=混合型,3=债券型,4=货币型,5=另类,6=FOF,7=QDII,8=美股），null表示不筛选
     * @param keyword  搜索关键词（模糊匹配基金名称和基金代码），null表示不筛选
     * @return 分页结果，包含基金信息列表（含当日涨幅和是否为估值标记）
     */
    public PageResult<FundInfoDto> listFunds(int page, int size, Integer fundType, String keyword) {
        return listFunds(page, size, fundType, keyword, "daily_return", "desc");
    }

    /**
     * 分页查询基金列表（支持自定义排序）
     * <p>
     * 当按 daily_return 排序时，使用SQL子查询关联 fund_nav 表进行排序：
     * - 交易日：按当日估值数据（is_estimate=1）排序
     * - 非交易日：按上一个交易日实际涨幅（is_estimate=0）排序
     * 排序时将无数据的基金排到最后，再按净资产降序作为二级排序。
     * <p>
     * 查询结果中缺少详情的基金（成立日期、管理公司、净资产为空）会自动从东方财富API补全。
     *
     * @param page      页码（从1开始）
     * @param size      每页数量
     * @param fundType  基金类型，null表示不筛选
     * @param keyword   搜索关键词，null表示不筛选
     * @param sortBy    排序字段（如 "daily_return", "net_asset", "setup_date" 等）
     * @param sortOrder 排序方向（"asc" 升序，其他值视为降序）
     * @return 分页结果
     */
    public PageResult<FundInfoDto> listFunds(int page, int size, Integer fundType, String keyword,
                                              String sortBy, String sortOrder) {
        // 所有收益率排序都走 fund_nav JOIN 路径
        boolean sortByDailyReturn = "daily_return".equalsIgnoreCase(sortBy)
                || "return1y".equalsIgnoreCase(sortBy)
                || "return1w".equalsIgnoreCase(sortBy)
                || "return1m".equalsIgnoreCase(sortBy)
                || "return3m".equalsIgnoreCase(sortBy)
                || "return6m".equalsIgnoreCase(sortBy);
        boolean hasKeyword = keyword != null && !keyword.isBlank();

        if (hasKeyword) {
            incrementSearchCount(keyword.trim());
        }

        List<FundInfoEntity> records;
        long total;

        if (sortByDailyReturn) {
            // 优化：使用 JOIN 查询替代关联子查询
            LocalDate today = LocalDate.now();
            String sortDate;
            int estimateFlag;
            // 三段式估实判断（与 fetchDailyReturns 的回退逻辑保持一致）：
            // 1. 今日实际净值已公布（收盘后）→ 按今日实际涨幅排序
            // 2. 否则今日存在盘中估值 → 按今日估值排序
            // 3. 否则（盘前/非交易日）→ 回退上一交易日实际涨幅
            boolean todayHasActual = fundNavMapper.selectCount(
                    new QueryWrapper<FundNavEntity>()
                            .eq("nav_date", today)
                            .eq("is_estimate", 0)
                            .isNotNull("daily_return")) > 0;
            if (todayHasActual) {
                sortDate = today.toString();
                estimateFlag = 0;
            } else {
                boolean todayHasEstimate = fundNavMapper.selectCount(
                        new QueryWrapper<FundNavEntity>()
                                .eq("nav_date", today)
                                .eq("is_estimate", 1)
                                .isNotNull("daily_return")) > 0;
                if (todayHasEstimate) {
                    sortDate = today.toString();
                    estimateFlag = 1;
                } else {
                    sortDate = tradingDayUtil.getPreviousTradingDay(today).toString();
                    estimateFlag = 0;
                }
            }

            List<String> keywordTokens = hasKeyword
                    ? Arrays.stream(keyword.trim().split("\\s+")).filter(t -> !t.isEmpty()).toList()
                    : Collections.emptyList();

            int offset = (page - 1) * size;

            // 处理美股基金类型：优先使用 market_region 字段
            Integer queryFundType = fundType;
            String queryKeyword = keyword;
            if (fundType != null && fundType == 8) {
                // 优先使用 market_region='US' 筛选
                QueryWrapper<FundInfoEntity> usWrapper = new QueryWrapper<>();
                usWrapper.eq("market_region", "US");
                if (hasKeyword) {
                    for (String token : keywordTokens) {
                        usWrapper.and(w -> w
                                .like("fund_name", token).or()
                                .like("fund_code", token)
                        );
                    }
                }
                total = fundInfoMapper.selectCount(usWrapper);

                if (total > 0) {
                    // 有 market_region='US' 的数据，使用标准查询 + JOIN 排序
                    usWrapper.last("LIMIT " + offset + ", " + size);
                    records = fundInfoMapper.selectList(usWrapper);
                    // 补充 daily_return 数据（通过 fetchDailyReturns 在后面处理）
                } else {
                    // fallback：market_region 未设置，使用名称关键词（来自外部配置）
                    List<String> usKeywords = fundAnalysisProperties.getFundClassify().getUsStockNameKeywords();
                    queryFundType = null;
                    queryKeyword = String.join(" ", usKeywords);
                    keywordTokens = new ArrayList<>(usKeywords);
                    total = fundInfoMapper.countFunds(queryFundType, queryKeyword, keywordTokens);
                    records = fundInfoMapper.selectFundsSortedByDailyReturn(
                            sortDate, estimateFlag, queryFundType, queryKeyword, keywordTokens, offset, size, sortOrder);
                }
            } else {
                total = fundInfoMapper.countFunds(queryFundType, queryKeyword, keywordTokens);
                records = fundInfoMapper.selectFundsSortedByDailyReturn(
                        sortDate, estimateFlag, queryFundType, queryKeyword, keywordTokens, offset, size, sortOrder);
            }
        } else {
            // 非 daily_return 排序：使用标准查询
            Page<FundInfoEntity> pageParam = new Page<>(page, size);
            QueryWrapper<FundInfoEntity> wrapper = new QueryWrapper<>();

            if (fundType != null) {
                if (fundType == 8) {
                    // 优先使用 market_region='US' 筛选
                    long usCount = fundInfoMapper.selectCount(
                            new QueryWrapper<FundInfoEntity>().eq("market_region", "US"));
                    if (usCount > 0) {
                        wrapper.eq("market_region", "US");
                    } else {
                        // fallback：名称关键词（来自外部配置）
                        List<String> usKeywords = fundAnalysisProperties.getFundClassify().getUsStockNameKeywords();
                        wrapper.and(w -> {
                            QueryWrapper<FundInfoEntity> qw = w;
                            for (String kw : usKeywords) {
                                qw = qw.or().like("fund_name", kw);
                            }
                        });
                    }
                } else {
                    wrapper.eq("fund_type", fundType);
                }
            }

            if (hasKeyword) {
                String[] tokens = keyword.trim().split("\\s+");
                for (String token : tokens) {
                    if (token.isEmpty()) continue;
                    final String t = token;
                    wrapper.and(w -> w
                            .like("fund_name", t).or()
                            .like("fund_code", t)
                    );
                }
                wrapper.orderByDesc("search_count");
            }

            // 前端排序字段到数据库列的映射
            String dbColumn = switch (sortBy) {
                case "return1y", "return1w", "return1m", "return3m", "return6m" -> "daily_return";
                case "scale" -> "net_asset";
                case "fee" -> "manage_fee_rate";
                case "hot" -> "search_count";
                case "setup_date" -> "setup_date";
                case "fund_name" -> "fund_name";
                default -> null;
            };
            if (dbColumn != null) {
                if (!"asc".equalsIgnoreCase(sortOrder)) {
                    wrapper.orderByDesc(dbColumn);
                } else {
                    wrapper.orderByAsc(dbColumn);
                }
            }

            Page<FundInfoEntity> result = fundInfoMapper.selectPage(pageParam, wrapper);
            records = result.getRecords();
            total = result.getTotal();
        }

        // 排序已在 SQL 查询中处理（selectFundsSortedByDailyReturn 支持 asc/desc）

        List<String> fundCodes = records.stream()
                .map(FundInfoEntity::getFundCode)
                .toList();
        Map<String, BigDecimal> dailyReturnMap = new java.util.HashMap<>();
        Map<String, Boolean> isEstimateMap = new java.util.HashMap<>();
        Map<String, LocalDate> dataDateMap = new java.util.HashMap<>();
        fetchDailyReturns(fundCodes, dailyReturnMap, isEstimateMap, dataDateMap);

        // 批量获取每只基金的最新净值（避免N+1查询）
        Map<String, BigDecimal> latestNavMap = new java.util.HashMap<>();
        if (!fundCodes.isEmpty()) {
            // 获取每只基金的最新净值（按日期降序，Java 端去重取每只基金第一条）
            List<FundNavEntity> navResults = fundNavMapper.selectList(
                    new QueryWrapper<FundNavEntity>()
                            .select("fund_code", "unit_nav")
                            .in("fund_code", fundCodes)
                            .isNotNull("unit_nav")
                            .orderByDesc("nav_date"));
            Set<String> seen = new java.util.HashSet<>();
            for (FundNavEntity row : navResults) {
                if (row.getFundCode() != null && row.getUnitNav() != null && seen.add(row.getFundCode())) {
                    latestNavMap.put(row.getFundCode(), row.getUnitNav());
                }
            }
        }

        // 非交易日数据日期为上一个交易日，交易日为今天
        LocalDate today = LocalDate.now();
        LocalDate dataDate = tradingDayUtil.isTradingDay(today) ? today : tradingDayUtil.getPreviousTradingDay(today);

        // 批量计算近1周、近1月和近1年收益
        Map<String, BigDecimal> return1wMap = new java.util.HashMap<>();
        Map<String, BigDecimal> return1mMap = new java.util.HashMap<>();
        Map<String, BigDecimal> return1yMap = new java.util.HashMap<>();
        if (!fundCodes.isEmpty()) {
            fetchPeriodReturns(fundCodes, return1wMap, return1mMap, return1yMap);
        }

        List<FundInfoDto> dtos = records.stream()
                .map(e -> {
                    FundInfoDto dto = toDto(converter.toDomain(e));
                    dto.setDailyReturn(dailyReturnMap.get(e.getFundCode()));
                    dto.setReturn1w(return1wMap.get(e.getFundCode()));
                    dto.setReturn1m(return1mMap.get(e.getFundCode()));
                    dto.setReturn1y(return1yMap.get(e.getFundCode()));
                    dto.setIsEstimate(isEstimateMap.getOrDefault(e.getFundCode(), false));
                    dto.setUnitNav(latestNavMap.get(e.getFundCode()));
                    if (dailyReturnMap.containsKey(e.getFundCode())) {
                        // 使用实际数据日期（美股基金可能是昨天的日期）
                        LocalDate actualDate = dataDateMap.get(e.getFundCode());
                        dto.setDataDate(actualDate != null ? actualDate : dataDate);
                    }
                    return dto;
                })
                .toList();

        return PageResult.<FundInfoDto>builder()
                .records(dtos)
                .total(total)
                .page(page)
                .size(size)
                .pages((int) Math.ceil((double) total / size))
                .build();
    }

    /**
     * Fetch daily returns for a list of fund codes.
     *
     * 非交易日：显示上一个交易日的实际涨幅（is_estimate=0），isEstimate=false
     * 交易日：actual data → estimate from stock holdings → database estimate → latest historical
     */
    public void fetchDailyReturns(List<String> fundCodes,
                                   Map<String, BigDecimal> dailyReturnMap,
                                   Map<String, Boolean> isEstimateMap) {
        fetchDailyReturns(fundCodes, dailyReturnMap, isEstimateMap, null);
    }

    /**
     * Fetch daily returns for a list of fund codes, with data date tracking.
     *
     * @param dataDateMap 输出参数，记录每个基金数据的实际日期（可为 null 表示不需要日期）
     */
    public void fetchDailyReturns(List<String> fundCodes,
                                   Map<String, BigDecimal> dailyReturnMap,
                                   Map<String, Boolean> isEstimateMap,
                                   Map<String, LocalDate> dataDateMap) {
        if (fundCodes == null || fundCodes.isEmpty()) return;
        LocalDate today = LocalDate.now();
        boolean isTradingDay = tradingDayUtil.isTradingDay(today);

        // Redis 缓存：交易时段 30s，非交易时段 5min
        String cacheKey = "dailyReturns:" + today + ":" + String.join(",", fundCodes.stream().sorted().toList());
        java.util.concurrent.TimeUnit ttlUnit = java.util.concurrent.TimeUnit.SECONDS;
        long ttl = isTradingDay ? 30 : 300;
        Map<String, Map<String, Object>> cached = redisCacheService.get(cacheKey,
                new com.fasterxml.jackson.core.type.TypeReference<Map<String, Map<String, Object>>>() {});
        if (cached != null) {
            for (Map.Entry<String, Map<String, Object>> entry : cached.entrySet()) {
                Map<String, Object> v = entry.getValue();
                dailyReturnMap.put(entry.getKey(), new BigDecimal(v.get("dr").toString()));
                if (isEstimateMap != null && v.get("est") != null) isEstimateMap.put(entry.getKey(), (Boolean) v.get("est"));
                if (dataDateMap != null && v.get("date") != null) dataDateMap.put(entry.getKey(), LocalDate.parse(v.get("date").toString()));
            }
            return;
        }

        // 非交易日：取上一个交易日的实际涨幅，如果没有则使用估值数据
        if (!isTradingDay) {
            LocalDate prevTradingDay = tradingDayUtil.getPreviousTradingDay(today);

            // 先尝试获取实际数据
            QueryWrapper<FundNavEntity> prevWrapper = new QueryWrapper<>();
            prevWrapper.in("fund_code", fundCodes)
                    .eq("nav_date", prevTradingDay)
                    .eq("is_estimate", 0)
                    .isNotNull("daily_return");
            List<FundNavEntity> prevNavList = fundNavMapper.selectList(prevWrapper);
            for (FundNavEntity nav : prevNavList) {
                dailyReturnMap.put(nav.getFundCode(), nav.getDailyReturn());
                isEstimateMap.put(nav.getFundCode(), false);
                if (dataDateMap != null) dataDateMap.put(nav.getFundCode(), prevTradingDay);
            }

            // 数据库没有实际净值数据时，实时调用东方财富API补查已公布的真实涨幅
            // 只要 API 返回了实际涨幅（navDate >= 上一交易日即可），就应显示"实"
            List<String> missingActual = fundCodes.stream()
                    .filter(code -> !dailyReturnMap.containsKey(code))
                    .toList();
            if (!missingActual.isEmpty()) {
                backfillActualNavFromApi(missingActual, dailyReturnMap, isEstimateMap, dataDateMap,
                        prevTradingDay, true);
            }

            // 对于没有实际数据的基金，尝试使用估值数据
            List<String> missingFunds = fundCodes.stream()
                    .filter(code -> !dailyReturnMap.containsKey(code))
                    .toList();
            if (!missingFunds.isEmpty()) {
                QueryWrapper<FundNavEntity> estWrapper = new QueryWrapper<>();
                estWrapper.in("fund_code", missingFunds)
                        .eq("nav_date", prevTradingDay)
                        .eq("is_estimate", 1)
                        .isNotNull("daily_return");
                List<FundNavEntity> estList = fundNavMapper.selectList(estWrapper);
                for (FundNavEntity nav : estList) {
                    dailyReturnMap.put(nav.getFundCode(), nav.getDailyReturn());
                    isEstimateMap.put(nav.getFundCode(), true);
                    if (dataDateMap != null) dataDateMap.put(nav.getFundCode(), prevTradingDay);
                }
            }

            // 对于仍然没有数据的基金，使用最近的净值数据
            List<String> stillMissing = fundCodes.stream()
                    .filter(code -> !dailyReturnMap.containsKey(code))
                    .toList();
            if (!stillMissing.isEmpty()) {
                for (String code : stillMissing) {
                    FundNavEntity latestNav = fundNavMapper.selectOne(
                            new QueryWrapper<FundNavEntity>()
                                    .eq("fund_code", code)
                                    .isNotNull("daily_return")
                                    .orderByDesc("nav_date")
                                    .last("LIMIT 1"));
                    if (latestNav != null && latestNav.getDailyReturn() != null) {
                        dailyReturnMap.put(code, latestNav.getDailyReturn());
                        isEstimateMap.put(code, latestNav.getIsEstimate() == 1);
                        if (dataDateMap != null && latestNav.getNavDate() != null) {
                            dataDateMap.put(code, latestNav.getNavDate());
                        }
                    }
                }
            }

            return;
        }

        // 交易日逻辑

        // Step 1: Get today's actual data from East Money (is_estimate=0)
        QueryWrapper<FundNavEntity> navWrapper = new QueryWrapper<>();
        navWrapper.in("fund_code", fundCodes)
                .eq("nav_date", today)
                .eq("is_estimate", 0)
                .isNotNull("daily_return");
        List<FundNavEntity> navList = fundNavMapper.selectList(navWrapper);
        for (FundNavEntity nav : navList) {
            dailyReturnMap.put(nav.getFundCode(), nav.getDailyReturn());
            isEstimateMap.put(nav.getFundCode(), false);
            if (dataDateMap != null) dataDateMap.put(nav.getFundCode(), today);
        }

        // Step 1.2: 数据库缺少今日实际净值时，实时调用东方财富API补查
        // 仅采用 navDate >= today 的数据（实际净值已公布才会返回今日日期），
        // 盘中时段API最多返回上一交易日（navDate < today），会被过滤而不会污染估值逻辑。
        // 交易时段（估值窗口内）实际净值尚未公布，无需调用API徒增请求。
        List<String> missingActualToday = fundCodes.stream()
                .filter(code -> !dailyReturnMap.containsKey(code))
                .toList();
        if (!missingActualToday.isEmpty() && !tradingDayUtil.isEstimateTimeWindow()) {
            backfillActualNavFromApi(missingActualToday, dailyReturnMap, isEstimateMap, dataDateMap,
                    today, true);
        }

        // Step 1.5: For funds with timezone lag (US/Europe), use recent actual data if available
        // 美股/欧洲基金的净值日期滞后于A股（时差），如果已有实际涨幅则直接使用
        // 注意：香港、澳门、台湾、新加坡、日本、韩国与中国大陆同一天交易，不需要特殊处理
        List<String> missingFromActual = fundCodes.stream()
                .filter(code -> !dailyReturnMap.containsKey(code))
                .toList();
        if (!missingFromActual.isEmpty()) {
            // 找出有时差的基金（美股、欧洲等）
            // 优先使用 market_region 字段，fallback 到名称关键词
            // 注意：港股、台湾、日本等与中国同一天交易，不算有时差
            QueryWrapper<FundInfoEntity> qdiiWrapper2 = new QueryWrapper<>();
            qdiiWrapper2.in("fund_code", missingFromActual)
                    .eq("status", 1)
                    .and(w -> w
                            .eq("market_region", "US")
                            .or().eq("market_region", "EU")
                            .or().like("fund_name", "美股")
                            .or().like("fund_name", "美国")
                            .or().like("fund_name", "纳斯达克")
                            .or().like("fund_name", "标普")
                            .or().like("fund_name", "欧洲")
                            .or().like("fund_name", "德国")
                            .or().like("fund_name", "英国")
                            .or().like("fund_name", "法国")
                            .or().like("fund_name", "QDII")
                            .or().like("fund_name", "美元")
                    )
                    .select("fund_code");
            Set<String> timezoneLagCodes = fundInfoMapper.selectList(qdiiWrapper2).stream()
                    .map(FundInfoEntity::getFundCode)
                    .collect(Collectors.toSet());

            // ========== 为有时差的基金（美股/欧洲）查找数据 ==========
            // 美股基金净值有1-2天延迟，需要特殊处理：
            // - 美股活跃时段（盘前/盘中/盘后）：显示今天的估值（实时跟踪美股涨跌）
            // - 美股休市期间：显示最近的实际涨幅（基金公司公布的净值）
            UsSession usSession = tradingDayUtil.getUsSession();
            boolean isUsMarketActive = usSession == UsSession.NIGHT
                    || usSession == UsSession.PRE_MARKET
                    || usSession == UsSession.REGULAR
                    || usSession == UsSession.AFTER_HOURS;
            for (String code : timezoneLagCodes) {
                if (dailyReturnMap.containsKey(code)) continue;

                // 美股活跃时段：优先使用今天的估值（由 refreshQDIIFunds 从腾讯API获取）
                if (isUsMarketActive) {
                    FundNavEntity todayEstimate = fundNavMapper.selectOne(
                            new QueryWrapper<FundNavEntity>()
                                    .eq("fund_code", code)
                                    .eq("nav_date", today)
                                    .eq("is_estimate", 1)
                                    .isNotNull("daily_return")
                                    .last("LIMIT 1"));
                    if (todayEstimate != null && todayEstimate.getDailyReturn() != null) {
                        dailyReturnMap.put(code, todayEstimate.getDailyReturn());
                        isEstimateMap.put(code, true);
                        if (dataDateMap != null) dataDateMap.put(code, today);
                        continue;
                    }
                }

                // 美股收盘期间或没有今天的估值：使用最近的数据（优先最新的，不管是否估值）
                // 之前只查 is_estimate=0 会导致忽略更近的估值数据（如06-18估值被06-17实际覆盖）
                FundNavEntity recentData = fundNavMapper.selectOne(
                        new QueryWrapper<FundNavEntity>()
                                .eq("fund_code", code)
                                .isNotNull("daily_return")
                                .ge("nav_date", today.minusDays(3))
                                .orderByDesc("nav_date")
                                .last("LIMIT 1"));
                if (recentData != null && recentData.getDailyReturn() != null) {
                    dailyReturnMap.put(code, recentData.getDailyReturn());
                    isEstimateMap.put(code, recentData.getIsEstimate() == 1);
                    if (dataDateMap != null && recentData.getNavDate() != null) {
                        dataDateMap.put(code, recentData.getNavDate());
                    }
                    continue;
                }

                // 没有实际数据时，使用今天的估值（兜底）
                FundNavEntity todayEstimate = fundNavMapper.selectOne(
                        new QueryWrapper<FundNavEntity>()
                                .eq("fund_code", code)
                                .eq("nav_date", today)
                                .eq("is_estimate", 1)
                                .isNotNull("daily_return")
                                .last("LIMIT 1"));
                if (todayEstimate != null && todayEstimate.getDailyReturn() != null) {
                    dailyReturnMap.put(code, todayEstimate.getDailyReturn());
                    isEstimateMap.put(code, true);
                    if (dataDateMap != null) dataDateMap.put(code, today);
                }
            }

            // 其他基金：优先使用数据库中的估值数据（由 DataSchedulerService 写入）
            List<String> otherMissing = missingFromActual.stream()
                    .filter(code -> !dailyReturnMap.containsKey(code) && !timezoneLagCodes.contains(code))
                    .toList();
            if (!otherMissing.isEmpty()) {
                // 先查数据库估值
                QueryWrapper<FundNavEntity> otherEstWrapper = new QueryWrapper<>();
                otherEstWrapper.in("fund_code", otherMissing)
                        .eq("nav_date", today)
                        .eq("is_estimate", 1)
                        .isNotNull("daily_return");
                List<FundNavEntity> otherEstList = fundNavMapper.selectList(otherEstWrapper);
                Set<String> otherEstCodes = new java.util.HashSet<>();
                for (FundNavEntity nav : otherEstList) {
                    dailyReturnMap.put(nav.getFundCode(), nav.getDailyReturn());
                    isEstimateMap.put(nav.getFundCode(), true);
                    if (dataDateMap != null) dataDateMap.put(nav.getFundCode(), today);
                    otherEstCodes.add(nav.getFundCode());
                }
                // 数据库没有估值的基金，从股票持仓计算
                List<String> stillNeedCalc = otherMissing.stream()
                        .filter(code -> !otherEstCodes.contains(code))
                        .toList();
                if (!stillNeedCalc.isEmpty()) {
                    calculateEstimatesFromHoldings(stillNeedCalc, dailyReturnMap, isEstimateMap, dataDateMap);
                }
            }
        }

        // Step 3: Fallback to database estimate data（兜底）
        List<String> stillMissing = fundCodes.stream()
                .filter(code -> !dailyReturnMap.containsKey(code))
                .toList();
        if (!stillMissing.isEmpty()) {
            QueryWrapper<FundNavEntity> estWrapper = new QueryWrapper<>();
            estWrapper.in("fund_code", stillMissing)
                    .eq("nav_date", today)
                    .eq("is_estimate", 1)
                    .isNotNull("daily_return");
            List<FundNavEntity> estList = fundNavMapper.selectList(estWrapper);
            for (FundNavEntity nav : estList) {
                dailyReturnMap.put(nav.getFundCode(), nav.getDailyReturn());
                isEstimateMap.put(nav.getFundCode(), true);
                if (dataDateMap != null) dataDateMap.put(nav.getFundCode(), today);
            }
        }

        // Step 3.5: For QDII/overseas funds still missing, calculate from stock holdings
        // QDII基金的持仓是美股/港股，使用腾讯API获取实时行情计算
        List<String> qdiiMissing = fundCodes.stream()
                .filter(code -> !dailyReturnMap.containsKey(code))
                .toList();
        if (!qdiiMissing.isEmpty()) {
            // Find QDII/overseas funds among the missing
            QueryWrapper<FundInfoEntity> qdiiEstWrapper = new QueryWrapper<>();
            qdiiEstWrapper.in("fund_code", qdiiMissing)
                    .eq("status", 1)
                    .and(w -> w
                            .eq("fund_type", 7)
                            .or().like("fund_name", "QDII")
                            .or().like("fund_name", "全球")
                            .or().like("fund_name", "海外")
                            .or().like("fund_name", "纳斯达克")
                            .or().like("fund_name", "标普")
                            .or().like("fund_name", "日经")
                            .or().like("fund_name", "恒生")
                            .or().like("fund_name", "中概")
                    )
                    .select("fund_code");
            List<String> qdiiCodes = fundInfoMapper.selectList(qdiiEstWrapper).stream()
                    .map(FundInfoEntity::getFundCode)
                    .toList();

            for (String code : qdiiCodes) {
                BigDecimal est = calculateEstimateFromHoldings(code);
                if (est != null) {
                    dailyReturnMap.put(code, est);
                    isEstimateMap.put(code, true);
                    if (dataDateMap != null) dataDateMap.put(code, today);
                }
            }
        }

        // Step 4: Use most recent daily return for any remaining funds
        List<String> finalMissing = fundCodes.stream()
                .filter(code -> !dailyReturnMap.containsKey(code))
                .toList();
        if (!finalMissing.isEmpty()) {
            for (String code : finalMissing) {
                FundNavEntity latestNav = fundNavMapper.selectOne(
                        new QueryWrapper<FundNavEntity>()
                                .eq("fund_code", code)
                                .isNotNull("daily_return")
                                .orderByDesc("nav_date")
                                .last("LIMIT 1"));
                if (latestNav != null && latestNav.getDailyReturn() != null) {
                    dailyReturnMap.put(code, latestNav.getDailyReturn());
                    isEstimateMap.put(code, latestNav.getIsEstimate() == 1);
                    if (dataDateMap != null && latestNav.getNavDate() != null) {
                        dataDateMap.put(code, latestNav.getNavDate());
                    }
                }
            }
        }

        // 写入 Redis 缓存
        if (!dailyReturnMap.isEmpty()) {
            Map<String, Map<String, Object>> cacheData = new java.util.HashMap<>();
            for (Map.Entry<String, BigDecimal> e : dailyReturnMap.entrySet()) {
                Map<String, Object> v = new java.util.HashMap<>();
                v.put("dr", e.getValue());
                if (isEstimateMap != null) v.put("est", isEstimateMap.get(e.getKey()));
                if (dataDateMap != null) v.put("date", dataDateMap.get(e.getKey()));
                cacheData.put(e.getKey(), v);
            }
            redisCacheService.set(cacheKey, cacheData, ttl, ttlUnit);
        }
    }

    /**
     * 实时调用东方财富API补查已公布的实际净值（is_estimate=0）
     *
     * <p>当数据库缺少某交易日的实际净值数据时，通过东财批量API获取基金公司已公布的
     * 真实涨幅，标记为 is_estimate=false（前端显示"实"），并可选写回数据库。</p>
     *
     * @param fundCodes     需要补查的基金代码列表
     * @param dailyReturnMap 日涨幅输出结果
     * @param isEstimateMap  是否估值输出结果
     * @param dataDateMap    数据日期输出结果（可为null）
     * @param minNavDate     可接受的最早实际净值日期（早于该日期的数据不采用）
     * @param persistToDb    是否将结果写回数据库
     */
    private void backfillActualNavFromApi(List<String> fundCodes,
                                           Map<String, BigDecimal> dailyReturnMap,
                                           Map<String, Boolean> isEstimateMap,
                                           Map<String, LocalDate> dataDateMap,
                                           LocalDate minNavDate,
                                           boolean persistToDb) {
        if (fundCodes == null || fundCodes.isEmpty()) return;
        try {
            Map<String, Map<String, String>> batchData =
                    dataSchedulerService.fetchBatchNavDataForCodes(fundCodes);
            if (batchData == null || batchData.isEmpty()) return;

            for (Map.Entry<String, Map<String, String>> entry : batchData.entrySet()) {
                String code = entry.getKey();
                Map<String, String> data = entry.getValue();
                if (data == null) continue;
                String navDateStr = data.get("navDate");
                String dailyReturnStr = data.get("dailyReturn");
                if (navDateStr == null || dailyReturnStr == null || dailyReturnStr.isEmpty()
                        || dailyReturnStr.equals("-") || dailyReturnStr.equals("--")) continue;
                LocalDate navDate;
                try {
                    navDate = LocalDate.parse(navDateStr);
                } catch (Exception e) {
                    continue;
                }
                // 只采用不早于最小日期（上一交易日/今日）的实际净值，过滤过期数据
                if (navDate.isBefore(minNavDate)) continue;
                if (dailyReturnMap.containsKey(code)) continue;
                BigDecimal dailyReturn;
                try {
                    dailyReturn = new BigDecimal(dailyReturnStr);
                } catch (NumberFormatException e) {
                    continue;
                }
                dailyReturnMap.put(code, dailyReturn);
                isEstimateMap.put(code, false);
                if (dataDateMap != null) dataDateMap.put(code, navDate);

                // 可选写回数据库，替换同日的估值记录为实际净值
                if (persistToDb) {
                    try {
                        BigDecimal nav = null;
                        BigDecimal cumNav = null;
                        if (data.get("nav") != null && !data.get("nav").isEmpty()
                                && !data.get("nav").equals("-")) {
                            try {
                                nav = new BigDecimal(data.get("nav"));
                            } catch (NumberFormatException ignored) {}
                        }
                        if (data.get("cumNav") != null && !data.get("cumNav").isEmpty()
                                && !data.get("cumNav").equals("-")) {
                            try {
                                cumNav = new BigDecimal(data.get("cumNav"));
                            } catch (NumberFormatException ignored) {}
                        }
                        FundNavEntity existing = fundNavMapper.selectOne(
                                new QueryWrapper<FundNavEntity>()
                                        .eq("fund_code", code)
                                        .eq("nav_date", navDate)
                                        .last("LIMIT 1"));
                        if (existing != null) {
                            existing.setDailyReturn(dailyReturn);
                            existing.setIsEstimate(0);
                            if (nav != null) existing.setUnitNav(nav);
                            if (cumNav != null) existing.setCumNav(cumNav);
                            fundNavMapper.updateById(existing);
                        } else {
                            FundNavEntity entity = new FundNavEntity();
                            entity.setFundCode(code);
                            entity.setNavDate(navDate);
                            entity.setDailyReturn(dailyReturn);
                            entity.setIsEstimate(0);
                            if (nav != null) entity.setUnitNav(nav);
                            if (cumNav != null) entity.setCumNav(cumNav);
                            fundNavMapper.insert(entity);
                        }
                    } catch (Exception e) {
                        log.debug("回写实际净值失败 {} @ {}: {}", code, navDate, e.getMessage());
                    }
                }
            }
        } catch (Exception e) {
            log.debug("实时补查实际净值失败: {}", e.getMessage());
        }
    }

    /**
     * 批量计算基金的近1周、近1月和近1年收益
     * 如果基金没有足够的历史数据，会使用可用的最早数据来计算
     *
     * @param fundCodes 基金代码列表
     * @param return1wMap 输出参数，近1周收益
     * @param return1mMap 输出参数，近1月收益
     * @param return1yMap 输出参数，近1年收益
     */
    private void fetchPeriodReturns(List<String> fundCodes,
                                     Map<String, BigDecimal> return1wMap,
                                     Map<String, BigDecimal> return1mMap,
                                     Map<String, BigDecimal> return1yMap) {
        if (fundCodes == null || fundCodes.isEmpty()) return;

        // 尝试从 Redis 缓存获取周期收益
        String cacheKey = "funds:period-returns:" + String.join(",", fundCodes.stream().sorted().limit(50).toList());
        try {
            Map<String, Map<String, BigDecimal>> cached = redisCacheService.get(cacheKey,
                    new com.fasterxml.jackson.core.type.TypeReference<Map<String, Map<String, BigDecimal>>>() {});
            if (cached != null && !cached.isEmpty()) {
                for (Map.Entry<String, Map<String, BigDecimal>> entry : cached.entrySet()) {
                    String code = entry.getKey();
                    Map<String, BigDecimal> returns = entry.getValue();
                    if (returns.containsKey("return1w")) return1wMap.put(code, returns.get("return1w"));
                    if (returns.containsKey("return1m")) return1mMap.put(code, returns.get("return1m"));
                    if (returns.containsKey("return1y")) return1yMap.put(code, returns.get("return1y"));
                }
                log.debug("周期收益命中Redis缓存: {} 只基金", cached.size());
                return;
            }
        } catch (Exception e) {
            log.debug("Redis缓存读取失败: {}", e.getMessage());
        }

        try {
            // 使用批量查询替代N+1循环（单次SQL查询获取所有基金的期间收益）
            List<Map<String, Object>> results = fundNavMapper.getPeriodReturnsByFundCodes(fundCodes);
            for (Map<String, Object> row : results) {
                String fundCode = (String) row.get("fundCode");
                if (fundCode == null) continue;

                Object return1wObj = row.get("return1w");
                if (return1wObj != null) {
                    return1wMap.put(fundCode, new BigDecimal(return1wObj.toString()));
                }

                Object return1mObj = row.get("return1m");
                if (return1mObj != null) {
                    return1mMap.put(fundCode, new BigDecimal(return1mObj.toString()));
                }

                Object return1yObj = row.get("return1y");
                if (return1yObj != null) {
                    return1yMap.put(fundCode, new BigDecimal(return1yObj.toString()));
                }
            }

            // 写入 Redis 缓存（5分钟）
            Map<String, Map<String, BigDecimal>> cacheData = new java.util.HashMap<>();
            for (String code : fundCodes) {
                Map<String, BigDecimal> returns = new java.util.HashMap<>();
                if (return1wMap.containsKey(code)) returns.put("return1w", return1wMap.get(code));
                if (return1mMap.containsKey(code)) returns.put("return1m", return1mMap.get(code));
                if (return1yMap.containsKey(code)) returns.put("return1y", return1yMap.get(code));
                if (!returns.isEmpty()) cacheData.put(code, returns);
            }
            if (!cacheData.isEmpty()) {
                try {
                    redisCacheService.set(cacheKey, cacheData, 5, java.util.concurrent.TimeUnit.MINUTES);
                } catch (Exception e) {
                    log.debug("Redis缓存写入失败: {}", e.getMessage());
                }
            }

            // 检查是否有基金缺少周期收益数据（因 unit_nav 为 NULL）
            // 异步获取历史NAV数据，不阻塞当前请求
            List<String> missingCodes = fundCodes.stream()
                    .filter(code -> !return1mMap.containsKey(code) || !return1yMap.containsKey(code))
                    .toList();
            if (!missingCodes.isEmpty()) {
                log.info("基金列表中有 {} 只缺少周期收益数据，异步获取历史NAV", missingCodes.size());
                // 异步获取历史NAV数据，不阻塞当前请求
                final List<String> finalMissingCodes = missingCodes;
                java.util.concurrent.CompletableFuture.runAsync(() -> {
                    try {
                        // 1. 先从批量API获取最新的NAV数据
                        java.util.Map<String, java.util.Map<String, String>> batchData =
                                dataSchedulerService.fetchBatchNavDataForCodes(finalMissingCodes);
                        int updated = 0;
                        for (var entry : batchData.entrySet()) {
                            String code = entry.getKey();
                            java.util.Map<String, String> data = entry.getValue();
                            String navStr = data.get("nav");
                            String navDateStr = data.get("navDate");
                            if (navStr != null && navDateStr != null) {
                                try {
                                    BigDecimal nav = new BigDecimal(navStr);
                                    LocalDate navDate = LocalDate.parse(navDateStr);
                                    // 更新数据库中的NAV
                                    FundNavEntity existing = fundNavMapper.selectOne(
                                            new QueryWrapper<FundNavEntity>()
                                                    .eq("fund_code", code)
                                                    .eq("nav_date", navDate)
                                                    .last("LIMIT 1"));
                                    if (existing != null && (existing.getUnitNav() == null || existing.getUnitNav().compareTo(BigDecimal.ZERO) == 0)) {
                                        existing.setUnitNav(nav);
                                        fundNavMapper.updateById(existing);
                                        updated++;
                                    }
                                } catch (Exception ignored) {}
                            }
                        }

                        // 2. 获取缺失的历史NAV数据（30天前、365天前）
                        LocalDate today = LocalDate.now();
                        List<LocalDate> targetDates = new java.util.ArrayList<>();
                        targetDates.add(today.minusDays(30));
                        targetDates.add(today.minusDays(365));
                        int historicalUpdated = dataSchedulerService.fetchHistoricalNavForPeriodReturns(finalMissingCodes, targetDates);

                        if (updated > 0 || historicalUpdated > 0) {
                            log.info("异步更新了 {} 只基金的最新NAV和 {} 只基金的历史NAV", updated, historicalUpdated);
                        }
                    } catch (Exception e) {
                        log.debug("异步获取历史NAV失败: {}", e.getMessage());
                    }
                });
            }
        } catch (Exception e) {
            log.warn("批量查询期间收益失败，回退到逐个查询: {}", e.getMessage());
            // 回退到逐个查询
            LocalDate today = LocalDate.now();
            for (String fundCode : fundCodes) {
                try {
                    FundNavEntity latestNav = fundNavMapper.selectOne(
                            new QueryWrapper<FundNavEntity>()
                                    .eq("fund_code", fundCode)
                                    .isNotNull("unit_nav")
                                    .orderByDesc("nav_date")
                                    .last("LIMIT 1"));
                    if (latestNav == null || latestNav.getUnitNav() == null) continue;
                    BigDecimal currentNav = latestNav.getUnitNav();
                    if (currentNav.compareTo(BigDecimal.ZERO) <= 0) continue;
                    BigDecimal return1m = calculatePeriodReturn(fundCode, currentNav, today, 30);
                    if (return1m != null) return1mMap.put(fundCode, return1m);
                    BigDecimal return1y = calculatePeriodReturn(fundCode, currentNav, today, 365);
                    if (return1y != null) return1yMap.put(fundCode, return1y);
                } catch (Exception ex) {
                    log.debug("计算基金{}期间收益失败: {}", fundCode, ex.getMessage());
                }
            }
        }
    }

    /**
     * 计算指定时间段的收益
     * 如果没有目标日期的数据，会尝试使用更早的数据
     *
     * @param fundCode 基金代码
     * @param currentNav 当前净值
     * @param today 今天日期
     * @param targetDays 目标天数（30=近1月，365=近1年）
     * @return 收益率，如果没有足够数据返回null
     */
    private BigDecimal calculatePeriodReturn(String fundCode, BigDecimal currentNav, LocalDate today, int targetDays) {
        LocalDate targetDate = today.minusDays(targetDays);

        // 先尝试获取目标日期附近的数据
        FundNavEntity nav = fundNavMapper.selectOne(
                new QueryWrapper<FundNavEntity>()
                        .eq("fund_code", fundCode)
                        .isNotNull("unit_nav")
                        .le("nav_date", targetDate)
                        .orderByDesc("nav_date")
                        .last("LIMIT 1"));

        // 如果没有找到目标日期的数据，尝试获取更早的数据
        if (nav == null || nav.getUnitNav() == null || nav.getUnitNav().compareTo(BigDecimal.ZERO) <= 0) {
            // 对于近1月，尝试25天、20天、15天、7天
            if (targetDays == 30) {
                for (int days : new int[]{25, 20, 15, 7}) {
                    nav = fundNavMapper.selectOne(
                            new QueryWrapper<FundNavEntity>()
                                    .eq("fund_code", fundCode)
                                    .isNotNull("unit_nav")
                                    .le("nav_date", today.minusDays(days))
                                    .orderByDesc("nav_date")
                                    .last("LIMIT 1"));
                    if (nav != null && nav.getUnitNav() != null && nav.getUnitNav().compareTo(BigDecimal.ZERO) > 0) {
                        break;
                    }
                }
            }
            // 对于近1年，尝试6个月、3个月、1个月、15天
            else if (targetDays == 365) {
                for (int days : new int[]{180, 90, 30, 15}) {
                    nav = fundNavMapper.selectOne(
                            new QueryWrapper<FundNavEntity>()
                                    .eq("fund_code", fundCode)
                                    .isNotNull("unit_nav")
                                    .le("nav_date", today.minusDays(days))
                                    .orderByDesc("nav_date")
                                    .last("LIMIT 1"));
                    if (nav != null && nav.getUnitNav() != null && nav.getUnitNav().compareTo(BigDecimal.ZERO) > 0) {
                        break;
                    }
                }
            }
        }

        // 如果还是没有数据，使用基金最早可用数据
        if (nav == null || nav.getUnitNav() == null || nav.getUnitNav().compareTo(BigDecimal.ZERO) <= 0) {
            nav = fundNavMapper.selectOne(
                    new QueryWrapper<FundNavEntity>()
                            .eq("fund_code", fundCode)
                            .isNotNull("unit_nav")
                            .orderByAsc("nav_date")
                            .last("LIMIT 1"));
        }

        if (nav == null || nav.getUnitNav() == null || nav.getUnitNav().compareTo(BigDecimal.ZERO) <= 0) {
            return null;
        }

        return currentNav.subtract(nav.getUnitNav())
                .divide(nav.getUnitNav(), 4, java.math.RoundingMode.HALF_UP)
                .multiply(new BigDecimal("100"));
    }

    /**
     * Batch calculate estimates from stock holdings.
     * Fetches all holdings for the given funds, gets stock quotes in batch,
     * then calculates weighted return for each fund.
     */
    private void calculateEstimatesFromHoldings(List<String> fundCodes,
                                                 Map<String, BigDecimal> dailyReturnMap,
                                                 Map<String, Boolean> isEstimateMap,
                                                 Map<String, LocalDate> dataDateMap) {
        // 1. Batch fetch all holdings for these funds
        QueryWrapper<FundHoldingEntity> holdingWrapper = new QueryWrapper<>();
        holdingWrapper.in("fund_code", fundCodes)
                .orderByDesc("report_date")
                .orderByDesc("holding_ratio");
        List<FundHoldingEntity> allHoldings = fundHoldingMapper.selectList(holdingWrapper);

        // Group by fund code, keep only latest report date per fund
        Map<String, List<FundHoldingEntity>> holdingsByFund = new HashMap<>();
        Map<String, LocalDate> latestReportDate = new HashMap<>();
        for (FundHoldingEntity h : allHoldings) {
            LocalDate rd = h.getReportDate();
            LocalDate existing = latestReportDate.get(h.getFundCode());
            if (existing != null && rd != null && rd.isBefore(existing)) continue;
            if (rd != null) latestReportDate.put(h.getFundCode(), rd);
        }
        for (FundHoldingEntity h : allHoldings) {
            LocalDate latest = latestReportDate.get(h.getFundCode());
            if (latest != null && latest.equals(h.getReportDate())) {
                List<FundHoldingEntity> list = holdingsByFund.computeIfAbsent(h.getFundCode(), k -> new ArrayList<>());
                if (list.size() < 10) { // Only keep top 10 holdings per fund
                    list.add(h);
                }
            }
        }

        // 2. Collect all unique stock codes
        Set<String> allStockCodes = new LinkedHashSet<>();
        for (List<FundHoldingEntity> holdings : holdingsByFund.values()) {
            for (FundHoldingEntity h : holdings) {
                if (h.getStockCode() != null && !h.getStockCode().isEmpty()) {
                    allStockCodes.add(h.getStockCode());
                }
            }
        }

        if (allStockCodes.isEmpty()) return;

        // 3. Batch fetch stock quotes
        FundDataSourcePort ds = dataSources.stream()
                .filter(FundDataSourcePort::isAvailable)
                .min((a, b) -> a.priority() - b.priority())
                .orElse(null);
        if (ds == null) return;

        Map<String, Map<String, String>> quotes = ds.fetchStockQuotes(new ArrayList<>(allStockCodes));

        // 4. Calculate weighted return for each fund
        for (Map.Entry<String, List<FundHoldingEntity>> entry : holdingsByFund.entrySet()) {
            String fundCode = entry.getKey();
            if (dailyReturnMap.containsKey(fundCode)) continue;

            List<FundHoldingEntity> holdings = entry.getValue();
            BigDecimal weightedReturn = BigDecimal.ZERO;

            for (FundHoldingEntity h : holdings) {
                Map<String, String> quote = quotes.get(h.getStockCode());
                if (quote == null) continue;

                String changePctStr = quote.get("changePct");
                if (changePctStr == null || changePctStr.equals("-")) continue;

                try {
                    BigDecimal changePct = new BigDecimal(changePctStr.replace("%", "").trim());
                    BigDecimal ratio = h.getHoldingRatio() != null ? h.getHoldingRatio() : BigDecimal.ZERO;
                    weightedReturn = weightedReturn.add(ratio.multiply(changePct));
                } catch (NumberFormatException ignored) {}
            }

            // Divide by 100 (full fund weight)
            BigDecimal estimate = weightedReturn.divide(new BigDecimal("100"), 4, java.math.RoundingMode.HALF_UP);
            dailyReturnMap.put(fundCode, estimate);
            isEstimateMap.put(fundCode, true);
            if (dataDateMap != null) dataDateMap.put(fundCode, LocalDate.now());
        }

        log.info("Calculated holdings-based estimates for {} funds ({} stocks quoted)",
                holdingsByFund.size(), quotes.size());
    }

    /**
     * 根据基金代码获取基金信息DTO
     *
     * @param fundCode 基金代码（6位数字）
     * @return 基金信息DTO
     * @throws ResourceNotFoundException 当基金代码不存在时抛出
     */
    public FundInfoDto getFundByCode(String fundCode) {
        FundInfoEntity entity = getFundEntityByCode(fundCode);
        return toDto(converter.toDomain(entity));
    }

    /**
     * 根据基金代码获取基金领域对象
     * <p>
     * 返回不可变的领域 record 对象，供分析引擎等内部模块使用。
     *
     * @param fundCode 基金代码（6位数字）
     * @return 基金领域对象（FundInfo record）
     * @throws ResourceNotFoundException 当基金代码不存在时抛出
     */
    public FundInfo getFundDomainByCode(String fundCode) {
        FundInfoEntity entity = getFundEntityByCode(fundCode);
        return converter.toDomain(entity);
    }

    /**
     * 分页查询基金净值历史数据
     * <p>
     * 支持按日期范围筛选，结果按净值日期降序排列（最新在前）。
     *
     * @param fundCode  基金代码
     * @param page      页码（从1开始）
     * @param size      每页数量
     * @param startDate 起始日期（包含），null表示不限制
     * @param endDate   结束日期（包含），null表示不限制
     * @return 净值历史分页结果
     */
    public PageResult<FundNavDto> getNavHistory(String fundCode, int page, int size,
                                                 LocalDate startDate, LocalDate endDate) {
        Page<FundNavEntity> pageParam = new Page<>(page, size);
        QueryWrapper<FundNavEntity> wrapper = new QueryWrapper<>();
        wrapper.eq("fund_code", fundCode);
        if (startDate != null) {
            wrapper.ge("nav_date", startDate);
        }
        if (endDate != null) {
            wrapper.le("nav_date", endDate);
        }
        wrapper.orderByDesc("nav_date");

        Page<FundNavEntity> result = fundNavMapper.selectPage(pageParam, wrapper);
        List<FundNavDto> dtos = result.getRecords().stream()
                .map(e -> toNavDto(converter.toDomain(e)))
                .toList();

        return PageResult.<FundNavDto>builder()
                .records(dtos)
                .total(result.getTotal())
                .page(page)
                .size(size)
                .pages((int) result.getPages())
                .build();
    }

    /**
     * 获取基金最新一条净值数据
     *
     * @param fundCode 基金代码
     * @return 最新净值DTO，如果该基金无净值数据则返回null
     */
    public FundNavDto getLatestNav(String fundCode) {
        QueryWrapper<FundNavEntity> wrapper = new QueryWrapper<>();
        wrapper.eq("fund_code", fundCode)
                .isNotNull("unit_nav")
                .orderByDesc("nav_date")
                .last("LIMIT 1");
        FundNavEntity entity = fundNavMapper.selectOne(wrapper);
        if (entity == null) {
            log.debug("getLatestNav: 未找到基金 {} 的净值数据", fundCode);
            return null;
        }
        log.debug("getLatestNav: fundCode={}, navDate={}, unitNav={}, isEstimate={}",
                fundCode, entity.getNavDate(), entity.getUnitNav(), entity.getIsEstimate());
        return toNavDto(converter.toDomain(entity));
    }

    /**
     * 批量获取基金最新净值
     *
     * @param fundCodes 基金代码列表
     * @return 最新净值DTO列表
     */
    public List<FundNavDto> getLatestNavs(List<String> fundCodes) {
        if (fundCodes == null || fundCodes.isEmpty()) {
            return Collections.emptyList();
        }

        // 获取每只基金的最新净值（按日期降序，Java 端去重取每只基金第一条）
        List<FundNavEntity> allNavs = fundNavMapper.selectList(
                new QueryWrapper<FundNavEntity>()
                        .in("fund_code", fundCodes)
                        .isNotNull("unit_nav")
                        .orderByDesc("nav_date"));
        Set<String> seen = new java.util.HashSet<>();
        List<FundNavEntity> entities = new ArrayList<>();
        for (FundNavEntity e : allNavs) {
            if (seen.add(e.getFundCode())) {
                entities.add(e);
            }
        }

        return entities.stream()
                .map(e -> toNavDto(converter.toDomain(e)))
                .toList();
    }

    /**
     * 批量获取每只基金在指定日期之前的最新净值
     *
     * @param fundCodes 基金代码列表
     * @param targetDate 目标日期（获取该日期及之前最近的净值）
     * @return fundCode -> FundNavDto 映射
     */
    public Map<String, FundNavDto> getNavBeforeDate(List<String> fundCodes, LocalDate targetDate) {
        if (fundCodes == null || fundCodes.isEmpty()) {
            return Collections.emptyMap();
        }
        // 获取每只基金在 targetDate 及之前的最新净值（按日期降序，Java 端去重取每只基金第一条）
        List<FundNavEntity> allNavs = fundNavMapper.selectList(
                new QueryWrapper<FundNavEntity>()
                        .in("fund_code", fundCodes)
                        .isNotNull("unit_nav")
                        .le("nav_date", targetDate)
                        .orderByDesc("nav_date"));
        Set<String> seen = new java.util.HashSet<>();
        List<FundNavEntity> entities = new ArrayList<>();
        for (FundNavEntity e : allNavs) {
            if (seen.add(e.getFundCode())) {
                entities.add(e);
            }
        }

        Map<String, FundNavDto> result = new java.util.HashMap<>();
        for (FundNavEntity e : entities) {
            result.put(e.getFundCode(), toNavDto(converter.toDomain(e)));
        }
        return result;
    }

    /**
     * 获取基金净值序列（领域对象列表）
     * <p>
     * 返回指定日期之后的所有净值数据，按日期升序排列。
     * 供分析引擎（AnalysisEngine）计算收益和风险指标使用。
     *
     * @param fundCode  基金代码
     * @param startDate 起始日期（包含），null表示不限制起始日期
     * @return 净值领域对象列表（FundNav record），按日期升序
     */
    public List<FundNav> getNavList(String fundCode, LocalDate startDate) {
        QueryWrapper<FundNavEntity> wrapper = new QueryWrapper<>();
        wrapper.eq("fund_code", fundCode);
        if (startDate != null) {
            wrapper.ge("nav_date", startDate);
        }
        wrapper.orderByAsc("nav_date");
        return fundNavMapper.selectList(wrapper).stream()
                .map(converter::toDomain)
                .toList();
    }

    /**
     * 轻量统计基金净值记录数量（用于判断数据充足性，避免全量加载净值列表）
     *
     * @param fundCode 基金代码
     * @return 净值记录总数；null 表示查询异常
     */
    public Long countNav(String fundCode) {
        try {
            return fundNavMapper.selectCount(
                    new QueryWrapper<FundNavEntity>().eq("fund_code", fundCode));
        } catch (Exception e) {
            log.warn("统计净值数量失败 {}: {}", fundCode, e.getMessage());
            return null;
        }
    }

    /**
     * 判断美股是否开盘（用于QDII基金数据显示策略）
     *
     * <p>美股交易时间：美国东部时间 9:30-16:00（周一至周五）</p>
     * <p>对应北京时间：21:30-04:00（夏令时）/ 22:30-05:00（冬令时）</p>
     * <p>周末及美国法定节假日不开盘</p>
     *
     * <p>用途：美股开盘期间，自选/排行榜显示今日估值（实时跟踪美股涨跌）；</p>
     * <p>美股收盘期间，显示基金公司公布的最近实际涨幅。</p>
     *
     * @return true 表示美股开盘中（盘前/盘中/盘后任意时段）
     */
    private boolean isUsMarketOpen() {
        return tradingDayUtil.isUsMarketActive();
    }

    /**
     * 获取新发基金列表（按成立日期倒序）
     */
    public PageResult<FundInfoDto> listNewFunds(int days, int page, int size) {
        Page<FundInfoEntity> pageParam = new Page<>(page, size);
        QueryWrapper<FundInfoEntity> wrapper = new QueryWrapper<>();
        wrapper.ge("setup_date", LocalDate.now().minusDays(days))
               .isNotNull("setup_date")
               .orderByDesc("setup_date");

        Page<FundInfoEntity> result = fundInfoMapper.selectPage(pageParam, wrapper);

        List<FundInfoDto> dtos = result.getRecords().stream()
                .map(e -> toDto(converter.toDomain(e)))
                .toList();

        return PageResult.<FundInfoDto>builder()
                .records(dtos)
                .total(result.getTotal())
                .page(page)
                .size(size)
                .pages((int) result.getPages())
                .build();
    }

    /**
     * 获取东方财富热门基金
     */
    public List<FundInfoDto> listHotFunds(int limit) {
        FundDataSourcePort ds = dataSources.stream()
                .filter(FundDataSourcePort::isAvailable)
                .min((a, b) -> a.priority() - b.priority())
                .orElse(null);
        if (ds == null) return List.of();

        List<Map<String, String>> hotFunds = ds.fetchHotFunds(limit);
        List<FundInfoDto> result = new ArrayList<>();
        List<String> fundCodes = new ArrayList<>();

        for (Map<String, String> fund : hotFunds) {
            String fundCode = fund.get("fundCode");
            if (fundCode == null || fundCode.isEmpty()) continue;

            // Ensure fund_info exists in database
            FundInfoEntity entity = fundInfoMapper.selectOne(
                    new QueryWrapper<FundInfoEntity>().eq("fund_code", fundCode));
            if (entity == null) {
                entity = new FundInfoEntity();
                entity.setFundCode(fundCode);
                entity.setFundName(fund.getOrDefault("fundName", ""));
                try {
                    entity.setFundType(Integer.parseInt(fund.getOrDefault("fundType", "0")));
                } catch (NumberFormatException e) {
                    entity.setFundType(0);
                }
                entity.setStatus(1);
                fundInfoMapper.insert(entity);
            }

            FundInfoDto dto = toDto(converter.toDomain(entity));
            // Parse daily return
            String dailyReturnStr = fund.get("dailyReturn");
            if (dailyReturnStr != null && !dailyReturnStr.isBlank() && !dailyReturnStr.equals("---")) {
                try {
                    dto.setDailyReturn(new java.math.BigDecimal(dailyReturnStr.replace("%", "").trim()));
                } catch (NumberFormatException ignored) {}
            }
            result.add(dto);
            fundCodes.add(fundCode);
        }

        // 查询今天的数据状态，用本地数据库的涨幅覆盖东方财富排行榜的数据
        LocalDate today = LocalDate.now();
        boolean isTradingDay = tradingDayUtil.isTradingDay(today);
        LocalDate dataDate = isTradingDay ? today : tradingDayUtil.getPreviousTradingDay(today);

        if (!fundCodes.isEmpty()) {
            // 查询今天有实际涨幅（is_estimate=0）的基金
            QueryWrapper<FundNavEntity> actualWrapper = new QueryWrapper<>();
            actualWrapper.in("fund_code", fundCodes)
                    .eq("nav_date", dataDate)
                    .eq("is_estimate", 0)
                    .isNotNull("daily_return");
            List<FundNavEntity> actualList = fundNavMapper.selectList(actualWrapper);
            Map<String, BigDecimal> actualReturns = new HashMap<>();
            for (FundNavEntity nav : actualList) {
                actualReturns.put(nav.getFundCode(), nav.getDailyReturn());
            }

            // 查询今天的估值数据（is_estimate=1）
            QueryWrapper<FundNavEntity> estWrapper = new QueryWrapper<>();
            estWrapper.in("fund_code", fundCodes)
                    .eq("nav_date", dataDate)
                    .eq("is_estimate", 1)
                    .isNotNull("daily_return");
            List<FundNavEntity> estList = fundNavMapper.selectList(estWrapper);
            Map<String, BigDecimal> estimateReturns = new HashMap<>();
            for (FundNavEntity nav : estList) {
                estimateReturns.put(nav.getFundCode(), nav.getDailyReturn());
            }

            // 用本地数据库数据覆盖：优先实际涨幅，其次估值，最后保留东方财富原始数据
            for (FundInfoDto dto : result) {
                String code = dto.getFundCode();
                dto.setDataDate(dataDate);
                if (actualReturns.containsKey(code)) {
                    dto.setDailyReturn(actualReturns.get(code));
                    dto.setIsEstimate(false);
                } else if (estimateReturns.containsKey(code)) {
                    dto.setDailyReturn(estimateReturns.get(code));
                    dto.setIsEstimate(true);
                } else {
                    // 本地无数据，保留东方财富排行榜的数据，标记为估值
                    dto.setIsEstimate(true);
                }
            }

            // 对于美股/欧洲基金（时差），用最近3天的实际涨幅覆盖
            // 优先使用 market_region 字段判断
            List<String> stillEstimate = result.stream()
                    .filter(dto -> Boolean.TRUE.equals(dto.getIsEstimate()))
                    .map(FundInfoDto::getFundCode)
                    .toList();
            if (!stillEstimate.isEmpty()) {
                QueryWrapper<FundInfoEntity> lagWrapper = new QueryWrapper<>();
                lagWrapper.in("fund_code", stillEstimate)
                        .and(w -> w
                                .eq("market_region", "US")
                                .or().eq("market_region", "EU")
                                .or().like("fund_name", "QDII")
                                .or().like("fund_name", "美元")
                        )
                        .select("fund_code");
                Set<String> lagCodes = fundInfoMapper.selectList(lagWrapper).stream()
                        .map(FundInfoEntity::getFundCode)
                        .collect(Collectors.toSet());

                for (String code : lagCodes) {
                    FundNavEntity recentActual = fundNavMapper.selectOne(
                            new QueryWrapper<FundNavEntity>()
                                    .eq("fund_code", code)
                                    .eq("is_estimate", 0)
                                    .isNotNull("daily_return")
                                    .ge("nav_date", today.minusDays(3))
                                    .orderByDesc("nav_date")
                                    .last("LIMIT 1"));
                    if (recentActual != null && recentActual.getDailyReturn() != null) {
                        for (FundInfoDto dto : result) {
                            if (code.equals(dto.getFundCode())) {
                                dto.setDailyReturn(recentActual.getDailyReturn());
                                dto.setIsEstimate(false);
                                dto.setDataDate(recentActual.getNavDate());
                                break;
                            }
                        }
                    }
                }
            }
        }

        return result;
    }

    /**
     * 基金搜索（按关键词模糊查询）
     * <p>
     * 委托给 listFunds 方法，不指定基金类型，按基金名称和代码模糊匹配。
     *
     * @param keyword 搜索关键词
     * @param page    页码
     * @param size    每页数量
     * @return 搜索结果分页
     */
    public PageResult<FundInfoDto> searchFunds(String keyword, int page, int size) {
        return listFunds(page, size, null, keyword);
    }

    /**
     * 获取热门基金（按搜索次数降序），用于搜索建议
     */
    public List<FundInfoDto> getPopularFunds(int limit) {
        QueryWrapper<FundInfoEntity> wrapper = new QueryWrapper<>();
        wrapper.gt("search_count", 0)
               .orderByDesc("search_count")
               .last("LIMIT " + limit);
        List<FundInfoEntity> entities = fundInfoMapper.selectList(wrapper);
        return entities.stream()
                .map(e -> toDto(converter.toDomain(e)))
                .toList();
    }

    /**
     * 从东方财富获取热门基金，用于搜索建议（无输入时展示）
     */
    /** 热门基金缓存（避免频繁调用东方财富API） */
    private static record HotFundsCacheEntry(List<FundInfoDto> data, long time) {}
    private volatile HotFundsCacheEntry hotFundsCacheEntry = null;
    private static final long HOT_FUNDS_CACHE_TTL = 5 * 60 * 1000; // 5分钟缓存

    public List<FundInfoDto> getHotFundsFromApi(int limit) {
        // 检查缓存
        HotFundsCacheEntry entry = hotFundsCacheEntry;
        if (entry != null && System.currentTimeMillis() - entry.time() < HOT_FUNDS_CACHE_TTL) {
            return entry.data().stream().limit(limit).toList();
        }

        try {
            List<? extends FundDataSourcePort> availableSources = dataSources.stream()
                    .filter(FundDataSourcePort::isAvailable)
                    .sorted((a, b) -> a.priority() - b.priority())
                    .toList();
            for (FundDataSourcePort ds : availableSources) {
                try {
                    var hotFunds = ds.fetchHotFunds(limit);
                    if (hotFunds != null && !hotFunds.isEmpty()) {
                        // 批量查询基金类型
                        List<String> fundCodes = hotFunds.stream()
                                .map(f -> f.getOrDefault("fundCode", ""))
                                .filter(c -> !c.isEmpty())
                                .toList();
                        Map<String, Integer> fundTypeMap = new HashMap<>();
                        if (!fundCodes.isEmpty()) {
                            QueryWrapper<FundInfoEntity> wrapper = new QueryWrapper<>();
                            wrapper.in("fund_code", fundCodes).select("fund_code", "fund_type");
                            fundInfoMapper.selectList(wrapper)
                                    .forEach(e -> fundTypeMap.put(e.getFundCode(), e.getFundType()));
                        }

                        List<FundInfoDto> result = hotFunds.stream().map(fund -> {
                            String fundCode = fund.getOrDefault("fundCode", "");
                            Integer fundType = fundTypeMap.get(fundCode);
                            String fundTypeName = getFundTypeName(fundType);
                            return FundInfoDto.builder()
                                    .fundCode(fundCode)
                                    .fundName(fund.getOrDefault("fundName", ""))
                                    .fundType(fundType)
                                    .fundTypeName(fundTypeName)
                                    .build();
                        }).toList();
                        // 更新缓存（原子更新，避免竞态条件）
                        hotFundsCacheEntry = new HotFundsCacheEntry(result, System.currentTimeMillis());
                        return result;
                    }
                } catch (Exception ignored) {}
            }
        } catch (Exception e) {
            log.warn("获取热门基金失败: {}", e.getMessage());
        }
        return List.of();
    }

    /**
     * 异步递增基金的搜索计数
     */
    private void incrementSearchCount(String keyword) {
        // 异步执行，不阻塞搜索响应
        CompletableFuture.runAsync(() -> {
            try {
                // 精确匹配基金代码或模糊匹配基金名称，递增 search_count
                QueryWrapper<FundInfoEntity> wrapper = new QueryWrapper<>();
                wrapper.and(w -> w
                        .eq("fund_code", keyword)
                        .or()
                        .like("fund_name", keyword)
                );
                List<FundInfoEntity> matched = fundInfoMapper.selectList(wrapper);
                for (FundInfoEntity fund : matched) {
                    UpdateWrapper<FundInfoEntity> updateWrapper = new UpdateWrapper<>();
                    updateWrapper.eq("fund_code", fund.getFundCode())
                            .setSql("search_count = search_count + 1");
                    fundInfoMapper.update(null, updateWrapper);
                }
            } catch (Exception e) {
                log.debug("递增搜索计数失败: {}", e.getMessage());
            }
        });
    }

    /**
     * Get holdings for a fund
     */
    public List<Map<String, Object>> getHoldings(String fundCode) {
        QueryWrapper<FundHoldingEntity> wrapper = new QueryWrapper<>();
        wrapper.eq("fund_code", fundCode)
                .orderByDesc("report_date")
                .orderByDesc("holding_ratio")
                .last("LIMIT 10");
        List<FundHoldingEntity> holdings = fundHoldingMapper.selectList(wrapper);

        return holdings.stream()
                .map(h -> {
                    Map<String, Object> map = new java.util.LinkedHashMap<>();
                    map.put("stockCode", h.getStockCode());
                    map.put("stockName", h.getStockName());
                    map.put("stockMarket", h.getStockMarket());
                    map.put("holdingRatio", h.getHoldingRatio());
                    map.put("reportDate", h.getReportDate());
                    return map;
                })
                .toList();
    }

    /**
     * Get holdings for a fund with real-time stock quotes
     */
    public List<Map<String, Object>> getHoldingsWithQuotes(String fundCode) {
        List<Map<String, Object>> holdings = getHoldings(fundCode);
        if (holdings.isEmpty()) return holdings;

        // Collect stock codes
        List<String> stockCodes = holdings.stream()
                .map(h -> (String) h.get("stockCode"))
                .filter(java.util.Objects::nonNull)
                .toList();

        // Fetch quotes from data source
        FundDataSourcePort dataSource = dataSources.stream()
                .filter(FundDataSourcePort::isAvailable)
                .min((a, b) -> a.priority() - b.priority())
                .orElse(null);

        Map<String, Map<String, String>> quotes = Map.of();
        if (dataSource != null && !stockCodes.isEmpty()) {
            try {
                quotes = dataSource.fetchStockQuotes(stockCodes);
            } catch (Exception e) {
                log.warn("Failed to fetch stock quotes: {}", e.getMessage());
            }
        }

        // Merge quotes into holdings
        for (Map<String, Object> h : holdings) {
            String code = (String) h.get("stockCode");
            Map<String, String> quote = quotes.get(code);
            if (quote != null) {
                h.put("price", quote.get("price"));
                h.put("changePct", quote.get("changePct"));
                h.put("changeAmt", quote.get("changeAmt"));
            } else {
                h.put("price", "-");
                h.put("changePct", "-");
                h.put("changeAmt", "-");
            }
        }

        return holdings;
    }

    /**
     * Calculate estimated daily return based on stock holdings.
     * Uses real-time stock prices to estimate the fund's daily return.
     */
    public BigDecimal calculateEstimateFromHoldings(String fundCode) {
        try {
            List<Map<String, Object>> holdings = getHoldingsWithQuotes(fundCode);
            if (holdings.isEmpty()) {
                return null;
            }

            BigDecimal totalWeight = BigDecimal.ZERO;
            BigDecimal weightedReturn = BigDecimal.ZERO;

            for (Map<String, Object> h : holdings) {
                Object ratioObj = h.get("holdingRatio");
                Object changePctObj = h.get("changePct");

                if (ratioObj == null || changePctObj == null || "-".equals(changePctObj.toString())) {
                    continue;
                }

                try {
                    BigDecimal ratio = new BigDecimal(ratioObj.toString());
                    BigDecimal changePct = new BigDecimal(changePctObj.toString().replace("%", "").trim());

                    weightedReturn = weightedReturn.add(ratio.multiply(changePct));
                    totalWeight = totalWeight.add(ratio);
                } catch (NumberFormatException e) {
                    // Skip invalid values
                }
            }

            if (totalWeight.compareTo(BigDecimal.ZERO) > 0) {
                // Divide by 100 (full fund), not totalWeight — remaining portion may be cash or unlisted holdings
                return weightedReturn.divide(new BigDecimal("100"), 4, java.math.RoundingMode.HALF_UP);
            }
        } catch (Exception e) {
            log.warn("Failed to calculate estimate from holdings for {}: {}", fundCode, e.getMessage());
        }
        return null;
    }

    /**
     * 基于持仓计算盘前/集合竞价估值
     * <p>在美股盘前时段获取持仓美股的盘前价格，在A股集合竞价时段获取持仓A股的竞价价格，
     * 计算基金的盘前估值。数据源优先级：新浪财经 → 腾讯 → 东方财富。</p>
     *
     * @param fundCode 基金代码
     * @return 盘前估值结果，包含 estimateReturn, sessionType, source, holdings 等
     */
    public Map<String, Object> calculatePreMarketEstimateFromHoldings(String fundCode) {
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        try {
            // 1. 获取基金持仓
            List<Map<String, Object>> holdings = getHoldings(fundCode);
            if (holdings.isEmpty()) {
                result.put("estimateReturn", null);
                result.put("sessionType", "CLOSED");
                result.put("source", "none");
                result.put("holdings", List.of());
                return result;
            }

            // 2. 收集股票代码
            List<String> stockCodes = holdings.stream()
                    .map(h -> (String) h.get("stockCode"))
                    .filter(java.util.Objects::nonNull)
                    .toList();

            // 3. 获取盘前报价
            FundDataSourcePort dataSource = dataSources.stream()
                    .filter(FundDataSourcePort::isAvailable)
                    .min((a, b) -> a.priority() - b.priority())
                    .orElse(null);

            Map<String, StockPreMarketQuote> preMarketQuotes = Map.of();
            if (dataSource != null && !stockCodes.isEmpty()) {
                try {
                    preMarketQuotes = dataSource.fetchPreMarketStockQuotes(stockCodes);
                } catch (Exception e) {
                    log.warn("Failed to fetch pre-market stock quotes: {}", e.getMessage());
                }
            }

            // 4. 计算加权收益
            BigDecimal totalWeight = BigDecimal.ZERO;
            BigDecimal weightedReturn = BigDecimal.ZERO;
            String sessionType = "CLOSED";
            String source = "none";
            List<Map<String, Object>> holdingDetails = new ArrayList<>();

            for (Map<String, Object> h : holdings) {
                String code = (String) h.get("stockCode");
                Object ratioObj = h.get("holdingRatio");

                Map<String, Object> detail = new java.util.LinkedHashMap<>();
                detail.put("stockCode", code);
                detail.put("stockName", h.get("stockName"));
                detail.put("holdingRatio", ratioObj);

                StockPreMarketQuote quote = preMarketQuotes.get(code);
                if (quote != null && ratioObj != null) {
                    detail.put("price", quote.price());
                    detail.put("previousClose", quote.previousClose());
                    detail.put("changePct", quote.changePct());
                    detail.put("changeAmt", quote.changeAmt());
                    detail.put("sessionType", quote.sessionType());
                    detail.put("source", quote.source());

                    if (quote.changePct() != null) {
                        try {
                            BigDecimal ratio = new BigDecimal(ratioObj.toString());
                            weightedReturn = weightedReturn.add(ratio.multiply(quote.changePct()));
                            totalWeight = totalWeight.add(ratio);
                            // 优先使用盘前/盘后/盘中状态（混合持仓基金可能同时有美股和A股）
                            // 优先级：PRE_MARKET > AFTER_HOURS > REGULAR > TRADING > CLOSED
                            String quoteSession = quote.sessionType();
                            if ("PRE_MARKET".equals(quoteSession) || "AFTER_HOURS".equals(quoteSession)) {
                                sessionType = quoteSession;  // 盘前/盘后优先级最高
                            } else if ("REGULAR".equals(quoteSession) && !"PRE_MARKET".equals(sessionType) && !"AFTER_HOURS".equals(sessionType)) {
                                sessionType = quoteSession;
                            } else if ("TRADING".equals(quoteSession) && "CLOSED".equals(sessionType)) {
                                sessionType = quoteSession;
                            }
                            source = quote.source();
                        } catch (NumberFormatException e) {
                            // Skip invalid values
                        }
                    }
                } else {
                    detail.put("price", null);
                    detail.put("changePct", null);
                    detail.put("sessionType", "UNAVAILABLE");
                    detail.put("source", "none");
                }

                holdingDetails.add(detail);
            }

            // 5. 计算最终估值
            // 使用实际持仓权重之和作为除数（而非固定的100）
            // 这样即使只获取了部分持仓数据，估值也是准确的
            BigDecimal estimateReturn = null;
            if (totalWeight.compareTo(BigDecimal.ZERO) > 0) {
                estimateReturn = weightedReturn.divide(totalWeight, 4, java.math.RoundingMode.HALF_UP);
            }

            // 6. 生成中文会话标签
            String sessionLabel;
            switch (sessionType) {
                case "PRE_MARKET" -> sessionLabel = "盘前";
                case "REGULAR" -> sessionLabel = "盘中";
                case "AFTER_HOURS" -> sessionLabel = "盘后";
                case "AUCTION" -> sessionLabel = "集合竞价";
                case "TRADING" -> sessionLabel = "盘中";
                default -> sessionLabel = "休市";
            }

            result.put("estimateReturn", estimateReturn);
            result.put("sessionType", sessionType);
            result.put("sessionLabel", sessionLabel);
            result.put("source", source);
            result.put("holdings", holdingDetails);
            result.put("updateTime", java.time.LocalDateTime.now().toString());

            log.info("Calculated pre-market estimate for {}: {} (session={}, source={})",
                    fundCode, estimateReturn, sessionType, source);

        } catch (Exception e) {
            log.warn("Failed to calculate pre-market estimate from holdings for {}: {}", fundCode, e.getMessage());
            result.put("estimateReturn", null);
            result.put("sessionType", "ERROR");
            result.put("source", "none");
            result.put("holdings", List.of());
        }
        return result;
    }

    /**
     * 获取基金最近7个交易日的净值数据，用于绘制迷你走势图
     *
     * @param fundCode 基金代码
     * @return 净值数据列表，每项包含 navDate 和 unitNav
     */
    public List<Map<String, Object>> getSparklineData(String fundCode) {
        List<FundNavEntity> navList = fundNavMapper.selectList(
                new QueryWrapper<FundNavEntity>()
                        .eq("fund_code", fundCode)
                        .eq("is_estimate", 0)
                        .isNotNull("unit_nav")
                        .isNotNull("nav_date")
                        .orderByDesc("nav_date")
                        .last("LIMIT 7"));

        List<Map<String, Object>> result = new ArrayList<>();
        // 反转为时间正序
        for (int i = navList.size() - 1; i >= 0; i--) {
            FundNavEntity nav = navList.get(i);
            Map<String, Object> item = new java.util.HashMap<>();
            item.put("navDate", nav.getNavDate().toString());
            item.put("unitNav", nav.getUnitNav() != null ? nav.getUnitNav().toPlainString() : "0");
            result.add(item);
        }
        return result;
    }

    /**
     * 计算当前净值在历史净值中的百分位
     *
     * @param fundCode 基金代码
     * @param days 统计天数（默认1095天=3年）
     * @return 包含百分位、当前净值、历史最高、历史最低等信息
     */
    public Map<String, Object> getPercentile(String fundCode, int days) {
        List<FundNavEntity> navList = fundNavMapper.selectList(
                new QueryWrapper<FundNavEntity>()
                        .eq("fund_code", fundCode)
                        .eq("is_estimate", 0)
                        .isNotNull("unit_nav")
                        .ge("nav_date", LocalDate.now().minusDays(days))
                        .orderByAsc("nav_date"));

        Map<String, Object> result = new java.util.HashMap<>();
        if (navList.isEmpty()) {
            result.put("percentile", 0);
            result.put("currentNav", 0);
            result.put("minNav", 0);
            result.put("maxNav", 0);
            result.put("avgNav", 0);
            result.put("days", days);
            return result;
        }

        // 防御性空值检查：理论上 isNotNull 过滤后不会为 null，但数据不一致时仍需保护
        BigDecimal currentNavRaw = navList.get(navList.size() - 1).getUnitNav();
        final BigDecimal currentNav = currentNavRaw != null ? currentNavRaw : BigDecimal.ZERO;
        BigDecimal minNav = navList.stream()
                .map(FundNavEntity::getUnitNav)
                .filter(n -> n != null)
                .min(BigDecimal::compareTo)
                .orElse(BigDecimal.ZERO);
        BigDecimal maxNav = navList.stream()
                .map(FundNavEntity::getUnitNav)
                .filter(n -> n != null)
                .max(BigDecimal::compareTo)
                .orElse(BigDecimal.ZERO);
        List<BigDecimal> nonNullNavs = navList.stream()
                .map(FundNavEntity::getUnitNav)
                .filter(n -> n != null)
                .toList();
        BigDecimal avgNav = nonNullNavs.stream()
                .reduce(BigDecimal::add)
                .orElse(BigDecimal.ZERO)
                .divide(new BigDecimal(Math.max(nonNullNavs.size(), 1)), 4, java.math.RoundingMode.HALF_UP);

        // 计算百分位：低于当前净值的天数占比
        long belowCount = navList.stream()
                .map(FundNavEntity::getUnitNav)
                .filter(n -> n != null && n.compareTo(currentNav) < 0)
                .count();
        int percentile = (int) (belowCount * 100 / navList.size());

        result.put("percentile", percentile);
        result.put("currentNav", currentNav.toPlainString());
        result.put("minNav", minNav.toPlainString());
        result.put("maxNav", maxNav.toPlainString());
        result.put("avgNav", avgNav.toPlainString());
        result.put("days", days);
        result.put("totalDays", navList.size());
        return result;
    }

    /**
     * 推荐同类型、相近规模的基金
     *
     * @param fundCode 基金代码
     * @param limit 返回数量
     * @return 相似基金列表
     */
    public List<Map<String, Object>> getSimilarFunds(String fundCode, int limit) {
        FundInfoEntity fund = fundInfoMapper.selectOne(
                new QueryWrapper<FundInfoEntity>().eq("fund_code", fundCode));
        if (fund == null) return Collections.emptyList();

        // 查找同类型基金
        QueryWrapper<FundInfoEntity> wrapper = new QueryWrapper<>();
        wrapper.eq("fund_type", fund.getFundType())
                .ne("fund_code", fundCode)
                .eq("status", 1)
                .last("LIMIT " + limit);

        List<FundInfoEntity> similarFunds = fundInfoMapper.selectList(wrapper);

        List<Map<String, Object>> result = new ArrayList<>();
        for (FundInfoEntity f : similarFunds) {
            Map<String, Object> item = new java.util.HashMap<>();
            item.put("fundCode", f.getFundCode());
            item.put("fundName", f.getFundName());
            item.put("fundType", f.getFundType());
            item.put("netAsset", f.getNetAsset() != null ? f.getNetAsset().toPlainString() : "0");

            // 获取最新涨幅
            FundNavEntity latestNav = fundNavMapper.selectOne(
                    new QueryWrapper<FundNavEntity>()
                            .eq("fund_code", f.getFundCode())
                            .eq("is_estimate", 0)
                            .orderByDesc("nav_date")
                            .last("LIMIT 1"));
            if (latestNav != null && latestNav.getDailyReturn() != null) {
                item.put("dailyReturn", latestNav.getDailyReturn().toPlainString());
            }

            result.add(item);
        }
        return result;
    }

    /**
     * 获取基金历史回撤数据
     *
     * @param fundCode 基金代码
     * @param days 统计天数
     * @return 回撤数据列表，每项包含日期和回撤幅度
     */
    public List<Map<String, Object>> getDrawdownData(String fundCode, int days) {
        List<FundNavEntity> navList = fundNavMapper.selectList(
                new QueryWrapper<FundNavEntity>()
                        .eq("fund_code", fundCode)
                        .eq("is_estimate", 0)
                        .isNotNull("unit_nav")
                        .ge("nav_date", LocalDate.now().minusDays(days))
                        .orderByAsc("nav_date"));

        List<Map<String, Object>> result = new ArrayList<>();
        if (navList.isEmpty()) return result;

        BigDecimal peak = navList.get(0).getUnitNav();
        for (FundNavEntity nav : navList) {
            BigDecimal currentNav = nav.getUnitNav();
            if (currentNav == null) continue;

            if (currentNav.compareTo(peak) > 0) {
                peak = currentNav;
            }

            if (peak.compareTo(BigDecimal.ZERO) <= 0) continue;

            BigDecimal drawdown = peak.subtract(currentNav)
                    .divide(peak, 4, java.math.RoundingMode.HALF_UP)
                    .multiply(new BigDecimal("100"));

            Map<String, Object> item = new java.util.HashMap<>();
            item.put("navDate", nav.getNavDate().toString());
            item.put("drawdown", drawdown.negate().toPlainString()); // 负数表示回撤
            item.put("unitNav", currentNav.toPlainString());
            result.add(item);
        }
        return result;
    }

    /**
     * Get daily return for a fund.
     * 1. 非交易日：显示上一个交易日的实际涨幅，标明日期
     * 2. 交易日19:00后：优先显示实际涨幅，没有则回退到估值
     * 3. 交易日19:00前：显示估值数据（从持仓计算或数据库估值）
     */
    public Map<String, String> getRealTimeEstimate(String fundCode) {
        LocalDate today = LocalDate.now();
        FundInfoEntity info = fundInfoMapper.selectOne(
                new QueryWrapper<FundInfoEntity>().eq("fund_code", fundCode));

        // 非交易日：显示上一个交易日的实际涨幅
        if (!tradingDayUtil.isTradingDay(today)) {
            LocalDate prevTradingDay = tradingDayUtil.getPreviousTradingDay(today);
            FundNavEntity prevNav = fundNavMapper.selectOne(
                    new QueryWrapper<FundNavEntity>()
                            .eq("fund_code", fundCode)
                            .eq("nav_date", prevTradingDay)
                            .eq("is_estimate", 0));

            if (prevNav != null && prevNav.getDailyReturn() != null) {
                String navStr = getNavString(fundCode, prevNav);
                return Map.of(
                        "fundCode", fundCode,
                        "name", info != null ? info.getFundName() : "",
                        "nav", navStr,
                        "dailyReturn", prevNav.getDailyReturn().toPlainString(),
                        "updateTime", prevTradingDay.toString(),
                        "isEstimate", "false",
                        "dataDate", prevTradingDay.toString()
                );
            }

            // 如果没有实际涨幅数据，检查最近3天的估值数据（QDII基金可能只有估值数据）
            FundNavEntity recentEstimate = fundNavMapper.selectOne(
                    new QueryWrapper<FundNavEntity>()
                            .eq("fund_code", fundCode)
                            .eq("is_estimate", 1)
                            .isNotNull("daily_return")
                            .ge("nav_date", today.minusDays(3))
                            .orderByDesc("nav_date")
                            .last("LIMIT 1"));
            if (recentEstimate != null && recentEstimate.getDailyReturn() != null) {
                String navStr = getNavString(fundCode, recentEstimate);
                return Map.of(
                        "fundCode", fundCode,
                        "name", info != null ? info.getFundName() : "",
                        "nav", navStr,
                        "dailyReturn", recentEstimate.getDailyReturn().toPlainString(),
                        "updateTime", recentEstimate.getNavDate().toString(),
                        "isEstimate", "true",
                        "dataDate", recentEstimate.getNavDate().toString()
                );
            }

            return Map.of();
        }

        // 交易日任何时间：优先显示实际涨幅
        FundNavEntity actualNav = fundNavMapper.selectOne(
                new QueryWrapper<FundNavEntity>()
                        .eq("fund_code", fundCode)
                        .eq("nav_date", today)
                        .eq("is_estimate", 0));

        if (actualNav != null && actualNav.getDailyReturn() != null) {
            String navStr = getNavString(fundCode, actualNav);
            return Map.of(
                    "fundCode", fundCode,
                    "name", info != null ? info.getFundName() : "",
                    "nav", navStr,
                    "dailyReturn", actualNav.getDailyReturn().toPlainString(),
                    "updateTime", today.toString(),
                    "isEstimate", "false",
                    "dataDate", today.toString()
            );
        }

        // 今日实际净值未入库（QDII 因港美股时差实际净值可能滞后数日）：
        // 优先返回今日盘中估值（nav_date=今日, is_estimate=1），与排行榜口径保持一致，
        // 避免排行榜显示今日估值 +3.72% 而详情页却返回前几日的实际净值 -0.06%，造成用户误以为排行有误
        FundNavEntity todayEstimate = fundNavMapper.selectOne(
                new QueryWrapper<FundNavEntity>()
                        .eq("fund_code", fundCode)
                        .eq("nav_date", today)
                        .eq("is_estimate", 1)
                        .isNotNull("daily_return")
                        .last("LIMIT 1"));
        if (todayEstimate != null && todayEstimate.getDailyReturn() != null) {
            String navStr = getNavString(fundCode, todayEstimate);
            return Map.of(
                    "fundCode", fundCode,
                    "name", info != null ? info.getFundName() : "",
                    "nav", navStr,
                    "dailyReturn", todayEstimate.getDailyReturn().toPlainString(),
                    "updateTime", today.toString(),
                    "isEstimate", "true",
                    "dataDate", today.toString()
            );
        }

        // 检查最近3天是否有实际涨幅（包括港股、美股等所有基金）
        // 如果基金今天还没更新实际涨幅，但昨天或前天有，就显示最近的实际涨幅
        FundNavEntity recentActual = fundNavMapper.selectOne(
                new QueryWrapper<FundNavEntity>()
                        .eq("fund_code", fundCode)
                        .eq("is_estimate", 0)
                        .isNotNull("daily_return")
                        .ge("nav_date", today.minusDays(3))
                        .orderByDesc("nav_date")
                        .last("LIMIT 1"));
        if (recentActual != null && recentActual.getDailyReturn() != null) {
            String navStr = getNavString(fundCode, recentActual);
            return Map.of(
                    "fundCode", fundCode,
                    "name", info != null ? info.getFundName() : "",
                    "nav", navStr,
                    "dailyReturn", recentActual.getDailyReturn().toPlainString(),
                    "updateTime", recentActual.getNavDate().toString(),
                    "isEstimate", "false",
                    "dataDate", recentActual.getNavDate().toString()
            );
        }

        // 检查最近3天是否有估值数据（QDII基金可能只有估值数据）
        FundNavEntity recentEstimate = fundNavMapper.selectOne(
                new QueryWrapper<FundNavEntity>()
                        .eq("fund_code", fundCode)
                        .eq("is_estimate", 1)
                        .isNotNull("daily_return")
                        .ge("nav_date", today.minusDays(3))
                        .orderByDesc("nav_date")
                        .last("LIMIT 1"));
        if (recentEstimate != null && recentEstimate.getDailyReturn() != null) {
            String navStr = getNavString(fundCode, recentEstimate);
            return Map.of(
                    "fundCode", fundCode,
                    "name", info != null ? info.getFundName() : "",
                    "nav", navStr,
                    "dailyReturn", recentEstimate.getDailyReturn().toPlainString(),
                    "updateTime", recentEstimate.getNavDate().toString(),
                    "isEstimate", "true",
                    "dataDate", recentEstimate.getNavDate().toString()
            );
        }

        // 没有实际涨幅，从持仓股票实时行情计算估值
        // QDII基金的持仓是美股/港股，使用腾讯API获取实时行情计算
        BigDecimal holdingsEstimate = calculateEstimateFromHoldings(fundCode);
        if (holdingsEstimate != null) {
            FundNavEntity latestNav = fundNavMapper.selectOne(
                    new QueryWrapper<FundNavEntity>()
                            .eq("fund_code", fundCode)
                            .orderByDesc("nav_date")
                            .last("LIMIT 1"));
            String navStr = getNavString(fundCode, latestNav);
            return Map.of(
                    "fundCode", fundCode,
                    "name", info != null ? info.getFundName() : "",
                    "nav", navStr,
                    "dailyReturn", holdingsEstimate.toPlainString(),
                    "updateTime", java.time.LocalTime.now().toString(),
                    "isEstimate", "true",
                    "dataDate", today.toString()
            );
        }

        // 回退到数据库估值数据
        FundNavEntity estimateNav = fundNavMapper.selectOne(
                new QueryWrapper<FundNavEntity>()
                        .eq("fund_code", fundCode)
                        .eq("nav_date", today)
                        .eq("is_estimate", 1));

        if (estimateNav != null && estimateNav.getDailyReturn() != null) {
            String navStr = getNavString(fundCode, estimateNav);
            return Map.of(
                    "fundCode", fundCode,
                    "name", info != null ? info.getFundName() : "",
                    "nav", navStr,
                    "dailyReturn", estimateNav.getDailyReturn().toPlainString(),
                    "updateTime", java.time.LocalTime.now().toString(),
                    "isEstimate", "true",
                    "dataDate", today.toString()
            );
        }

        return Map.of();
    }

    /**
     * 获取净值字符串
     */
    private String getNavString(String fundCode, FundNavEntity nav) {
        if (nav != null && nav.getUnitNav() != null && nav.getUnitNav().compareTo(BigDecimal.ZERO) > 0) {
            return nav.getUnitNav().toPlainString();
        }
        // 尝试从东方财富API获取
        try {
            FundDataSourcePort ds = dataSources.stream()
                    .filter(FundDataSourcePort::isAvailable)
                    .min((a, b) -> a.priority() - b.priority())
                    .orElse(null);
            if (ds != null) {
                Map<String, String> estimate = ds.fetchRealTimeEstimate(fundCode);
                if (estimate.containsKey("nav") && !estimate.get("nav").isEmpty()) {
                    return estimate.get("nav");
                }
            }
        } catch (Exception e) {
            log.debug("Failed to fetch NAV from East Money for {}: {}", fundCode, e.getMessage());
        }
        return "";
    }

    /**
     * 保存或更新基金基本信息（事务方法）
     * <p>
     * 根据基金代码判断是新增还是更新：若已存在则更新，否则新增。
     *
     * @param fundInfo 基金领域对象
     */
    @Transactional
    public void saveFundInfo(FundInfo fundInfo) {
        FundInfoEntity entity = converter.toEntity(fundInfo);
        FundInfoEntity existing = fundInfoMapper.selectOne(
                new QueryWrapper<FundInfoEntity>().eq("fund_code", fundInfo.fundCode()));
        if (existing != null) {
            entity.setId(existing.getId());
            fundInfoMapper.updateById(entity);
        } else {
            fundInfoMapper.insert(entity);
        }
    }

    /**
     * 批量保存基金净值数据（事务方法）
     * <p>
     * 根据基金代码+净值日期判断是新增还是更新：
     * - 更新时保留原有的 is_estimate 标记，避免历史净值数据覆盖估值标记
     * - 新增时默认标记为估值（is_estimate=1），由调度器后续确认为实际数据
     *
     * @param navList 净值数据列表
     */
    @Transactional
    public void saveNavData(List<FundNav> navList) {
        for (FundNav nav : navList) {
            FundNavEntity entity = converter.toNavEntity(nav);
            FundNavEntity existing = fundNavMapper.selectOne(
                    new QueryWrapper<FundNavEntity>()
                            .eq("fund_code", nav.fundCode())
                            .eq("nav_date", nav.navDate()));
            if (existing != null) {
                entity.setId(existing.getId());
                // 保留原有的 is_estimate 值，避免历史净值数据覆盖估值标记
                entity.setIsEstimate(existing.getIsEstimate());
                fundNavMapper.updateById(entity);
            } else {
                // 新记录默认标记为估值，由调度器后续确认实际数据
                entity.setIsEstimate(1);
                fundNavMapper.insert(entity);
            }
        }
    }

    /**
     * 根据基金代码查询持久化实体（内部方法）
     *
     * @param fundCode 基金代码
     * @return 基金实体
     * @throws ResourceNotFoundException 当基金不存在时抛出
     */
    private FundInfoEntity getFundEntityByCode(String fundCode) {
        FundInfoEntity entity = fundInfoMapper.selectOne(
                new QueryWrapper<FundInfoEntity>().eq("fund_code", fundCode));
        if (entity == null) {
            entity = tryAutoEnrollFund(fundCode);
        }
        if (entity == null) {
            throw new ResourceNotFoundException("基金", fundCode);
        }
        return entity;
    }

    private FundInfoEntity tryAutoEnrollFund(String fundCode) {
        for (FundDataSourcePort source : dataSources) {
            if (!source.isAvailable()) continue;
            try {
                FundInfo fund = source.fetchFundByCode(fundCode);
                if (fund == null || fund.fundName() == null) continue;

                FundInfoEntity newEntity = converter.toEntity(fund);
                newEntity.setId(null);
                fundInfoMapper.insert(newEntity);
                log.info("自动补录基金信息 {} - {}", fundCode, fund.fundName());

                FundInfoEntity enrolled = fundInfoMapper.selectOne(
                        new QueryWrapper<FundInfoEntity>().eq("fund_code", fundCode));
                if (enrolled != null) return enrolled;
            } catch (Exception e) {
                log.warn("自动补录基金 {} 失败: {}", fundCode, e.getMessage());
            }
        }
        return null;
    }

    /**
     * 将基金领域对象转换为DTO（内部方法）
     *
     * @param fund 基金领域对象
     * @return 基金信息DTO，包含类型名称和状态名称的中文描述
     */
    private FundInfoDto toDto(FundInfo fund) {
        if (fund == null) return null;
        return FundInfoDto.builder()
                .fundCode(fund.fundCode())
                .fundName(fund.fundName())
                .fundType(fund.fundType())
                .fundTypeName(getFundTypeName(fund.fundType()))
                .fundSubType(fund.fundSubType())
                .setupDate(fund.setupDate())
                .manageCompany(fund.manageCompany())
                .custodian(fund.custodian())
                .benchmark(fund.benchmark())
                .manageFeeRate(fund.manageFeeRate())
                .custodianFeeRate(fund.custodianFeeRate())
                .purchaseFeeRate(fund.purchaseFeeRate())
                .totalShares(fund.totalShares())
                .netAsset(fund.netAsset())
                .status(fund.status())
                .statusName(getStatusName(fund.status()))
                .tags(fund.tags())
                .build();
    }

    /**
     * 将净值领域对象转换为DTO（内部方法）
     */
    private FundNavDto toNavDto(FundNav nav) {
        if (nav == null) return null;
        return FundNavDto.builder()
                .fundCode(nav.fundCode())
                .navDate(nav.navDate())
                .unitNav(nav.unitNav())
                .cumNav(nav.cumNav())
                .dailyReturn(nav.dailyReturn())
                .accReturn(nav.accReturn())
                .build();
    }

    /**
     * 根据基金类型代码获取中文名称（内部方法）
     */
    private String getFundTypeName(Integer type) {
        if (type == null) return "未知";
        try {
            return FundType.fromCode(type).getDescription();
        } catch (IllegalArgumentException e) {
            return "未知";
        }
    }

    /**
     * 根据基金类型中文名称获取代码（内部方法）
     */
    private Integer mapFundTypeNameToCode(String typeName) {
        if (typeName == null || typeName.isEmpty()) return null;
        return switch (typeName) {
            case "股票型" -> 1;
            case "混合型" -> 2;
            case "债券型" -> 3;
            case "货币型" -> 4;
            case "另类", "另类投资" -> 5;
            case "FOF" -> 6;
            case "QDII" -> 7;
            case "美股基金" -> 8;
            default -> null;
        };
    }

    /**
     * 根据基金状态代码获取中文名称（内部方法）
     * 状态：1=正常, 2=暂停申购, 3=暂停赎回, 4=清盘
     */
    private String getStatusName(Integer status) {
        if (status == null) return "未知";
        return switch (status) {
            case 1 -> "正常";
            case 2 -> "暂停申购";
            case 3 -> "暂停赎回";
            case 4 -> "清盘";
            default -> "未知";
        };
    }

    /**
     * 获取基金净值与基准指数的对比数据
     *
     * @param fundCode 基金代码
     * @param period 时间周期（1m, 3m, 6m, 1y, all）
     * @return 包含基金净值和基准指数数据的Map
     */
    public Map<String, Object> getBenchmarkComparison(String fundCode, String period) {
        try {
            // 计算起始日期
            LocalDate startDate;
            if ("1m".equals(period)) {
                startDate = LocalDate.now().minusMonths(1);
            } else if ("3m".equals(period)) {
                startDate = LocalDate.now().minusMonths(3);
            } else if ("6m".equals(period)) {
                startDate = LocalDate.now().minusMonths(6);
            } else if ("1y".equals(period)) {
                startDate = LocalDate.now().minusYears(1);
            } else {
                startDate = LocalDate.now().minusYears(10);
            }

            // 获取基金净值数据
            List<FundNavEntity> fundNavList = fundNavMapper.selectList(
                    new QueryWrapper<FundNavEntity>()
                            .eq("fund_code", fundCode)
                            .eq("is_estimate", 0)
                            .isNotNull("unit_nav")
                            .ge("nav_date", startDate)
                            .orderByAsc("nav_date"));

            // 归一化基金净值（以第一个值为基准100）
            List<Map<String, Object>> fundNormalized = new ArrayList<>();
            if (!fundNavList.isEmpty()) {
                BigDecimal baseNav = fundNavList.get(0).getUnitNav();
                for (FundNavEntity nav : fundNavList) {
                    Map<String, Object> item = new java.util.HashMap<>();
                    item.put("date", nav.getNavDate().toString());
                    if (baseNav.compareTo(BigDecimal.ZERO) > 0) {
                        item.put("value", nav.getUnitNav().multiply(new BigDecimal("100"))
                                .divide(baseNav, 2, java.math.RoundingMode.HALF_UP).toPlainString());
                    } else {
                        item.put("value", "100");
                    }
                    fundNormalized.add(item);
                }
            }

            // 构建返回数据
            Map<String, Object> result = new java.util.HashMap<>();
            result.put("fundNav", fundNormalized);
            result.put("benchmarkName", "沪深300");

            return result;
        } catch (Exception e) {
            log.warn("获取基准对比数据失败: {}", e.getMessage());
            // 返回空数据
            Map<String, Object> result = new java.util.HashMap<>();
            result.put("fundNav", new ArrayList<>());
            result.put("benchmarkName", "沪深300");
            return result;
        }
    }
}