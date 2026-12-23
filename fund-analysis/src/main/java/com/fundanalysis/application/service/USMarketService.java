package com.fundanalysis.application.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fundanalysis.application.port.FundDataSourcePort;
import com.fundanalysis.common.util.RedisCacheService;
import com.fundanalysis.common.util.TradingDayUtil;
import com.fundanalysis.common.util.TradingDayUtil.UsSession;
import com.fundanalysis.config.FundAnalysisProperties;
import com.fundanalysis.infrastructure.persistence.entity.FundInfoEntity;
import com.fundanalysis.infrastructure.persistence.entity.FundNavEntity;
import com.fundanalysis.infrastructure.persistence.mapper.FundInfoMapper;
import com.fundanalysis.infrastructure.persistence.mapper.FundNavMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.Collectors;

import com.fundanalysis.domain.model.StockPreMarketQuote;
import com.fundanalysis.infrastructure.dataprovider.SinaFinanceDataSourceAdapter;

/**
 * 美股行情服务
 *
 * <p>提供美股市场交易时段判断、美股指数行情、美股基金估算涨幅等功能。</p>
 *
 * <p>美股交易时段（东部时间）：</p>
 * <ul>
 *   <li>盘前：4:00-9:30 ET</li>
 *   <li>盘中：9:30-16:00 ET</li>
 *   <li>盘后：16:00-20:00 ET</li>
 * </ul>
 *
 * @see TradingDayUtil 交易日工具类
 * @see FundDataService 基金数据服务
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class USMarketService {

    private final TradingDayUtil tradingDayUtil;
    private final FundDataSourcePort dataSource;
    private final FundDataService fundDataService;
    private final FundInfoMapper fundInfoMapper;
    private final FundNavMapper fundNavMapper;
    private final RedisCacheService redisCacheService;
    private final SinaFinanceDataSourceAdapter sinaFinanceDataSourceAdapter;
    private final FundAnalysisProperties fundAnalysisProperties;

    /** 缓存键 */
    private static final String CACHE_KEY_FUNDS = "us:funds";
    private static final String CACHE_KEY_INDICES = "us:indices";
    private static final String CACHE_KEY_FUTURES = "us:futures:v1";
    private static final String CACHE_KEY_SECTORS = "us:sectors:v8";
    /** 个股榜单共享股票池行情缓存：asc/desc 共用一份快照，避免切换榜单重复拉取上游数据源 */
    private static final String CACHE_KEY_STOCKS_POOL = "us:stocks:v10:pool";
    /** 股票池候选代码列表缓存：独立于行情快照，耗时约 1s 的排行榜拉取结果复用 1 小时，快照重建时只拉批量行情 */
    private static final String CACHE_KEY_STOCKS_POOL_CODES = "us:stocks:v10:pool-codes";
    /** 暗盘探测缓存键 */
    private static final String CACHE_KEY_DARK_PROBE = "us:dark-probe:v1";
    /** 行情缓存 TTL（秒）：交易时段 30 秒，非交易时段由 RedisCacheService 自动放大 */
    private static final long TRADING_CACHE_TTL = 30L;
    /** 股票池行情缓存重建互斥锁，防止并发击穿同时全链路拉取 */
    private final Object stockPoolLock = new Object();

    /**
     * 获取当前美股交易时段信息
     *
     * <p>休市（含非交易日）时段若新浪返回暗盘实时价，则对外呈现为 DARK（暗盘），
     * 前端据此展示暗盘行情数据，检测结果带 Redis 缓存避免高频探测。</p>
     *
     * @return 包含 session（枚举值）和 sessionLabel（中文标签）的 Map
     */
    public Map<String, String> getCurrentSession() {
        UsSession session = tradingDayUtil.getUsSession();
        Map<String, String> result = new LinkedHashMap<>();
        // 休市时段若有暗盘数据，对外呈现为暗盘
        if (session == UsSession.CLOSED && hasActiveDarkPool()) {
            result.put("session", "DARK");
            result.put("sessionLabel", "暗盘");
            return result;
        }
        result.put("session", session.name());
        result.put("sessionLabel", session.getLabel());
        return result;
    }

    /**
     * 探测当前是否存在美股暗盘行情（非交易日/休市期间新浪字段21返回暗盘实时价）
     *
     * <p>取兜底股票池前几只代表性股票探测新浪接口，任一股票返回 DARK 时段即判定
     * 暗盘活跃。结果缓存 60 秒，避免每次 session 查询都触发网络请求。</p>
     *
     * @return true 表示当前存在暗盘行情
     */
    private boolean hasActiveDarkPool() {
        Boolean cached = redisCacheService.get(CACHE_KEY_DARK_PROBE, Boolean.class);
        if (cached != null) return cached;

        boolean active = false;
        try {
            List<String> probe = new ArrayList<>(fundAnalysisProperties.getUsMarket().getFallbackHotStocks());
            if (probe.isEmpty()) {
                probe = new ArrayList<>(List.of("AAPL", "MSFT", "NVDA", "AMZN", "META"));
            }
            int size = Math.min(probe.size(), 5);
            Map<String, StockPreMarketQuote> quotes = sinaFinanceDataSourceAdapter.fetchPreMarketQuotes(probe.subList(0, size));
            active = quotes.values().stream().anyMatch(q -> "DARK".equals(q.sessionType()));
        } catch (Exception e) {
            log.warn("Dark pool probe failed: {}", e.getMessage());
        }
        redisCacheService.set(CACHE_KEY_DARK_PROBE, active, 60, TimeUnit.SECONDS);
        return active;
    }

    /**
     * 获取美股三大指数行情（道琼斯、纳斯达克、标普500）
     *
     * <p>从全量市场指数中筛选美股指数，带 Redis 缓存。</p>
     *
     * @return 美股指数行情列表，每项包含 name、secid、price、changePct、changeAmt 等字段
     */
    public List<Map<String, String>> getUSIndices() {
        // 尝试读取缓存
        List<Map<String, String>> cached = redisCacheService.get(CACHE_KEY_INDICES, new TypeReference<>() {});
        if (cached != null) return cached;

        List<Map<String, String>> allIndices = dataSource.fetchMarketIndices();

        // 指数白名单来自外部配置（fund.analysis.us-market.index-secids），代码不写死具体指数
        Set<String> expectedSecids = new HashSet<>(fundAnalysisProperties.getUsMarket().getIndexSecids());
        List<Map<String, String>> result = allIndices.stream()
                .filter(idx -> expectedSecids.contains(idx.getOrDefault("secid", "")))
                .collect(Collectors.toList());

        // 缓存：交易时段 30 秒，非交易时段 2.5 分钟
        redisCacheService.setWithTradingAware(CACHE_KEY_INDICES, result, TRADING_CACHE_TTL, TimeUnit.SECONDS);
        return result;
    }

    /**
     * 获取美股三大指数期货行情（标普500期货、纳斯达克100期货、道琼斯期货）
     *
     * <p>数据来自新浪外盘期货接口，期货定义（代码 + 展示名称）来自外部配置
     * <code>fund.analysis.us-market.index-futures</code>，代码不写死业务数据。
     * 按配置顺序返回，缺失代码自动跳过；带 Redis 缓存（与前端轮询节奏一致）。</p>
     *
     * @return 期货行情列表，每项包含 code、name、price、changePct、changeAmt、high、low、open、time
     */
    public List<Map<String, Object>> getUSIndexFutures() {
        List<Map<String, Object>> cached = redisCacheService.get(CACHE_KEY_FUTURES, new TypeReference<>() {});
        if (cached != null) return cached;

        List<FundAnalysisProperties.IndexMapping> futures = fundAnalysisProperties.getUsMarket().getIndexFutures();
        List<String> codes = futures.stream()
                .map(FundAnalysisProperties.IndexMapping::getCode)
                .filter(Objects::nonNull)
                .collect(Collectors.toList());
        if (codes.isEmpty()) return new ArrayList<>();

        // 名称映射：代码 -> 展示名称（配置预定义，避免新浪 GBK 名称编码转换）
        Map<String, String> nameByCode = futures.stream()
                .filter(f -> f.getCode() != null)
                .collect(Collectors.toMap(FundAnalysisProperties.IndexMapping::getCode,
                        f -> f.getName() != null && !f.getName().isBlank() ? f.getName() : f.getCode(),
                        (a, b) -> a, LinkedHashMap::new));

        List<Map<String, Object>> quotes = sinaFinanceDataSourceAdapter.fetchUSFutures(codes);
        List<Map<String, Object>> result = new ArrayList<>();
        // 按配置顺序稳定输出（新浪返回代码为大写，此处忽略大小写匹配）
        for (String code : codes) {
            quotes.stream()
                    .filter(q -> code.equalsIgnoreCase(String.valueOf(q.get("code"))))
                    .findFirst()
                    .ifPresent(q -> {
                        Map<String, Object> item = new LinkedHashMap<>(q);
                        item.put("name", nameByCode.get(code));
                        result.add(item);
                    });
        }

        // 缓存 TTL 与美股时段对齐（与前端轮询节奏一致）
        if (!result.isEmpty()) {
            redisCacheService.setWithUsSessionAware(CACHE_KEY_FUTURES, result, TimeUnit.SECONDS);
        }
        return result;
    }

    /**
     * 获取美股基金列表及其当前时段的估算涨幅
     *
     * <p>查询 market_region='US' 的基金，计算基于持仓的实时估算涨幅。
     * 结果缓存在 Redis 中，交易时段 30 秒过期，非交易时段 5 分钟过期。</p>
     *
     * @param limit 返回数量限制，默认 50
     * @return 美股基金列表，每项包含基金基本信息和估算涨幅
     */
    public List<Map<String, Object>> getUSFundEstimates(int limit) {
        if (limit <= 0) limit = 50;

        String cacheKey = CACHE_KEY_FUNDS + ":" + limit;

        // 尝试读取缓存
        List<Map<String, Object>> cached = redisCacheService.get(cacheKey, new TypeReference<>() {});
        if (cached != null) return cached;

        // 查询美股基金
        QueryWrapper<FundInfoEntity> wrapper = new QueryWrapper<>();
        wrapper.eq("market_region", "US")
                .last("LIMIT " + limit);
        List<FundInfoEntity> funds = fundInfoMapper.selectList(wrapper);

        if (funds.isEmpty()) {
            // fallback：使用名称关键词
            wrapper = new QueryWrapper<>();
            wrapper.and(w -> w
                    .like("fund_name", "美股").or()
                    .like("fund_name", "美国").or()
                    .like("fund_name", "纳斯达克").or()
                    .like("fund_name", "标普")
            ).last("LIMIT " + limit);
            funds = fundInfoMapper.selectList(wrapper);
        }

        LocalDate today = LocalDate.now();
        List<Map<String, Object>> result = new ArrayList<>();

        // 并行化：每只基金的净值查询与持仓估算相互独立，且涉及外部网络请求（新浪/腾讯行情）。
        // 串行执行会累积网络延迟（实测冷启动约 6.5 秒），并行处理后显著加速。
        int poolSize = Math.min(Math.max(funds.size(), 1), 8);
        ExecutorService executor = Executors.newFixedThreadPool(poolSize);
        try {
            List<CompletableFuture<Map<String, Object>>> futures = new ArrayList<>();
            for (FundInfoEntity fund : funds) {
                futures.add(CompletableFuture.supplyAsync(
                        () -> buildFundEstimateItem(fund, today), executor));
            }
            for (CompletableFuture<Map<String, Object>> future : futures) {
                result.add(future.join());
            }
        } finally {
            executor.shutdown();
        }

        // 缓存结果：交易时段 30 秒，非交易时段 5 分钟
        redisCacheService.setWithTradingAware(cacheKey, result, TRADING_CACHE_TTL, TimeUnit.SECONDS);
        log.debug("美股基金估算数据已缓存: {} 只基金", result.size());
        return result;
    }

    /**
     * 批量获取多只基金的当前估算
     *
     * <p>供自选美股基金列表使用：前端一次请求传入全部自选基金代码，
     * 服务端对未命中缓存的基金并行计算（内部含数据库查询 + 外部行情请求），
     * 并复用单只基金盘前估值接口的 Redis 缓存键，避免逐只请求的网络往返。</p>
     *
     * @param fundCodes 基金代码列表
     * @return 每只基金的估算结果，包含 fundCode / estimateReturn / sessionType / source
     */
    public List<Map<String, Object>> getUSFundEstimatesByCodes(List<String> fundCodes) {
        if (fundCodes == null || fundCodes.isEmpty()) {
            return List.of();
        }
        List<String> codes = fundCodes.stream().filter(java.util.Objects::nonNull).map(String::trim)
                .filter(code -> !code.isEmpty()).distinct().collect(Collectors.toList());
        if (codes.isEmpty()) {
            return List.of();
        }

        // 优先读取 Redis 缓存（与单只接口 /funds/{code}/pre-market-estimate 共用缓存键）
        Map<String, Map<String, Object>> cachedMap = new java.util.concurrent.ConcurrentHashMap<>();
        List<String> missing = new ArrayList<>();
        for (String code : codes) {
            Map<String, Object> cached = redisCacheService.get(codeEstimateCacheKey(code),
                    new TypeReference<Map<String, Object>>() {});
            if (cached != null) {
                cachedMap.put(code, cached);
            } else {
                missing.add(code);
            }
        }

        // 对未命中缓存的基金并行计算并写回缓存
        if (!missing.isEmpty()) {
            int poolSize = Math.min(Math.max(missing.size(), 1), 8);
            ExecutorService executor = Executors.newFixedThreadPool(poolSize);
            try {
                List<CompletableFuture<Void>> futures = new ArrayList<>();
                for (String code : missing) {
                    futures.add(CompletableFuture.runAsync(() -> {
                        try {
                            Map<String, Object> result = fundDataService.calculatePreMarketEstimateFromHoldings(code);
                            redisCacheService.set(codeEstimateCacheKey(code), result, 5, TimeUnit.MINUTES);
                            cachedMap.put(code, result);
                        } catch (Exception e) {
                            log.debug("Batch pre-market estimate failed for {}: {}", code, e.getMessage());
                            Map<String, Object> empty = new HashMap<>();
                            empty.put("estimateReturn", null);
                            empty.put("sessionType", "ERROR");
                            empty.put("source", "none");
                            cachedMap.put(code, empty);
                        }
                    }, executor));
                }
                for (CompletableFuture<Void> future : futures) {
                    future.join();
                }
            } finally {
                executor.shutdown();
            }
        }

        // 组装结果，保持入参顺序
        List<Map<String, Object>> result = new ArrayList<>();
        for (String code : codes) {
            Map<String, Object> m = cachedMap.get(code);
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("fundCode", code);
            item.put("estimateReturn", m != null ? m.get("estimateReturn") : null);
            item.put("sessionType", m != null ? m.getOrDefault("sessionType", "CLOSED") : "CLOSED");
            item.put("source", m != null ? m.getOrDefault("source", "none") : "none");
            result.add(item);
        }
        log.debug("批量美股基金估算完成: {} 只基金", result.size());
        return result;
    }

    /** 单只基金盘前估值接口与批量接口共用的 Redis 缓存键 */
    private String codeEstimateCacheKey(String code) {
        return "fund:" + code + ":pre-market-estimate";
    }

    /**
     * 构建单只基金的估算信息（净值 + 基于持仓的估算涨幅）
     */
    private Map<String, Object> buildFundEstimateItem(FundInfoEntity fund, LocalDate today) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("fundCode", fund.getFundCode());
        item.put("fundName", fund.getFundName());
        item.put("fundType", fund.getFundType());
        item.put("marketRegion", fund.getMarketRegion());

        // 获取最新净值
        FundNavEntity latestNav = getLatestNav(fund.getFundCode());
        if (latestNav != null) {
            item.put("nav", latestNav.getUnitNav() != null ? latestNav.getUnitNav().toPlainString() : "-");
            item.put("navDate", latestNav.getNavDate() != null ? latestNav.getNavDate().toString() : "-");
            item.put("dailyReturn", latestNav.getDailyReturn() != null ? latestNav.getDailyReturn().toPlainString() : "-");
        } else {
            item.put("nav", "-");
            item.put("navDate", "-");
            item.put("dailyReturn", "-");
        }

        // 计算基于持仓的估算涨幅
        try {
            UsSession session = tradingDayUtil.getUsSession();
            BigDecimal estimate = null;
            String sessionType = session.name();
            String source = "tiantian";

            // 盘前/盘后时段优先使用盘前报价数据
            if (session == UsSession.PRE_MARKET || session == UsSession.AFTER_HOURS) {
                try {
                    // 优先复用单只盘前估值缓存键（与自选基金批量接口共用），
                    // 命中时直接读缓存，避免重复执行持仓查询+外部行情拉取
                    Map<String, Object> preMarketResult = redisCacheService.get(
                            codeEstimateCacheKey(fund.getFundCode()), new TypeReference<Map<String, Object>>() {});
                    if (preMarketResult == null) {
                        preMarketResult = fundDataService.calculatePreMarketEstimateFromHoldings(fund.getFundCode());
                        if (preMarketResult != null) {
                            // 与批量接口共用 5 分钟 TTL，写入后可直接被 /funds/estimates 复用
                            redisCacheService.set(codeEstimateCacheKey(fund.getFundCode()),
                                    preMarketResult, 5, TimeUnit.MINUTES);
                        }
                    }
                    Object preMarketReturn = preMarketResult != null ? preMarketResult.get("estimateReturn") : null;
                    if (preMarketReturn instanceof BigDecimal bd && bd.compareTo(BigDecimal.ZERO) != 0) {
                        estimate = bd;
                        sessionType = (String) preMarketResult.getOrDefault("sessionType", session.name());
                        source = (String) preMarketResult.getOrDefault("source", "tiantian");
                    }
                } catch (Exception e) {
                    log.debug("Pre-market estimate failed for {}, falling back to regular: {}", fund.getFundCode(), e.getMessage());
                }
            }

            // 盘中或盘前估算失败时，使用普通估算
            if (estimate == null) {
                estimate = fundDataService.calculateEstimateFromHoldings(fund.getFundCode());
            }

            if (estimate != null) {
                item.put("estimateReturn", estimate.setScale(4, RoundingMode.HALF_UP).toPlainString());
                item.put("isEstimate", true);
                item.put("sessionType", sessionType);
                item.put("source", source);
            } else {
                item.put("estimateReturn", "-");
                item.put("isEstimate", false);
                item.put("sessionType", sessionType);
            }
        } catch (Exception e) {
            item.put("estimateReturn", "-");
            item.put("isEstimate", false);
        }

        item.put("dataDate", today.toString());
        return item;
    }

    /**
     * 获取美股热门题材板块涨幅
     *
     * <p>题材板块定义及成分股全部来自外部配置（fund.analysis.us-market.theme-sectors），
     * 支持在线调整板块与代表标的，无需改代码。基于板块代表标的池，
     * 一次批量获取全部标的实时行情，每个板块以代表标的涨跌幅的简单平均作为板块涨幅，
     * 同时返回板块成分股明细。数据全时段可用：夜盘/盘前/盘后优先使用新浪实时价，
     * 无实时报价时标记 isDelayed=true（延后报价）。</p>
     *
     * @return 题材板块涨幅列表（含成分股明细），顺序固定为外部配置定义
     */
    public List<Map<String, Object>> getUSSectorPerformance() {
        // 尝试读取缓存
        List<Map<String, Object>> cached = redisCacheService.get(CACHE_KEY_SECTORS, new TypeReference<>() {});
        if (cached != null) return cached;

        // 题材板块定义来自外部配置，代码不写死任何板块/成分股
        List<FundAnalysisProperties.ThemeSector> themeSectors = fundAnalysisProperties.getUsMarket().getThemeSectors();

        // 汇总所有题材的代表标的，去重后一次批量获取
        List<String> stockPool = new ArrayList<>();
        for (FundAnalysisProperties.ThemeSector theme : themeSectors) {
            for (String code : theme.getStocks()) {
                code = code.trim();
                if (!code.isEmpty() && !stockPool.contains(code)) stockPool.add(code);
            }
        }
        Map<String, StockPreMarketQuote> quotes = dataSource.fetchPreMarketStockQuotes(stockPool);

        UsSession session = tradingDayUtil.getUsSession();
        // 休市时段若行情中存在暗盘实时价，板块统一呈现为暗盘（DARK）
        String sessionType = "CLOSED".equals(session.name())
                && quotes.values().stream().anyMatch(q -> "DARK".equals(q.sessionType()))
                ? "DARK" : session.name();
        log.info("US sector sessionType={} (stocks={}, darkQuotes={})", sessionType, quotes.size(),
                quotes.values().stream().filter(q -> "DARK".equals(q.sessionType())).count());
        List<Map<String, Object>> result = new ArrayList<>();
        for (FundAnalysisProperties.ThemeSector theme : themeSectors) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("themeCode", theme.getCode());
            item.put("sectorName", theme.getName());
            item.put("sectorNameEn", theme.getNameEn());
            item.put("sessionType", sessionType);

            // 收集该题材的成分股行情
            List<Map<String, Object>> stocks = new ArrayList<>();
            BigDecimal sumAmt = BigDecimal.ZERO;
            BigDecimal sumPct = BigDecimal.ZERO;
            String source = "-";
            boolean hasRealQuotes = false;
            int amtCount = 0;
            int pctCount = 0;

            for (String code : theme.getStocks()) {
                code = code.trim();
                StockPreMarketQuote q = quotes.get(code);

                // 行情获取失败的标的不丢弃，仍加入成分股列表（占位），保证成分股齐全
                if (q == null || q.price() == null) {
                    stocks.add(createPlaceholderStock(code));
                    continue;
                }

                Map<String, Object> s = new LinkedHashMap<>();
                s.put("stockCode", code);
                s.put("stockName", q.stockName() != null ? q.stockName() : code);
                s.put("price", q.price().toPlainString());
                s.put("changeAmt", q.changeAmt() != null ? q.changeAmt().toPlainString() : "-");
                s.put("changePct", q.changePct() != null ? q.changePct().toPlainString() : "-");
                if (q.source() != null && !"-".equals(q.source())) source = q.source();
                stocks.add(s);

                if (q.changeAmt() != null) {
                    sumAmt = sumAmt.add(q.changeAmt());
                    amtCount++;
                }
                if (q.changePct() != null) {
                    sumPct = sumPct.add(q.changePct());
                    pctCount++;
                }
                if ("sina".equals(q.source())) hasRealQuotes = true;
            }

            // 夜盘/盘前/盘后时段若仍无新浪实时价则标记为延后报价
            boolean delayed = !"REGULAR".equals(session.name()) && !hasRealQuotes;
            item.put("isDelayed", delayed);
            item.put("source", source);
            item.put("stocks", stocks);

            if (pctCount > 0) {
                BigDecimal avgPct = sumPct.divide(BigDecimal.valueOf(pctCount), 2, RoundingMode.HALF_UP);
                if (amtCount > 0) {
                    item.put("changeAmt", sumAmt.divide(BigDecimal.valueOf(amtCount), 2, RoundingMode.HALF_UP).toPlainString());
                } else {
                    item.put("changeAmt", "-");
                }
                item.put("price", "-");
                item.put("changePct", avgPct.toPlainString());
            } else {
                item.put("price", "-");
                item.put("changeAmt", "-");
                item.put("changePct", "-");
            }
            result.add(item);
        }

        // 板块顺序固定为外部配置（theme-sectors）的定义顺序，不做按涨幅排序
        redisCacheService.setWithTradingAware(CACHE_KEY_SECTORS, result, TRADING_CACHE_TTL, TimeUnit.SECONDS);
        return result;
    }

    /**
     * 创建行情缺失成分股的占位数据
     *
     * <p>当新浪/腾讯等行情源未返回某只标的的实时报价时，仍将其加入成分股列表，
     * 保证板块成分股展示齐全；价格与涨跌幅用 "-" 占位，不参与板块涨幅平均。</p>
     *
     * @param stockCode 股票代码
     * @return 占位成分股 Map（stockCode / stockName / price / changeAmt / changePct 均为占位值）
     */
    private Map<String, Object> createPlaceholderStock(String stockCode) {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("stockCode", stockCode);
        s.put("stockName", stockCode);
        s.put("price", "-");
        s.put("changeAmt", "-");
        s.put("changePct", "-");
        return s;
    }

    /**
     * 获取热门美股个股涨幅榜单
     *
     * <p>股票池默认由系统自动发现：通过东方财富行情中心按当日成交额排行自动拉取
     * 真实热门的美股（已过滤权证/微小盘壳股），再经新浪接口获取盘前/盘后/夜盘
     * 实时行情排序，无需人工维护写死的股票池。仅当自动发现失败时回落写入的
     * 兜底股票池，确保接口始终可用。</p>
     *
     * <p>性能优化：涨幅榜（desc）与跌幅榜（asc）共用同一份「股票池行情快照」缓存，
     * 切换榜单时仅做内存排序，不再重复拉取上游行情源，响应可达毫秒级。</p>
     *
     * @param sort  排序方式：desc=涨幅降序（默认，涨幅榜），asc=跌幅降序（跌幅榜）
     * @param limit 返回数量，默认 20，最大 50
     * @return 个股涨跌榜列表
     */
    public List<Map<String, Object>> getUSStockRank(String sort, int limit) {
        if (limit <= 0) limit = 20;
        if (limit > 50) limit = 50;
        String order = "asc".equalsIgnoreCase(sort) ? "asc" : "desc";

        // 获取共享股票池行情快照（asc/desc 共用），命中则直接内存排序秒回
        List<Map<String, Object>> pool = loadOrGetStockPool();
        if (pool.isEmpty()) return pool;

        // 排序：涨幅榜（desc）按涨跌幅降序展示；跌幅榜（asc）按涨跌幅升序展示（跌幅最大在最前）
        // 注意：不能直接修改共享缓存对象，排序前先复制一份
        List<Map<String, Object>> result = new ArrayList<>(pool);
        Comparator<Map<String, Object>> byPctDesc = (a, b) ->
                Double.compare(toDouble(String.valueOf(b.get("changePct"))),
                        toDouble(String.valueOf(a.get("changePct"))));
        result.sort("desc".equals(order) ? byPctDesc : byPctDesc.reversed());

        if (result.size() > limit) {
            result = new ArrayList<>(result.subList(0, limit));
        }
        return result;
    }

    /**
     * 获取（或构建）共享股票池行情快照。
     *
     * <p>缓存未命中时加锁重建，防止并发请求同时触发昂贵的上游行情拉取（东财超时兜底 + 新浪批量行情）。</p>
     *
     * @return 未排序的完整股票池行情列表
     */
    private List<Map<String, Object>> loadOrGetStockPool() {
        List<Map<String, Object>> cached = redisCacheService.get(CACHE_KEY_STOCKS_POOL, new TypeReference<>() {});
        if (cached != null && !cached.isEmpty()) return cached;

        // 双检锁：避免缓存击穿导致多个请求同时全链路拉取上游
        synchronized (stockPoolLock) {
            cached = redisCacheService.get(CACHE_KEY_STOCKS_POOL, new TypeReference<>() {});
            if (cached != null && !cached.isEmpty()) return cached;

            List<Map<String, Object>> pool = buildStockPool();
            if (!pool.isEmpty()) {
                // 股票池缓存 TTL 按美股时段计算（前端轮询：盘中 10s / 夜盘盘前盘后 60s），
                // 避免冷用 setWithTradingAware 的 A 股时段判断导致 TTL 与前端刷新节奏错配、每次刷新都触发全链路重建
                redisCacheService.setWithUsSessionAware(CACHE_KEY_STOCKS_POOL, pool, TimeUnit.SECONDS);
            }
            return pool;
        }
    }

    /**
     * 构建股票池行情快照：复用缓存的热门股票池，再批量拉取实时行情。
     *
     * <p>候选代码列表独立缓存 1 小时（热门股票排名短期稳定），行情快照过期重建时
     * 不再重复执行约 1.3s 的排行榜网络拉取，只需批量拉取行情（约 0.3s）。</p>
     *
     * @return 未排序的完整股票池行情列表
     */
    private List<Map<String, Object>> buildStockPool() {
        List<String> stockPool = getCachedStockPoolCodes();
        if (stockPool.isEmpty()) return new ArrayList<>();

        Map<String, StockPreMarketQuote> quotes = dataSource.fetchPreMarketStockQuotes(stockPool);
        UsSession session = tradingDayUtil.getUsSession();

        List<Map<String, Object>> result = new ArrayList<>();
        for (String code : stockPool) {
            StockPreMarketQuote q = quotes.get(code);
            if (q == null || q.price() == null) continue;

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("stockCode", code);
            item.put("stockName", q.stockName() != null && !q.stockName().isBlank() ? q.stockName() : code);
            item.put("price", q.price().toPlainString());
            item.put("changeAmt", q.changeAmt() != null ? q.changeAmt().toPlainString() : "-");
            item.put("changePct", q.changePct() != null ? q.changePct().toPlainString() : "-");
            item.put("sessionType", q.sessionType());
            item.put("source", q.source());
            item.put("isDelayed", !"REGULAR".equals(session.name()) && !"sina".equals(q.source()));
            result.add(item);
        }
        return result;
    }

    /**
     * 获取股票池候选代码：优先读取独立缓存（1 小时），未命中才自动发现。
     *
     * <p>自动发现优先按成交额排行拉取 60 只热门美股（约 1.3s），失败时回落外部配置兜底池。
     * 热门股票排名短期稳定，缓存 1 小时即可保证行情快照重建时无需再次翻排行榜。</p>
     *
     * @return 候选股票代码列表，无可用数据时返回空列表
     */
    private List<String> getCachedStockPoolCodes() {
        List<String> cached = redisCacheService.get(CACHE_KEY_STOCKS_POOL_CODES, new TypeReference<>() {});
        if (cached != null && !cached.isEmpty()) return cached;

        List<String> stockPool = new ArrayList<>();
        try {
            stockPool = sinaFinanceDataSourceAdapter.fetchUSHotStocks(60, 20_0000_0000D);
        } catch (Exception e) {
            log.warn("Auto-discover hot US stocks failed, fallback to configured pool", e);
        }
        // 兜底池同样来自外部配置（fund.analysis.us-market.fallback-hot-stocks），非代码写死
        if (stockPool.isEmpty()) {
            stockPool.addAll(fundAnalysisProperties.getUsMarket().getFallbackHotStocks());
        }
        if (!stockPool.isEmpty()) {
            redisCacheService.set(CACHE_KEY_STOCKS_POOL_CODES, stockPool, 1, TimeUnit.HOURS);
        }
        return stockPool;
    }

    /** 安全解析字符串为 double，非法值视为最小值（用于排序） */
    private double toDouble(String val) {
        try {
            return Double.parseDouble(val);
        } catch (Exception e) {
            return Double.MIN_VALUE;
        }
    }

    /**
     * 获取基金最新一条净值记录
     *
     * @param fundCode 基金代码
     * @return 最新净值记录，不存在时返回 null
     */
    private FundNavEntity getLatestNav(String fundCode) {
        return fundNavMapper.selectOne(
                new QueryWrapper<FundNavEntity>()
                        .eq("fund_code", fundCode)
                        .isNotNull("unit_nav")
                        .orderByDesc("nav_date")
                        .last("LIMIT 1"));
    }
}