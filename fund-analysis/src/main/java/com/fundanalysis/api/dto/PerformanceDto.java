package com.fundanalysis.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 基金收益分析DTO
 * <p>包含多周期收益率（近1周至成立以来）、年化收益率及同类排名百分位</p>
 */
@Data
@Builder
@Schema(description = "收益分析DTO")
public class PerformanceDto {

    @Schema(description = "基金代码")
    private String fundCode;

    @Schema(description = "近1周收益率(%)")
    private BigDecimal return1w;

    @Schema(description = "近1月收益率(%)")
    private BigDecimal return1m;

    @Schema(description = "近3月收益率(%)")
    private BigDecimal return3m;

    @Schema(description = "近6月收益率(%)")
    private BigDecimal return6m;

    @Schema(description = "近1年收益率(%)")
    private BigDecimal return1y;

    @Schema(description = "近3年收益率(%)")
    private BigDecimal return3y;

    @Schema(description = "近5年收益率(%)")
    private BigDecimal return5y;

    @Schema(description = "今年以来收益率(%)")
    private BigDecimal returnYtd;

    @Schema(description = "成立以来收益率(%)")
    private BigDecimal returnSinceSetup;

    @Schema(description = "年化收益率(%)")
    private BigDecimal annualizedReturn;

    @Schema(description = "同类排名百分位")
    private BigDecimal peerRankPercentile;
}
