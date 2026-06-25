package com.fundanalysis.domain.analysis;

import com.fundanalysis.domain.model.FundNav;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * 基金风险指标计算器
 *
 * <p>负责计算基金的各项风险评估指标，用于衡量基金的风险水平和投资性价比：</p>
 * <ul>
 *   <li><b>年化波动率</b>：衡量基金净值的波动程度，基于对数收益率计算</li>
 *   <li><b>最大回撤</b>：基金从历史最高点到最低点的最大跌幅，反映极端风险</li>
 *   <li><b>夏普比率（Sharpe Ratio）</b>：单位风险带来的超额收益，衡量风险调整后收益</li>
 *   <li><b>Beta/Alpha</b>：基金相对于基准的系统性风险暴露（Beta）和超额收益（Alpha）</li>
 *   <li><b>风险等级评定</b>：基于波动率和最大回撤的综合风险评级（R1-R5）</li>
 * </ul>
 *
 * <p>所有计算使用 {@link BigDecimal} 精度为4位小数，年化计算基于每年252个交易日。</p>
 *
 * @see ReturnCalculator 收益率计算器
 * @see HealthScoreCalculator 健康评分计算器（使用本类计算风险维度分数）
 */
@Slf4j
@Component
public class RiskCalculator {

    /** 计算结果的小数精度位数 */
    private static final int SCALE = 4;

    /** 每年交易日数量，用于日度数据年化处理（中国A股市场约252个交易日/年） */
    private static final int TRADING_DAYS_PER_YEAR = 252;

    /**
     * 计算年化波动率
     *
     * <p>波动率是衡量基金净值波动程度的核心指标。波动率越大，基金净值波动越剧烈，
     * 投资风险越高。计算基于对数收益率（Log Returns），相比简单收益率更适合
     * 统计分析（具有可加性和更好的正态性）。</p>
     *
     * <p>计算步骤：</p>
     * <ol>
     *   <li>计算每日对数收益率：r(t) = ln(P(t) / P(t-1))</li>
     *   <li>计算日收益率的均值：mean = avg(r)</li>
     *   <li>计算日收益率方差：variance = avg((r - mean)^2)</li>
     *   <li>计算日波动率：dailyVol = sqrt(variance)</li>
     *   <li>年化：annualizedVol = dailyVol * sqrt(252)</li>
     * </ol>
     *
     * @param navSeries 按日期升序排列的基金净值序列，至少需要10条数据
     * @return 年化波动率（百分比形式），如 15.23 表示 15.23%；数据不足时返回 0
     */
    public BigDecimal calculateVolatility(List<FundNav> navSeries) {
        // 至少需要10个数据点才能得到有意义的统计结果
        if (navSeries == null || navSeries.size() < 10) {
            return BigDecimal.ZERO;
        }

        // 计算每日对数收益率序列
        List<Double> dailyReturns = calculateDailyLogReturns(navSeries);
        if (dailyReturns.isEmpty()) {
            return BigDecimal.ZERO;
        }

        // 计算日收益率均值
        double mean = dailyReturns.stream().mapToDouble(d -> d).average().orElse(0);
        // 计算日收益率方差：variance = E[(X - mean)^2]
        double variance = dailyReturns.stream()
                .mapToDouble(d -> Math.pow(d - mean, 2))
                .average()
                .orElse(0);

        // 日波动率 = 标准差 = sqrt(方差)
        double dailyVol = Math.sqrt(variance);
        // 年化波动率 = 日波动率 * sqrt(年交易日数)
        // 数学原理：独立同分布随机变量的标准差按时间平方根缩放
        double annualizedVol = dailyVol * Math.sqrt(TRADING_DAYS_PER_YEAR);
        // 返回百分比形式（如 15.23 表示 15.23%），与 calculateMaxDrawdown 等方法一致
        return BigDecimal.valueOf(annualizedVol * 100).setScale(SCALE, RoundingMode.HALF_UP);
    }

