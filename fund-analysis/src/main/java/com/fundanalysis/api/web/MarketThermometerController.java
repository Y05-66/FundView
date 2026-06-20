package com.fundanalysis.api.web;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fundanalysis.api.dto.ApiResponse;
import com.fundanalysis.application.service.MarketThermometerService;
import com.fundanalysis.common.util.RedisCacheService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 市场温度计控制器
 * <p>
 * 提供市场温度综合评估接口，通过PE百分位、股债利差、市场情绪等维度
 * 计算当前市场的"贪婪/恐惧"程度，为投资者提供仓位参考。
 */
@Slf4j
@Tag(name = "市场温度计", description = "市场情绪与估值温度综合评估")
@RestController
@RequestMapping("/api/v1/market/thermometer")
@RequiredArgsConstructor
public class MarketThermometerController {

    /** 市场温度计服务 */
    private final MarketThermometerService marketThermometerService;
    private final RedisCacheService redisCacheService;

    /**
     * 获取市场温度
     * <p>
     * 返回综合温度（0-100）、各维度指标明细、情绪档位和建议仓位。
     * 温度越低表示市场越恐惧（适合加仓），越高表示越贪婪（应谨慎）。
     */
    @Operation(summary = "获取市场温度", description = "综合PE百分位、股债利差、市场情绪计算市场温度（0-100）")
    @GetMapping
    public ApiResponse<Map<String, Object>> getMarketTemperature() {
        String cacheKey = "market:thermometer";

        // 尝试从 Redis 获取缓存
        Map<String, Object> cached = redisCacheService.get(cacheKey, new TypeReference<Map<String, Object>>() {});
        if (cached != null) {
            return ApiResponse.ok(cached);
        }

        try {
            Map<String, Object> result = marketThermometerService.getMarketTemperature();
            // 缓存到 Redis（交易时段5分钟，非交易时段30分钟）
            redisCacheService.setWithTradingAware(cacheKey, result, 5, TimeUnit.MINUTES);
            return ApiResponse.ok(result);
        } catch (Exception e) {
            log.error("获取市场温度失败: {}", e.getMessage(), e);
            return ApiResponse.error(500, "市场温度计算失败: " + e.getMessage());
        }
    }
}
