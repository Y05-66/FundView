package com.fundanalysis.api.web;

import com.fundanalysis.api.dto.AlertDto;
import com.fundanalysis.api.dto.ApiResponse;
import com.fundanalysis.api.dto.PageResult;
import com.fundanalysis.application.service.AlertService;
import com.fundanalysis.infrastructure.persistence.entity.UserAlertLogEntity;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;

/**
 * 用户基金提醒控制器
 * <p>
 * 提供用户基金提醒规则的增删改查接口，以及提醒触发日志查询。
 * </p>
 */
@Slf4j
@Tag(name = "用户提醒", description = "用户基金提醒规则管理")
@RestController
@RequestMapping("/api/v1/users/alerts")
@RequiredArgsConstructor
public class AlertController {

    /** 用户预警服务 */
    private final AlertService alertService;

    /**
     * 从请求中提取当前登录用户ID
     */
    private Long getCurrentUserId(HttpServletRequest request) {
        Object userId = request.getAttribute("userId");
        if (userId == null) {
            throw new com.fundanalysis.api.web.BusinessException("未登录");
        }
        return Long.valueOf(userId.toString());
    }

    /**
     * 获取用户的提醒列表
     */
    @Operation(summary = "获取提醒列表", description = "获取当前用户设置的所有基金提醒规则")
    @GetMapping
    public ApiResponse<List<AlertDto>> getUserAlerts(HttpServletRequest request) {
        Long userId = getCurrentUserId(request);
        return ApiResponse.ok(alertService.getUserAlerts(userId));
    }

    /**
     * 创建提醒规则
     */
    @Operation(summary = "创建提醒", description = "为指定基金创建提醒规则")
    @PostMapping
    public ApiResponse<AlertDto> createAlert(
            HttpServletRequest request,
            @RequestBody(required = false) java.util.Map<String, Object> body,
            @Parameter(description = "基金代码") @RequestParam(required = false) String fundCode,
            @Parameter(description = "提醒类型") @RequestParam(required = false) String alertType,
            @Parameter(description = "阈值") @RequestParam(required = false) BigDecimal thresholdValue) {
        Long userId = getCurrentUserId(request);
        // 支持JSON body和RequestParam两种方式
        String fc = fundCode;
        String at = alertType;
        BigDecimal tv = thresholdValue;
        if (body != null) {
            if (fc == null && body.containsKey("fundCode")) fc = (String) body.get("fundCode");
            if (at == null && body.containsKey("alertType")) at = (String) body.get("alertType");
            if (tv == null && body.containsKey("thresholdValue")) {
                Object val = body.get("thresholdValue");
                if (val instanceof Number) tv = new BigDecimal(val.toString());
            }
        }
        AlertDto alert = alertService.createAlert(userId, fc, at, tv);
        return ApiResponse.ok(alert);
    }

    /**
     * 更新提醒规则
     */
    @Operation(summary = "更新提醒", description = "更新提醒规则的类型、阈值或激活状态")
    @PutMapping("/{id}")
    public ApiResponse<String> updateAlert(
            HttpServletRequest request,
            @Parameter(description = "提醒规则ID") @PathVariable Long id,
            @RequestBody(required = false) java.util.Map<String, Object> body,
            @Parameter(description = "提醒类型（可选）") @RequestParam(required = false) String alertType,
            @Parameter(description = "阈值（可选）") @RequestParam(required = false) BigDecimal thresholdValue,
            @Parameter(description = "是否激活: 1-激活 0-停用（可选）") @RequestParam(required = false) Integer isActive) {
        Long userId = getCurrentUserId(request);
        // 支持JSON body
        String at = alertType;
        BigDecimal tv = thresholdValue;
        Integer ia = isActive;
        if (body != null) {
            if (at == null && body.containsKey("alertType")) at = (String) body.get("alertType");
            if (tv == null && body.containsKey("thresholdValue")) {
                Object val = body.get("thresholdValue");
                if (val instanceof Number) tv = new BigDecimal(val.toString());
            }
            if (ia == null && body.containsKey("isActive")) {
                Object val = body.get("isActive");
                if (val instanceof Number) ia = ((Number) val).intValue();
            }
        }
        boolean success = alertService.updateAlert(userId, id, at, tv, ia);
        return success ? ApiResponse.ok("更新成功", "SUCCESS") : ApiResponse.error(400, "更新失败，提醒不存在或无权操作");
    }

    /**
     * 删除提醒规则
     */
    @Operation(summary = "删除提醒", description = "删除指定的提醒规则")
    @DeleteMapping("/{id}")
    public ApiResponse<String> deleteAlert(
            HttpServletRequest request,
            @Parameter(description = "提醒规则ID") @PathVariable Long id) {
        Long userId = getCurrentUserId(request);
        boolean success = alertService.deleteAlert(userId, id);
        return success ? ApiResponse.ok("删除成功", "SUCCESS") : ApiResponse.error(400, "删除失败，提醒不存在或无权操作");
    }

    /**
     * 获取提醒触发日志（分页）
     */
    @Operation(summary = "获取提醒日志", description = "分页查询提醒触发历史记录")
    @GetMapping("/logs")
    public ApiResponse<PageResult<UserAlertLogEntity>> getAlertLogs(
            HttpServletRequest request,
            @Parameter(description = "页码（从1开始）") @RequestParam(defaultValue = "1") int page,
            @Parameter(description = "每页数量") @RequestParam(defaultValue = "20") int size) {
        Long userId = getCurrentUserId(request);
        return ApiResponse.ok(alertService.getAlertLogs(userId, page, size));
    }
}
