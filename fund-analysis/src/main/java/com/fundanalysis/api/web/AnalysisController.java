package com.fundanalysis.api.web;

import com.fundanalysis.api.dto.*;
import com.fundanalysis.application.service.AnalysisService;
import com.fundanalysis.application.service.DataCollectionService;
import com.fundanalysis.application.service.FundDataService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 分析引擎控制器
 *
 * <p>提供基金分析相关的 REST 接口，是基金分析系统的核心分析入口。</p>
 *
 * <p>主要职责：</p>
 * <ul>
 *   <li>基金收益分析（收益率、年化收益、同类排名等）</li>
 *   <li>基金风险分析（波动率、最大回撤、夏普比率等）</li>
 *   <li>基金健康度综合评分</li>
 *   <li>多基金横向对比分析</li>
 * </ul>
 *
 * <p>数据保障机制：收益分析和风险分析需要足够的历史净值数据（至少 30 条记录）。
 * 当数据不足时，会自动触发数据采集，从东方财富补充最近 5 年的净值数据。</p>
 *
 * @see AnalysisService 基金分析业务服务
 * @see FundDataService 基金数据查询服务
 * @see DataCollectionService 数据采集服务
 */
@Slf4j
@Tag(name = "分析引擎", description = "基金分析接口")
@RestController
@RequestMapping("/api/v1/analysis")
@RequiredArgsConstructor
public class AnalysisController {

    /** 基金分析业务服务，负责收益、风险、健康度等分析计算 */
    private final AnalysisService analysisService;

    /** 基金数据查询服务，用于获取净值列表等基础数据 */
    private final FundDataService fundDataService;

    /** 数据采集服务，用于自动补充不足的净值数据 */
    private final DataCollectionService dataCollectionService;

    /** Redis 缓存服务 */
    private final com.fundanalysis.common.util.RedisCacheService redisCacheService;

    /** 分析所需的最少净值数据条数，低于此值将触发自动数据采集 */
    private static final int MIN_NAV_FOR_ANALYSIS = 30;

    /** 分析结果的 Redis 缓存过期时间（分钟） */
    private static final long ANALYSIS_CACHE_MINUTES = 30;

    /**
     * 确保基金有足够的净值数据用于分析
     *
     * <p>用轻量 count 查询判断净值记录数量（而非全量加载），如果少于
     * {@link #MIN_NAV_FOR_ANALYSIS} 条，则自动从东方财富采集最近 5 年的净值数据。
     * 同一基金在 5 分钟内最多触发一次采集，避免分析接口被频繁调用时反复触发外部拉取。
     * 采集失败不影响后续分析流程，仅记录警告日志。</p>
     *
     * @param code 基金代码
     */
    private void ensureNavData(String code) {
        Long count = fundDataService.countNav(code);
        if (count == null || count < MIN_NAV_FOR_ANALYSIS) {
            String throttleKey = "nav-collect-throttle:" + code;
            Boolean ok = redisCacheService.setIfAbsent(throttleKey, "1", 5, java.util.concurrent.TimeUnit.MINUTES);
            if (Boolean.TRUE.equals(ok)) {
                try {
                    log.info("基金 {} 净值数据不足，自动采集中...", code);
                    dataCollectionService.collectFundNav(code, LocalDate.now().minusYears(5));
                } catch (Exception e) {
                    log.warn("分析用净值数据自动采集失败 {}: {}", code, e.getMessage());
                }
            }
        }
    }

    /**
     * 获取基金收益分析
     *
     * <p>分析基金的收益表现，包括但不限于：</p>
     * <ul>
     *   <li>近 1 月/3 月/6 月/1 年/3 年/5 年收益率</li>
     *   <li>年化收益率</li>
     *   <li>成立以来收益率</li>
     *   <li>同类基金排名百分位</li>
     * </ul>
     *
     * <p>调用前会自动检查净值数据充足性，不足时自动采集。分析结果缓存30分钟，
     * 净值数据按日更新，该时效可接受。</p>
     *
     * @param code 基金代码（如 "000001"）
     * @return 收益分析结果
     */
    @Operation(summary = "收益分析", description = "获取基金的收益分析数据，数据不足时自动抓取")
    @GetMapping("/{code}/performance")
    public ApiResponse<PerformanceDto> getPerformance(
            @Parameter(description = "基金代码") @PathVariable String code) {
        String cacheKey = "analysis:" + code + ":performance";
        PerformanceDto cached = redisCacheService.get(cacheKey, PerformanceDto.class);
        if (cached != null) {
            return ApiResponse.ok(cached);
        }
        ensureNavData(code);
        PerformanceDto result = analysisService.getPerformance(code);
        redisCacheService.set(cacheKey, result, ANALYSIS_CACHE_MINUTES, java.util.concurrent.TimeUnit.MINUTES);
        return ApiResponse.ok(result);
    }

