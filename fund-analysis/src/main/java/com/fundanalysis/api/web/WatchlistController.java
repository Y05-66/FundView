package com.fundanalysis.api.web;

import com.fundanalysis.api.dto.ApiResponse;
import com.fundanalysis.api.dto.FundInfoDto;
import com.fundanalysis.api.dto.FundNavDto;
import com.fundanalysis.application.service.DataSchedulerService;
import com.fundanalysis.application.service.FundDataService;
import com.fundanalysis.application.service.PortfolioAnalysisService;
import com.fundanalysis.application.service.PositionPenetrationService;
import com.fundanalysis.application.service.PurchaseConfirmationService;
import com.fundanalysis.application.service.WatchlistService;
import com.fundanalysis.infrastructure.persistence.entity.UserWatchlistEntity;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Tag(name = "自选基金", description = "用户自选基金管理")
@RestController
@RequestMapping("/api/v1/users/watchlist")
@RequiredArgsConstructor
public class WatchlistController {

    private final WatchlistService watchlistService;
    private final FundDataService fundDataService;
    private final DataSchedulerService dataSchedulerService;
    private final PurchaseConfirmationService purchaseConfirmationService;
    private final PortfolioAnalysisService portfolioAnalysisService;
    private final PositionPenetrationService positionPenetrationService;
    private final com.fundanalysis.infrastructure.persistence.mapper.FundNavMapper fundNavMapper;
    private final com.fundanalysis.infrastructure.persistence.mapper.WatchlistGroupMapper watchlistGroupMapper;
    private final com.fundanalysis.infrastructure.persistence.mapper.UserWatchlistMapper userWatchlistMapper;

    private Long getCurrentUserId(HttpServletRequest request) {
        return Long.valueOf((String) request.getAttribute("userId"));
    }

    @Operation(summary = "获取自选基金列表")
    @GetMapping
    public ApiResponse<List<FundInfoDto>> getWatchlist(HttpServletRequest request) {
        return ApiResponse.ok(watchlistService.getUserWatchlist(getCurrentUserId(request)));
    }

    @Operation(summary = "添加自选基金", description = "添加基金到自选，需填写模拟买入金额和选择买入时间")
    @PostMapping("/{code}")
    public ApiResponse<Map<String, Object>> addToWatchlist(
            HttpServletRequest request,
            @Parameter(description = "基金代码") @PathVariable String code,
            @Parameter(description = "模拟买入金额(元)") @RequestParam BigDecimal purchaseAmount,
            @Parameter(description = "买入时间类型：before_15=15:00前，after_15=15:00后") @RequestParam(defaultValue = "before_15") String purchaseTimeType) {
        if (purchaseAmount == null || purchaseAmount.compareTo(BigDecimal.ZERO) <= 0) {
            return ApiResponse.error(400, "请输入有效的买入金额");
        }
        boolean isBeforeCutOff = "before_15".equals(purchaseTimeType);

        // 获取申购费率信息
        BigDecimal purchaseFeeRate = watchlistService.getPurchaseFeeRate(code);
        BigDecimal netAmount = purchaseAmount;
        BigDecimal fee = BigDecimal.ZERO;
        if (purchaseFeeRate != null && purchaseFeeRate.compareTo(BigDecimal.ZERO) > 0) {
            netAmount = purchaseAmount.divide(BigDecimal.ONE.add(purchaseFeeRate), 2, RoundingMode.HALF_UP);
            fee = purchaseAmount.subtract(netAmount);
        }

        // 获取基金类型和确认规则
        int fundType = watchlistService.getFundType(code);
        int confirmDays = (fundType == 7) ? 2 : 1; // QDII T+2，其他 T+1
        String fundTypeName = getFundTypeName(fundType);

        boolean success = watchlistService.addToWatchlist(getCurrentUserId(request), code, purchaseAmount, isBeforeCutOff);

        if (success) {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("success", true);
            result.put("purchaseAmount", purchaseAmount);
            result.put("netAmount", netAmount);
            result.put("fee", fee);
            result.put("feeRate", purchaseFeeRate);
            result.put("fundType", fundType);
            result.put("fundTypeName", fundTypeName);
            result.put("confirmDays", confirmDays);
            result.put("confirmRule", "T+" + confirmDays);
            return ApiResponse.ok(result);
        }
        return ApiResponse.error(400, "基金不存在");
    }

