package com.fundanalysis.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 用户基金提醒 DTO
 * <p>
 * 用于返回用户设置的基金提醒信息，包含基金名称等关联字段。
 * </p>
 */
@Data
@Builder
@Schema(description = "用户基金提醒DTO")
public class AlertDto {

    @Schema(description = "提醒规则ID")
    private Long id;

    @Schema(description = "基金代码")
    private String fundCode;

    @Schema(description = "基金名称")
    private String fundName;

    @Schema(description = "提醒类型: nav_above-净值高于阈值 nav_below-净值低于阈值 return_above-涨幅高于阈值 return_below-跌幅低于阈值")
    private String alertType;

    @Schema(description = "阈值（净值或百分比）")
    private BigDecimal thresholdValue;

    @Schema(description = "是否激活: 1-激活 0-停用")
    private Integer isActive;

    @Schema(description = "最近一次触发时间")
    private LocalDateTime lastTriggeredAt;

    @Schema(description = "创建时间")
    private LocalDateTime createdAt;
}
