package com.fundanalysis.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 基金经理画像DTO
 *
 * <p>用于返回基金经理的综合画像信息，包括基本信息、管理规模、业绩指标和管理基金列表。</p>
 */
@Data
@Builder
@Schema(description = "基金经理画像DTO")
public class ManagerProfileDto {

    @Schema(description = "经理ID")
    private Long managerId;

    @Schema(description = "经理姓名")
    private String managerName;

    @Schema(description = "所属公司")
    private String company;

    @Schema(description = "任职天数")
    private Integer tenure;

    @Schema(description = "学历")
    private String education;

    @Schema(description = "管理总规模(亿元)")
    private BigDecimal totalScale;

    @Schema(description = "管理基金数量")
    private Integer fundCount;

    @Schema(description = "年化收益率(%)")
    private BigDecimal annualizedReturn;

    @Schema(description = "超额收益率(%)")
    private BigDecimal excessReturn;

    @Schema(description = "管理基金列表")
    private List<ManagerFundItem> fundList;

    /**
     * 经理管理的基金条目
     */
    @Data
    @Builder
    @Schema(description = "经理管理基金条目")
    public static class ManagerFundItem {

        @Schema(description = "基金代码")
        private String fundCode;

        @Schema(description = "基金名称")
        private String fundName;

        @Schema(description = "基金类型")
        private Integer fundType;

        @Schema(description = "基金规模(亿元)")
        private BigDecimal scale;

        @Schema(description = "近1年收益率(%)")
        private BigDecimal return1y;

        @Schema(description = "近3年收益率(%)")
        private BigDecimal return3y;
    }
}
