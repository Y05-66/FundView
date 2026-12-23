package com.fundanalysis.api.web;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fundanalysis.api.dto.ApiResponse;
import com.fundanalysis.application.port.FundDataSourcePort;
import com.fundanalysis.application.service.PositionPenetrationService;
import com.fundanalysis.common.util.RedisCacheService;
import com.fundanalysis.common.util.TradingDayUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 大盘指数与市场行情控制器
 *
 * <p>提供市场指数实时行情、K 线历史、分时走势、商品期货等 REST 查询接口。</p>
 *
 * <p>主要职责：</p>
 * <ul>
 *   <li>大盘指数实时行情查询（上证、深证、创业板等）</li>
 *   <li>指数 K 线历史数据和分时走势查询</li>
 *   <li>商品期货行情查询（黄金、白银、石油等）</li>
 *   <li>A 股成交额统计（上一交易日全天及同时刻对比）</li>
 *   <li>重仓股排行（被最多基金持有的股票）</li>
 * </ul>
 *
 * <p>缓存策略：实时行情数据使用 Redis 缓存，交易时段 30 秒过期，非交易时段 2.5 分钟过期。</p>
 *
 * @see FundDataSourcePort 数据源接口
 * @see PositionPenetrationService 持仓穿透分析服务
 */
@Slf4j
@Tag(name = "大盘指数", description = "市场指数实时行情与历史数据")
@RestController
@RequestMapping("/api/v1/market")
@RequiredArgsConstructor
public class MarketController {

    /** 数据源接口，负责从东方财富等外部 API 获取市场数据 */
    private final FundDataSourcePort dataSource;

    /** 持仓穿透分析服务，用于获取重仓股排行 */
    private final PositionPenetrationService positionPenetrationService;

    /** Redis 缓存服务 */
    private final RedisCacheService redisCacheService;

    /** 交易日/交易时段判断工具（用于区分盘中「较昨同时刻」与收盘「较昨收盘」两种对比口径） */
    private final TradingDayUtil tradingDayUtil;

    /** 缓存有效期：30秒（大盘指数需要较实时的数据） */
    private static final long CACHE_TTL_SECONDS = 30;

    /**
     * 获取大盘指数实时行情
     *
     * <p>返回上证指数、深证成指、创业板指等主要指数的实时行情数据。
     * 交易时段缓存 30 秒，非交易时段缓存 2.5 分钟。</p>
     *
     * @return 大盘指数行情数据列表
     */
    @Operation(summary = "获取大盘指数实时行情")
    @GetMapping("/indices")
    public ApiResponse<List<Map<String, String>>> getMarketIndices() {
        String cacheKey = "market:indices:v2";
        List<Map<String, String>> cached = redisCacheService.get(cacheKey, new TypeReference<List<Map<String, String>>>() {});
        if (cached != null) {
            return ApiResponse.ok(cached);
        }
        List<Map<String, String>> result = dataSource.fetchMarketIndices();
        // 交易时段30秒，非交易时段2.5分钟
        redisCacheService.setWithTradingAware(cacheKey, result, CACHE_TTL_SECONDS, TimeUnit.SECONDS);
        return ApiResponse.ok(result);
    }

    /**
     * 获取指数 K 线历史数据
     *
     * @param secid 指数 secid（如 1.000001 表示上证指数）
     * @param days  历史天数（30/90/180/365）
     * @return K 线数据列表
     */
    @Operation(summary = "获取指数K线历史数据")
    @GetMapping("/indices/{secid}/kline")
    public ApiResponse<List<Map<String, String>>> getMarketIndexKline(
            @Parameter(description = "指数secid，如 1.000001") @PathVariable String secid,
            @Parameter(description = "历史天数: 30, 90, 180, 365") @RequestParam(defaultValue = "30") int days) {
        return ApiResponse.ok(dataSource.fetchMarketIndexKline(secid, days));
    }