    /**
     * 获取基金类型中文名称
     */
    private String getFundTypeName(Integer type) {
        if (type == null) return "未知";
        return switch (type) {
            case 1 -> "股票型";
            case 2 -> "混合型";
            case 3 -> "债券型";
            case 4 -> "货币型";
            case 5 -> "另类投资";
            case 6 -> "FOF";
            case 7 -> "QDII";
            default -> "未知";
        };
    }

    @Operation(summary = "移除自选基金")
    @DeleteMapping("/{code}")
    public ApiResponse<String> removeFromWatchlist(
            HttpServletRequest request,
            @Parameter(description = "基金代码") @PathVariable String code) {
        boolean success = watchlistService.removeFromWatchlist(getCurrentUserId(request), code);
        return success ? ApiResponse.ok("移除成功", "SUCCESS") : ApiResponse.ok("未找到", "FAILED");
    }

    @Operation(summary = "检查是否已自选")
    @GetMapping("/{code}/check")
    public ApiResponse<Map<String, Boolean>> checkWatchlist(
            HttpServletRequest request,
            @Parameter(description = "基金代码") @PathVariable String code) {
        boolean inWatchlist = watchlistService.isInWatchlist(getCurrentUserId(request), code);
        return ApiResponse.ok(Map.of("inWatchlist", inWatchlist));
    }

    // ========== 定投功能接口 ==========

