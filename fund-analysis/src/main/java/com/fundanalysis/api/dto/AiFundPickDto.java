package com.fundanalysis.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * AI 选基 DTO
 * <p>包含基金上涨潜力量化指标（收益动量、均线趋势、板块热点、位置分位、回撤、区间收益）
 * 及 AI 二次分析结论（评分、级别、理由、风险提示）</p>
 */
@Data
@Builder
@Schema(description = "AI 选基 DTO")
public class AiFundPickDto {

    @Schema(description = "基金代码")
    private String fundCode;

    @Schema(description = "基金名称")
    private String fundName;

    @Schema(description = "基金类型: 1-股票型 2-混合型")
    private Integer fundType;

    @Schema(description = "基金类型名称")
    private String fundTypeName;

    @Schema(description = "最新单位净值")
    private BigDecimal latestNav;

    @Schema(description = "最新净值日期")
    private LocalDate navDate;

    @Schema(description = "近1年净值位置分位(%)，越低表示越接近近1年净值区间底部")
    private BigDecimal positionPercent;

    @Schema(description = "距近1年高点回撤(%)")
    private BigDecimal drawdownPercent;

    @Schema(description = "近1月收益(%)")
    private BigDecimal return1m;

    @Schema(description = "近3月收益(%)")
    private BigDecimal return3m;

    @Schema(description = "近6月收益(%)")
    private BigDecimal return6m;

    @Schema(description = "20日均线")
    private BigDecimal ma20;

    @Schema(description = "60日均线")
    private BigDecimal ma60;

    @Schema(description = "所属板块/主题")
    private List<String> sectors;

    @Schema(description = "量化上涨潜力综合评分(0-100)")
    private Integer quantScore;

    @Schema(description = "趋势得分(0-20，净值站上20/60日均线)")
    private Integer trendScore;

    @Schema(description = "AI 买入评分(0-100)")
    private Integer buyScore;

    @Schema(description = "建议级别: 强烈推荐/推荐/谨慎关注")
    private String level;

    @Schema(description = "AI 买入理由")
    private String reason;

    @Schema(description = "AI 风险提示")
    private String riskTip;
}