    /**
     * 获取指数当天分时走势
     *
     * @param secid 指数 secid（如 1.000001 表示上证指数）
     * @return 分时走势数据列表
     */
    @Operation(summary = "获取指数当天分时走势")
    @GetMapping("/indices/{secid}/trend")
    public ApiResponse<List<Map<String, String>>> getMarketIndexTrend(
            @Parameter(description = "指数secid，如 1.000001") @PathVariable String secid) {
        String cacheKey = "market:indices:trend:" + secid;
        List<Map<String, String>> cached = redisCacheService.get(cacheKey, new TypeReference<List<Map<String, String>>>() {});
        if (cached != null) {
            return ApiResponse.ok(cached);
        }
        try {
            List<Map<String, String>> result = dataSource.fetchMarketIndexTrend(secid);
            // 交易时段30秒，非交易时段2.5分钟（盘中走势需保持较新）
            redisCacheService.setWithTradingAware(cacheKey, result, CACHE_TTL_SECONDS, TimeUnit.SECONDS);
            return ApiResponse.ok(result);
        } catch (Exception e) {
            log.error("Trend endpoint error for {}: {}", secid, e.getMessage(), e);
            return ApiResponse.error(500, "分时数据获取失败: " + e.getMessage());
        }
    }

    /**
     * 获取指数当天 1 分钟 K 线数据
     *
     * @param secid 指数 secid（如 1.000001 表示上证指数）
     * @return 1 分钟 K 线数据列表
     */
    @Operation(summary = "获取指数1分钟K线")
    @GetMapping("/indices/{secid}/minute")
    public ApiResponse<List<Map<String, String>>> getMarketIndexMinute(
            @Parameter(description = "指数secid，如 1.000001") @PathVariable String secid,
            @Parameter(description = "指定日期(可选，yyyyMMdd)") @RequestParam(required = false) String date) {
        if (date != null && !date.isEmpty()) {
            return ApiResponse.ok(dataSource.fetchMarketIndexMinuteKline(secid, date));
        }
        // 当日分钟K线：分时走势数据是可复用查询，加分层缓存减轻外部接口压力
        String cacheKey = "market:indices:minute:" + secid;
        List<Map<String, String>> cached = redisCacheService.get(cacheKey, new TypeReference<List<Map<String, String>>>() {});
        if (cached != null) {
            return ApiResponse.ok(cached);
        }
        List<Map<String, String>> result = dataSource.fetchMarketIndexMinuteKline(secid);
        redisCacheService.setWithTradingAware(cacheKey, result, CACHE_TTL_SECONDS, TimeUnit.SECONDS);
        return ApiResponse.ok(result);
    }

