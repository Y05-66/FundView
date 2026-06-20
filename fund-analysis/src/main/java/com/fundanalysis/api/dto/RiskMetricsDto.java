package com.fundanalysis.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 基金风险指标DTO
 * <p>包含波动率、最大回撤、夏普比率、Alpha/Beta及风险评级等风险评估数据</p>
 */
@Data
@Builder
@Schema(description = "风险指标DTO")
public class RiskMetricsDto {

    @Schema(description = "基金代码")
    private String fundCode;

    @Schema(description = "年化波动率(%)")
    private BigDecimal volatility;

    @Schema(description = "最大回撤(%)")
    private BigDecimal maxDrawdown;

    @Schema(description = "最大回撤开始日期")
    private String drawdownStartDate;

    @Schema(description = "最大回撤结束日期")
    private String drawdownEndDate;

    @Schema(description = "回撤修复天数")
    private Integer drawdownRecoveryDays;

    @Schema(description = "夏普比率")
    private BigDecimal sharpeRatio;

    @Schema(description = "Beta系数")
    private BigDecimal beta;

    @Schema(description = "Alpha收益(%)")
    private BigDecimal alpha;

    @Schema(description = "风险评级: R1-R5")
    private String riskRating;

    @Schema(description = "风险评级描述")
    private String riskRatingDesc;
}
