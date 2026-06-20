package com.fundanalysis.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

import java.util.List;

/**
 * 基金详情DTO
 * <p>聚合基金基本信息、最新净值、基金经理及健康度评分，用于基金详情页面展示</p>
 */
@Data
@Builder
@Schema(description = "基金详情DTO")
public class FundDetailDto {

    @Schema(description = "基金基本信息")
    private FundInfoDto fundInfo;

    @Schema(description = "最新净值")
    private FundNavDto latestNav;

    @Schema(description = "基金经理列表")
    private List<FundManagerDto> managers;

    @Schema(description = "健康度评分")
    private HealthScoreDto healthScore;
}
