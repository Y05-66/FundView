package com.fundanalysis.api.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;
import java.util.List;

/**
 * AI 选基结果 DTO
 * <p>包含 AI 总体结论、分析时间和上涨潜力候选基金列表</p>
 */
@Data
@Builder
@Schema(description = "AI 选基结果 DTO")
public class AiFundPicksResponse {

    @Schema(description = "AI 总体结论")
    private String summary;

    @Schema(description = "分析时间")
    private LocalDateTime updatedAt;

    @Schema(description = "上涨潜力候选基金列表")
    private List<AiFundPickDto> picks;
}