    @Operation(summary = "设置定投计划", description = "为自选基金设置定投计划")
    @PostMapping("/{code}/auto-invest")
    public ApiResponse<String> setAutoInvest(
            HttpServletRequest request,
            @Parameter(description = "基金代码") @PathVariable String code,
            @Parameter(description = "定投金额(元)") @RequestParam BigDecimal amount,
            @Parameter(description = "定投频率(daily=每天, mon/tue/wed/thu/fri=每周几)") @RequestParam(defaultValue = "daily") String frequency) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            return ApiResponse.error(400, "请输入有效的定投金额");
        }
        boolean success = watchlistService.setAutoInvest(getCurrentUserId(request), code, amount, frequency);
        return success ? ApiResponse.ok("设置成功", "SUCCESS") : ApiResponse.error(400, "设置失败，请先添加自选");
    }

    @Operation(summary = "取消定投计划", description = "取消自选基金的定投计划")
    @DeleteMapping("/{code}/auto-invest")
    public ApiResponse<String> cancelAutoInvest(
            HttpServletRequest request,
            @Parameter(description = "基金代码") @PathVariable String code) {
        boolean success = watchlistService.cancelAutoInvest(getCurrentUserId(request), code);
        return success ? ApiResponse.ok("取消成功", "SUCCESS") : ApiResponse.error(400, "取消失败");
    }

    @Operation(summary = "暂停/恢复定投", description = "暂停或恢复自选基金的定投计划")
    @PutMapping("/{code}/auto-invest/toggle")
    public ApiResponse<String> toggleAutoInvest(
            HttpServletRequest request,
            @Parameter(description = "基金代码") @PathVariable String code) {
        boolean success = watchlistService.toggleAutoInvest(getCurrentUserId(request), code);
        return success ? ApiResponse.ok("操作成功", "SUCCESS") : ApiResponse.error(400, "操作失败");
    }

    @Operation(summary = "获取收益日历", description = "获取指定月份每个交易日的盈亏数据")
    @GetMapping("/profit-calendar")
    public ApiResponse<Map<String, Object>> getProfitCalendar(
            HttpServletRequest request,
            @Parameter(description = "年份") @RequestParam(required = false) Integer year,
            @Parameter(description = "月份") @RequestParam(required = false) Integer month) {
        LocalDate now = LocalDate.now();
        int y = year != null ? year : now.getYear();
        int m = month != null ? month : now.getMonthValue();
        return ApiResponse.ok(watchlistService.getProfitCalendar(getCurrentUserId(request), y, m));
    }

    @Operation(summary = "批量获取自选基金当日涨幅及盈亏", description = "一次性获取所有自选基金的当日涨幅、模拟盈亏信息")
    @GetMapping("/estimates")
    public ApiResponse<Map<String, Map<String, String>>> getWatchlistEstimates(HttpServletRequest request) {
        List<FundInfoDto> watchlist = watchlistService.getUserWatchlist(getCurrentUserId(request));
        List<String> fundCodes = watchlist.stream().map(FundInfoDto::getFundCode).toList();

        // Use the same logic as fund list
        java.util.Map<String, java.math.BigDecimal> dailyReturnMap = new java.util.HashMap<>();
        java.util.Map<String, Boolean> isEstimateMap = new java.util.HashMap<>();
        java.util.Map<String, LocalDate> dataDateMap = new java.util.HashMap<>();
        fundDataService.fetchDailyReturns(fundCodes, dailyReturnMap, isEstimateMap, dataDateMap);

        // 批量获取多周期涨幅（1周/1月/1年）
        java.util.Map<String, java.util.Map<String, java.math.BigDecimal>> periodReturnsMap = new java.util.HashMap<>();
        try {
            List<java.util.Map<String, Object>> periodReturns = fundNavMapper.getPeriodReturnsByFundCodes(fundCodes);
            for (java.util.Map<String, Object> row : periodReturns) {
                String code = (String) row.get("fundCode");
                java.util.Map<String, java.math.BigDecimal> periods = new java.util.HashMap<>();
                if (row.get("return1w") != null) periods.put("return1w", new java.math.BigDecimal(row.get("return1w").toString()));
                if (row.get("return1m") != null) periods.put("return1m", new java.math.BigDecimal(row.get("return1m").toString()));
                if (row.get("return1y") != null) periods.put("return1y", new java.math.BigDecimal(row.get("return1y").toString()));
                periodReturnsMap.put(code, periods);
            }
        } catch (Exception e) {
            log.warn("获取多周期涨幅失败: {}", e.getMessage());
        }

        // 批量获取最新净值（避免 N+1 查询）
        java.util.Map<String, BigDecimal> latestNavMap = new java.util.HashMap<>();
        if (!fundCodes.isEmpty()) {
            List<FundNavDto> navList = fundDataService.getLatestNavs(fundCodes);
            for (FundNavDto nav : navList) {
                if (nav.getUnitNav() != null) {
                    latestNavMap.put(nav.getFundCode(), nav.getUnitNav());
                }
            }
        }

        Map<String, Map<String, String>> result = new LinkedHashMap<>();
        for (FundInfoDto fund : watchlist) {
            java.math.BigDecimal dailyReturn = dailyReturnMap.get(fund.getFundCode());
            if (dailyReturn != null) {
                Map<String, String> estimate = new LinkedHashMap<>();
                estimate.put("fundCode", fund.getFundCode());
                estimate.put("name", fund.getFundName());
                estimate.put("dailyReturn", dailyReturn.toPlainString());
                estimate.put("isEstimate", isEstimateMap.getOrDefault(fund.getFundCode(), false).toString());
                estimate.put("updateTime", java.time.LocalTime.now().format(
                        java.time.format.DateTimeFormatter.ofPattern("HH:mm:ss")));
                LocalDate dataDate = dataDateMap.get(fund.getFundCode());
                if (dataDate != null) {
                    estimate.put("dataDate", dataDate.toString());
                }

                // 最新净值（始终返回）
                BigDecimal latestNav = latestNavMap.get(fund.getFundCode());
                if (latestNav != null && latestNav.compareTo(BigDecimal.ZERO) > 0) {
                    estimate.put("currentNav", latestNav.toPlainString());
                }

                // 多周期涨幅
                java.util.Map<String, java.math.BigDecimal> periods = periodReturnsMap.get(fund.getFundCode());
                if (periods != null) {
                    if (periods.containsKey("return1w")) estimate.put("return1w", periods.get("return1w").setScale(2, RoundingMode.HALF_UP).toPlainString());
                    if (periods.containsKey("return1m")) estimate.put("return1m", periods.get("return1m").setScale(2, RoundingMode.HALF_UP).toPlainString());
                    if (periods.containsKey("return1y")) estimate.put("return1y", periods.get("return1y").setScale(2, RoundingMode.HALF_UP).toPlainString());
                }

                // 模拟盈亏信息
                if (fund.getPurchaseAmount() != null && fund.getPurchaseNav() != null
                        && fund.getPurchaseNav().compareTo(BigDecimal.ZERO) > 0) {
                    estimate.put("purchaseAmount", fund.getPurchaseAmount().toPlainString());
                    estimate.put("purchaseNav", fund.getPurchaseNav().toPlainString());
                    if (fund.getPurchaseDate() != null) {
                        estimate.put("purchaseDate", fund.getPurchaseDate().toString());
                    }

                    // 计算盈亏
                    if (latestNav != null && latestNav.compareTo(BigDecimal.ZERO) > 0) {
                        // 当前市值 = 买入金额 * (当前净值 / 买入净值)
                        BigDecimal currentValue = fund.getPurchaseAmount()
                                .multiply(latestNav)
                                .divide(fund.getPurchaseNav(), 2, RoundingMode.HALF_UP);
                        BigDecimal profitLoss = currentValue.subtract(fund.getPurchaseAmount());
                        BigDecimal profitRate = profitLoss.multiply(new BigDecimal("100"))
                                .divide(fund.getPurchaseAmount(), 2, RoundingMode.HALF_UP);

                        estimate.put("currentValue", currentValue.toPlainString());
                        estimate.put("profitLoss", profitLoss.toPlainString());
                        estimate.put("profitRate", profitRate.toPlainString());
                    }
                }

                result.put(fund.getFundCode(), estimate);
            }
        }
        return ApiResponse.ok(result);
    }

    /**
     * 获取基金最新净值
     */
    private BigDecimal getLatestNav(String fundCode) {
        FundNavDto nav = fundDataService.getLatestNav(fundCode);
        return nav != null ? nav.getUnitNav() : null;
    }

    // ========== 买入确认功能接口 ==========

    @Operation(summary = "买入基金", description = "买入基金，需要等待确认（3点前买入下个交易日确认，3点后买入下下个交易日确认）")
    @PostMapping("/{code}/buy")
    public ApiResponse<Map<String, Object>> buyFund(
            HttpServletRequest request,
            @Parameter(description = "基金代码") @PathVariable String code,
            @Parameter(description = "买入金额(元)") @RequestParam BigDecimal amount,
            @Parameter(description = "买入时间类型：before_15=15:00前，after_15=15:00后") @RequestParam(defaultValue = "before_15") String purchaseTimeType) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            return ApiResponse.error(400, "请输入有效的买入金额");
        }

        Long userId = getCurrentUserId(request);

        // 获取基金最新净值
        BigDecimal latestNav = getLatestNav(code);
        if (latestNav == null || latestNav.compareTo(BigDecimal.ZERO) <= 0) {
            return ApiResponse.error(400, "无法获取基金净值，请稍后再试");
        }

        // 获取申购费率
        BigDecimal purchaseFeeRate = watchlistService.getPurchaseFeeRate(code);
        BigDecimal netAmount = amount;
        BigDecimal fee = BigDecimal.ZERO;
        if (purchaseFeeRate != null && purchaseFeeRate.compareTo(BigDecimal.ZERO) > 0) {
            netAmount = amount.divide(BigDecimal.ONE.add(purchaseFeeRate), 2, RoundingMode.HALF_UP);
            fee = amount.subtract(netAmount);
        }

        // 添加买入记录（传入购买时间类型）
        UserWatchlistEntity entity = purchaseConfirmationService.addPurchase(
                userId, code, netAmount, latestNav, "buy", purchaseTimeType);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("id", entity.getId());
        result.put("fundCode", code);
        result.put("amount", amount);
        result.put("netAmount", netAmount);
        result.put("fee", fee);
        result.put("nav", latestNav);
        result.put("purchaseStatus", entity.getPurchaseStatus());
        result.put("confirmDate", entity.getConfirmDate());
        result.put("operationType", entity.getOperationType());

        return ApiResponse.ok(result);
    }

    @Operation(summary = "撤销买入", description = "撤销待确认的买入操作")
    @PostMapping("/{id}/cancel")
    public ApiResponse<String> cancelPurchase(
            HttpServletRequest request,
            @Parameter(description = "买入记录ID") @PathVariable Long id) {
        Long userId = getCurrentUserId(request);
        boolean success = purchaseConfirmationService.cancelPurchase(id, userId);
        return success ? ApiResponse.ok("撤销成功", "SUCCESS") : ApiResponse.error(400, "撤销失败，只能撤销待确认的买入");
    }

    @Operation(summary = "获取待确认的买入记录", description = "获取用户所有待确认的买入记录")
    @GetMapping("/pending")
    public ApiResponse<List<UserWatchlistEntity>> getPendingPurchases(HttpServletRequest request) {
        Long userId = getCurrentUserId(request);
        List<UserWatchlistEntity> pendingList = purchaseConfirmationService.getPendingPurchases(userId);
        return ApiResponse.ok(pendingList);
    }

    @Operation(summary = "修改持仓", description = "直接修改持仓金额（立即生效，无需等待确认）")
    @PutMapping("/{code}/holding")
    public ApiResponse<Map<String, Object>> updateHolding(
            HttpServletRequest request,
            @Parameter(description = "基金代码") @PathVariable String code,
            @Parameter(description = "持仓金额(元)") @RequestParam BigDecimal amount) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) < 0) {
            return ApiResponse.error(400, "请输入有效的持仓金额");
        }

        Long userId = getCurrentUserId(request);

        // 获取基金最新净值
        BigDecimal latestNav = getLatestNav(code);
        if (latestNav == null || latestNav.compareTo(BigDecimal.ZERO) <= 0) {
            return ApiResponse.error(400, "无法获取基金净值，请稍后再试");
        }

        // 直接修改持仓（立即生效）
        UserWatchlistEntity entity = purchaseConfirmationService.updateHolding(
                userId, code, amount, latestNav);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("fundCode", code);
        result.put("amount", amount);
        result.put("nav", latestNav);
        result.put("purchaseStatus", entity.getPurchaseStatus());
        result.put("operationType", entity.getOperationType());

        return ApiResponse.ok(result);
    }

    // ========== 自选基金分组功能 ==========

    @Operation(summary = "获取用户所有分组")
    @GetMapping("/groups")
    public ApiResponse<List<com.fundanalysis.infrastructure.persistence.entity.WatchlistGroupEntity>> getGroups(HttpServletRequest request) {
        Long userId = getCurrentUserId(request);
        List<com.fundanalysis.infrastructure.persistence.entity.WatchlistGroupEntity> groups = watchlistGroupMapper.selectList(
                new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<com.fundanalysis.infrastructure.persistence.entity.WatchlistGroupEntity>()
                        .eq("user_id", userId)
                        .orderByAsc("sort_order"));
        return ApiResponse.ok(groups);
    }

    @Operation(summary = "创建分组")
    @PostMapping("/groups")
    public ApiResponse<com.fundanalysis.infrastructure.persistence.entity.WatchlistGroupEntity> createGroup(
            HttpServletRequest request,
            @Parameter(description = "分组名称") @RequestParam String groupName) {
        Long userId = getCurrentUserId(request);

        // 检查是否重名
        Long count = watchlistGroupMapper.selectCount(
                new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<com.fundanalysis.infrastructure.persistence.entity.WatchlistGroupEntity>()
                        .eq("user_id", userId)
                        .eq("group_name", groupName));
        if (count > 0) {
            return ApiResponse.error(400, "分组名称已存在");
        }

        com.fundanalysis.infrastructure.persistence.entity.WatchlistGroupEntity group = new com.fundanalysis.infrastructure.persistence.entity.WatchlistGroupEntity();
        group.setUserId(userId);
        group.setGroupName(groupName);
        group.setSortOrder(0);
        watchlistGroupMapper.insert(group);
        return ApiResponse.ok("创建成功", group);
    }

    @Operation(summary = "删除分组")
    @DeleteMapping("/groups/{groupId}")
    public ApiResponse<Void> deleteGroup(
            HttpServletRequest request,
            @Parameter(description = "分组ID") @PathVariable Long groupId) {
        Long userId = getCurrentUserId(request);

        // 验证分组属于当前用户
        com.fundanalysis.infrastructure.persistence.entity.WatchlistGroupEntity group = watchlistGroupMapper.selectById(groupId);
        if (group == null || !group.getUserId().equals(userId)) {
            return ApiResponse.error(403, "无权操作此分组");
        }

        // 将该分组下的基金移回默认分组（group_id设为null）
        com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<com.fundanalysis.infrastructure.persistence.entity.UserWatchlistEntity> updateWrapper =
                new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<>();
        updateWrapper.eq("group_id", groupId).set("group_id", null);
        userWatchlistMapper.update(null, updateWrapper);

        watchlistGroupMapper.deleteById(groupId);
        return ApiResponse.ok("删除成功", null);
    }

    @Operation(summary = "移动基金到分组")
    @PutMapping("/{code}/group")
    public ApiResponse<Void> moveFundToGroup(
            HttpServletRequest request,
            @Parameter(description = "基金代码") @PathVariable String code,
            @Parameter(description = "分组ID，传空移出分组") @RequestParam(required = false) Long groupId) {
        Long userId = getCurrentUserId(request);

        com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<com.fundanalysis.infrastructure.persistence.entity.UserWatchlistEntity> updateWrapper =
                new com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper<>();
        updateWrapper.eq("user_id", userId).eq("fund_code", code).set("group_id", groupId);
        userWatchlistMapper.update(null, updateWrapper);

        return ApiResponse.ok("移动成功", null);
    }

    // ========== 组合分析 ==========

    @Operation(summary = "组合风险指标", description = "获取用户自选基金组合的加权风险指标")
    @GetMapping("/portfolio/risk")
    public ApiResponse<Map<String, Object>> getPortfolioRisk(HttpServletRequest request) {
        Long userId = getCurrentUserId(request);
        try {
            return ApiResponse.ok(portfolioAnalysisService.getPortfolioRisk(userId));
        } catch (Exception e) {
            log.warn("获取组合风险指标失败: {}", e.getMessage());
            return ApiResponse.ok(Map.of());
        }
    }

    @Operation(summary = "持仓重叠分析", description = "获取用户自选基金的持仓重叠分析")
    @GetMapping("/portfolio/overlap")
    public ApiResponse<List<Map<String, Object>>> getPortfolioOverlap(HttpServletRequest request) {
        Long userId = getCurrentUserId(request);
        try {
            return ApiResponse.ok(portfolioAnalysisService.getPortfolioOverlap(userId));
        } catch (Exception e) {
            log.warn("获取持仓重叠分析失败: {}", e.getMessage());
            return ApiResponse.ok(List.of());
        }
    }

    @Operation(summary = "组合持仓穿透", description = "获取用户自选基金组合的持仓穿透分析")
    @GetMapping("/holdings/penetration")
    public ApiResponse<Map<String, Object>> getPortfolioPenetration(HttpServletRequest request) {
        Long userId = getCurrentUserId(request);
        try {
            return ApiResponse.ok(positionPenetrationService.getPortfolioPenetration(userId));
        } catch (Exception e) {
            log.warn("组合持仓穿透分析失败: {}", e.getMessage());
            return ApiResponse.ok(Map.of());
        }
    }
}
