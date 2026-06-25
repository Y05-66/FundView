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
 *
 * <p>提供用户自定义基金组合的 REST 管理接口，支持组合的创建、编辑、
 * 基金添加/移除及基准对比等功能。</p>
 *
 * <p>主要职责：</p>
 * <ul>
 *   <li>组合的增删改查</li>
 *   <li>组合内基金的添加和移除（含权重配置）</li>
 *   <li>组合 vs 基准指数的收益对比分析</li>
 * </ul>
 *
 * <p>认证说明：所有接口均需登录，通过 HttpServletRequest 中的 userId 属性获取当前用户身份。</p>
 *
 * @see PortfolioService 基金组合业务服务
 */
@Slf4j
@Tag(name = "基金组合", description = "用户自定义基金组合管理")
@RestController
@RequestMapping("/api/v1/portfolios")
@RequiredArgsConstructor
public class PortfolioController {

    /** 基金组合业务服务，负责组合的增删改查和基准对比 */
    private final PortfolioService portfolioService;

    /**
     * 获取当前用户的所有组合列表
     *
     * @param request HTTP 请求
     * @return 组合列表
     */
    @Operation(summary = "获取用户组合列表")
    @GetMapping
    public ApiResponse<List<Map<String, Object>>> getUserPortfolios(HttpServletRequest request) {
        Long userId = getUserId(request);
        return ApiResponse.ok(portfolioService.getUserPortfolios(userId));
    }

    /**
     * 获取组合详情
     *
     * @param id      组合 ID
     * @param request HTTP 请求
     * @return 组合详情，包含基金列表和权重信息
     */
    @Operation(summary = "获取组合详情")
    @GetMapping("/{id}")
    public ApiResponse<Map<String, Object>> getPortfolioDetail(
            @PathVariable Long id,
            HttpServletRequest request) {
        Long userId = getUserId(request);
        return ApiResponse.ok(portfolioService.getPortfolioDetail(id, userId));
    }

    /**
     * 创建基金组合
     *
     * @param request     请求体，包含 name、description、benchmarkCode、funds 等字段
     * @param httpRequest HTTP 请求
     * @return 创建的组合 ID
     */
    @Operation(summary = "创建组合")
    @PostMapping
    public ApiResponse<Long> createPortfolio(
            @RequestBody Map<String, Object> request,
            HttpServletRequest httpRequest) {
        Long userId = getUserId(httpRequest);
        String name = (String) request.get("name");
        if (name == null || name.trim().isEmpty()) {
            throw new BusinessException("组合名称不能为空");
        }
        String description = (String) request.getOrDefault("description", "");
        String benchmarkCode = (String) request.getOrDefault("benchmarkCode", "000300");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> funds = (List<Map<String, Object>>) request.get("funds");

        Long portfolioId = portfolioService.createPortfolio(userId, name, description, benchmarkCode, funds);
        return ApiResponse.ok(portfolioId);
    }

    /**
     * 更新组合信息
     *
     * @param id          组合 ID
     * @param request     请求体，包含 name 和 description 字段
     * @param httpRequest HTTP 请求
     * @return 操作结果
     */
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

    /**
     * 删除组合
     *
     * @param id      组合 ID
     * @param request HTTP 请求
     * @return 操作结果
     */
    @Operation(summary = "删除组合")
    @DeleteMapping("/{id}")
    public ApiResponse<Void> deletePortfolio(
            @PathVariable Long id,
            HttpServletRequest request) {
        Long userId = getUserId(request);
        portfolioService.deletePortfolio(id, userId);
        return ApiResponse.ok(null);
    }

    /**
     * 添加基金到组合
     *
     * @param id          组合 ID
     * @param request     请求体，包含 fundCode、fundName、weight 字段
     * @param httpRequest HTTP 请求
     * @return 操作结果
     */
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
            throw new BusinessException("权重参数不能为空");
        }

        BigDecimal weight;
        try {
            weight = new BigDecimal(weightObj.toString());
        } catch (NumberFormatException e) {
            throw new BusinessException("权重参数格式错误");
        }

        portfolioService.addFundToPortfolio(id, userId,
                (String) request.get("fundCode"),
                (String) request.getOrDefault("fundName", ""),
                weight);
        return ApiResponse.ok(null);
    }

    /**
     * 从组合中移除基金
     *
     * @param id       组合 ID
     * @param fundCode 基金代码
     * @param request  HTTP 请求
     * @return 操作结果
     */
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

    /**
     * 组合 vs 基准指数收益对比
     *
     * @param id      组合 ID
     * @param days    对比天数，默认 90 天
     * @param request HTTP 请求
     * @return 对比数据，包含组合和基准的收益曲线
     */
    @Operation(summary = "组合 vs 基准对比")
    @GetMapping("/{id}/benchmark")
    public ApiResponse<Map<String, Object>> getBenchmarkComparison(
            @PathVariable Long id,
            @RequestParam(defaultValue = "90") int days,
            HttpServletRequest request) {
        Long userId = getUserId(request);
        return ApiResponse.ok(portfolioService.getPortfolioBenchmarkComparison(id, userId, days));
    }

    /**
     * 从请求中获取当前登录用户 ID
     *
     * @param request HTTP 请求
     * @return 用户 ID
     * @throws BusinessException 未登录时抛出
     */
    private Long getUserId(HttpServletRequest request) {
        Object userId = request.getAttribute("userId");
        if (userId == null) {
            throw new BusinessException("未登录");
        }
        return Long.valueOf(userId.toString());
    }
}