    /**
     * 计算最大回撤
     *
     * <p>最大回撤是指基金净值从历史最高点下跌到最低点的最大幅度，
     * 是衡量基金极端风险（下行风险）的重要指标。最大回撤越大，
     * 说明基金曾经经历过的亏损越严重，投资者可能面临的最大损失越大。</p>
     *
     * <p>计算算法（峰值追踪法）：</p>
     * <ol>
     *   <li>遍历净值序列，维护历史最高净值（peak）</li>
     *   <li>每遇到新高则更新 peak</li>
     *   <li>计算当前回撤 = (peak - 当前净值) / peak * 100</li>
     *   <li>记录全局最大回撤及其起止日期</li>
     * </ol>
     *
     * @param navSeries 按日期升序排列的基金净值序列，至少需要2条数据
     * @return 最大回撤结果，包含最大回撤值（百分比）、起始日期、结束日期和恢复天数
     */
    public MaxDrawdownResult calculateMaxDrawdown(List<FundNav> navSeries) {
        if (navSeries == null || navSeries.size() < 2) {
            return new MaxDrawdownResult(BigDecimal.ZERO, null, null, 0);
        }

        // 初始化最大回撤为0，峰值为第一条有效记录的净值
        BigDecimal maxDrawdown = BigDecimal.ZERO;
        BigDecimal peak = null;
        String peakDate = null;
        String drawdownStart = null;
        String drawdownEnd = null;
        BigDecimal drawdownPeakNav = null;  // 记录最大回撤发生时的峰值净值（用于恢复天数计算）
        int recoveryDays = 0;

        for (FundNav nav : navSeries) {
            // 跳过 unitNav 为 null 或 <= 0 的记录
            if (nav.unitNav() == null || nav.unitNav().compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }

            // 初始化峰值
            if (peak == null) {
                peak = nav.unitNav();
                peakDate = nav.navDate().toString();
                drawdownStart = peakDate;
                drawdownEnd = peakDate;
                drawdownPeakNav = peak;
                continue;
            }

            // 如果当前净值超过历史峰值，更新峰值
            if (nav.unitNav().compareTo(peak) > 0) {
                peak = nav.unitNav();
                peakDate = nav.navDate().toString();
            }

            // 计算当前回撤 = (峰值 - 当前净值) / 峰值 * 100
            BigDecimal drawdown = peak.subtract(nav.unitNav())
                    .divide(peak, SCALE, RoundingMode.HALF_UP)
                    .multiply(BigDecimal.valueOf(100));

            // 如果当前回撤超过历史最大回撤，更新最大回撤记录
            if (drawdown.compareTo(maxDrawdown) > 0) {
                maxDrawdown = drawdown;
                drawdownStart = peakDate;       // 回撤起点：峰值日期
                drawdownPeakNav = peak;         // 记录此时的峰值净值
                drawdownEnd = nav.navDate().toString(); // 回撤终点：最低点日期
            }
        }

        // 计算恢复天数：从回撤结束日期（最低点）向前扫描，找到净值恢复到回撤起点峰值的日期
        if (drawdownStart != null && drawdownEnd != null && drawdownPeakNav != null) {
            java.time.LocalDate endLocalDate = java.time.LocalDate.parse(drawdownEnd);
            for (FundNav nav : navSeries) {
                if (!nav.navDate().isAfter(endLocalDate)) continue;
                if (nav.unitNav() != null && nav.unitNav().compareTo(drawdownPeakNav) >= 0) {
                    recoveryDays = (int) java.time.temporal.ChronoUnit.DAYS.between(endLocalDate, nav.navDate());
                    break;
                }
            }
            // 如果至今未恢复，recoveryDays 保持为 0（表示尚未恢复）
        }

        return new MaxDrawdownResult(maxDrawdown, drawdownStart, drawdownEnd, recoveryDays);
    }

