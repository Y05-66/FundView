package com.fundanalysis.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;

/**
 * 基金排行榜DTO
 * <p>包含基金排名、排行指标、健康度评分及多周期收益，用于排行榜列表展示</p>
 */
@Data
@Builder
@Schema(description = "基金排行DTO")
public class RankingDto {

    @Schema(description = "排名")
    private Integer rank;

    @Schema(description = "基金代码")
    private String fundCode;

    @Schema(description = "基金名称")
    private String fundName;

    @Schema(description = "基金类型")
    private String fundTypeName;

    @Schema(description = "排行指标值")
    private BigDecimal metricValue;

    @Schema(description = "排行指标名称")
    private String metricName;

    @Schema(description = "健康度评分")
    private BigDecimal healthScore;

    @Schema(description = "近1周收益")
    private BigDecimal return1w;

    @Schema(description = "近1月收益")
    private BigDecimal return1m;

    @Schema(description = "近3月收益")
    private BigDecimal return3m;

    @Schema(description = "近6月收益")
    private BigDecimal return6m;

    @Schema(description = "近1年收益")
    private BigDecimal return1y;

    @Schema(description = "板块标签")
    private java.util.List<String> tags;

    @Schema(description = "数据日期")
    private String dataDate;

    @Schema(description = "是否为估值数据")
    private Boolean isEstimate;

    @Schema(description = "净值日期标签（美股/欧洲基金显示，如'06/16'）")
    private String navDateLabel;
}
