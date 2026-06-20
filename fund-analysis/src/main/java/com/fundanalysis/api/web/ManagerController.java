package com.fundanalysis.api.web;

import com.fundanalysis.api.dto.ApiResponse;
import com.fundanalysis.api.dto.ManagerProfileDto;
import com.fundanalysis.application.service.ManagerProfileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 基金经理控制器
 *
 * <p>提供基金经理画像相关的 REST 接口，支持经理画像查询、业绩曲线和多经理对比。</p>
 *
 * @see ManagerProfileService 基金经理画像服务
 */
@Slf4j
@Tag(name = "基金经理", description = "基金经理画像与对比接口")
@RestController
@RequestMapping("/api/v1/managers")
@RequiredArgsConstructor
public class ManagerController {

    /** 基金经理画像服务 */
    private final ManagerProfileService managerProfileService;

    /** Redis 缓存服务 */
    private final com.fundanalysis.common.util.RedisCacheService redisCacheService;

    /**
     * 获取基金经理画像
     *
     * <p>返回经理的基本信息、管理规模、管理基金数量、年化收益率和管理基金列表。</p>
     *
     * @param id 经理ID（对应 fund_manager 表的 id 字段）
     * @return 经理画像DTO
     */
    @Operation(summary = "获取经理画像", description = "获取基金经理的综合画像信息")
    @GetMapping("/{id}")
    public ApiResponse<ManagerProfileDto> getManagerProfile(
            @Parameter(description = "经理ID") @PathVariable Long id) {
        String cacheKey = "manager:" + id + ":profile";
        // 尝试从 Redis 获取缓存
        ManagerProfileDto cached = redisCacheService.get(cacheKey, ManagerProfileDto.class);
        if (cached != null) {
            return ApiResponse.ok(cached);
        }
        ManagerProfileDto result = managerProfileService.getManagerProfile(id);
        // 缓存24小时
        redisCacheService.set(cacheKey, result, 24, java.util.concurrent.TimeUnit.HOURS);
        return ApiResponse.ok(result);
    }

    /**
     * 获取经理业绩曲线
     *
     * <p>返回经理管理基金的加权净值走势曲线（最近1年），按管理规模加权计算。</p>
     *
     * @param id 经理ID
     * @return 业绩曲线数据（含 managerId、managerName、navCurve）
     */
    @Operation(summary = "获取经理业绩曲线", description = "获取基金经理管理基金的加权净值走势")
    @GetMapping("/{id}/performance")
    public ApiResponse<Map<String, Object>> getManagerPerformance(
            @Parameter(description = "经理ID") @PathVariable Long id) {
        return ApiResponse.ok(managerProfileService.getManagerPerformance(id));
    }

    /**
     * 对比多个基金经理
     *
     * <p>传入多个经理ID（逗号分隔），返回各经理的画像对比数据。</p>
     *
     * @param ids 经理ID列表（逗号分隔，如 "1,2,3"）
     * @return 各经理画像列表
     */
    @Operation(summary = "对比经理", description = "对比多个基金经理的画像数据")
    @GetMapping("/compare")
    public ApiResponse<List<ManagerProfileDto>> compareManagers(
            @Parameter(description = "经理ID列表，逗号分隔") @RequestParam String ids) {
        List<Long> managerIds = Arrays.stream(ids.split(","))
                .map(String::trim)
                .map(Long::parseLong)
                .collect(Collectors.toList());
        return ApiResponse.ok(managerProfileService.compareManagers(managerIds));
    }
}