    /**
     * 计算夏普比率（Sharpe Ratio）
     *
     * <p>夏普比率是衡量基金风险调整后收益的经典指标，表示每承担一单位风险
     * 所能获得的超额收益。夏普比率越高，说明基金在同等风险下获得了更高的回报。</p>
     *
     * <p>计算公式：夏普比率 = (年化收益率 - 无风险利率) / 年化波动率</p>
     * <p>其中无风险利率通常使用一年期国债收益率或银行存款利率，
     * 系统默认配置为 2.5%（见 {@code fund.analysis.risk-free-rate}）。</p>
     *
     * <p>参考标准：</p>
     * <ul>
     *   <li>夏普比率 > 1：优秀</li>
     *   <li>夏普比率 0.5~1：良好</li>
     *   <li>夏普比率 0~0.5：一般</li>
     *   <li>夏普比率 < 0：不值得投资（收益低于无风险利率）</li>
     * </ul>
     *
     * @param annualizedReturn 年化收益率（百分比形式），如 12.34 表示 12.34%
     * @param volatility       年化波动率（百分比形式），如 15.23 表示 15.23%
     * @param riskFreeRate     无风险利率（小数形式），如 0.025 表示 2.5%
     * @return 夏普比率；波动率为零时返回 0
     */
    public BigDecimal calculateSharpeRatio(BigDecimal annualizedReturn, BigDecimal volatility, double riskFreeRate) {
        if (annualizedReturn == null || volatility == null || volatility.compareTo(BigDecimal.ZERO) == 0) {
            return BigDecimal.ZERO;
        }

        // 超额收益率 = 年化收益率(%) - 无风险利率(%)，两者均为百分比形式
        BigDecimal excessReturn = annualizedReturn.subtract(BigDecimal.valueOf(riskFreeRate * 100));
        // 夏普比率 = 超额收益率 / 波动率
        return excessReturn.divide(volatility, SCALE, RoundingMode.HALF_UP);
    }

