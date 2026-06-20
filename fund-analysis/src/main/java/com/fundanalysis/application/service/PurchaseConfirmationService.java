package com.fundanalysis.application.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fundanalysis.common.util.TradingDayUtil;
import com.fundanalysis.infrastructure.persistence.entity.FundNavEntity;
import com.fundanalysis.infrastructure.persistence.entity.UserWatchlistEntity;
import com.fundanalysis.infrastructure.persistence.mapper.FundNavMapper;
import com.fundanalysis.infrastructure.persistence.mapper.UserWatchlistMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * 买入确认服务
 *
 * <p>处理基金买入的确认逻辑，支持以下交易规则：</p>
 * <ul>
 *   <li>交易日下午3点前买入：下一个交易日确认</li>
 *   <li>交易日下午3点后买入：下下一个交易日确认</li>
 *   <li>非交易日买入：顺延到下一个交易日开始计算</li>
 * </ul>
 *
 * <p>确认后的资金会计入账户资产，未确认的资金不计入。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PurchaseConfirmationService {

    private final UserWatchlistMapper watchlistMapper;
    private final FundNavMapper fundNavMapper;
    private final TradingDayUtil tradingDayUtil;

    /**
     * 添加买入记录（需要等待确认）
     *
     * @param userId      用户ID
     * @param fundCode    基金代码
     * @param amount      买入金额
     * @param nav         买入净值
     * @param operationType 操作类型（buy=买入, auto_invest=定投）
     * @param purchaseTimeType 买入时间类型（before_15=15:00前，after_15=15:00后）
     * @return 买入记录
     */
    @Transactional
    public UserWatchlistEntity addPurchase(Long userId, String fundCode, BigDecimal amount,
                                           BigDecimal nav, String operationType, String purchaseTimeType) {
        LocalDateTime now = LocalDateTime.now();
        LocalDate today = now.toLocalDate();

        // 根据买入时间类型计算确认日期
        LocalDate confirmDate;
        if ("after_15".equals(purchaseTimeType)) {
            // 15:00后买入，使用下一个时间点
            confirmDate = calculateConfirmDate(today, LocalTime.of(15, 1));
        } else {
            // 15:00前买入（默认）
            confirmDate = calculateConfirmDate(today, LocalTime.of(14, 59));
        }

        // 检查是否已有该基金的持仓记录（包括已取消的）
        UserWatchlistEntity existing = watchlistMapper.selectOne(
                new QueryWrapper<UserWatchlistEntity>()
                        .eq("user_id", userId)
                        .eq("fund_code", fundCode));

        if (existing != null) {
            // 已有记录，更新为新的买入
            existing.setPurchaseAmount(amount);
            existing.setPurchaseNav(nav);
            existing.setPurchaseDate(today);
            existing.setPurchaseTime(now);
            existing.setPurchaseStatus("pending");
            existing.setConfirmDate(confirmDate);
            existing.setOperationType(operationType);
            watchlistMapper.updateById(existing);
            log.info("更新买入: 用户={}, 基金={}, 金额={}, 确认日期={}, 原状态={}",
                    userId, fundCode, amount, confirmDate, existing.getPurchaseStatus());
            return existing;
        } else {
            // 新增持仓
            UserWatchlistEntity entity = new UserWatchlistEntity();
            entity.setUserId(userId);
            entity.setFundCode(fundCode);
            entity.setPurchaseAmount(amount);
            entity.setPurchaseNav(nav);
            entity.setPurchaseDate(today);
            entity.setPurchaseTime(now);
            entity.setPurchaseStatus("pending");
            entity.setConfirmDate(confirmDate);
            entity.setOperationType(operationType);
            entity.setSortOrder(0);
            watchlistMapper.insert(entity);
            log.info("新增买入: 用户={}, 基金={}, 金额={}, 确认日期={}", userId, fundCode, amount, confirmDate);

            // 保存当天净值到 fund_nav 表（用于收益日历计算）
            saveNavIfAbsent(fundCode, today, nav);

            return entity;
        }
    }

    /**
     * 保存净值数据（如果该日期不存在）
     */
    private void saveNavIfAbsent(String fundCode, LocalDate navDate, BigDecimal unitNav) {
        if (unitNav == null || unitNav.compareTo(BigDecimal.ZERO) <= 0) return;
        FundNavEntity existing = fundNavMapper.selectOne(
                new QueryWrapper<FundNavEntity>()
                        .eq("fund_code", fundCode)
                        .eq("nav_date", navDate)
                        .last("LIMIT 1"));
        if (existing == null) {
            FundNavEntity entity = new FundNavEntity();
            entity.setFundCode(fundCode);
            entity.setNavDate(navDate);
            entity.setUnitNav(unitNav);
            entity.setIsEstimate(1); // 标记为估值
            fundNavMapper.insert(entity);
            log.info("保存买入日净值: 基金={}, 日期={}, 净值={}", fundCode, navDate, unitNav);
        }
    }

    /**
     * 添加买入记录（默认15:00前买入）
     */
    @Transactional
    public UserWatchlistEntity addPurchase(Long userId, String fundCode, BigDecimal amount,
                                           BigDecimal nav, String operationType) {
        return addPurchase(userId, fundCode, amount, nav, operationType, "before_15");
    }

    /**
     * 手动修改持仓（直接生效，无需等待确认）
     *
     * @param userId   用户ID
     * @param fundCode 基金代码
     * @param amount   持仓金额
     * @param nav      持仓净值
     * @return 持仓记录
     */
    @Transactional
    public UserWatchlistEntity updateHolding(Long userId, String fundCode, BigDecimal amount, BigDecimal nav) {
        LocalDate today = LocalDate.now();

        UserWatchlistEntity existing = watchlistMapper.selectOne(
                new QueryWrapper<UserWatchlistEntity>()
                        .eq("user_id", userId)
                        .eq("fund_code", fundCode));

        if (existing != null) {
            existing.setPurchaseAmount(amount);
            existing.setPurchaseNav(nav);
            existing.setPurchaseDate(today);
            existing.setPurchaseStatus("confirmed"); // 直接确认
            existing.setConfirmDate(today); // 确认日期为今天
            existing.setOperationType("manual");
            watchlistMapper.updateById(existing);
            log.info("修改持仓: 用户={}, 基金={}, 金额={}", userId, fundCode, amount);
            return existing;
        } else {
            UserWatchlistEntity entity = new UserWatchlistEntity();
            entity.setUserId(userId);
            entity.setFundCode(fundCode);
            entity.setPurchaseAmount(amount);
            entity.setPurchaseNav(nav);
            entity.setPurchaseDate(today);
            entity.setPurchaseStatus("confirmed"); // 直接确认
            entity.setConfirmDate(today);
            entity.setOperationType("manual");
            entity.setSortOrder(0);
            watchlistMapper.insert(entity);
            log.info("新增持仓: 用户={}, 基金={}, 金额={}", userId, fundCode, amount);
            return entity;
        }
    }

    /**
     * 撤销买入（取消待确认的买入）
     *
     * @param id 持仓记录ID
     * @param userId 用户ID（用于权限校验）
     * @return 是否撤销成功
     */
    @Transactional
    public boolean cancelPurchase(Long id, Long userId) {
        UserWatchlistEntity entity = watchlistMapper.selectOne(
                new QueryWrapper<UserWatchlistEntity>()
                        .eq("id", id)
                        .eq("user_id", userId));

        if (entity == null) {
            log.warn("撤销失败: 记录不存在, id={}, userId={}", id, userId);
            return false;
        }

        if (!"pending".equals(entity.getPurchaseStatus())) {
            log.warn("撤销失败: 只能撤销待确认的买入, id={}, status={}", id, entity.getPurchaseStatus());
            return false;
        }

        entity.setPurchaseStatus("cancelled");
        watchlistMapper.updateById(entity);
        log.info("撤销买入: id={}, 用户={}, 基金={}, 金额={}", id, userId, entity.getFundCode(), entity.getPurchaseAmount());
        return true;
    }

    /**
     * 执行每日确认任务
     *
     * <p>检查所有待确认的买入记录，如果当前日期 >= 确认日期，则自动确认。</p>
     *
     * @return 确认的记录数
     */
    @Transactional
    public int executeDailyConfirmation() {
        LocalDate today = LocalDate.now();

        // 查询所有待确认且确认日期 <= 今天的记录
        QueryWrapper<UserWatchlistEntity> wrapper = new QueryWrapper<>();
        wrapper.eq("purchase_status", "pending")
                .le("confirm_date", today);

        var pendingList = watchlistMapper.selectList(wrapper);

        int confirmedCount = 0;
        for (UserWatchlistEntity entity : pendingList) {
            entity.setPurchaseStatus("confirmed");
            watchlistMapper.updateById(entity);
            confirmedCount++;
            log.info("确认买入: 用户={}, 基金={}, 金额={}, 确认日期={}",
                    entity.getUserId(), entity.getFundCode(), entity.getPurchaseAmount(), today);
        }

        if (confirmedCount > 0) {
            log.info("每日确认任务完成: 确认 {} 笔买入", confirmedCount);
        }

        return confirmedCount;
    }

    /**
     * 计算确认日期
     *
     * @param date 买入日期
     * @param time 买入时间
     * @return 确认日期
     */
    private LocalDate calculateConfirmDate(LocalDate date, LocalTime time) {
        LocalDate startDate = date;

        // 如果是非交易日，顺延到下一个交易日
        if (!tradingDayUtil.isTradingDay(date)) {
            startDate = tradingDayUtil.getNextTradingDay(date);
        }

        // 判断是3点前还是3点后
        LocalTime cutoffTime = LocalTime.of(15, 0); // 下午3点

        if (time.isBefore(cutoffTime)) {
            // 3点前买入：下一个交易日确认
            return tradingDayUtil.getNextTradingDay(startDate);
        } else {
            // 3点后买入：下下一个交易日确认
            LocalDate nextTradingDay = tradingDayUtil.getNextTradingDay(startDate);
            return tradingDayUtil.getNextTradingDay(nextTradingDay);
        }
    }

    /**
     * 获取用户已确认的持仓金额（用于账户资产计算）
     *
     * @param userId 用户ID
     * @return 已确认的持仓列表
     */
    public java.util.List<UserWatchlistEntity> getConfirmedHoldings(Long userId) {
        return watchlistMapper.selectList(
                new QueryWrapper<UserWatchlistEntity>()
                        .eq("user_id", userId)
                        .eq("purchase_status", "confirmed")
                        .isNotNull("purchase_amount")
                        .gt("purchase_amount", 0)
                        .isNotNull("purchase_nav")
                        .gt("purchase_nav", 0));
    }

    /**
     * 获取用户所有持仓（包括待确认的）
     *
     * @param userId 用户ID
     * @return 所有持仓列表
     */
    public java.util.List<UserWatchlistEntity> getAllHoldings(Long userId) {
        return watchlistMapper.selectList(
                new QueryWrapper<UserWatchlistEntity>()
                        .eq("user_id", userId)
                        .ne("purchase_status", "cancelled")
                        .isNotNull("purchase_amount")
                        .gt("purchase_amount", 0));
    }

    /**
     * 获取用户待确认的买入记录
     *
     * @param userId 用户ID
     * @return 待确认的买入列表
     */
    public java.util.List<UserWatchlistEntity> getPendingPurchases(Long userId) {
        return watchlistMapper.selectList(
                new QueryWrapper<UserWatchlistEntity>()
                        .eq("user_id", userId)
                        .eq("purchase_status", "pending")
                        .orderByDesc("purchase_time"));
    }
}
