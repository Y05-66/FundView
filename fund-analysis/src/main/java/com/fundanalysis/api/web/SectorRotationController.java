package com.fundanalysis.api.web;

import com.fundanalysis.api.dto.ApiResponse;
import com.fundanalysis.application.service.SectorRotationService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 行业轮动分析控制器
 */
@Tag(name = "行业轮动", description = "板块资金流向和轮动分析")
@RestController
@RequestMapping("/api/v1/market")
@RequiredArgsConstructor
public class SectorRotationController {

    private final SectorRotationService sectorRotationService;

    @Operation(summary = "板块轮动数据", description = "获取板块动量排名和轮动信号")
    @GetMapping("/sector-rotation")
    public ApiResponse<Map<String, Object>> getSectorRotation(
            @Parameter(description = "板块类型: concept/industry") @RequestParam(defaultValue = "concept") String type,
            @Parameter(description = "分析天数") @RequestParam(defaultValue = "20") int days) {
        Map<String, Object> data = sectorRotationService.getSectorRotationData(type, days);
        return ApiResponse.ok(data);
    }

    @Operation(summary = "板块资金流向", description = "获取板块短期vs长期收益对比和流向判断")
    @GetMapping("/sector-flow")
    public ApiResponse<Map<String, Object>> getSectorFlow(
            @Parameter(description = "板块类型: concept/industry") @RequestParam(defaultValue = "concept") String type) {
        Map<String, Object> data = sectorRotationService.getSectorFlowData(type);
        return ApiResponse.ok(data);
    }

    @Operation(summary = "板块热力图", description = "获取板块x日期的收益热力图数据")
    @GetMapping("/sector-heatmap")
    public ApiResponse<Map<String, Object>> getSectorHeatmap(
            @Parameter(description = "板块类型: concept/industry") @RequestParam(defaultValue = "concept") String type,
            @Parameter(description = "天数") @RequestParam(defaultValue = "20") int days) {
        Map<String, Object> data = sectorRotationService.getSectorHeatmap(type, days);
        return ApiResponse.ok(data);
    }
}