    /**
     * 计算Beta系数和Alpha收益
     *
     * <p>Beta和Alpha是基金相对于业绩基准的风险收益分解指标：</p>
     * <ul>
     *   <li><b>Beta（贝塔系数）</b>：衡量基金相对于基准的系统性风险暴露。
     *       Beta > 1 表示基金波动大于基准，Beta < 1 表示波动小于基准</li>
     *   <li><b>Alpha（阿尔法收益）</b>：衡量基金经理的主动管理能力，
     *       即扣除市场系统性风险后的超额收益。Alpha > 0 表示跑赢基准</li>
     * </ul>
     *
     * <p>计算公式（基于CAPM模型的回归分析）：</p>
     * <ul>
     *   <li>Beta = Cov(Rf, Rb) / Var(Rb)，其中 Rf 为基金收益率，Rb 为基准收益率</li>
     *   <li>Alpha = (E[Rf] - Beta * E[Rb]) * 252，年化处理后的超额收益</li>
     * </ul>
     *
     * @param fundNavs      基金净值序列，至少需要10条数据
     * @param benchmarkNavs 基准（如沪深300）净值序列
     * @return BetaAlphaResult 包含 beta 和 alpha（百分比形式）的结果对象
     */
    public BetaAlphaResult calculateBetaAlpha(List<FundNav> fundNavs, List<FundNav> benchmarkNavs) {
        // 数据校验
        if (fundNavs == null || benchmarkNavs == null || fundNavs.size() < 10) {
            // 默认值：Beta=1（与市场同步），Alpha=0（无超额收益）
            return new BetaAlphaResult(BigDecimal.ONE, BigDecimal.ZERO);
        }

        // 按日期对齐基金和基准的收益率序列，避免数据缺失导致序列错位
        java.util.Map<java.time.LocalDate, Double> fundReturnMap = new java.util.LinkedHashMap<>();
        java.util.Map<java.time.LocalDate, Double> benchReturnMap = new java.util.LinkedHashMap<>();

        // 构建基金日期->收益率映射
        for (int i = 1; i < fundNavs.size(); i++) {
            if (fundNavs.get(i - 1).unitNav() == null || fundNavs.get(i).unitNav() == null) continue;
            double prev = fundNavs.get(i - 1).unitNav().doubleValue();
            double curr = fundNavs.get(i).unitNav().doubleValue();
            if (prev > 0 && curr > 0) {
                fundReturnMap.put(fundNavs.get(i).navDate(), (curr - prev) / prev);
            }
        }
        // 构建基准日期->收益率映射
        for (int i = 1; i < benchmarkNavs.size(); i++) {
            if (benchmarkNavs.get(i - 1).unitNav() == null || benchmarkNavs.get(i).unitNav() == null) continue;
            double prev = benchmarkNavs.get(i - 1).unitNav().doubleValue();
            double curr = benchmarkNavs.get(i).unitNav().doubleValue();
            if (prev > 0 && curr > 0) {
                benchReturnMap.put(benchmarkNavs.get(i).navDate(), (curr - prev) / prev);
            }
        }

        // 取交集日期，确保一一对应
        java.util.List<java.time.LocalDate> commonDates = new java.util.ArrayList<>(fundReturnMap.keySet());
        commonDates.retainAll(benchReturnMap.keySet());
        int minSize = commonDates.size();
        if (minSize < 10) {
            return new BetaAlphaResult(BigDecimal.ONE, BigDecimal.ZERO);
        }

        List<Double> fundReturns = new java.util.ArrayList<>();
        List<Double> benchReturns = new java.util.ArrayList<>();
        for (java.time.LocalDate date : commonDates) {
            fundReturns.add(fundReturnMap.get(date));
            benchReturns.add(benchReturnMap.get(date));
        }

        // 计算各自的均值
        double fundMean = fundReturns.stream().mapToDouble(d -> d).average().orElse(0);
        double benchMean = benchReturns.stream().mapToDouble(d -> d).average().orElse(0);

        // 计算协方差和基准方差
        // Cov(Rf, Rb) = E[(Rf - mean_f) * (Rb - mean_b)]
        // Var(Rb) = E[(Rb - mean_b)^2]
        double covariance = 0;
        double benchVariance = 0;
        for (int i = 0; i < minSize; i++) {
            double fundDiff = fundReturns.get(i) - fundMean;
            double benchDiff = benchReturns.get(i) - benchMean;
            covariance += fundDiff * benchDiff;
            benchVariance += benchDiff * benchDiff;
        }

        // Beta = Cov / Var，基准方差为零时默认为1
        double beta = benchVariance == 0 ? 1.0 : covariance / benchVariance;
        // Alpha = (基金均值收益 - Beta * 基准均值收益) * 252，年化处理
        double alpha = (fundMean - beta * benchMean) * TRADING_DAYS_PER_YEAR;

        return new BetaAlphaResult(
                BigDecimal.valueOf(beta).setScale(SCALE, RoundingMode.HALF_UP),
                BigDecimal.valueOf(alpha * 100).setScale(SCALE, RoundingMode.HALF_UP)
        );
    }

    /**
     * 根据波动率和最大回撤确定风险等级
     *
     * <p>采用五级风险评级体系，综合考虑波动率和最大回撤两个维度：</p>
     * <ul>
     *   <li><b>R1（低风险）</b>：波动率 < 5% 且 最大回撤 < 5%，如货币基金、纯债基金</li>
     *   <li><b>R2（中低风险）</b>：波动率 < 10% 且 最大回撤 < 15%，如一级债基、偏债混合</li>
     *   <li><b>R3（中风险）</b>：波动率 < 15% 且 最大回撤 < 25%，如灵活配置混合基金</li>
     *   <li><b>R4（中高风险）</b>：波动率 < 25% 且 最大回撤 < 40%，如偏股混合基金</li>
     *   <li><b>R5（高风险）</b>：超出R4范围，如行业主题股票基金、杠杆基金</li>
     * </ul>
     *
     * @param volatility  年化波动率（百分比形式），如 12.34 表示 12.34%
     * @param maxDrawdown 最大回撤（百分比形式），如 25.67 表示 25.67%
     * @return 风险等级字符串："R1"~"R5"；参数为null时默认返回 "R3"
     */
    public String determineRiskRating(BigDecimal volatility, BigDecimal maxDrawdown) {
        if (volatility == null || maxDrawdown == null) {
            return "R3";
        }
        double vol = volatility.doubleValue();
        double dd = maxDrawdown.doubleValue();

        if (vol < 5 && dd < 5) return "R1";
        if (vol < 10 && dd < 15) return "R2";
        if (vol < 15 && dd < 25) return "R3";
        if (vol < 25 && dd < 40) return "R4";
        return "R5";
    }

