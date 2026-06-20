package com.fundanalysis.application.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fundanalysis.api.dto.FundInfoDto;
import com.fundanalysis.api.dto.FundNavDto;
import com.fundanalysis.common.util.TradingDayUtil;
import com.fundanalysis.infrastructure.persistence.converter.FundEntityConverter;
import com.fundanalysis.infrastructure.persistence.entity.FundInfoEntity;
import com.fundanalysis.infrastructure.persistence.entity.FundNavEntity;
import com.fundanalysis.infrastructure.persistence.entity.UserWatchlistEntity;
import com.fundanalysis.infrastructure.persistence.mapper.FundInfoMapper;
import com.fundanalysis.infrastructure.persistence.mapper.FundNavMapper;
import com.fundanalysis.infrastructure.persistence.mapper.UserWatchlistMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 自选基金服务
 * <p>
 * 管理用户的自选基金（收藏/关注）功能，支持自选基金的增删查操作。
 * 主要职责包括：
 * <ul>
 *   <li>获取用户的自选基金列表（含实时涨幅数据，保持自选排序）</li>
 *   <li>添加基金到自选（自动去重，校验基金是否存在）</li>
 *   <li>从自选中移除基金</li>
 *   <li>查询基金是否已在自选中</li>
 * </ul>
 * <p>
 * 自选列表中的涨幅数据复用 {@link FundDataService#fetchDailyReturns} 的估算逻辑，
 * 保证与基金列表页展示的涨幅数据一致。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WatchlistService {

    /** 用户自选基金 Mapper */
    private final UserWatchlistMapper watchlistMapper;
    /** 基金信息 Mapper */
    private final FundInfoMapper fundInfoMapper;
    /** 基金净值 Mapper */
    private final FundNavMapper fundNavMapper;
    /** 领域对象与持久化实体之间的转换器 */
    private final FundEntityConverter converter;
    /** 交易日工具 */
    private final TradingDayUtil tradingDayUtil;

    /** 基金数据服务（用于获取日涨幅数据）- 延迟注入避免循环依赖 */
    private FundDataService fundDataService;

    @Autowired
    public void setFundDataService(@Lazy FundDataService fundDataService) {
        this.fundDataService = fundDataService;
    }

    /**
     * 获取用户的自选基金列表
     * <p>
     * 返回结果按自选排序字段（sort_order）排列，并附带每只基金的当日涨幅数据。
     * 涨幅数据的获取策略与基金列表页一致（交易日/非交易日自动切换）。
     *
     * @param userId 用户ID
     * @return 自选基金信息列表（含当日涨幅和是否为估值标记），按自选顺序排列
     */
    public List<FundInfoDto> getUserWatchlist(Long userId) {
        List<UserWatchlistEntity> watchlist = watchlistMapper.selectList(
                new QueryWrapper<UserWatchlistEntity>()
                        .eq("user_id", userId)
                        .orderByAsc("sort_order"));

        if (watchlist.isEmpty()) return new ArrayList<>();

        List<String> fundCodes = watchlist.stream()
                .map(UserWatchlistEntity::getFundCode)
                .toList();

        List<FundInfoEntity> funds = fundInfoMapper.selectList(
                new QueryWrapper<FundInfoEntity>()
                        .in("fund_code", fundCodes));

        // Fetch daily returns using the same logic as fund list
        Map<String, BigDecimal> dailyReturnMap = new HashMap<>();
        Map<String, Boolean> isEstimateMap = new HashMap<>();
        fundDataService.fetchDailyReturns(fundCodes, dailyReturnMap, isEstimateMap);

        // 将 funds 转为 Map，避免 O(n*m) 线性扫描
        Map<String, FundInfoEntity> fundMap = funds.stream()
                .collect(java.util.stream.Collectors.toMap(FundInfoEntity::getFundCode, f -> f, (a, b) -> a));

        // Preserve watchlist order
        return watchlist.stream()
                .map(w -> {
                    FundInfoEntity f = fundMap.get(w.getFundCode());
                    if (f == null) return null;
                    FundInfoDto dto = toDto(converter.toDomain(f));
                    dto.setDailyReturn(dailyReturnMap.get(f.getFundCode()));
                    dto.setIsEstimate(isEstimateMap.getOrDefault(f.getFundCode(), false));
                    dto.setPurchaseAmount(w.getPurchaseAmount());
                    dto.setPurchaseNav(w.getPurchaseNav());
                    dto.setPurchaseDate(w.getPurchaseDate());
                    dto.setAutoInvestEnabled(w.getAutoInvestEnabled());
                    dto.setAutoInvestAmount(w.getAutoInvestAmount());
                    dto.setAutoInvestFrequency(w.getAutoInvestFrequency());
                    dto.setAutoInvestLastDate(w.getAutoInvestLastDate());
                    return dto;
                })
                .filter(f -> f != null)
                .toList();
    }

    /**
     * 添加基金到自选列表（不含买入金额）
     */
    public boolean addToWatchlist(Long userId, String fundCode) {
        return addToWatchlist(userId, fundCode, null, true);
    }

    /**
     * 添加基金到自选列表（含模拟买入金额）
     * <p>
     * 买入规则（标准基金交易规则）：
     * - isBeforeCutOff = true（15:00前买入）：按当天净值计算，purchase_date = 当天
     * - isBeforeCutOff = false（15:00后买入）：按下个交易日净值计算，purchase_date = 下个交易日
     *
     * @param userId         用户ID
     * @param fundCode       基金代码
     * @param purchaseAmount 模拟买入金额（可为 null 表示不设置）
     * @param isBeforeCutOff 是否在15:00前买入
     * @return true=添加成功，false=基金不存在
     */
    public boolean addToWatchlist(Long userId, String fundCode, BigDecimal purchaseAmount, boolean isBeforeCutOff) {
        // Check if fund exists
        FundInfoEntity fund = fundInfoMapper.selectOne(
                new QueryWrapper<FundInfoEntity>().eq("fund_code", fundCode));
        if (fund == null) return false;

        // Check if already in watchlist
        UserWatchlistEntity existing = watchlistMapper.selectOne(
                new QueryWrapper<UserWatchlistEntity>()
                        .eq("user_id", userId)
                        .eq("fund_code", fundCode));
        if (existing != null) {
            // 已存在，更新买入金额
            if (purchaseAmount != null && purchaseAmount.compareTo(BigDecimal.ZERO) > 0) {
                setPurchaseInfo(existing, fundCode, purchaseAmount, isBeforeCutOff);
                watchlistMapper.updateById(existing);
            }
            return true;
        }

        UserWatchlistEntity entity = new UserWatchlistEntity();
        entity.setUserId(userId);
        entity.setFundCode(fundCode);
        entity.setSortOrder(0);

        // 设置模拟买入信息
        if (purchaseAmount != null && purchaseAmount.compareTo(BigDecimal.ZERO) > 0) {
            setPurchaseInfo(entity, fundCode, purchaseAmount, isBeforeCutOff);
        }

        watchlistMapper.insert(entity);
        log.info("Added fund {} to watchlist for user {}, amount: {}, beforeCutOff: {}", fundCode, userId, purchaseAmount, isBeforeCutOff);
        return true;
    }

    /**
     * 根据标准基金交易规则设置买入信息
     *
     * <p>交易规则：</p>
     * <ul>
     *   <li>15:00前买入：按当天净值成交</li>
     *   <li>15:00后买入：按下个交易日净值成交</li>
     * </ul>
     *
     * <p>确认规则（T+N）：</p>
     * <ul>
     *   <li>股票型(1)、混合型(2)、债券型(3)、货币型(4)、另类(5)、FOF(6)：T+1（下一个交易日确认份额）</li>
     *   <li>QDII(7)：T+2（下两个交易日确认份额）</li>
     * </ul>
     *
     * <p>费用计算：</p>
     * <ul>
     *   <li>如果基金有申购费率，自动扣除费用：netAmount = purchaseAmount / (1 + purchaseFeeRate)</li>
     * </ul>
     */
    private void setPurchaseInfo(UserWatchlistEntity entity, String fundCode, BigDecimal purchaseAmount, boolean isBeforeCutOff) {
        LocalDate today = LocalDate.now();

        // 获取申购费率并计算扣除费用后的实际投入金额
        BigDecimal netAmount = purchaseAmount;
        BigDecimal purchaseFeeRate = getPurchaseFeeRate(fundCode);
        if (purchaseFeeRate != null && purchaseFeeRate.compareTo(BigDecimal.ZERO) > 0) {
            // 实际投入金额 = 用户金额 / (1 + 费率)
            netAmount = purchaseAmount.divide(BigDecimal.ONE.add(purchaseFeeRate), 2, RoundingMode.HALF_UP);
            BigDecimal fee = purchaseAmount.subtract(netAmount);
            log.info("扣除申购费: 基金={}, 用户金额={}, 费率={}, 费用={}, 实际投入={}",
                    fundCode, purchaseAmount, purchaseFeeRate, fee, netAmount);
        }

        // 获取基金类型，判断T+几确认
        // 股票型(1)、混合型(2)、债券型(3)、货币型(4)、另类(5)、FOF(6)：T+1
        // QDII(7)：T+2（跨境交易需要更长时间结算）
        int fundType = getFundType(fundCode);
        int confirmDays = (fundType == 7) ? 2 : 1; // QDII T+2，其他 T+1

        LocalDate navDate;      // 净值日期（按哪天的净值计算）
        LocalDate confirmDate;  // 确认日期（份额到账日期）
        BigDecimal purchaseNav;

        if (isBeforeCutOff) {
            // 15:00 前买入：按当天净值
            navDate = today;
            purchaseNav = getNavForDate(fundCode, today);
            // 如果今天的净值还没出来（19:00前），用最近的净值作为参考
            if (purchaseNav == null) {
                purchaseNav = getLatestNav(fundCode);
            }
        } else {
            // 15:00 后买入：按下个交易日净值
            navDate = tradingDayUtil.getNextTradingDay(today);
            purchaseNav = null; // 待实际净值出来后更新
        }

        // 计算确认日期：从净值日期开始往后找 N 个交易日
        confirmDate = navDate;
        for (int i = 0; i < confirmDays; i++) {
            confirmDate = tradingDayUtil.getNextTradingDay(confirmDate);
        }

        entity.setPurchaseAmount(netAmount);
        entity.setPurchaseNav(purchaseNav);
        entity.setPurchaseDate(navDate);  // 存储净值日期，用于盈亏计算

        log.info("设置买入信息: 基金={}, 类型={}, T+{}, 金额={}, 实际投入={}, 净值日期={}, 确认日期={}, 净值={}, 15点前={}",
                fundCode, getFundTypeName(fundType), confirmDays, purchaseAmount, netAmount,
                navDate, confirmDate, purchaseNav, isBeforeCutOff);
    }

    /**
     * 获取基金类型
     *
     * @param fundCode 基金代码
     * @return 基金类型代码（1-7）
     */
    public int getFundType(String fundCode) {
        FundInfoEntity fund = fundInfoMapper.selectOne(
                new QueryWrapper<FundInfoEntity>()
                        .eq("fund_code", fundCode)
                        .select("fund_type"));
        return fund != null && fund.getFundType() != null ? fund.getFundType() : 0;
    }

    /**
     * 获取基金申购费率
     */
    public BigDecimal getPurchaseFeeRate(String fundCode) {
        FundInfoEntity fund = fundInfoMapper.selectOne(
                new QueryWrapper<FundInfoEntity>()
                        .eq("fund_code", fundCode)
                        .select("purchase_fee_rate"));
        return fund != null ? fund.getPurchaseFeeRate() : null;
    }

    /**
     * 获取指定日期的实际净值
     */
    private BigDecimal getNavForDate(String fundCode, LocalDate date) {
        FundNavEntity nav = fundNavMapper.selectOne(
                new QueryWrapper<FundNavEntity>()
                        .eq("fund_code", fundCode)
                        .eq("nav_date", date)
                        .eq("is_estimate", 0)
                        .isNotNull("unit_nav")
                        .last("LIMIT 1"));
        return nav != null ? nav.getUnitNav() : null;
    }

    /**
     * 获取基金最新单位净值
     */
    private BigDecimal getLatestNav(String fundCode) {
        FundNavEntity latestNav = fundNavMapper.selectOne(
                new QueryWrapper<FundNavEntity>()
                        .eq("fund_code", fundCode)
                        .eq("is_estimate", 0)
                        .isNotNull("unit_nav")
                        .orderByDesc("nav_date")
                        .last("LIMIT 1"));
        return latestNav != null ? latestNav.getUnitNav() : null;
    }

    /**
     * 从自选列表中移除基金
     *
     * @param userId   用户ID
     * @param fundCode 基金代码
     * @return true=移除成功，false=该基金不在自选中
     */
    public boolean removeFromWatchlist(Long userId, String fundCode) {
        int deleted = watchlistMapper.delete(
                new QueryWrapper<UserWatchlistEntity>()
                        .eq("user_id", userId)
                        .eq("fund_code", fundCode));
        if (deleted > 0) {
            log.info("Removed fund {} from watchlist for user {}", fundCode, userId);
            return true;
        }
        return false;
    }

    /**
     * 查询基金是否在用户的自选列表中
     *
     * @param userId   用户ID
     * @param fundCode 基金代码
     * @return true=已自选，false=未自选
     */
    public boolean isInWatchlist(Long userId, String fundCode) {
        return watchlistMapper.selectCount(
                new QueryWrapper<UserWatchlistEntity>()
                        .eq("user_id", userId)
                        .eq("fund_code", fundCode)) > 0;
    }

    /**
     * 将基金领域对象转换为DTO（内部方法）
     */
    private FundInfoDto toDto(com.fundanalysis.domain.model.FundInfo fund) {
        if (fund == null) return null;
        return FundInfoDto.builder()
                .fundCode(fund.fundCode())
                .fundName(fund.fundName())
                .fundType(fund.fundType())
                .fundTypeName(getFundTypeName(fund.fundType()))
                .fundSubType(fund.fundSubType())
                .setupDate(fund.setupDate())
                .manageCompany(fund.manageCompany())
                .manageFeeRate(fund.manageFeeRate())
                .netAsset(fund.netAsset())
                .status(fund.status())
                .tags(fund.tags())
                .build();
    }

    /**
     * 根据基金类型代码获取中文名称（内部方法）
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
     * 获取用户的收益日历数据
     *
     * <p>计算指定月份每个交易日的总资产和盈亏：</p>
     * <ul>
     *   <li>遍历用户所有有购买金额的自选基金</li>
     *   <li>查询每个交易日的净值数据</li>
     *   <li>计算每天的总资产 = Σ(购买金额 × 当天净值 / 购买净值)</li>
     *   <li>当天盈亏 = 当天总资产 - 前一天总资产</li>
     * </ul>
     *
     * @param userId 用户ID
     * @param year   年份
     * @param month  月份（1-12）
     * @return 日历数据，包含每天的盈亏信息、月收益、年收益
     */
    public Map<String, Object> getProfitCalendar(Long userId, int year, int month) {
        Map<String, Object> result = new HashMap<>();
        result.put("year", year);
        result.put("month", month);

        // 获取用户有购买金额的自选基金
        List<UserWatchlistEntity> watchlist = watchlistMapper.selectList(
                new QueryWrapper<UserWatchlistEntity>()
                        .eq("user_id", userId)
                        .isNotNull("purchase_amount")
                        .gt("purchase_amount", 0)
                        .isNotNull("purchase_nav")
                        .gt("purchase_nav", 0));

        if (watchlist.isEmpty()) {
            result.put("days", new HashMap<>());
            result.put("totalProfit", BigDecimal.ZERO);
            result.put("totalProfitRate", BigDecimal.ZERO);
            result.put("yearProfit", BigDecimal.ZERO);
            result.put("yearProfitRate", BigDecimal.ZERO);
            return result;
        }

        // 获取年份的起止日期（用于计算年收益）
        LocalDate yearStartDate = LocalDate.of(year, 1, 1);
        LocalDate yearEndDate = LocalDate.of(year, 12, 31);

        // 获取月份的起止日期
        LocalDate startDate = LocalDate.of(year, month, 1);
        LocalDate endDate = startDate.withDayOfMonth(startDate.lengthOfMonth());

        // 获取该月份所有净值数据（按基金代码和日期分组）
        // 包含实际数据和估值数据（QDII基金实际数据有延迟，需要估值补充）
        List<String> fundCodes = watchlist.stream().map(UserWatchlistEntity::getFundCode).toList();
        LocalDate today = LocalDate.now();
        QueryWrapper<FundNavEntity> navQuery = new QueryWrapper<>();
        navQuery.in("fund_code", fundCodes)
                .ge("nav_date", startDate.minusDays(1))  // 需要前一天的数据来计算盈亏
                .le("nav_date", endDate)
                .isNotNull("unit_nav")
                .orderByAsc("nav_date");
        List<FundNavEntity> navList = fundNavMapper.selectList(navQuery);

        // 按日期分组: date -> (fundCode -> nav)
        Map<LocalDate, Map<String, BigDecimal>> navByDate = new HashMap<>();
        // 按日期分组: date -> (fundCode -> dailyReturn) — 直接使用数据库的dailyReturn
        Map<LocalDate, Map<String, BigDecimal>> returnByDate = new HashMap<>();
        for (FundNavEntity nav : navList) {
            navByDate.computeIfAbsent(nav.getNavDate(), k -> new HashMap<>())
                    .put(nav.getFundCode(), nav.getUnitNav());
            if (nav.getDailyReturn() != null) {
                returnByDate.computeIfAbsent(nav.getNavDate(), k -> new HashMap<>())
                        .put(nav.getFundCode(), nav.getDailyReturn());
            }
        }

        // 计算每个交易日的总资产
        // 按日期排序
        List<LocalDate> sortedDates = new ArrayList<>(navByDate.keySet());
        java.util.Collections.sort(sortedDates);

        // 计算每天的总市值（用于日收益计算）
        Map<LocalDate, BigDecimal> dailyTotalAsset = new HashMap<>();
        // 记录每只基金截至当天的最新净值
        Map<String, BigDecimal> latestNavSoFar = new HashMap<>();
        for (LocalDate date : sortedDates) {
            Map<String, BigDecimal> navMap = navByDate.get(date);
            // 更新截至当天的最新净值
            for (Map.Entry<String, BigDecimal> entry : navMap.entrySet()) {
                if (entry.getValue() != null) {
                    latestNavSoFar.put(entry.getKey(), entry.getValue());
                }
            }
            BigDecimal totalAsset = BigDecimal.ZERO;
            for (UserWatchlistEntity item : watchlist) {
                BigDecimal dayNav = navMap.getOrDefault(item.getFundCode(),
                        latestNavSoFar.get(item.getFundCode()));
                if (dayNav != null && item.getPurchaseNav().compareTo(BigDecimal.ZERO) > 0) {
                    BigDecimal asset = item.getPurchaseAmount()
                            .multiply(dayNav)
                            .divide(item.getPurchaseNav(), 2, RoundingMode.HALF_UP);
                    totalAsset = totalAsset.add(asset);
                }
            }
            if (totalAsset.compareTo(BigDecimal.ZERO) > 0) {
                dailyTotalAsset.put(date, totalAsset);
            }
        }

        // 对于今天的总资产，使用绝对最新净值（与自选页面一致）
        // 因为美股基金的净值日期可能滞后，需要用最新可用净值
        BigDecimal todayTotalAsset = BigDecimal.ZERO;
        for (UserWatchlistEntity item : watchlist) {
            FundNavDto latestNavDto = fundDataService.getLatestNav(item.getFundCode());
            BigDecimal latestNav = latestNavDto != null ? latestNavDto.getUnitNav() : null;
            if (latestNav != null && item.getPurchaseNav().compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal asset = item.getPurchaseAmount()
                        .multiply(latestNav)
                        .divide(item.getPurchaseNav(), 2, RoundingMode.HALF_UP);
                todayTotalAsset = todayTotalAsset.add(asset);
            }
        }
        if (todayTotalAsset.compareTo(BigDecimal.ZERO) > 0) {
            dailyTotalAsset.put(today, todayTotalAsset);
        }

        // 计算每天的日收益（使用数据库的dailyReturn字段，与自选页面当日收益一致）
        // 使用当前市值计算：当前市值 = 购买金额 × 当天净值 / 购买净值
        Map<LocalDate, BigDecimal> dailyProfit = new HashMap<>();
        for (LocalDate date : sortedDates) {
            Map<String, BigDecimal> returnMap = returnByDate.get(date);
            Map<String, BigDecimal> navMap = navByDate.get(date);
            BigDecimal profit = BigDecimal.ZERO;
            boolean hasAnyData = false;
            for (UserWatchlistEntity item : watchlist) {
                BigDecimal dailyReturn = returnMap != null ? returnMap.get(item.getFundCode()) : null;
                if (dailyReturn == null) continue; // 该基金当天无数据，跳过
                // 用当天净值计算当前市值
                BigDecimal dayNav = navMap != null ? navMap.get(item.getFundCode()) : null;
                BigDecimal currentValue = item.getPurchaseAmount();
                if (dayNav != null && item.getPurchaseNav().compareTo(BigDecimal.ZERO) > 0) {
                    currentValue = item.getPurchaseAmount()
                            .multiply(dayNav)
                            .divide(item.getPurchaseNav(), 2, RoundingMode.HALF_UP);
                }
                // 该基金当日收益 = 当前市值 × dailyReturn / 100
                BigDecimal fundProfit = currentValue
                        .multiply(dailyReturn)
                        .divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
                profit = profit.add(fundProfit);
                hasAnyData = true;
            }
            if (hasAnyData) {
                dailyProfit.put(date, profit);
            }
        }

        // 对于今天的日历，直接复用自选"当日收益"的计算逻辑
        // 确保日历和自选显示的收益完全一致
        Map<String, BigDecimal> todayReturnMap = new HashMap<>();
        Map<String, Boolean> todayIsEstimateMap = new HashMap<>();
        fundDataService.fetchDailyReturns(fundCodes, todayReturnMap, todayIsEstimateMap);

        BigDecimal todayProfit = BigDecimal.ZERO;
        boolean hasTodayData = false;
        for (UserWatchlistEntity item : watchlist) {
            BigDecimal dailyReturn = todayReturnMap.get(item.getFundCode());
            if (dailyReturn == null) continue;
            // 当前净值 = 最新净值（与自选接口 getWatchlistEstimates 一致）
            FundNavDto latestNavDto = fundDataService.getLatestNav(item.getFundCode());
            BigDecimal latestNav = latestNavDto != null ? latestNavDto.getUnitNav() : null;
            if (latestNav == null || item.getPurchaseNav().compareTo(BigDecimal.ZERO) <= 0) continue;
            // 当前市值 = 购买金额 × 最新净值 / 购买净值
            BigDecimal currentValue = item.getPurchaseAmount()
                    .multiply(latestNav)
                    .divide(item.getPurchaseNav(), 2, RoundingMode.HALF_UP);
            // 当日收益 = 当前市值 × 日涨幅 / 100
            BigDecimal fundProfit = currentValue
                    .multiply(dailyReturn)
                    .divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
            todayProfit = todayProfit.add(fundProfit);
            hasTodayData = true;
        }
        if (hasTodayData) {
            dailyProfit.put(today, todayProfit);
        }

        // 计算每天的盈亏
        Map<String, Map<String, Object>> days = new LinkedHashMap<>();
        BigDecimal monthProfit = BigDecimal.ZERO;
        BigDecimal firstDayAsset = null;

        List<LocalDate> monthDates = sortedDates.stream()
                .filter(d -> !d.isBefore(startDate) && !d.isAfter(endDate))
                .toList();

        for (int i = 0; i < monthDates.size(); i++) {
            LocalDate date = monthDates.get(i);

            BigDecimal todayAsset = dailyTotalAsset.get(date);

            Map<String, Object> dayData = new HashMap<>();
            if (todayAsset != null) {
                dayData.put("totalAsset", todayAsset);
                if (firstDayAsset == null) {
                    firstDayAsset = todayAsset;
                }
            }

            // 使用 dailyProfit 计算当日收益（基于有数据的基金的日涨跌幅）
            if (dailyProfit.containsKey(date)) {
                BigDecimal profit = dailyProfit.get(date);
                BigDecimal profitRate = todayAsset != null && todayAsset.compareTo(BigDecimal.ZERO) > 0
                        ? profit.multiply(new BigDecimal("100")).divide(todayAsset, 2, RoundingMode.HALF_UP)
                        : BigDecimal.ZERO;
                dayData.put("profit", profit);
                dayData.put("profitRate", profitRate);
                dayData.put("hasData", true);
                monthProfit = monthProfit.add(profit);
            } else {
                dayData.put("profit", BigDecimal.ZERO);
                dayData.put("profitRate", BigDecimal.ZERO);
                dayData.put("hasData", false);
            }

            days.put(date.toString(), dayData);
        }

        // 计算月收益率
        BigDecimal monthProfitRate = BigDecimal.ZERO;
        if (firstDayAsset != null && firstDayAsset.compareTo(BigDecimal.ZERO) > 0) {
            monthProfitRate = monthProfit.multiply(new BigDecimal("100"))
                    .divide(firstDayAsset, 2, RoundingMode.HALF_UP);
        }

        // ========== 计算年收益 ==========
        // 年收益 = 当前市值 - 年初市值（如果是年内买入，则从买入日开始计算）
        BigDecimal yearProfit = BigDecimal.ZERO;
        BigDecimal yearProfitRate = BigDecimal.ZERO;

        // 获取当前最新市值（复用投资以来的计算）
        BigDecimal yearCurrentValue = BigDecimal.ZERO;
        BigDecimal yearStartValue = BigDecimal.ZERO;

        // 查询每只基金的最新净值和年初净值
        for (UserWatchlistEntity item : watchlist) {
            BigDecimal purchaseAmount = item.getPurchaseAmount();
            BigDecimal purchaseNav = item.getPurchaseNav();
            LocalDate purchaseDate = item.getPurchaseDate();

            if (purchaseAmount == null || purchaseNav == null || purchaseNav.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }

            // 获取最新净值（包含估值数据，QDII基金实际数据有延迟）
            FundNavEntity latestNavEntity = fundNavMapper.selectOne(
                    new QueryWrapper<FundNavEntity>()
                            .eq("fund_code", item.getFundCode())
                            .isNotNull("unit_nav")
                            .orderByDesc("nav_date")
                            .last("LIMIT 1"));

            if (latestNavEntity != null && latestNavEntity.getUnitNav() != null
                    && latestNavEntity.getUnitNav().compareTo(BigDecimal.ZERO) > 0) {
                // 当前市值
                BigDecimal currentValue = purchaseAmount
                        .multiply(latestNavEntity.getUnitNav())
                        .divide(purchaseNav, 2, RoundingMode.HALF_UP);
                yearCurrentValue = yearCurrentValue.add(currentValue);

                // 判断买入日期是否在年初之前
                boolean purchasedBeforeYearStart = purchaseDate != null && purchaseDate.isBefore(yearStartDate);

                if (purchasedBeforeYearStart) {
                    // 如果年初之前就持有了，需要获取年初的净值来计算年初市值
                    FundNavEntity yearStartNavEntity = fundNavMapper.selectOne(
                            new QueryWrapper<FundNavEntity>()
                                    .eq("fund_code", item.getFundCode())
                                    .isNotNull("unit_nav")
                                    .ge("nav_date", yearStartDate.minusDays(7))
                                    .le("nav_date", yearStartDate)
                                    .orderByDesc("nav_date")
                                    .last("LIMIT 1"));

                    if (yearStartNavEntity != null && yearStartNavEntity.getUnitNav() != null
                            && yearStartNavEntity.getUnitNav().compareTo(BigDecimal.ZERO) > 0) {
                        BigDecimal startValue = purchaseAmount
                                .multiply(yearStartNavEntity.getUnitNav())
                                .divide(purchaseNav, 2, RoundingMode.HALF_UP);
                        yearStartValue = yearStartValue.add(startValue);
                    } else {
                        // 如果找不到年初净值，使用购买金额
                        yearStartValue = yearStartValue.add(purchaseAmount);
                    }
                } else {
                    // 如果是年内买入的，年初市值等于购买金额
                    yearStartValue = yearStartValue.add(purchaseAmount);
                }
            }
        }

        // 计算年收益
        if (yearStartValue.compareTo(BigDecimal.ZERO) > 0) {
            yearProfit = yearCurrentValue.subtract(yearStartValue);
            yearProfitRate = yearProfit.multiply(new BigDecimal("100"))
                    .divide(yearStartValue, 2, RoundingMode.HALF_UP);
        }

        // ========== 计算投资以来总收益 ==========
        BigDecimal totalProfit = BigDecimal.ZERO;
        BigDecimal totalProfitRate = BigDecimal.ZERO;

        // 计算总购买金额和当前总市值
        BigDecimal totalPurchaseAmount = BigDecimal.ZERO;
        BigDecimal totalCurrentValue = BigDecimal.ZERO;

        // 查询每只基金的最新净值
        for (UserWatchlistEntity item : watchlist) {
            BigDecimal purchaseAmount = item.getPurchaseAmount();
            BigDecimal purchaseNav = item.getPurchaseNav();

            if (purchaseAmount == null || purchaseNav == null || purchaseNav.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }

            totalPurchaseAmount = totalPurchaseAmount.add(purchaseAmount);

            // 查询该基金最新的净值（包含估值数据，QDII基金实际数据有延迟）
            FundNavEntity latestNavEntity = fundNavMapper.selectOne(
                    new QueryWrapper<FundNavEntity>()
                            .eq("fund_code", item.getFundCode())
                            .isNotNull("unit_nav")
                            .orderByDesc("nav_date")
                            .last("LIMIT 1"));

            if (latestNavEntity != null && latestNavEntity.getUnitNav() != null
                    && latestNavEntity.getUnitNav().compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal latestNav = latestNavEntity.getUnitNav();
                // 当前市值 = 购买金额 × (最新净值 / 购买净值)
                BigDecimal currentValue = purchaseAmount
                        .multiply(latestNav)
                        .divide(purchaseNav, 2, RoundingMode.HALF_UP);
                totalCurrentValue = totalCurrentValue.add(currentValue);
            } else {
                // 如果没有最新净值，使用购买金额作为当前市值
                totalCurrentValue = totalCurrentValue.add(purchaseAmount);
            }
        }

        // 计算总收益
        if (totalPurchaseAmount.compareTo(BigDecimal.ZERO) > 0) {
            totalProfit = totalCurrentValue.subtract(totalPurchaseAmount);
            totalProfitRate = totalProfit.multiply(new BigDecimal("100"))
                    .divide(totalPurchaseAmount, 2, RoundingMode.HALF_UP);
        }

        result.put("days", days);
        result.put("totalProfit", monthProfit);
        result.put("totalProfitRate", monthProfitRate);
        result.put("yearProfit", yearProfit);
        result.put("yearProfitRate", yearProfitRate);
        result.put("allTimeProfit", totalProfit);
        result.put("allTimeProfitRate", totalProfitRate);
        return result;
    }

    // ========== 定投功能 ==========

    /**
     * 设置定投计划
     *
     * @param userId    用户ID
     * @param fundCode  基金代码
     * @param amount    定投金额（元）
     * @param frequency 定投频率（daily=每天, mon/tue/wed/thu/fri=每周几）
     * @return true=设置成功
     */
    public boolean setAutoInvest(Long userId, String fundCode, BigDecimal amount, String frequency) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            return false;
        }
        if (frequency == null || frequency.isEmpty()) {
            frequency = "daily";
        }

        UserWatchlistEntity item = watchlistMapper.selectOne(
                new QueryWrapper<UserWatchlistEntity>()
                        .eq("user_id", userId)
                        .eq("fund_code", fundCode));

        if (item == null) {
            return false;
        }

        item.setAutoInvestEnabled(1);
        item.setAutoInvestAmount(amount);
        item.setAutoInvestFrequency(frequency);
        watchlistMapper.updateById(item);

        log.info("设置定投: 用户={}, 基金={}, 金额={}, 频率={}", userId, fundCode, amount, frequency);
        return true;
    }

    /**
     * 取消定投计划
     *
     * @param userId   用户ID
     * @param fundCode 基金代码
     * @return true=取消成功
     */
    public boolean cancelAutoInvest(Long userId, String fundCode) {
        UserWatchlistEntity item = watchlistMapper.selectOne(
                new QueryWrapper<UserWatchlistEntity>()
                        .eq("user_id", userId)
                        .eq("fund_code", fundCode));

        if (item == null) {
            return false;
        }

        item.setAutoInvestEnabled(0);
        item.setAutoInvestAmount(null);
        item.setAutoInvestFrequency(null);
        item.setAutoInvestLastDate(null);
        watchlistMapper.updateById(item);

        log.info("取消定投: 用户={}, 基金={}", userId, fundCode);
        return true;
    }

    /**
     * 暂停/恢复定投
     *
     * @param userId   用户ID
     * @param fundCode 基金代码
     * @return true=操作成功
     */
    public boolean toggleAutoInvest(Long userId, String fundCode) {
        UserWatchlistEntity item = watchlistMapper.selectOne(
                new QueryWrapper<UserWatchlistEntity>()
                        .eq("user_id", userId)
                        .eq("fund_code", fundCode));

        if (item == null || item.getAutoInvestEnabled() == null) {
            return false;
        }

        // 切换状态：1->0（暂停）或 0->1（恢复）
        item.setAutoInvestEnabled(item.getAutoInvestEnabled() == 1 ? 0 : 1);
        watchlistMapper.updateById(item);

        log.info("切换定投状态: 用户={}, 基金={}, 新状态={}", userId, fundCode, item.getAutoInvestEnabled());
        return true;
    }

    /**
     * 执行每日定投任务
     *
     * <p>在交易日开盘期间执行，检查所有开启定投的自选基金：</p>
     * <ul>
     *   <li>每天频率：每个交易日执行</li>
     *   <li>每周频率：仅在指定星期几的交易日执行</li>
     * </ul>
     *
     * @param today 今天的日期
     * @return 执行的定投数量
     */
    public int executeDailyAutoInvest(LocalDate today) {
        // 查询所有开启定投的自选记录
        List<UserWatchlistEntity> autoInvestItems = watchlistMapper.selectList(
                new QueryWrapper<UserWatchlistEntity>()
                        .eq("auto_invest_enabled", 1)
                        .isNotNull("auto_invest_amount")
                        .gt("auto_invest_amount", 0)
                        .isNotNull("auto_invest_frequency"));

        if (autoInvestItems.isEmpty()) {
            return 0;
        }

        int executedCount = 0;
        for (UserWatchlistEntity item : autoInvestItems) {
            try {
                // 检查今天是否应该执行定投
                if (!shouldExecuteToday(item, today)) {
                    continue;
                }

                // 检查今天是否已经执行过
                if (today.equals(item.getAutoInvestLastDate())) {
                    continue;
                }

                // 执行定投：增加购买金额
                BigDecimal currentAmount = item.getPurchaseAmount() != null ? item.getPurchaseAmount() : BigDecimal.ZERO;
                BigDecimal investAmount = item.getAutoInvestAmount();

                // 获取当前净值作为定投净值
                BigDecimal currentNav = getLatestNav(item.getFundCode());
                if (currentNav == null || currentNav.compareTo(BigDecimal.ZERO) <= 0) {
                    log.warn("定投失败: 无法获取基金净值, 基金={}", item.getFundCode());
                    continue;
                }

                // 如果是首次购买（没有持仓），设置初始信息
                if (item.getPurchaseNav() == null || item.getPurchaseNav().compareTo(BigDecimal.ZERO) <= 0) {
                    item.setPurchaseNav(currentNav);
                    item.setPurchaseDate(today);
                    item.setPurchaseAmount(investAmount);
                } else {
                    // 已有持仓，计算新的加权平均成本
                    // 新的总金额 = 原金额 + 定投金额
                    // 新的加权净值 = (原金额 + 定投金额) / (原金额/原净值 + 定投金额/当前净值)
                    BigDecimal oldShares = currentAmount.divide(item.getPurchaseNav(), 10, RoundingMode.HALF_UP);
                    BigDecimal newShares = investAmount.divide(currentNav, 10, RoundingMode.HALF_UP);
                    BigDecimal totalShares = oldShares.add(newShares);
                    BigDecimal newTotalAmount = currentAmount.add(investAmount);
                    BigDecimal newAvgNav = newTotalAmount.divide(totalShares, 4, RoundingMode.HALF_UP);

                    item.setPurchaseAmount(newTotalAmount);
                    item.setPurchaseNav(newAvgNav);
                    item.setPurchaseDate(today);
                }

                // 更新上次定投日期
                item.setAutoInvestLastDate(today);
                watchlistMapper.updateById(item);

                log.info("执行定投: 用户={}, 基金={}, 金额={}, 新总额={}",
                        item.getUserId(), item.getFundCode(), investAmount, item.getPurchaseAmount());
                executedCount++;
            } catch (Exception e) {
                log.warn("定投执行失败: 用户={}, 基金={}, 错误={}",
                        item.getUserId(), item.getFundCode(), e.getMessage());
            }
        }

        if (executedCount > 0) {
            log.info("每日定投任务完成，共执行 {} 笔", executedCount);
        }
        return executedCount;
    }

    /**
     * 判断今天是否应该执行定投
     */
    private boolean shouldExecuteToday(UserWatchlistEntity item, LocalDate today) {
        String frequency = item.getAutoInvestFrequency();
        if (frequency == null || frequency.isEmpty() || "daily".equals(frequency)) {
            // 每天定投
            return true;
        }

        // 每周定投：检查今天是否是指定的星期几
        String todayDayOfWeek = today.getDayOfWeek().name().toLowerCase().substring(0, 3);
        return frequency.equals(todayDayOfWeek);
    }

    /**
     * 交易日结束后，用实际涨幅更新自选基金的账户资产
     * <p>
     * 处理两种情况：
     * 1. purchase_nav 为空（15:00后买入，等待净值）：设置初始净值
     * 2. purchase_nav 不为空（已有净值）：计算复利更新金额
     * <p>
     * 计算逻辑：新金额 = 原金额 × (当日实际净值 / 买入净值)
     * 下一个交易日将基于更新后的金额继续计算（复利模式）
     *
     * @param tradeDate 交易日期
     * @return 更新的记录数
     */
    public int updateWatchlistAssetsAfterClose(LocalDate tradeDate) {
        // 查询所有有买入金额的自选记录
        QueryWrapper<UserWatchlistEntity> wrapper = new QueryWrapper<>();
        wrapper.isNotNull("purchase_amount")
                .gt("purchase_amount", 0);
        List<UserWatchlistEntity> watchlistItems = watchlistMapper.selectList(wrapper);

        if (watchlistItems.isEmpty()) {
            return 0;
        }

        int updatedCount = 0;
        for (UserWatchlistEntity item : watchlistItems) {
            try {
                // 查询该基金当天的实际净值（is_estimate=0）
                FundNavEntity todayNav = fundNavMapper.selectOne(
                        new QueryWrapper<FundNavEntity>()
                                .eq("fund_code", item.getFundCode())
                                .eq("nav_date", tradeDate)
                                .eq("is_estimate", 0)
                                .isNotNull("unit_nav")
                                .last("LIMIT 1"));

                if (todayNav == null || todayNav.getUnitNav() == null) {
                    continue;
                }

                BigDecimal todayNavValue = todayNav.getUnitNav();
                BigDecimal purchaseNav = item.getPurchaseNav();

                // 情况1：purchase_nav 为空（15:00后买入，等待净值）
                // 设置初始净值，金额不变
                if (purchaseNav == null) {
                    item.setPurchaseNav(todayNavValue);
                    watchlistMapper.updateById(item);
                    log.info("设置初始净值: 用户={}, 基金={}, 金额={}, 净值={}",
                            item.getUserId(), item.getFundCode(),
                            item.getPurchaseAmount(), todayNavValue);
                    updatedCount++;
                    continue;
                }

                // 情况2：净值没有变化，跳过
                if (purchaseNav.compareTo(todayNavValue) == 0) {
                    continue;
                }

                // 情况3：计算复利更新金额
                BigDecimal newAmount = item.getPurchaseAmount()
                        .multiply(todayNavValue)
                        .divide(purchaseNav, 2, RoundingMode.HALF_UP);

                // 更新自选记录
                BigDecimal oldAmount = item.getPurchaseAmount();
                item.setPurchaseAmount(newAmount);
                item.setPurchaseNav(todayNavValue);
                item.setPurchaseDate(tradeDate);
                watchlistMapper.updateById(item);

                log.info("更新自选资产: 用户={}, 基金={}, 原金额={}, 新金额={}, 净值={}→{}",
                        item.getUserId(), item.getFundCode(),
                        oldAmount, newAmount, purchaseNav, todayNavValue);
                updatedCount++;
            } catch (Exception e) {
                log.warn("更新自选资产失败: 用户={}, 基金={}, 错误={}",
                        item.getUserId(), item.getFundCode(), e.getMessage());
            }
        }

        if (updatedCount > 0) {
            log.info("自选资产更新完成，共更新 {} 条记录", updatedCount);
        }
        return updatedCount;
    }
}
