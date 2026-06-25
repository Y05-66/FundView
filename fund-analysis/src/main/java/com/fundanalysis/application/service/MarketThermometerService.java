package com.fundanalysis.application.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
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

/**
 * 市场温度计服务
 * <p>
 * 通过多维度指标综合评估当前 A 股市场所处的情绪阶段，
 * 为投资者提供仓位参考建议。
 * <p>
 * 评估维度：
 * <ul>
 *   <li>全市场PE百分位 —— 以股票型/混合型基金近期涨幅分布作为市场估值代理</li>
 *   <li>股债利差（FED Model）—— 股票盈利收益率与国债收益率之差</li>
 *   <li>市场情绪 —— 基于近期波动率和涨跌比</li>
 * </ul>
 * 综合温度取值 0-100，对应"极度恐惧"到"极度贪婪"五档。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MarketThermometerService {

    private final FundNavMapper fundNavMapper;
    private final FundInfoMapper fundInfoMapper;

    /** 10年期国债收益率代理值（年化），后续可接入真实数据 */
    private static final BigDecimal BOND_YIELD_PROXY = new BigDecimal("0.025");

    /** 结果缓存：5分钟有效期 */
    private volatile Map<String, Object> cachedResult = null;
    private volatile long cacheTime = 0;
    private static final long CACHE_TTL = 5 * 60 * 1000;

    /** 股票型基金代码缓存：避免每次查询重复执行子查询 */
    private volatile List<String> stockFundCodes = null;
    private volatile long stockFundCodesCacheTime = 0;
    private static final long FUND_CODES_CACHE_TTL = 60 * 60 * 1000; // 1小时

    /** 获取缓存的股票型基金代码列表（用于替代重复子查询） */
    private List<String> getStockFundCodes() {
        if (stockFundCodes == null || System.currentTimeMillis() - stockFundCodesCacheTime > FUND_CODES_CACHE_TTL) {
            List<FundInfoEntity> funds = fundInfoMapper.selectList(
                    new QueryWrapper<FundInfoEntity>().eq("fund_type", 1).select("fund_code"));
            stockFundCodes = funds.stream().map(FundInfoEntity::getFundCode).toList();
            stockFundCodesCacheTime = System.currentTimeMillis();
            log.info("刷新股票型基金代码缓存: {} 只", stockFundCodes.size());
        }
        return stockFundCodes;
    }

    /** 各维度权重：PE百分位40%、股债利差35%、情绪25% */
    private static final double WEIGHT_PE = 0.40;
    private static final double WEIGHT_SPREAD = 0.35;
    private static final double WEIGHT_SENTIMENT = 0.25;

    /**
     * 获取市场温度综合数据
     *
     * @return 包含 temperature、pePercentile、stockBondSpread、sentiment、
     *         suggestedPosition、description、indicators 的结果 Map
     */
    public Map<String, Object> getMarketTemperature() {
        // 检查缓存
        if (cachedResult != null && System.currentTimeMillis() - cacheTime < CACHE_TTL) {
            log.debug("返回缓存的市场温度数据");
            return cachedResult;
        }
        log.info("开始计算市场温度...");

        // 预热股票型基金代码缓存
        getStockFundCodes();

        // 并行计算三个维度，减少总耗时
        java.util.concurrent.CompletableFuture<BigDecimal> peFuture =
                java.util.concurrent.CompletableFuture.supplyAsync(this::calculatePePercentile);
        java.util.concurrent.CompletableFuture<BigDecimal> spreadFuture =
                java.util.concurrent.CompletableFuture.supplyAsync(this::calculateStockBondSpread);
        java.util.concurrent.CompletableFuture<BigDecimal> sentimentFuture =
                java.util.concurrent.CompletableFuture.supplyAsync(this::calculateSentimentScore);

        java.util.concurrent.CompletableFuture.allOf(peFuture, spreadFuture, sentimentFuture).join();

        BigDecimal pePercentile = peFuture.join();
        BigDecimal stockBondSpread = spreadFuture.join();
        BigDecimal sentimentScore = sentimentFuture.join();
        log.info("PE百分位: {}, 股债利差: {}, 情绪: {}", pePercentile, stockBondSpread, sentimentScore);

        // 4. 加权计算综合温度（0-100）
        double rawTemp = pePercentile.doubleValue() * WEIGHT_PE
                + mapSpreadToScore(stockBondSpread).doubleValue() * WEIGHT_SPREAD
                + sentimentScore.doubleValue() * WEIGHT_SENTIMENT;
        int temperature = (int) Math.round(Math.max(0, Math.min(100, rawTemp)));

        // 5. 情绪档位和建议仓位
        String sentiment = getSentimentLabel(temperature);
        String suggestedPosition = getSuggestedPosition(temperature);
        String description = getDescription(temperature, pePercentile, stockBondSpread, sentimentScore);

        // 6. 组装指标明细
        List<Map<String, Object>> indicators = buildIndicators(pePercentile, stockBondSpread, sentimentScore);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("temperature", temperature);
        result.put("pePercentile", pePercentile.setScale(2, RoundingMode.HALF_UP));
        result.put("stockBondSpread", stockBondSpread.multiply(new BigDecimal("100")).setScale(2, RoundingMode.HALF_UP));
        result.put("sentiment", sentiment);
        result.put("suggestedPosition", suggestedPosition);
        result.put("description", description);
        result.put("indicators", indicators);

        log.info("市场温度计算完成: temperature={}, sentiment={}", temperature, sentiment);

        // 写入缓存
        cachedResult = result;
        cacheTime = System.currentTimeMillis();

        return result;
    }

    // ========== 内部计算方法 ==========

    /**
     * 全市场PE百分位（代理方法）
     * <p>
     * 用SQL直接按日期聚合计算每日平均涨幅，避免加载大量数据到内存。
     */
    private BigDecimal calculatePePercentile() {
        try {
            // 直接用SQL按日期分组计算每日平均涨幅
            List<Map<String, Object>> dailyAvgs = fundNavMapper.selectMaps(
                    new QueryWrapper<FundNavEntity>()
                            .select("nav_date", "AVG(daily_return) as avg_return")
                            .eq("is_estimate", 0)
                            .isNotNull("daily_return")
                            .ge("nav_date", LocalDate.now().minusDays(12))
                            .in("fund_code", getStockFundCodes())
                            .groupBy("nav_date")
                            .orderByDesc("nav_date")
                            .last("LIMIT 10"));

            if (dailyAvgs.size() < 2) {
                return new BigDecimal("50");
            }

            List<Double> avgList = dailyAvgs.stream()
                    .map(r -> {
                        try { return new BigDecimal(r.get("avg_return").toString()).doubleValue(); }
                        catch (Exception e) { return 0.0; }
                    })
                    .sorted()
                    .toList();

            double latest = avgList.get(avgList.size() - 1);
            long belowCount = avgList.stream().filter(v -> v <= latest).count();
            double percentile = (double) belowCount / avgList.size() * 100.0;
            percentile = Math.max(0, Math.min(100, percentile));
            return new BigDecimal(String.valueOf(percentile)).setScale(2, RoundingMode.HALF_UP);
        } catch (Exception e) {
            log.warn("计算PE百分位失败: {}", e.getMessage());
            return new BigDecimal("50");
        }
    }

    /**
     * 股债利差（FED Model）
     * <p>
     * 用股票型基金近1年平均涨幅折算年化盈利收益率，减去10年国债收益率代理值。
     * 利差为正且越大，说明股票相对债券更有吸引力（温度偏低，适合加仓）。
     */
    private BigDecimal calculateStockBondSpread() {
        try {
            // 先获取最新日期
            FundNavEntity maxDateNav = fundNavMapper.selectOne(
                    new QueryWrapper<FundNavEntity>()
                            .select("MAX(nav_date) as nav_date")
                            .eq("is_estimate", 0));
            LocalDate latestDate = maxDateNav != null ? maxDateNav.getNavDate() : LocalDate.now();
            LocalDate yearAgoDate = latestDate.minusYears(1);

            // 拆分为两个独立查询，利用索引避免全表扫描
            Map<String, Object> latestRow = fundNavMapper.selectMaps(
                    new QueryWrapper<FundNavEntity>()
                            .select("AVG(unit_nav) as avg_nav")
                            .eq("nav_date", latestDate)
                            .in("fund_code", getStockFundCodes())
                            .last("LIMIT 1"))
                    .stream().findFirst().orElse(null);

            Map<String, Object> yearAgoRow = fundNavMapper.selectMaps(
                    new QueryWrapper<FundNavEntity>()
                            .select("AVG(unit_nav) as avg_nav")
                            .eq("nav_date", yearAgoDate)
                            .in("fund_code", getStockFundCodes())
                            .last("LIMIT 1"))
                    .stream().findFirst().orElse(null);

            if (latestRow == null || latestRow.get("avg_nav") == null ||
                yearAgoRow == null || yearAgoRow.get("avg_nav") == null) {
                return BigDecimal.ZERO;
            }

            double latestAvg = new BigDecimal(latestRow.get("avg_nav").toString()).doubleValue();
            double yearAgoAvg = new BigDecimal(yearAgoRow.get("avg_nav").toString()).doubleValue();

            if (yearAgoAvg <= 0 || latestAvg <= 0) {
                return BigDecimal.ZERO;
            }

            double return1y = (latestAvg - yearAgoAvg) / yearAgoAvg;
            BigDecimal earningsYield = new BigDecimal(String.valueOf(return1y))
                    .setScale(4, RoundingMode.HALF_UP);

            BigDecimal spread = earningsYield.subtract(BOND_YIELD_PROXY);
            return spread.setScale(4, RoundingMode.HALF_UP);
        } catch (Exception e) {
            log.warn("计算股债利差失败: {}", e.getMessage());
            return BigDecimal.ZERO;
        }
    }

    /**
     * 市场情绪得分（0-100）
     * <p>
     * 用SQL直接计算每日上涨基金占比和平均涨幅，避免加载大量数据到内存。
     */
    private BigDecimal calculateSentimentScore() {
        try {
            // 按日期聚合：平均涨幅、上涨数量、总数
            List<Map<String, Object>> dailyStats = fundNavMapper.selectMaps(
                    new QueryWrapper<FundNavEntity>()
                            .select("nav_date",
                                    "AVG(daily_return) as avg_return",
                                    "SUM(CASE WHEN daily_return > 0 THEN 1 ELSE 0 END) as rise_count",
                                    "COUNT(*) as total_count")
                            .eq("is_estimate", 0)
                            .isNotNull("daily_return")
                            .ge("nav_date", LocalDate.now().minusDays(8))
                            .in("fund_code", getStockFundCodes())
                            .groupBy("nav_date")
                            .orderByDesc("nav_date")
                            .last("LIMIT 5"));

            if (dailyStats.isEmpty()) {
                return new BigDecimal("50");
            }

            List<Double> riseRatios = new ArrayList<>();
            List<Double> dailyReturns = new ArrayList<>();

            for (Map<String, Object> row : dailyStats) {
                try {
                    double avgReturn = new BigDecimal(row.get("avg_return").toString()).doubleValue();
                    long riseCount = ((Number) row.get("rise_count")).longValue();
                    long totalCount = ((Number) row.get("total_count")).longValue();
                    dailyReturns.add(avgReturn);
                    if (totalCount > 0) {
                        riseRatios.add((double) riseCount / totalCount * 100.0);
                    }
                } catch (Exception ignored) {}
            }

            if (riseRatios.isEmpty()) {
                return new BigDecimal("50");
            }

            double avgRiseRatio = riseRatios.stream().mapToDouble(Double::doubleValue).average().orElse(50);
            double riseScore = 50 + (avgRiseRatio - 50) * 1.5;

            double volatility = calculateVolatility(dailyReturns);
            double volatilityMultiplier = 1.0 + Math.min(volatility * 5, 0.5);

            double sentimentScore = 50 + (riseScore - 50) * volatilityMultiplier;
            sentimentScore = Math.max(0, Math.min(100, sentimentScore));

            return new BigDecimal(String.valueOf(sentimentScore)).setScale(2, RoundingMode.HALF_UP);
        } catch (Exception e) {
            log.warn("计算市场情绪失败: {}", e.getMessage());
            return new BigDecimal("50");
        }
    }

    // ========== 辅助方法 ==========

    /**
     * 计算列表的标准差（波动率代理）
     */
    private double calculateVolatility(List<Double> values) {
        if (values.size() < 2) return 0;
        double mean = values.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        double variance = values.stream()
                .mapToDouble(v -> Math.pow(v - mean, 2))
                .average().orElse(0);
        return Math.sqrt(variance);
    }

    /**
     * 将股债利差映射为 0-100 温度分
     * <p>
     * 利差为正 → 股票有吸引力 → 温度偏低（适合买入）
     * 利差为负 → 债券更有吸引力 → 温度偏高（应谨慎）
     * <p>
     * 映射规则：利差每1%对应25分偏移，基准50分对应利差为0
     */
    private BigDecimal mapSpreadToScore(BigDecimal spread) {
        // spread是小数形式，如0.03表示3%
        // 每1%的利差对应25分
        double score = 50 - spread.doubleValue() * 2500;
        score = Math.max(0, Math.min(100, score));
        return new BigDecimal(String.valueOf(score)).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * 根据温度值返回情绪档位
     */
    private String getSentimentLabel(int temperature) {
        if (temperature < 20) return "极度恐惧";
        if (temperature < 40) return "恐惧";
        if (temperature < 60) return "中性";
        if (temperature < 80) return "贪婪";
        return "极度贪婪";
    }

    /**
     * 根据温度值返回建议仓位
     */
    private String getSuggestedPosition(int temperature) {
        if (temperature < 20) return "建议仓位: 70-90%（极度恐惧，逢低加仓）";
        if (temperature < 40) return "建议仓位: 50-70%（恐惧，可逐步建仓）";
        if (temperature < 60) return "建议仓位: 40-60%（中性，持有观望）";
        if (temperature < 80) return "建议仓位: 20-40%（贪婪，谨慎操作）";
        return "建议仓位: 10-20%（极度贪婪，考虑减仓）";
    }

    /**
     * 生成一句话市场描述
     */
    private String getDescription(int temperature, BigDecimal pePercentile,
                                  BigDecimal spread, BigDecimal sentiment) {
        String sentimentLabel = getSentimentLabel(temperature);
        if (temperature < 20) {
            return String.format("市场处于%s阶段，PE百分位%.0f%%，股债利差%.2f%%，当前是长期布局的良好时机。",
                    sentimentLabel, pePercentile, spread.multiply(new BigDecimal("100")));
        } else if (temperature < 40) {
            return String.format("市场情绪%s，PE百分位%.0f%%，可考虑分批建仓优质基金。",
                    sentimentLabel, pePercentile);
        } else if (temperature < 60) {
            return String.format("市场情绪%s，各项指标处于中性区间，建议保持现有仓位观望。",
                    sentimentLabel);
        } else if (temperature < 80) {
            return String.format("市场情绪%s，PE百分位%.0f%%，注意控制仓位，避免追高。",
                    sentimentLabel, pePercentile);
        } else {
            return String.format("市场处于%s阶段，PE百分位%.0f%%，建议逐步减仓锁定收益。",
                    sentimentLabel, pePercentile);
        }
    }

    /**
     * 构建指标明细列表
     */
    private List<Map<String, Object>> buildIndicators(BigDecimal pePercentile,
                                                       BigDecimal spread,
                                                       BigDecimal sentimentScore) {
        List<Map<String, Object>> indicators = new ArrayList<>();

        // PE百分位指标
        Map<String, Object> peIndicator = new LinkedHashMap<>();
        peIndicator.put("name", "全市场PE百分位");
        peIndicator.put("value", pePercentile.setScale(2, RoundingMode.HALF_UP));
        peIndicator.put("weight", "40%");
        peIndicator.put("description", getPeDescription(pePercentile.doubleValue()));
        indicators.add(peIndicator);

        // 股债利差指标
        Map<String, Object> spreadIndicator = new LinkedHashMap<>();
        spreadIndicator.put("name", "股债利差（FED Model）");
        spreadIndicator.put("value", spread.multiply(new BigDecimal("100")).setScale(2, RoundingMode.HALF_UP));
        spreadIndicator.put("unit", "%");
        spreadIndicator.put("weight", "35%");
        spreadIndicator.put("description", getSpreadDescription(spread));
        indicators.add(spreadIndicator);

        // 市场情绪指标
        Map<String, Object> sentimentIndicator = new LinkedHashMap<>();
        sentimentIndicator.put("name", "市场情绪");
        sentimentIndicator.put("value", sentimentScore.setScale(2, RoundingMode.HALF_UP));
        sentimentIndicator.put("weight", "25%");
        sentimentIndicator.put("description", getSentimentDescription(sentimentScore.doubleValue()));
        indicators.add(sentimentIndicator);

        return indicators;
    }

    private String getPeDescription(double percentile) {
        if (percentile < 20) return "市场估值处于历史低位，具有较高安全边际";
        if (percentile < 40) return "市场估值偏低，中长期配置价值显现";
        if (percentile < 60) return "市场估值处于历史中位水平";
        if (percentile < 80) return "市场估值偏高，注意风险";
        return "市场估值处于历史高位，需警惕回调风险";
    }

    private String getSpreadDescription(BigDecimal spread) {
        if (spread.compareTo(new BigDecimal("0.02")) > 0) {
            return "股债利差较大，股票相对债券极具吸引力";
        } else if (spread.compareTo(BigDecimal.ZERO) > 0) {
            return "股债利差为正，股票具有一定吸引力";
        } else if (spread.compareTo(new BigDecimal("-0.02")) > 0) {
            return "股债利差收窄，股票吸引力下降";
        } else {
            return "股债利差为负，债券相对更具吸引力";
        }
    }

    private String getSentimentDescription(double score) {
        if (score < 20) return "市场极度恐慌，恐慌性抛售可能接近尾声";
        if (score < 40) return "市场情绪低迷，投资者普遍悲观";
        if (score < 60) return "市场情绪中性，多空分歧不大";
        if (score < 80) return "市场情绪乐观，投资者积极参与";
        return "市场极度亢奋，需警惕情绪反转";
    }
}