    /**
     * 获取风险等级的中文描述
     *
     * @param rating 风险等级代码，如 "R1"
     * @return 中文描述，如 "低风险"；未知等级返回 "未知"
     */
    public String getRiskRatingDesc(String rating) {
        return switch (rating) {
            case "R1" -> "低风险";
            case "R2" -> "中低风险";
            case "R3" -> "中风险";
            case "R4" -> "中高风险";
            case "R5" -> "高风险";
            default -> "未知";
        };
    }

    /**
     * 计算每日对数收益率序列
     *
     * <p>对数收益率的定义：r(t) = ln(P(t) / P(t-1))</p>
     * <p>相比简单收益率 (P(t)-P(t-1))/P(t-1)，对数收益率具有可加性，
     * 且在统计分析中更接近正态分布，适合用于波动率计算。</p>
     *
     * @param navSeries 按日期升序排列的基金净值序列
     * @return 对数收益率列表，长度比净值序列少1；净值为零或负数时跳过该日
     */
    private List<Double> calculateDailyLogReturns(List<FundNav> navSeries) {
        List<Double> returns = new ArrayList<>();
        for (int i = 1; i < navSeries.size(); i++) {
            // 跳过 unitNav 为 null 的记录
            if (navSeries.get(i - 1).unitNav() == null || navSeries.get(i).unitNav() == null) {
                continue;
            }
            double prev = navSeries.get(i - 1).unitNav().doubleValue();
            double curr = navSeries.get(i).unitNav().doubleValue();
            if (prev > 0 && curr > 0) {
                returns.add(Math.log(curr / prev));
            }
        }
        return returns;
    }

    /**
     * 计算每日简单收益率序列
     *
     * <p>简单收益率的定义：r(t) = (P(t) - P(t-1)) / P(t-1)</p>
     * <p>用于 Beta/Alpha 计算，因为 CAPM 模型基于简单收益率构建。</p>
     *
     * @param navSeries 按日期升序排列的基金净值序列
     * @return 简单收益率列表，长度比净值序列少1；净值为零或负数时跳过该日
     */
    private List<Double> calculateDailyReturns(List<FundNav> navSeries) {
        List<Double> returns = new ArrayList<>();
        for (int i = 1; i < navSeries.size(); i++) {
            // 跳过 unitNav 为 null 的记录
            if (navSeries.get(i - 1).unitNav() == null || navSeries.get(i).unitNav() == null) {
                continue;
            }
            double prev = navSeries.get(i - 1).unitNav().doubleValue();
            double curr = navSeries.get(i).unitNav().doubleValue();
            if (prev > 0 && curr > 0) {
                returns.add((curr - prev) / prev);
            }
        }
        return returns;
    }

    /**
     * 最大回撤计算结果
     *
     * @param maxDrawdown  最大回撤值（百分比），如 23.45 表示 23.45%
     * @param startDate    回撤起始日期（历史最高点日期）
     * @param endDate      回撤结束日期（最低点日期）
     * @param recoveryDays 从最低点恢复到前高点所需的天数（尚未恢复时为0）
     */
    public record MaxDrawdownResult(
            BigDecimal maxDrawdown,
            String startDate,
            String endDate,
            int recoveryDays
    ) {}

    /**
     * Beta/Alpha 计算结果
     *
     * @param beta  贝塔系数，衡量基金相对于基准的系统性风险暴露。
     *              Beta=1 表示与市场同步，Beta>1 表示波动大于市场，Beta<1 表示波动小于市场
     * @param alpha 阿尔法收益（百分比），衡量基金经理的主动管理能力。
     *              Alpha>0 表示跑赢基准，Alpha<0 表示跑输基准
     */
    public record BetaAlphaResult(
            BigDecimal beta,
            BigDecimal alpha
    ) {}
}