    /**
     * 获取上一个交易日 A 股全天总成交额
     *
     * <p>上证 + 深证上一个交易日全天总成交额（元）。</p>
     * <p>
     * 数据口径：优先使用上一交易日 1 分钟K线最后一条记录的 amount 字段——该字段本身即为当日累计成交额（元），
     * 取值直接命中全天总额。兜底使用日K线的 amount 字段（东财对指数日K返回 0、腾讯兜底硬编码 0，通常不可用）。
     * </p>
     *
     * @return 包含 prevTotal（总成交额）和 prevDate（日期）的 Map
     */
    @Operation(summary = "获取上一个交易日A股成交额", description = "上证+深证上一个交易日全天总成交额（元），用于与今日实时成交额对比")
    @GetMapping("/indices/prev-amount")
    public ApiResponse<Map<String, Object>> getPreviousDayAmount() {
        String cacheKey = "market:indices:prev-amount";
        Map<String, Object> cached = redisCacheService.get(cacheKey, new TypeReference<Map<String, Object>>() {});
        if (cached != null) {
            return ApiResponse.ok(cached);
        }
        try {
            // 1. 获取沪、深指数最近 10 个交易日的分时数据（含成交额字段，主数据源）
            List<Map<String, String>> shTrend = dataSource.fetchMarketIndexTrendDays("1.000001", 10);
            List<Map<String, String>> szTrend = dataSource.fetchMarketIndexTrendDays("0.399001", 10);

            // 2. 快照日 = “今日实时成交额”实际对应的交易日（非交易时段为最近交易日），
            //    上一交易日以其为基准定位，避免周末等场景自比约等于 0
            String snapshotDate = getSnapshotDateFromTrend(shTrend);
            if (snapshotDate.isEmpty() && szTrend != null) {
                snapshotDate = getSnapshotDateFromTrend(szTrend);
            }
            String prevDate = snapshotDate.isEmpty() ? "" : getPrevTradingDateFromTrend(shTrend, snapshotDate);
            if (prevDate.isEmpty() && !snapshotDate.isEmpty() && szTrend != null) {
                prevDate = getPrevTradingDateFromTrend(szTrend, snapshotDate);
            }

            // 3. 兜底：分时数据不可用时，通过日K线定位上一交易日日期
            double prevSh = 0;
            double prevSz = 0;
            if (!prevDate.isEmpty()) {
                prevSh = getLastAmountOfDate(shTrend, prevDate);
                prevSz = getLastAmountOfDate(szTrend, prevDate);
            }

            if (prevDate.isEmpty()) {
                List<Map<String, String>> shKline = dataSource.fetchMarketIndexKline("1.000001", 5);
                String today = java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd"));
                for (int i = shKline.size() - 1; i >= 0; i--) {
                    if (!today.equals(shKline.get(i).get("date"))) {
                        prevDate = shKline.get(i).get("date");
                        break;
                    }
                }
            }

            // 4. 兜底：分时数据缺失时退回分钟K线 / 日K amount（可能为 0）
            if (!prevDate.isEmpty()) {
                String prevDateCompact = prevDate.replace("-", "");
                if (prevSh <= 0) {
                    prevSh = getLastAmount(dataSource.fetchMarketIndexMinuteKline("1.000001", prevDateCompact));
                }
                if (prevSz <= 0) {
                    prevSz = getLastAmount(dataSource.fetchMarketIndexMinuteKline("0.399001", prevDateCompact));
                }
                if (prevSh <= 0) {
                    prevSh = getDayAmountOf(dataSource.fetchMarketIndexKline("1.000001", 5), prevDate);
                }
                if (prevSz <= 0) {
                    prevSz = getDayAmountOf(dataSource.fetchMarketIndexKline("0.399001", 5), prevDate);
                }
            }

            Map<String, Object> result = new java.util.LinkedHashMap<>();
            result.put("prevTotal", prevSh + prevSz);
            result.put("prevDate", prevDate);
            log.info("上一交易日成交额: {} ({})", prevDate, prevSh + prevSz);
            redisCacheService.setWithTradingAware(cacheKey, result, CACHE_TTL_SECONDS, TimeUnit.SECONDS);
            return ApiResponse.ok(result);
        } catch (Exception e) {
            log.warn("Failed to fetch previous day amount: {}", e.getMessage());
            return ApiResponse.ok(Map.of("prevTotal", 0, "prevDate", ""));
        }
    }

    /**
     * 获取上一交易日同时刻/一直到收盘的 A 股累计成交额，用于与今日实时成交额环比（同花顺风格）
     *
     * <p>按交易时段自动切换对比口径：</p>
     * <ul>
     *   <li><b>盘中（交易时段）</b>：返回上一交易日<b>同时刻</b>的累计成交额，前端展示「较昨同时刻」</li>
     *   <li><b>收盘/非交易时段</b>：返回上一交易日<b>全天收盘</b>累计成交额，前端展示「较昨收盘」</li>
     * </ul>
     *
     * <p>“上一交易日”相对<b>快照日</b>（今日实时成交额实际对应的交易日：盘中为当日，
     * 收盘/周末为最近交易日）定位，避免周末等场景下“今日快照 = 昨日”自比约等于 0。</p>
     *
     * @return 包含 prevSameTimeTotal（万元）、prevDate、currentTime、compareType、snapshotDate 的 Map
     */
    @Operation(summary = "获取上一交易日同时刻A股成交额", description = "盘中取上一交易日同时刻累计成交额，收盘/非交易时段取上一交易日全天收盘成交额")
    @GetMapping("/indices/prev-same-time")
    public ApiResponse<Map<String, Object>> getPreviousDaySameTimeAmount() {
        String cacheKey = "market:indices:prev-same-time";
        Map<String, Object> cached = redisCacheService.get(cacheKey, new TypeReference<Map<String, Object>>() {});
        if (cached != null) {
            return ApiResponse.ok(cached);
        }
        try {
            // 1. 沪、深指数最近 10 个交易日的分时数据（并行获取，避免串行等待两次约 300ms 的外部请求）
            java.util.concurrent.CompletableFuture<List<Map<String, String>>> shFuture =
                    java.util.concurrent.CompletableFuture.supplyAsync(() -> dataSource.fetchMarketIndexTrendDays("1.000001", 10));
            java.util.concurrent.CompletableFuture<List<Map<String, String>>> szFuture =
                    java.util.concurrent.CompletableFuture.supplyAsync(() -> dataSource.fetchMarketIndexTrendDays("0.399001", 10));
            List<Map<String, String>> shTrend = shFuture.join();
            List<Map<String, String>> szTrend = szFuture.join();

            // 2. 快照日 = “今日实时成交额”实际对应的交易日（非交易时段为最近交易日）
            String snapshotDate = getSnapshotDateFromTrend(shTrend);
            if (snapshotDate.isEmpty() && szTrend != null) {
                snapshotDate = getSnapshotDateFromTrend(szTrend);
            }
            if (snapshotDate.isEmpty()) {
                return ApiResponse.ok(Map.of("prevSameTimeTotal", 0, "prevDate", ""));
            }

            // 3. 盘中且快照日就是今天 → 同时刻对比；否则（收盘/非交易时段）→ 上一交易日全天收盘对比
            java.time.LocalTime now = java.time.LocalTime.now();
            String currentTime = now.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));
            String today = java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd"));
            boolean sameTimeMode = tradingDayUtil.isTradingHours() && today.equals(snapshotDate);
            String compareType = sameTimeMode ? "same-time" : "full-day";

