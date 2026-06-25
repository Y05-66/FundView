package com.fundanalysis.api.web;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fundanalysis.api.dto.ApiResponse;
import com.fundanalysis.application.port.FundDataSourcePort;
import com.fundanalysis.application.service.PositionPenetrationService;
import com.fundanalysis.common.util.RedisCacheService;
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
        String cacheKey = "market:indices";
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
        try {
            List<Map<String, String>> result = dataSource.fetchMarketIndexTrend(secid);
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
    @Operation(summary = "获取指数今天1分钟K线")
    @GetMapping("/indices/{secid}/minute")
    public ApiResponse<List<Map<String, String>>> getMarketIndexMinute(
            @Parameter(description = "指数secid，如 1.000001") @PathVariable String secid) {
        return ApiResponse.ok(dataSource.fetchMarketIndexMinuteKline(secid));
    }

    /**
     * 获取商品期货实时行情
     *
     * <p>返回黄金、白银、石油等大宗商品期货的实时行情数据。</p>
     *
     * @return 商品期货行情数据列表
     */
    @Operation(summary = "获取商品期货行情", description = "获取黄金、白银、石油等大宗商品期货实时行情")
    @GetMapping("/commodities")
    public ApiResponse<List<Map<String, String>>> getCommodities() {
        String cacheKey = "market:commodities";
        List<Map<String, String>> cached = redisCacheService.get(cacheKey, new TypeReference<List<Map<String, String>>>() {});
        if (cached != null) {
            return ApiResponse.ok(cached);
        }
        List<Map<String, String>> result = dataSource.fetchCommodities();
        // 交易时段30秒，非交易时段2.5分钟
        redisCacheService.setWithTradingAware(cacheKey, result, CACHE_TTL_SECONDS, TimeUnit.SECONDS);
        return ApiResponse.ok(result);
    }

    /**
     * 获取上一个交易日 A 股全天总成交额
     *
     * <p>上证 + 深证上一个交易日全天总成交额（元），用于按时间比例估算同时刻成交额。</p>
     *
     * @return 包含 prevTotal（总成交额）和 prevDate（日期）的 Map
     */
    @Operation(summary = "获取上一个交易日A股成交额", description = "上证+深证上一个交易日全天总成交额（元），用于按时间比例估算同时刻成交额")
    @GetMapping("/indices/prev-amount")
    public ApiResponse<Map<String, Object>> getPreviousDayAmount() {
        try {
            List<Map<String, String>> shKline = dataSource.fetchMarketIndexKline("1.000001", 5);
            List<Map<String, String>> szKline = dataSource.fetchMarketIndexKline("0.399001", 5);

            String today = java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd"));

            // 从后往前找第一个不是今天的日期（即上一个交易日）
            String prevDate = "";
            double prevSh = 0, prevSz = 0;

            for (int i = shKline.size() - 1; i >= 0; i--) {
                if (!today.equals(shKline.get(i).get("date"))) {
                    String amountStr = shKline.get(i).get("amount");
                    if (amountStr != null) {
                        prevSh = Double.parseDouble(amountStr);
                    }
                    prevDate = shKline.get(i).get("date");
                    break;
                }
            }
            for (int i = szKline.size() - 1; i >= 0; i--) {
                if (!today.equals(szKline.get(i).get("date"))) {
                    String amountStr = szKline.get(i).get("amount");
                    if (amountStr != null) {
                        prevSz = Double.parseDouble(amountStr);
                    }
                    break;
                }
            }

            Map<String, Object> result = new java.util.LinkedHashMap<>();
            result.put("prevTotal", prevSh + prevSz);
            result.put("prevDate", prevDate);
            log.info("上一交易日成交额: {} ({})", prevDate, prevSh + prevSz);
            return ApiResponse.ok(result);
        } catch (Exception e) {
            log.warn("Failed to fetch previous day amount: {}", e.getMessage());
            return ApiResponse.ok(Map.of("prevTotal", 0, "prevDate", ""));
        }
    }

    /**
     * 获取上一交易日同时刻 A 股累计成交额
     *
     * <p>通过分时数据获取昨天此刻的累计成交额（万元），用于与今日成交额对比分析。</p>
     *
     * @return 包含 prevSameTimeTotal（同时刻成交额）、prevDate（日期）、currentTime（当前时间）的 Map
     */
    @Operation(summary = "获取上一交易日同时刻A股成交额", description = "通过分时数据获取昨天此刻的累计成交额（元）")
    @GetMapping("/indices/prev-same-time")
    public ApiResponse<Map<String, Object>> getPreviousDaySameTimeAmount() {
        try {
            // 1. 获取上一交易日日期
            List<Map<String, String>> shKline = dataSource.fetchMarketIndexKline("1.000001", 5);
            String today = java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd"));
            String prevDate = "";
            for (int i = shKline.size() - 1; i >= 0; i--) {
                if (!today.equals(shKline.get(i).get("date"))) {
                    prevDate = shKline.get(i).get("date");
                    break;
                }
            }
            if (prevDate.isEmpty()) {
                return ApiResponse.ok(Map.of("prevSameTimeTotal", 0, "prevDate", ""));
            }

            // 2. 获取昨天的分时数据（1分钟K线）
            String prevDateCompact = prevDate.replace("-", "");
            List<Map<String, String>> shMinute = dataSource.fetchMarketIndexMinuteKline("1.000001", prevDateCompact);
            List<Map<String, String>> szMinute = dataSource.fetchMarketIndexMinuteKline("0.399001", prevDateCompact);

            // 3. 获取当前时间 HH:mm，累加到此刻的成交额
            java.time.LocalTime now = java.time.LocalTime.now();
            String currentTime = now.format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"));

            double shAmount = sumAmountUntilTime(shMinute, currentTime);
            double szAmount = sumAmountUntilTime(szMinute, currentTime);

            Map<String, Object> result = new java.util.LinkedHashMap<>();
            // 分时数据单位是元，转为万元（与大盘指数API一致）
            result.put("prevSameTimeTotal", (shAmount + szAmount) / 10000);
            result.put("prevDate", prevDate);
            result.put("currentTime", currentTime);
            log.info("上一交易日({})同时刻({})成交额: {}万元", prevDate, currentTime, (shAmount + szAmount) / 10000);
            return ApiResponse.ok(result);
        } catch (Exception e) {
            log.warn("Failed to fetch previous day same-time amount: {}", e.getMessage());
            return ApiResponse.ok(Map.of("prevSameTimeTotal", 0, "prevDate", ""));
        }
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
     * 累加分时数据到指定时间的成交额
     *
     * @param minuteData 分时数据列表
     * @param untilTime  截止时间（HH:mm 格式）
     * @return 累计成交额
     */
    private double sumAmountUntilTime(List<Map<String, String>> minuteData, String untilTime) {
        double total = 0;
        for (Map<String, String> point : minuteData) {
            String dateTime = point.get("date"); // 格式: "2026-06-04 09:31"
            if (dateTime == null || dateTime.length() < 16) continue;
            String time = dateTime.substring(11, 16); // 提取 HH:mm
            if (time.compareTo(untilTime) > 0) break;
            try {
                total += Double.parseDouble(point.get("amount"));
            } catch (NumberFormatException ignored) {}
        }
        return total;
    }
}
