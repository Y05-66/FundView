package com.fundanalysis.domain.analysis;

import com.fundanalysis.api.dto.PerformanceDto;
import com.fundanalysis.api.dto.RiskMetricsDto;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 绩效报告
 * <p>聚合基金分析引擎的计算结果，包含各周期收益率、风险指标（波动率、最大回撤、
 * 夏普比率、Beta/Alpha）及风险评级，并提供向 DTO 转换的能力</p>
 */
@Data
@Builder
public class PerformanceReport {

    private String fundCode;
    private BigDecimal return1w;
    private BigDecimal return1m;
    private BigDecimal return3m;
    private BigDecimal return6m;
    private BigDecimal return1y;
    private BigDecimal return3y;
    private BigDecimal return5y;
    private BigDecimal returnYtd;
    private BigDecimal returnSinceSetup;
    private BigDecimal annualizedReturn;
    private BigDecimal volatility;
    private BigDecimal maxDrawdown;
    private String drawdownStartDate;
    private String drawdownEndDate;
    private Integer drawdownRecoveryDays;
    private BigDecimal sharpeRatio;
    private BigDecimal beta;
    private BigDecimal alpha;
    private String riskRating;
    private String riskRatingDesc;

    public PerformanceDto toPerformanceDto() {
        return PerformanceDto.builder()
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
                .build();
    }

    public RiskMetricsDto toRiskMetricsDto() {
        return RiskMetricsDto.builder()
                .fundCode(fundCode)
                .volatility(volatility)
                .maxDrawdown(maxDrawdown)
                .drawdownStartDate(drawdownStartDate)
                .drawdownEndDate(drawdownEndDate)
                .drawdownRecoveryDays(drawdownRecoveryDays)
                .sharpeRatio(sharpeRatio)
                .beta(beta)
                .alpha(alpha)
                .riskRating(riskRating)
                .riskRatingDesc(riskRatingDesc)
                .build();
    }
}
