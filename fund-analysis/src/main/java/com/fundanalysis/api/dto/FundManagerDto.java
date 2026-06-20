package com.fundanalysis.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 基金经理DTO
 * <p>包含基金经理的从业信息、学历、管理规模及个人简介</p>
 */
@Data
@Builder
@Schema(description = "基金经理DTO")
public class FundManagerDto {

    @Schema(description = "经理ID")
    private String managerId;

    @Schema(description = "经理姓名")
    private String managerName;

    @Schema(description = "所属公司")
    private String company;

    @Schema(description = "从业年限")
    private Integer workYears;

    @Schema(description = "学历")
    private String education;

    @Schema(description = "管理总规模(亿元)")
    private BigDecimal totalScale;

    @Schema(description = "个人简介")
    private String bio;
}
