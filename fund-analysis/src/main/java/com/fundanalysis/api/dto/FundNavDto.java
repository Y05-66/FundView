package com.fundanalysis.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 基金净值DTO
 * <p>包含基金单位净值、累计净值及收益率数据，用于净值走势展示</p>
 */
@Data
@Builder
@Schema(description = "基金净值DTO")
public class FundNavDto {

    @Schema(description = "基金代码")
    private String fundCode;

    @Schema(description = "净值日期")
    private LocalDate navDate;

    @Schema(description = "单位净值")
    private BigDecimal unitNav;

    @Schema(description = "累计净值")
    private BigDecimal cumNav;

    @Schema(description = "日涨跌幅(%)")
    private BigDecimal dailyReturn;

    @Schema(description = "累计收益率(%)")
    private BigDecimal accReturn;
}
