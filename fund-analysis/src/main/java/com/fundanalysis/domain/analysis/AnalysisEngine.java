package com.fundanalysis.domain.analysis;

import com.fundanalysis.domain.model.FundNav;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;

/**
 * 分析引擎
 * <p>基金绩效分析的核心组件，协调收益率计算器和风险计算器，基于计算上下文生成完整的绩效报告，
 * 包括各周期收益率、波动率、最大回撤、夏普比率、Beta/Alpha 及风险评级等指标</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AnalysisEngine {

    private final ReturnCalculator returnCalculator;
    private final RiskCalculator riskCalculator;

    /**
     * 执行基金绩效分析，生成完整的绩效报告
     *
     * <p>基于计算上下文中的净值序列和基准数据，计算以下指标：</p>
     * <ul>
     *   <li>各周期收益率：1周/1月/3月/6月/1年/3年/5年/今年以来/成立以来</li>
     *   <li>风险指标：年化波动率、最大回撤（含起止日期和恢复天数）</li>
     *   <li>风险调整收益：夏普比率</li>
     *   <li>相对基准指标：Beta、Alpha（需提供基准净值序列）</li>
     *   <li>风险评级：基于波动率和最大回撤的综合评级</li>
     * </ul>
     *
     * @param context 计算上下文，包含基金信息、净值序列、基准序列和无风险利率
     * @return 绩效报告，若基金信息为空则返回空报告
     */
    public PerformanceReport analyze(CalculationContext context) {
        // 检查 fundInfo 是否为空，避免 NPE
        if (context.getFundInfo() == null) {
            return PerformanceReport.builder().build();
        }

        List<FundNav> navSeries = context.getNavSeries();
        if (navSeries == null || navSeries.isEmpty()) {
            return PerformanceReport.builder()
                    .fundCode(context.getFundInfo().fundCode())
                    .build();
        }

        String fundCode = context.getFundInfo().fundCode();

        // Calculate returns
        BigDecimal return1w = returnCalculator.calculatePeriodReturn(navSeries, 7);
        BigDecimal return1m = returnCalculator.calculatePeriodReturn(navSeries, 30);
        BigDecimal return3m = returnCalculator.calculatePeriodReturn(navSeries, 90);
        BigDecimal return6m = returnCalculator.calculatePeriodReturn(navSeries, 180);
        BigDecimal return1y = returnCalculator.calculatePeriodReturn(navSeries, 365);
        BigDecimal return3y = returnCalculator.calculatePeriodReturn(navSeries, 1095);
        BigDecimal return5y = returnCalculator.calculatePeriodReturn(navSeries, 1825);
        BigDecimal returnYtd = returnCalculator.calculateYtdReturn(navSeries);
        BigDecimal returnSinceSetup = returnCalculator.calculateSinceSetupReturn(navSeries);
        BigDecimal annualizedReturn = returnCalculator.calculateAnnualizedReturn(navSeries);

        // Calculate risk metrics
        BigDecimal volatility = riskCalculator.calculateVolatility(navSeries);
        RiskCalculator.MaxDrawdownResult maxDrawdownResult = riskCalculator.calculateMaxDrawdown(navSeries);
        BigDecimal sharpeRatio = riskCalculator.calculateSharpeRatio(
                annualizedReturn, volatility, context.getRiskFreeRate());

        // Calculate beta/alpha if benchmark available
        BigDecimal beta = BigDecimal.ONE;
        BigDecimal alpha = BigDecimal.ZERO;
        if (context.getBenchmarkNavSeries() != null && !context.getBenchmarkNavSeries().isEmpty()) {
            RiskCalculator.BetaAlphaResult betaAlpha = riskCalculator.calculateBetaAlpha(
                    navSeries, context.getBenchmarkNavSeries());
            beta = betaAlpha.beta();
            alpha = betaAlpha.alpha();
        }

        // Determine risk rating
        String riskRating = riskCalculator.determineRiskRating(volatility, maxDrawdownResult.maxDrawdown());
        String riskRatingDesc = riskCalculator.getRiskRatingDesc(riskRating);

        return PerformanceReport.builder()
                .fundCode(fundCode)
                .return1w(return1w)
                .return1m(return1m)
                .return3m(return3m)
                .return6m(return6m)
                .return1y(return1y)
                .return3y(return3y)
                .return5y(return5y)
                .returnYtd(returnYtd)
                .returnSinceSetup(returnSinceSetup)
                .annualizedReturn(annualizedReturn)
                .volatility(volatility)
                .maxDrawdown(maxDrawdownResult.maxDrawdown())
                .drawdownStartDate(maxDrawdownResult.startDate())
                .drawdownEndDate(maxDrawdownResult.endDate())
                .drawdownRecoveryDays(maxDrawdownResult.recoveryDays())
                .sharpeRatio(sharpeRatio)
                .beta(beta)
                .alpha(alpha)
                .riskRating(riskRating)
                .riskRatingDesc(riskRatingDesc)
                .build();
    }
}