    /**
     * 获取基金风险指标
     *
     * <p>分析基金的风险特征，包括但不限于：</p>
     * <ul>
     *   <li>年化波动率（标准差）</li>
     *   <li>最大回撤及最大回撤持续时间</li>
     *   <li>夏普比率（Sharpe Ratio，基于无风险利率 2.5%）</li>
     *   <li>索提诺比率（Sortino Ratio）</li>
     *   <li>贝塔系数（Beta）</li>
     * </ul>
     *
     * <p>调用前会自动检查净值数据充足性，不足时自动采集。分析结果缓存30分钟，
     * 净值数据按日更新，该时效可接受。</p>
     *
     * @param code 基金代码（如 "000001"）
     * @return 风险指标分析结果
     */
    @Operation(summary = "风险分析", description = "获取基金的风险指标数据，数据不足时自动抓取")
    @GetMapping("/{code}/risk")
    public ApiResponse<RiskMetricsDto> getRiskMetrics(
            @Parameter(description = "基金代码") @PathVariable String code) {
        String cacheKey = "analysis:" + code + ":risk";
        RiskMetricsDto cached = redisCacheService.get(cacheKey, RiskMetricsDto.class);
        if (cached != null) {
            return ApiResponse.ok(cached);
        }
        ensureNavData(code);
        RiskMetricsDto result = analysisService.getRiskMetrics(code);
        redisCacheService.set(cacheKey, result, ANALYSIS_CACHE_MINUTES, java.util.concurrent.TimeUnit.MINUTES);
        return ApiResponse.ok(result);
    }

    /**
     * 获取基金健康度综合评分
     *
     * <p>基于多个维度对基金进行综合健康度评估，包括收益能力、风险控制、
     * 稳定性、基金经理能力等方面，最终给出 0-100 的综合评分。</p>
     *
     * @param code 基金代码（如 "000001"）
     * @return 健康度评分详情，包含各维度得分和综合评分
     */
    @Operation(summary = "健康度评分", description = "获取基金的健康度评分")
    @GetMapping("/{code}/health-score")
    public ApiResponse<HealthScoreDto> getHealthScore(
            @Parameter(description = "基金代码") @PathVariable String code) {
        String cacheKey = "fund:" + code + ":health-score";
        // 尝试从 Redis 获取缓存
        HealthScoreDto cached = redisCacheService.get(cacheKey, HealthScoreDto.class);
        if (cached != null) {
            return ApiResponse.ok(cached);
        }
        HealthScoreDto result = analysisService.getHealthScore(code);
        // 缓存1小时
        redisCacheService.set(cacheKey, result, 1, java.util.concurrent.TimeUnit.HOURS);
        return ApiResponse.ok(result);
    }

    /**
     * 批量获取基金分析数据（收益、风险、健康度）
     *
     * <p>一次性返回所有分析数据，避免多次API调用。只调用一次 ensureNavData，减少数据库查询。
     * 整体结果缓存30分钟，命中时直接返回，避免重复计算。</p>
     *
     * @param code 基金代码
     * @return 包含 performance、risk、healthScore 的 Map
     */
    @Operation(summary = "批量分析", description = "一次性获取收益、风险、健康度分析数据")
    @GetMapping("/{code}/batch")
    public ApiResponse<Map<String, Object>> getBatchAnalysis(
            @Parameter(description = "基金代码") @PathVariable String code) {
        String cacheKey = "analysis:" + code + ":batch";
        Map<String, Object> cached = redisCacheService.get(cacheKey,
                new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
        if (cached != null) {
            return ApiResponse.ok(cached);
        }
        ensureNavData(code);

        Map<String, Object> result = new HashMap<>();
        result.put("performance", analysisService.getPerformance(code));
        result.put("risk", analysisService.getRiskMetrics(code));
        result.put("healthScore", analysisService.getHealthScore(code));

        redisCacheService.set(cacheKey, result, ANALYSIS_CACHE_MINUTES, java.util.concurrent.TimeUnit.MINUTES);
        return ApiResponse.ok(result);
    }

}