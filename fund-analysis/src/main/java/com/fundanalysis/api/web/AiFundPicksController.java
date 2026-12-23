package com.fundanalysis.api.web;

import com.fundanalysis.api.dto.AiFundPicksResponse;
import com.fundanalysis.api.dto.ApiResponse;
import com.fundanalysis.application.service.AiFundPicksService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * AI 选基控制器
 *
 * <p>提供"AI 选基"功能的 REST 接口：系统先量化初筛出上涨潜力靠前的
 * 股票型/混合型基金（收益动量、均线趋势、板块热点等），再由 AI 结合当前
 * 大盘行情与热点板块二次分析打分，给出未来上涨潜力研判与建议。</p>
 *
 * @see AiFundPicksService AI 选基业务服务
 */
@Slf4j
@RestController
@Tag(name = "AI选基", description = "AI 选基分析")
@RequestMapping("/api/v1/ai/fund-picks")
@RequiredArgsConstructor
public class AiFundPicksController {

    private final AiFundPicksService aiFundPicksService;

    /**
     * 获取 AI 选基结果
     *
     * @param refresh 是否强制刷新（跳过缓存重新调用 AI），默认 false
     */
    @GetMapping
    @Operation(summary = "获取 AI 选基结果", description = "量化初筛 + 结合当前行情与热点板块的 AI 二次分析，返回未来上涨潜力大的买入建议基金列表")
    public ApiResponse<AiFundPicksResponse> getFundPicks(
            @Parameter(description = "是否强制刷新（跳过缓存重新调用 AI）", required = false)
            @RequestParam(value = "refresh", defaultValue = "false") boolean refresh) {
        return ApiResponse.ok(aiFundPicksService.analyzeFundPicks(refresh));
    }
}