            // 4. 上一交易日 = 快照日之前最近的一个交易日
            String prevDate = getPrevTradingDateFromTrend(shTrend, snapshotDate);
            if (prevDate.isEmpty() && szTrend != null) {
                prevDate = getPrevTradingDateFromTrend(szTrend, snapshotDate);
            }
            if (prevDate.isEmpty()) {
                return ApiResponse.ok(Map.of("prevSameTimeTotal", 0, "prevDate", ""));
            }

            // 5. 按口径取值：同时刻取分时该时刻累计值，全天取分时最后一笔累计值
            double shAmount;
            double szAmount;
            if (sameTimeMode) {
                shAmount = getAmountAtTimeOfDate(shTrend, prevDate, currentTime);
                szAmount = getAmountAtTimeOfDate(szTrend, prevDate, currentTime);
            } else {
                shAmount = getLastAmountOfDate(shTrend, prevDate);
                szAmount = getLastAmountOfDate(szTrend, prevDate);
            }

            // 6. 兜底：分时趋势数据缺失时退回历史分钟K线
            String prevDateCompact = prevDate.replace("-", "");
            if (shAmount <= 0 || szAmount <= 0) {
                if (shAmount <= 0) {
                    shAmount = sameTimeMode
                            ? getAmountAtTime(dataSource.fetchMarketIndexMinuteKline("1.000001", prevDateCompact), currentTime)
                            : getLastAmount(dataSource.fetchMarketIndexMinuteKline("1.000001", prevDateCompact));
                }
                if (szAmount <= 0) {
                    szAmount = sameTimeMode
                            ? getAmountAtTime(dataSource.fetchMarketIndexMinuteKline("0.399001", prevDateCompact), currentTime)
                            : getLastAmount(dataSource.fetchMarketIndexMinuteKline("0.399001", prevDateCompact));
                }
            }

