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

    public PerformanceReport analyze(CalculationContext context) {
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
