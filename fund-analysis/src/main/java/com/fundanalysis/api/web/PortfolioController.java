package com.fundanalysis.api.web;

import com.fundanalysis.api.dto.ApiResponse;
import com.fundanalysis.application.service.PortfolioService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 基金组合管理控制器
 */
@Slf4j
@Tag(name = "基金组合", description = "用户自定义基金组合管理")
@RestController
@RequestMapping("/api/v1/portfolios")
@RequiredArgsConstructor
public class PortfolioController {

    private final PortfolioService portfolioService;

    @Operation(summary = "获取用户组合列表")
    @GetMapping
    public ApiResponse<List<Map<String, Object>>> getUserPortfolios(HttpServletRequest request) {
        Long userId = getUserId(request);
        return ApiResponse.ok(portfolioService.getUserPortfolios(userId));
    }

    @Operation(summary = "获取组合详情")
    @GetMapping("/{id}")
    public ApiResponse<Map<String, Object>> getPortfolioDetail(
            @PathVariable Long id,
            HttpServletRequest request) {
        Long userId = getUserId(request);
        return ApiResponse.ok(portfolioService.getPortfolioDetail(id, userId));
    }

    @Operation(summary = "创建组合")
    @PostMapping
    public ApiResponse<Long> createPortfolio(
            @RequestBody Map<String, Object> request,
            HttpServletRequest httpRequest) {
        Long userId = getUserId(httpRequest);
        String name = (String) request.get("name");
        String description = (String) request.getOrDefault("description", "");
        String benchmarkCode = (String) request.getOrDefault("benchmarkCode", "000300");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> funds = (List<Map<String, Object>>) request.get("funds");

        Long portfolioId = portfolioService.createPortfolio(userId, name, description, benchmarkCode, funds);
        return ApiResponse.ok(portfolioId);
    }

    @Operation(summary = "更新组合")
    @PutMapping("/{id}")
    public ApiResponse<Void> updatePortfolio(
            @PathVariable Long id,
            @RequestBody Map<String, String> request,
            HttpServletRequest httpRequest) {
        Long userId = getUserId(httpRequest);
        portfolioService.updatePortfolio(id, userId, request.get("name"), request.get("description"));
        return ApiResponse.ok(null);
    }

    @Operation(summary = "删除组合")
    @DeleteMapping("/{id}")
    public ApiResponse<Void> deletePortfolio(
            @PathVariable Long id,
            HttpServletRequest request) {
        Long userId = getUserId(request);
        portfolioService.deletePortfolio(id, userId);
        return ApiResponse.ok(null);
    }

    @Operation(summary = "添加基金到组合")
    @PostMapping("/{id}/funds")
    public ApiResponse<Void> addFundToPortfolio(
            @PathVariable Long id,
            @RequestBody Map<String, Object> request,
            HttpServletRequest httpRequest) {
        Long userId = getUserId(httpRequest);

        // 验证必填参数
        Object weightObj = request.get("weight");
        if (weightObj == null) {
            throw new RuntimeException("权重参数不能为空");
        }

        BigDecimal weight;
        try {
            weight = new BigDecimal(weightObj.toString());
        } catch (NumberFormatException e) {
            throw new RuntimeException("权重参数格式错误");
        }

        portfolioService.addFundToPortfolio(id, userId,
                (String) request.get("fundCode"),
                (String) request.getOrDefault("fundName", ""),
                weight);
        return ApiResponse.ok(null);
    }

    @Operation(summary = "从组合移除基金")
    @DeleteMapping("/{id}/funds/{fundCode}")
    public ApiResponse<Void> removeFundFromPortfolio(
            @PathVariable Long id,
            @PathVariable String fundCode,
            HttpServletRequest request) {
        Long userId = getUserId(request);
        portfolioService.removeFundFromPortfolio(id, userId, fundCode);
        return ApiResponse.ok(null);
    }

    @Operation(summary = "组合 vs 基准对比")
    @GetMapping("/{id}/benchmark")
    public ApiResponse<Map<String, Object>> getBenchmarkComparison(
            @PathVariable Long id,
            @RequestParam(defaultValue = "90") int days,
            HttpServletRequest request) {
        Long userId = getUserId(request);
        return ApiResponse.ok(portfolioService.getPortfolioBenchmarkComparison(id, userId, days));
    }

    private Long getUserId(HttpServletRequest request) {
        Object userId = request.getAttribute("userId");
        if (userId == null) {
            throw new RuntimeException("未登录");
        }
        return Long.valueOf(userId.toString());
    }
}
