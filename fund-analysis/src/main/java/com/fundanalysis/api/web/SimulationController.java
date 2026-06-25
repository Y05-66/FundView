package com.fundanalysis.api.web;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fundanalysis.api.dto.ApiResponse;
import com.fundanalysis.application.service.SimulationService;
import com.fundanalysis.infrastructure.persistence.entity.SimAccountEntity;
import com.fundanalysis.infrastructure.persistence.entity.SimAccountSnapshotEntity;
import com.fundanalysis.infrastructure.persistence.entity.SimTradeEntity;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 模拟交易控制器
 */
@Tag(name = "模拟交易", description = "虚拟资金的基金买卖模拟")
@RestController
@RequestMapping("/api/v1/simulation")
@RequiredArgsConstructor
public class SimulationController {

    private final SimulationService simulationService;

    private Long getCurrentUserId(HttpServletRequest request) {
        Object userId = request.getAttribute("userId");
        if (userId == null) {
            throw new com.fundanalysis.api.web.BusinessException("未登录");
        }
        return Long.valueOf(userId.toString());
    }

    @Operation(summary = "获取模拟账户", description = "获取当前用户的模拟账户信息和持仓")
    @GetMapping("/account")
    public ApiResponse<Map<String, Object>> getAccount(HttpServletRequest request) {
        Long userId = getCurrentUserId(request);
        Map<String, Object> account = simulationService.getAccount(userId);
        if (account == null) {
            return ApiResponse.error(404, "模拟账户不存在，请先创建");
        }
        return ApiResponse.ok(account);
    }

    @Operation(summary = "创建模拟账户", description = "创建模拟交易账户，用户自定义初始资金")
    @PostMapping("/account")
    public ApiResponse<SimAccountEntity> createAccount(
            HttpServletRequest request,
            @Parameter(description = "初始资金(元)") @RequestParam BigDecimal initialBalance) {
        if (initialBalance == null || initialBalance.compareTo(BigDecimal.ZERO) <= 0) {
            return ApiResponse.error(400, "请输入有效的初始资金");
        }
        if (initialBalance.compareTo(new BigDecimal("100000000")) > 0) {
            return ApiResponse.error(400, "初始资金上限1亿元");
        }
        Long userId = getCurrentUserId(request);
        SimAccountEntity account = simulationService.createAccount(userId, initialBalance);
        return ApiResponse.ok(account);
    }

    @Operation(summary = "买入基金", description = "使用虚拟资金买入基金，单只基金上限1000万")
    @PostMapping("/buy")
    public ApiResponse<Map<String, Object>> buyFund(
            HttpServletRequest request,
            @Parameter(description = "基金代码") @RequestParam String fundCode,
            @Parameter(description = "买入金额(元)") @RequestParam BigDecimal amount) {
        if (amount == null || amount.compareTo(new BigDecimal("10")) < 0) {
            return ApiResponse.error(400, "最低买入金额10元");
        }
        if (amount.compareTo(new BigDecimal("10000000")) > 0) {
            return ApiResponse.error(400, "单只基金买入上限1000万元");
        }
        Long userId = getCurrentUserId(request);
        try {
            Map<String, Object> result = simulationService.buyFund(userId, fundCode, amount);
            return ApiResponse.ok(result);
        } catch (RuntimeException e) {
            return ApiResponse.error(400, e.getMessage());
        }
    }

    @Operation(summary = "卖出基金", description = "卖出持有的基金份额")
    @PostMapping("/sell")
    public ApiResponse<Map<String, Object>> sellFund(
            HttpServletRequest request,
            @Parameter(description = "基金代码") @RequestParam String fundCode,
            @Parameter(description = "卖出份额") @RequestParam BigDecimal shares) {
        if (shares == null || shares.compareTo(BigDecimal.ZERO) <= 0) {
            return ApiResponse.error(400, "请输入有效的卖出份额");
        }
        Long userId = getCurrentUserId(request);
        try {
            Map<String, Object> result = simulationService.sellFund(userId, fundCode, shares);
            return ApiResponse.ok(result);
        } catch (RuntimeException e) {
            return ApiResponse.error(400, e.getMessage());
        }
    }

    @Operation(summary = "交易历史", description = "获取模拟交易的历史记录")
    @GetMapping("/trades")
    public ApiResponse<Page<SimTradeEntity>> getTradeHistory(
            HttpServletRequest request,
            @Parameter(description = "基金代码(可选)") @RequestParam(required = false) String fundCode,
            @Parameter(description = "页码") @RequestParam(defaultValue = "1") int page,
            @Parameter(description = "每页数量") @RequestParam(defaultValue = "20") int size) {
        Long userId = getCurrentUserId(request);
        Page<SimTradeEntity> trades = simulationService.getTradeHistory(userId, fundCode, page, size);
        return ApiResponse.ok(trades);
    }

    @Operation(summary = "当前持仓", description = "获取当前模拟持仓列表")
    @GetMapping("/positions")
    public ApiResponse<List<Map<String, Object>>> getPositions(HttpServletRequest request) {
        Long userId = getCurrentUserId(request);
        List<Map<String, Object>> positions = simulationService.getPositions(userId);
        return ApiResponse.ok(positions);
    }

    @Operation(summary = "收益曲线", description = "获取账户资产变化曲线数据")
    @GetMapping("/equity-curve")
    public ApiResponse<List<SimAccountSnapshotEntity>> getEquityCurve(
            HttpServletRequest request,
            @Parameter(description = "天数") @RequestParam(defaultValue = "180") int days) {
        Long userId = getCurrentUserId(request);
        List<SimAccountSnapshotEntity> curve = simulationService.getEquityCurve(userId, days);
        return ApiResponse.ok(curve);
    }

    @Operation(summary = "绩效报告", description = "获取模拟交易的绩效分析报告")
    @GetMapping("/report")
    public ApiResponse<Map<String, Object>> getPerformanceReport(HttpServletRequest request) {
        Long userId = getCurrentUserId(request);
        Map<String, Object> report = simulationService.getPerformanceReport(userId);
        return ApiResponse.ok(report);
    }

    @Operation(summary = "收益日历", description = "获取模拟交易的每日收益日历数据")
    @GetMapping("/profit-calendar")
    public ApiResponse<Map<String, Object>> getProfitCalendar(
            HttpServletRequest request,
            @Parameter(description = "年份") @RequestParam int year,
            @Parameter(description = "月份") @RequestParam int month) {
        Long userId = getCurrentUserId(request);
        try {
            Map<String, Object> calendar = simulationService.getProfitCalendar(userId, year, month);
            return ApiResponse.ok(calendar);
        } catch (RuntimeException e) {
            return ApiResponse.error(400, e.getMessage());
        }
    }

    @Operation(summary = "重置账户", description = "清空所有交易记录，重置账户余额")
    @PostMapping("/reset")
    public ApiResponse<String> resetAccount(HttpServletRequest request) {
        Long userId = getCurrentUserId(request);
        simulationService.resetAccount(userId);
        return ApiResponse.ok("重置成功", "SUCCESS");
    }
}
