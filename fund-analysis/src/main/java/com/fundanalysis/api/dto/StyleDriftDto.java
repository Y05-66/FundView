package com.fundanalysis.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 风格漂移检测结果DTO
 *
 * <p>用于返回基金风格漂移检测的结果信息，包括漂移指数、漂移前后风格和分析文本。</p>
 */
@Data
@Builder
@Schema(description = "风格漂移检测结果DTO")
public class StyleDriftDto {

    @Schema(description = "基金代码")
    private String fundCode;

    @Schema(description = "检测日期")
    private LocalDate detectDate;

    @Schema(description = "漂移指数(0-1)，值越大表示风格漂移越严重")
    private BigDecimal driftIndex;

    @Schema(description = "漂移前风格，如大盘价值、中盘成长等")
    private String styleBefore;

    @Schema(description = "漂移后风格，如大盘价值、中盘成长等")
    private String styleAfter;

    @Schema(description = "漂移方向描述，如大盘→小盘、价值→成长等")
    private String driftDirection;

    @Schema(description = "漂移分析文本")
    private String analysisText;
}
