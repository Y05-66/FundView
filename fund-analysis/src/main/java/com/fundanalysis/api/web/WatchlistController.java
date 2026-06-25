package com.fundanalysis.api.web;

import com.fundanalysis.api.dto.ApiResponse;
import com.fundanalysis.api.dto.FundInfoDto;
import com.fundanalysis.api.dto.FundNavDto;
import com.fundanalysis.application.service.DataSchedulerService;
import com.fundanalysis.application.service.FundDataService;
import com.fundanalysis.infrastructure.persistence.entity.FundNavEntity;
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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 自选基金管理控制器
 *
 * <p>提供用户自选基金的 REST 管理接口，是基金收藏和持仓管理的核心入口。</p>
 *
 * <p>主要职责：</p>
 * <ul>
 *   <li>自选基金的增删查及状态检查</li>
 *   <li>定投计划的设置、取消、暂停/恢复</li>
 *   <li>买入确认机制（15:00 前后不同确认规则）及持仓修改</li>
 *   <li>自选基金分组管理（创建、删除、移动基金到分组）</li>
 *   <li>收益日历、批量涨幅查询、组合风险/重叠/穿透分析</li>
 *   <li>截图识别导入基金及批量添加自选</li>
 * </ul>
 *
 * <p>认证说明：所有接口均需登录，通过 HttpServletRequest 中的 userId 属性获取当前用户身份。</p>
 *
 * @see WatchlistService 自选基金业务服务
 * @see PurchaseConfirmationService 买入确认服务
 * @see PortfolioAnalysisService 组合分析服务
 * @see PositionPenetrationService 持仓穿透分析服务
 */
@Slf4j
@Tag(name = "自选基金", description = "用户自选基金管理")
@RestController
@RequestMapping("/api/v1/users/watchlist")
@RequiredArgsConstructor
public class WatchlistController {

    /** 自选基金业务服务，负责自选列表的增删查和定投管理 */
    private final WatchlistService watchlistService;

    /** 基金数据查询服务，用于获取净值、日涨幅等基础数据 */
    private final FundDataService fundDataService;

    /** 数据调度服务，用于批量获取 NAV 数据 */
    private final DataSchedulerService dataSchedulerService;

    /** 买入确认服务，负责买入记录管理和持仓修改 */
    private final PurchaseConfirmationService purchaseConfirmationService;

    /** 组合分析服务，负责组合风险指标和持仓重叠分析 */
    private final PortfolioAnalysisService portfolioAnalysisService;

    /** 持仓穿透分析服务，负责组合持仓穿透分析 */
    private final PositionPenetrationService positionPenetrationService;

    /** 基金净值 Mapper，用于查询周期收益 */
    private final com.fundanalysis.infrastructure.persistence.mapper.FundNavMapper fundNavMapper;

    /** 自选分组 Mapper，负责分组的增删查 */
    private final com.fundanalysis.infrastructure.persistence.mapper.WatchlistGroupMapper watchlistGroupMapper;

    /** 用户自选 Mapper，负责更新基金所属分组 */
    private final com.fundanalysis.infrastructure.persistence.mapper.UserWatchlistMapper userWatchlistMapper;

    /**
     * 从请求中获取当前登录用户 ID
     *
     * @param request HTTP 请求，userId 由认证拦截器设置
     * @return 用户 ID
     * @throws BusinessException 未登录时抛出
     */
    private Long getCurrentUserId(HttpServletRequest request) {
        Object userId = request.getAttribute("userId");
        if (userId == null) {
            throw new com.fundanalysis.api.web.BusinessException("未登录");
        }
        return Long.valueOf(userId.toString());
    }

    /**
     * 获取当前用户的自选基金列表
     *
     * @param request HTTP 请求
     * @return 自选基金信息列表
     */
    @Operation(summary = "获取自选基金列表")
    @GetMapping
    public ApiResponse<List<FundInfoDto>> getWatchlist(HttpServletRequest request) {
        return ApiResponse.ok(watchlistService.getUserWatchlist(getCurrentUserId(request)));
    }