            Map<String, Object> result = new java.util.LinkedHashMap<>();
            // 分时数据单位是元，转为万元（与大盘指数API一致）
            result.put("prevSameTimeTotal", (shAmount + szAmount) / 10000);
            result.put("prevDate", prevDate);
            result.put("currentTime", currentTime);
            result.put("compareType", compareType);
            result.put("snapshotDate", snapshotDate);
            log.info("上一交易日({}){}({})成交额: {}万元", prevDate, compareType, currentTime, (shAmount + szAmount) / 10000);
            redisCacheService.setWithTradingAware(cacheKey, result, CACHE_TTL_SECONDS, TimeUnit.SECONDS);
            return ApiResponse.ok(result);
        } catch (Exception e) {
            log.warn("Failed to fetch previous day same-time amount: {}", e.getMessage());
            return ApiResponse.ok(Map.of("prevSameTimeTotal", 0, "prevDate", "", "compareType", "full-day"));
        }
    }

    /**
     * 获取沪深两市主力资金流向汇总
     *
     * <p>以互斥全覆盖的行业板块主力资金字段（净流入/流入/流出，单位：万元）求和，
     * 得到全市场口径的主力资金动向。正值表示主力净流入，负值表示主力净流出。</p>
     *
     * @return totalNetInflowWan（净流入，正=流入/负=流出）/ totalInflowWan（流入）/ totalOutflowWan（流出）/ snapshotDate
     */
    @Operation(summary = "获取沪深两市主力资金流向汇总",
            description = "净流入 / 流入 / 流出（单位万元），基于行业板块主力资金字段求和（互斥全覆盖）")
    @GetMapping("/indices/fund-flow")
    public ApiResponse<Map<String, Object>> getMarketFundFlow() {
        String cacheKey = "market:indices:fund-flow";
        Map<String, Object> cached = redisCacheService.get(cacheKey, new TypeReference<Map<String, Object>>() {});
        if (cached != null) {
            return ApiResponse.ok(cached);
        }
        Map<String, String> flow = dataSource.fetchMarketFundFlowSummary();
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("totalNetInflowWan", Long.parseLong(flow.getOrDefault("totalNetInflowWan", "0")));
        result.put("totalInflowWan", Long.parseLong(flow.getOrDefault("totalInflowWan", "0")));
        result.put("totalOutflowWan", Long.parseLong(flow.getOrDefault("totalOutflowWan", "0")));
        result.put("snapshotDate", flow.getOrDefault("snapshotDate", ""));
        redisCacheService.setWithTradingAware(cacheKey, result, CACHE_TTL_SECONDS, TimeUnit.SECONDS);
        return ApiResponse.ok(result);
    }

    /**
     * 获取 A 股成交额汇总（同花顺风格：今日实时 / 预测全天 / 5日均额 / 60日均额）
     *
     * <p>数据来源：</p>
     * <ul>
     *   <li><b>日线成交额</b>：同花顺 {@code d.10jqka.com.cn/v6/line/hs_(代码前缀)/01/last.js}，
     *   一次返回最近约 140 个交易日的真实成交额（元），拼接沪、深两市场后按日期合并，
     *   用于统计 5 日均额与 60 日均额。</li>
     *   <li><b>今日实时成交额</b>：盘中调用大盘指数实时接口（万元），非交易时段取快照日全天值。</li>
     * </ul>
     *
     * <p>预测全天成交额（forecastTotalWan）：</p>
     * <ul>
     *   <li><b>盘中</b>：今日实时成交额 ÷ 已交易分钟数 × 全天分钟数（240 分钟）线性外推</li>
     *   <li><b>收盘/非交易时段</b>：直接使用快照日全天实际成交额</li>
     * </ul>
     *
     * @return 包含今日实时（万元）、预测全天（万元）、5日均额（万元）、60日均额（万元）的 Map
     */
    @Operation(summary = "获取A股成交额汇总（同花顺风格）",
            description = "今日实时成交额、预测全天成交额、5日均额、60日均额（单位万元），基于同花顺140个交易日日线数据")
    @GetMapping("/indices/turnover-summary")
    public ApiResponse<Map<String, Object>> getTurnoverSummary() {
        String cacheKey = "market:indices:turnover-summary";
        Map<String, Object> cached = redisCacheService.get(cacheKey, new TypeReference<Map<String, Object>>() {});
        if (cached != null) {
            return ApiResponse.ok(cached);
        }
        try {
            // 1. 沪、深日线成交额（同花顺，单位：元），按日期升序（并行获取，避免串行等待两次约 300ms 的外部请求）
            java.util.concurrent.CompletableFuture<List<Map<String, String>>> shDailyFuture =
                    java.util.concurrent.CompletableFuture.supplyAsync(() -> dataSource.fetchMarketIndexDailyAmounts("1.000001"));
            java.util.concurrent.CompletableFuture<List<Map<String, String>>> szDailyFuture =
                    java.util.concurrent.CompletableFuture.supplyAsync(() -> dataSource.fetchMarketIndexDailyAmounts("0.399001"));
            List<Map<String, String>> shDaily = shDailyFuture.join();
            List<Map<String, String>> szDaily = szDailyFuture.join();

            // 2. 按日期合并两市成交额
            Map<String, Double> byDate = new java.util.TreeMap<>();
            for (Map<String, String> d : shDaily) {
                try {
                    double amt = Double.parseDouble(d.getOrDefault("amount", "0"));
                    if (amt > 0) byDate.put(d.get("date"), amt);
                } catch (NumberFormatException | NullPointerException ignored) {}
            }
            for (Map<String, String> d : szDaily) {
                try {
                    double amt = Double.parseDouble(d.getOrDefault("amount", "0"));
                    if (amt <= 0) continue;
                    String date = d.get("date");
                    byDate.merge(date, amt, Double::sum);
                } catch (NumberFormatException | NullPointerException ignored) {}
            }
            if (byDate.isEmpty()) {
                return ApiResponse.ok(Map.of("forecastTotalWan", 0, "avg5Wan", 0, "avg60Wan", 0, "snapshotDate", ""));
            }

            // 3. 快照日 = 日线数据中最晚一个交易日（盘中同花顺日线可能尚未收录今日记录）
            List<String> dates = new java.util.ArrayList<>(byDate.keySet());
            String snapshotDate = dates.get(dates.size() - 1);

            // 4. 盘中判断：以交易时段为准（今日为交易日且正处于 9:25-15:00 连续区间）。
            //    注意：不同于 prev-same-time 依赖腾讯分时（含今日），
            //    同花顺日线在盘中可能不含今日记录，因此不能强制要求快照日等于今日。
            String today = java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd"));
            boolean inTradingHours = tradingDayUtil.isTradingHours();

            // 5. 今日实时成交额（万元）：盘中用实时汇总，非交易时段用快照日实际值
            double todayWan;
            double forecastWan;
            if (inTradingHours) {
                todayWan = getAStockRealtimeAmountWan();
                long elapsedMin = elapsedTradingMinutes();
                forecastWan = elapsedMin > 0 ? todayWan / elapsedMin * A_STOCK_TRADING_MINUTES : todayWan;
            } else {
                todayWan = byDate.get(snapshotDate) / 10000.0;
                forecastWan = todayWan;
            }

            // 6. 5日/60日均额（万元）：盘中且日线已收录今日记录时排除今日（未收盘不参与均额），
            //    否则均额统计不包含今日，使用全部已有完整交易日数据
            boolean hasTodayInDaily = today.equals(snapshotDate);
            int endExclusive = (inTradingHours && hasTodayInDaily) ? dates.size() - 1 : dates.size();
            double avg5Wan = averageOfLastN(byDate, dates, endExclusive, 5) / 10000.0;
            double avg60Wan = averageOfLastN(byDate, dates, endExclusive, 60) / 10000.0;

            Map<String, Object> result = new java.util.LinkedHashMap<>();
            result.put("todayTotalWan", todayWan);
            result.put("forecastTotalWan", forecastWan);
            result.put("avg5Wan", avg5Wan);
            result.put("avg60Wan", avg60Wan);
            result.put("snapshotDate", snapshotDate);
            result.put("inTradingHours", inTradingHours);
            log.info("成交额汇总: 预测{}万 5日均{}万 60日均{}万 (基准{})", forecastWan, avg5Wan, avg60Wan, snapshotDate);
            redisCacheService.setWithTradingAware(cacheKey, result, CACHE_TTL_SECONDS, TimeUnit.SECONDS);
            return ApiResponse.ok(result);
        } catch (Exception e) {
            log.warn("Failed to fetch turnover summary: {}", e.getMessage());
            return ApiResponse.ok(Map.of("forecastTotalWan", 0, "avg5Wan", 0, "avg60Wan", 0, "snapshotDate", ""));
        }
    }

    /** A股全天交易时长（分钟）：9:30-11:30 与 13:00-15:00 共 240 分钟 */
    private static final long A_STOCK_TRADING_MINUTES = 240;

    /**
     * 取沪深指数实时行情汇总成交额（万元，与预存接口单位一致）
     */
    private double getAStockRealtimeAmountWan() {
        double total = 0;
        for (Map<String, String> idx : dataSource.fetchMarketIndices()) {
            String secid = idx.get("secid");
            if (!"1.000001".equals(secid) && !"0.399001".equals(secid)) continue;
            try {
                total += Double.parseDouble(idx.get("amount"));
            } catch (NumberFormatException | NullPointerException ignored) {}
        }
        return total;
    }

    /**
     * 当前已进行交易的分钟数（A股，9:30-11:30 与 13:00-15:00，共 240 分钟）
     */
    private long elapsedTradingMinutes() {
        java.time.LocalTime now = java.time.LocalTime.now(java.time.ZoneId.of("Asia/Shanghai"));
        if (now.isBefore(java.time.LocalTime.of(9, 30))) return 0;
        if (now.isBefore(java.time.LocalTime.of(11, 30))) {
            return java.time.Duration.between(java.time.LocalTime.of(9, 30), now).toMinutes();
        }
        if (now.isBefore(java.time.LocalTime.of(13, 0))) return 120;
        if (now.isBefore(java.time.LocalTime.of(15, 0))) {
            return 120 + java.time.Duration.between(java.time.LocalTime.of(13, 0), now).toMinutes();
        }
        return A_STOCK_TRADING_MINUTES;
    }

    /**
     * 计算按日期升序排列的系列中最近 N 个交易日成交额之和的平均值（含日期起始），
     * 不足 N 时取实际个数；endExclusive 为不含结束位置的索引。
     */
    private double averageOfLastN(Map<String, Double> byDate, List<String> dates, int endExclusive, int n) {
        if (dates == null || dates.isEmpty() || endExclusive <= 0) return 0;
        int start = Math.max(0, endExclusive - n);
        double sum = 0;
        for (int i = start; i < endExclusive; i++) {
            Double amt = byDate.get(dates.get(i));
            if (amt != null) sum += amt;
        }
        int count = endExclusive - start;
        return count == 0 ? 0 : sum / count;
    }

    /**
     * 获取重仓股排行
     *
     * <p>返回被最多基金持有的股票排行，缓存 30 分钟。</p>
     *
     * @param limit 返回数量，默认 30
     * @return 重仓股排行列表
     */
    @Operation(summary = "重仓股排行", description = "获取被最多基金持有的股票排行")
    @GetMapping("/top-holdings")
    public ApiResponse<List<Map<String, Object>>> getTopHoldings(
            @Parameter(description = "返回数量") @RequestParam(defaultValue = "30") int limit) {
        String cacheKey = "market:top-holdings:" + limit;
        // 尝试从 Redis 获取缓存
        List<Map<String, Object>> cached = redisCacheService.get(cacheKey, new com.fasterxml.jackson.core.type.TypeReference<List<Map<String, Object>>>() {});
        if (cached != null) {
            return ApiResponse.ok(cached);
        }
        try {
            List<Map<String, Object>> result = positionPenetrationService.getTopHoldings(limit);
            // 缓存30分钟
            redisCacheService.set(cacheKey, result, 30, java.util.concurrent.TimeUnit.MINUTES);
            return ApiResponse.ok(result);
        } catch (Exception e) {
            log.warn("获取重仓股排行失败: {}", e.getMessage());
            return ApiResponse.ok(List.of());
        }
    }

    /**
     * 取分时数据列表中最后一条（时间不超过 untilTime）的累计成交额
     * <p>
     * <b>关键口径</b>：东方财富、腾讯分钟K线的 amount 字段均为<b>当日累计成交额</b>（元），
     * 而非单分钟增量。因此只需“取目标时刻对应的最后一条值”，绝不能对每条记录累加，
     * 否则结果会按分钟数翻倍（如 242 条会累加成 13466 亿）。
     * </p>
     *
     * @param minuteData 分时数据列表
     * @param untilTime  截止时间（HH:mm 格式）
     * @return 目标时刻的累计成交额（元）；无数据返回 0
     */
    private double getAmountAtTime(List<Map<String, String>> minuteData, String untilTime) {
        if (minuteData == null || minuteData.isEmpty()) return 0;
        double last = 0;
        for (Map<String, String> point : minuteData) {
            String dateTime = point.get("date"); // 格式: "2026-06-04 09:31"
            if (dateTime == null || dateTime.length() < 16) continue;
            String time = dateTime.substring(11, 16); // 提取 HH:mm
            if (time.compareTo(untilTime) > 0) break;
            try {
                double amt = Double.parseDouble(point.get("amount"));
                // amount 本身就是累计值，直接覆盖为最新累计值（而非累加）
                last = amt;
            } catch (NumberFormatException | NullPointerException ignored) {}
        }
        return last;
    }

    /**
     * 取分时数据最后一条记录的累计成交额（即全天总额，单位：元）
     */
    private double getLastAmount(List<Map<String, String>> minuteData) {
        if (minuteData == null || minuteData.isEmpty()) return 0;
        for (int i = minuteData.size() - 1; i >= 0; i--) {
            try {
                double amt = Double.parseDouble(minuteData.get(i).get("amount"));
                if (amt > 0) return amt;
            } catch (NumberFormatException | NullPointerException ignored) {}
        }
        return 0;
    }

    /**
     * 从多日分时数据中找出上一交易日日期（最晚一个不等于今日的日期）
     */
    private String getPrevTradingDateFromTrend(List<Map<String, String>> trendData) {
        String today = java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd"));
        return getPrevTradingDateFromTrend(trendData, today);
    }

    /**
     * 从多日分时数据中找出指定基准日期之前最近的一个交易日（即“上一交易日”）
     *
     * @param trendData 多日分时数据
     * @param baseDate  基准日期（yyyy-MM-dd），返回的日期必严格早于基准日期
     */
    private String getPrevTradingDateFromTrend(List<Map<String, String>> trendData, String baseDate) {
        if (trendData == null || trendData.isEmpty() || baseDate == null || baseDate.isEmpty()) return "";
        String prevDate = "";
        for (Map<String, String> point : trendData) {
            String date = point.get("date");
            if (date == null || date.isEmpty()) continue;
            if (date.compareTo(baseDate) >= 0) continue; // 排除基准日及之后的日期
            if (date.compareTo(prevDate) > 0) prevDate = date;
        }
        return prevDate;
    }

    /**
     * 从多日分时数据中找出最新的快照日期（即“今日实时成交额”实际对应的交易日），
     * 非交易时段返回最近一个交易日
     */
    private String getSnapshotDateFromTrend(List<Map<String, String>> trendData) {
        if (trendData == null || trendData.isEmpty()) return "";
        String latest = "";
        for (Map<String, String> point : trendData) {
            String date = point.get("date");
            if (date == null || date.isEmpty()) continue;
            if (date.compareTo(latest) > 0) latest = date;
        }
        return latest;
    }

    /**
     * 取多日分时数据中指定日期最后一笔的累计成交额（即全天总额，单位：元）
     */
    private double getLastAmountOfDate(List<Map<String, String>> trendData, String targetDate) {
        if (trendData == null || trendData.isEmpty()) return 0;
        double last = 0;
        for (Map<String, String> point : trendData) {
            if (!targetDate.equals(point.get("date"))) continue;
            try {
                double amt = Double.parseDouble(point.get("amount"));
                if (amt > 0) last = amt; // 直接覆盖为最新累计值
            } catch (NumberFormatException | NullPointerException ignored) {}
        }
        return last;
    }

    /**
     * 取多日分时数据中指定日期在该时刻的累计成交额（单位：元）
     *
     * @param trendData  多日分时数据，每条包含 date（yyyy-MM-dd）、time（HH:mm）、amount
     * @param targetDate 目标日期（上一交易日）
     * @param untilTime  截止时间（HH:mm 格式）
     */
    private double getAmountAtTimeOfDate(List<Map<String, String>> trendData, String targetDate, String untilTime) {
        if (trendData == null || trendData.isEmpty()) return 0;
        double last = 0;
        for (Map<String, String> point : trendData) {
            if (!targetDate.equals(point.get("date"))) continue;
            String time = point.get("time");
            if (time == null || time.length() < 5) continue;
            if (time.compareTo(untilTime) > 0) break;
            try {
                double amt = Double.parseDouble(point.get("amount"));
                last = amt; // amount 是累计值，直接覆盖为最新累计值（而非累加）
            } catch (NumberFormatException | NullPointerException ignored) {}
        }
        return last;
    }

    /**
     * 从日K线数据中取指定日期的 amount 字段（东财对指数日K返回 0、腾讯兜底硬编码 0，通常不可用）
     */
    private double getDayAmountOf(List<Map<String, String>> kline, String targetDate) {
        if (kline == null) return 0;
        for (Map<String, String> day : kline) {
            if (targetDate.equals(day.get("date"))) {
                try {
                    return Double.parseDouble(day.getOrDefault("amount", "0"));
                } catch (NumberFormatException ignored) {}
                return 0;
            }
        }
        return 0;
    }
}