package com.fundanalysis.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 基金健康度评分DTO
 * <p>包含综合评分及收益能力、风险控制、经理能力、持仓质量等维度得分与评级</p>
 */
@Data
@Builder
@Schema(description = "健康度评分DTO")
public class HealthScoreDto {

    @Schema(description = "基金代码")
    private String fundCode;

    @Schema(description = "评分日期")
    private LocalDate scoreDate;

    @Schema(description = "综合得分(0-100)")
    private BigDecimal totalScore;

    @Schema(description = "收益能力得分")
    private BigDecimal returnScore;

    @Schema(description = "风险控制得分")
    private BigDecimal riskScore;

    @Schema(description = "经理能力得分")
    private BigDecimal managerScore;

    @Schema(description = "持仓质量得分")
    private BigDecimal holdingScore;

    @Schema(description = "规模适配得分")
    private BigDecimal scaleScore;

    @Schema(description = "费率竞争力得分")
    private BigDecimal feeScore;

    @Schema(description = "评级等级: AAA/AA/A/BBB/BB/B")
    private String grade;

    @Schema(description = "评分解读")
    private String analysisText;
}