    /**
     * 添加基金到自选列表
     *
     * @param request HTTP 请求
     * @param code    基金代码
     * @return 操作结果消息
     */
    @Operation(summary = "添加自选基金", description = "添加基金到自选收藏夹")
    @PostMapping("/{code}")
    public ApiResponse<String> addToWatchlist(
            HttpServletRequest request,
            @Parameter(description = "基金代码") @PathVariable String code) {
        boolean success = watchlistService.addToWatchlist(getCurrentUserId(request), code, null, true);
        if (success) {
            return ApiResponse.ok("已添加到自选");
        }
        return ApiResponse.error(400, "基金不存在或已在自选中");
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

    /**
     * 从自选列表移除基金
     *
     * @param request HTTP 请求
     * @param code    基金代码
     * @return 操作结果消息
     */
    @Operation(summary = "移除自选基金")
    @DeleteMapping("/{code}")
    public ApiResponse<String> removeFromWatchlist(
            HttpServletRequest request,
            @Parameter(description = "基金代码") @PathVariable String code) {
        boolean success = watchlistService.removeFromWatchlist(getCurrentUserId(request), code);
        return success ? ApiResponse.ok("移除成功", "SUCCESS") : ApiResponse.ok("未找到", "FAILED");
    }

    /**
     * 检查基金是否已在自选列表中
     *
     * @param request HTTP 请求
     * @param code    基金代码
     * @return 包含 inWatchlist 布尔值的 Map
     */
    @Operation(summary = "检查是否已自选")
    @GetMapping("/{code}/check")
    public ApiResponse<Map<String, Boolean>> checkWatchlist(
            HttpServletRequest request,
            @Parameter(description = "基金代码") @PathVariable String code) {
        boolean inWatchlist = watchlistService.isInWatchlist(getCurrentUserId(request), code);
        return ApiResponse.ok(Map.of("inWatchlist", inWatchlist));
    }

    // ========== 定投功能接口 ==========

    /**
     * 设置定投计划
     *
     * @param request   HTTP 请求
     * @param code      基金代码
     * @param amount    定投金额（元）
     * @param frequency 定投频率（daily=每天, mon/tue/wed/thu/fri=每周几）
     * @return 操作结果消息
     */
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

    /**
     * 取消定投计划
     *
     * @param request HTTP 请求
     * @param code    基金代码
     * @return 操作结果消息
     */
    @Operation(summary = "取消定投计划", description = "取消自选基金的定投计划")
    @DeleteMapping("/{code}/auto-invest")
    public ApiResponse<String> cancelAutoInvest(
            HttpServletRequest request,
            @Parameter(description = "基金代码") @PathVariable String code) {
        boolean success = watchlistService.cancelAutoInvest(getCurrentUserId(request), code);
        return success ? ApiResponse.ok("取消成功", "SUCCESS") : ApiResponse.error(400, "取消失败");
    }

    /**
     * 暂停或恢复定投计划
     *
     * @param request HTTP 请求
     * @param code    基金代码
     * @return 操作结果消息
     */
    @Operation(summary = "暂停/恢复定投", description = "暂停或恢复自选基金的定投计划")
    @PutMapping("/{code}/auto-invest/toggle")
    public ApiResponse<String> toggleAutoInvest(
            HttpServletRequest request,
            @Parameter(description = "基金代码") @PathVariable String code) {
        boolean success = watchlistService.toggleAutoInvest(getCurrentUserId(request), code);
        return success ? ApiResponse.ok("操作成功", "SUCCESS") : ApiResponse.error(400, "操作失败");
    }

    /**
     * 获取收益日历
     *
     * <p>获取指定月份每个交易日的盈亏数据，用于展示收益日历视图。</p>
     *
     * @param request HTTP 请求
     * @param year    年份，默认当前年
     * @param month   月份，默认当前月
     * @return 收益日历数据
     */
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

    /**
     * 批量获取自选基金当日涨幅及盈亏
     *
     * <p>一次性获取所有自选基金的当日涨幅、最新净值、多周期涨幅（1周/1月/1年）及模拟盈亏信息。
     * 内部包含自动修复 NAV 缺失数据的逻辑。</p>
     *
     * @param request HTTP 请求
     * @return 以基金代码为 key 的涨幅和盈亏信息 Map
     */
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

            // 检查是否有基金缺少周期收益数据（因 unit_nav 为 NULL）
            List<String> missingCodes = fundCodes.stream()
                    .filter(code -> !periodReturnsMap.containsKey(code) || periodReturnsMap.get(code).isEmpty())
                    .toList();
            if (!missingCodes.isEmpty()) {
                log.info("自选基金中有 {} 只缺少周期收益数据，尝试从批量API获取NAV", missingCodes.size());
                // 从批量API获取正确的NAV数据并更新数据库
                java.util.Map<String, java.util.Map<String, String>> batchData =
                        dataSchedulerService.fetchBatchNavDataForCodes(missingCodes);
                int updated = 0;
                for (var entry : batchData.entrySet()) {
                    String code = entry.getKey();
                    java.util.Map<String, String> data = entry.getValue();
                    String navStr = data.get("nav");
                    String navDateStr = data.get("navDate");
                    if (navStr != null && navDateStr != null) {
                        try {
                            java.math.BigDecimal nav = new java.math.BigDecimal(navStr);
                            java.time.LocalDate navDate = java.time.LocalDate.parse(navDateStr);
                            // 更新数据库中的NAV
                            FundNavEntity existing = fundNavMapper.selectOne(
                                    new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<FundNavEntity>()
                                            .eq("fund_code", code)
                                            .eq("nav_date", navDate)
                                            .last("LIMIT 1"));
                            if (existing != null && (existing.getUnitNav() == null || existing.getUnitNav().compareTo(java.math.BigDecimal.ZERO) == 0)) {
                                existing.setUnitNav(nav);
                                fundNavMapper.updateById(existing);
                                updated++;
                            }
                        } catch (Exception e) { log.debug("更新NAV失败: {}", e.getMessage()); }
                    }
                }
                if (updated > 0) {
                    log.info("更新了 {} 只基金的NAV数据", updated);
                    // 重新获取周期收益
                    periodReturns = fundNavMapper.getPeriodReturnsByFundCodes(missingCodes);
                    for (java.util.Map<String, Object> row : periodReturns) {
                        String code = (String) row.get("fundCode");
                        java.util.Map<String, java.math.BigDecimal> periods = periodReturnsMap.getOrDefault(code, new java.util.HashMap<>());
                        if (row.get("return1w") != null) periods.put("return1w", new java.math.BigDecimal(row.get("return1w").toString()));
                        if (row.get("return1m") != null) periods.put("return1m", new java.math.BigDecimal(row.get("return1m").toString()));
                        if (row.get("return1y") != null) periods.put("return1y", new java.math.BigDecimal(row.get("return1y").toString()));
                        periodReturnsMap.put(code, periods);
                    }
                }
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

    /**
     * 买入基金
     *
     * <p>模拟买入基金，需等待确认。15:00 前买入下一个交易日确认，15:00 后买入下下个交易日确认。
     * 买入时自动扣除申购费率。</p>
     *
     * @param request          HTTP 请求
     * @param code             基金代码
     * @param amount           买入金额（元）
     * @param purchaseTimeType 买入时间类型：before_15=15:00前，after_15=15:00后
     * @return 买入结果，包含确认状态和费用信息
     */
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

    /**
     * 撤销待确认的买入操作
     *
     * @param request HTTP 请求
     * @param id      买入记录 ID
     * @return 操作结果消息
     */
    @Operation(summary = "撤销买入", description = "撤销待确认的买入操作")
    @PostMapping("/{id}/cancel")
    public ApiResponse<String> cancelPurchase(
            HttpServletRequest request,
            @Parameter(description = "买入记录ID") @PathVariable Long id) {
        Long userId = getCurrentUserId(request);
        boolean success = purchaseConfirmationService.cancelPurchase(id, userId);
        return success ? ApiResponse.ok("撤销成功", "SUCCESS") : ApiResponse.error(400, "撤销失败，只能撤销待确认的买入");
    }

    /**
     * 获取用户所有待确认的买入记录
     *
     * @param request HTTP 请求
     * @return 待确认买入记录列表
     */
    @Operation(summary = "获取待确认的买入记录", description = "获取用户所有待确认的买入记录")
    @GetMapping("/pending")
    public ApiResponse<List<UserWatchlistEntity>> getPendingPurchases(HttpServletRequest request) {
        Long userId = getCurrentUserId(request);
        List<UserWatchlistEntity> pendingList = purchaseConfirmationService.getPendingPurchases(userId);
        return ApiResponse.ok(pendingList);
    }

    /**
     * 直接修改持仓金额
     *
     * <p>立即生效，无需等待确认。可用于手动调整持仓或记录历史持仓。</p>
     *
     * @param request HTTP 请求
     * @param code    基金代码
     * @param amount  持仓金额（元）
     * @return 修改结果
     */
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

    /**
     * 获取用户所有自选分组
     *
     * @param request HTTP 请求
     * @return 分组列表，按排序顺序返回
     */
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

    /**
     * 创建自选分组
     *
     * @param request   HTTP 请求
     * @param groupName 分组名称（不可重复）
     * @return 创建的分组信息
     */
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

    /**
     * 删除自选分组
     *
     * <p>删除分组时，该分组下的基金会移回默认分组（group_id 设为 null）。</p>
     *
     * @param request HTTP 请求
     * @param groupId 分组 ID
     * @return 操作结果
     */
    @Operation(summary = "删除分组")
    @DeleteMapping("/groups/{groupId}")
    @org.springframework.transaction.annotation.Transactional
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
        updateWrapper.eq("group_id", groupId).eq("user_id", userId).set("group_id", null);
        userWatchlistMapper.update(null, updateWrapper);

        watchlistGroupMapper.deleteById(groupId);
        return ApiResponse.ok("删除成功", null);
    }

    /**
     * 移动基金到指定分组
     *
     * @param request HTTP 请求
     * @param code    基金代码
     * @param groupId 分组 ID，传空则移出分组
     * @return 操作结果
     */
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

    /**
     * 获取用户自选基金组合的加权风险指标
     *
     * @param request HTTP 请求
     * @return 组合风险指标数据
     */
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

    /**
     * 获取用户自选基金的持仓重叠分析
     *
     * @param request HTTP 请求
     * @return 持仓重叠分析结果列表
     */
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

    /**
     * 获取用户自选基金组合的持仓穿透分析
     *
     * @param request HTTP 请求
     * @return 组合持仓穿透分析结果
     */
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

    // ========== 截图导入功能 ==========

    /** 截图导入服务，负责 AI 识别截图中的基金信息 */
    private final com.fundanalysis.application.service.ScreenshotImportService screenshotImportService;

    /**
     * 上传截图识别基金信息
     *
     * <p>支持支付宝等基金 App 截图，通过 AI 识别其中的基金代码和持仓信息。</p>
     *
     * @param request HTTP 请求
     * @param body    包含 imageBase64 字段的请求体
     * @return 识别出的基金信息列表
     */
    @Operation(summary = "截图识别基金", description = "上传支付宝等基金App截图，AI识别其中的基金信息")
    @PostMapping("/screenshot-recognize")
    public ApiResponse<Map<String, Object>> recognizeScreenshot(
            HttpServletRequest request,
            @Parameter(description = "截图文件（base64编码）") @RequestBody Map<String, String> body) {
        String imageBase64 = body.get("imageBase64");
        if (imageBase64 == null || imageBase64.isBlank()) {
            return ApiResponse.error(400, "请上传截图");
        }

        try {
            // 移除 base64 前缀（如果有）
            if (imageBase64.contains(",")) {
                imageBase64 = imageBase64.split(",")[1];
            }
            Map<String, Object> result = screenshotImportService.recognizeFunds(imageBase64);
            return ApiResponse.ok(result);
        } catch (Exception e) {
            log.error("截图识别失败: {}", e.getMessage());
            return ApiResponse.error(500, "截图识别失败: " + e.getMessage());
        }
    }

    /**
     * 批量添加基金到自选列表
     *
     * @param request HTTP 请求
     * @param funds   基金列表，每项包含 code（基金代码）和可选的 amount（持仓金额）
     * @return 添加结果，包含成功和失败数量
     */
    @Operation(summary = "批量添加自选基金", description = "批量添加基金到自选列表")
    @PostMapping("/batch")
    public ApiResponse<Map<String, Object>> batchAddToWatchlist(
            HttpServletRequest request,
            @RequestBody List<Map<String, Object>> funds) {
        Long userId = getCurrentUserId(request);
        if (funds == null || funds.isEmpty()) {
            return ApiResponse.error(400, "请选择要添加的基金");
        }

        int successCount = 0;
        int failCount = 0;
        List<String> errors = new ArrayList<>();

        for (Map<String, Object> fund : funds) {
            String code = (String) fund.get("code");
            if (code == null || code.isBlank()) {
                failCount++;
                errors.add("基金代码不能为空");
                continue;
            }

            try {
                BigDecimal amount = BigDecimal.ZERO;
                Object amountObj = fund.get("amount");
                if (amountObj != null) {
                    if (amountObj instanceof Number) {
                        amount = new BigDecimal(amountObj.toString());
                    } else if (amountObj instanceof String && !((String) amountObj).isBlank()) {
                        amount = new BigDecimal((String) amountObj);
                    }
                }

                boolean success = watchlistService.addToWatchlist(userId, code, amount, true);
                if (success) {
                    successCount++;
                } else {
                    failCount++;
                    errors.add("基金 " + code + " 添加失败");
                }
            } catch (Exception e) {
                failCount++;
                errors.add("基金 " + code + ": " + e.getMessage());
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("successCount", successCount);
        result.put("failCount", failCount);
        if (!errors.isEmpty()) {
            result.put("errors", errors);
        }

        return ApiResponse.ok(result);
    }
}
