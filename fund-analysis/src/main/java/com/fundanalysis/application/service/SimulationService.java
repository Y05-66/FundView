package com.fundanalysis.application.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fundanalysis.api.dto.FundNavDto;
import com.fundanalysis.api.web.BusinessException;
import com.fundanalysis.common.util.TradingDayUtil;
import com.fundanalysis.infrastructure.persistence.entity.*;
import com.fundanalysis.infrastructure.persistence.mapper.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 模拟交易服务
 * 提供虚拟资金的基金买卖、持仓管理、收益分析功能
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SimulationService {

    private final SimAccountMapper accountMapper;
    private final SimTradeMapper tradeMapper;
    private final SimPositionMapper positionMapper;
    private final SimAccountSnapshotMapper snapshotMapper;
    private final FundInfoMapper fundInfoMapper;
    private final FundNavMapper fundNavMapper;
    private final FundDataService fundDataService;
    private final WatchlistService watchlistService;
    private final TradingDayUtil tradingDayUtil;

    /**
     * 创建模拟账户
     *
     * @param userId        用户ID
     * @param initialBalance 用户自定义初始资金
     */
    @Transactional
    public SimAccountEntity createAccount(Long userId, BigDecimal initialBalance) {
        // 检查是否已有账户
        SimAccountEntity existing = accountMapper.selectOne(
                new LambdaQueryWrapper<SimAccountEntity>().eq(SimAccountEntity::getUserId, userId));
        if (existing != null) {
            return existing;
        }

        SimAccountEntity account = new SimAccountEntity();
        account.setUserId(userId);
        account.setAccountName("模拟账户");
        account.setInitialBalance(initialBalance);
        account.setCashBalance(initialBalance);
        account.setTotalAssets(initialBalance);
        account.setTotalProfit(BigDecimal.ZERO);
        account.setTotalReturnRate(BigDecimal.ZERO);
        account.setStatus(1);
        accountMapper.insert(account);
        log.info("创建模拟账户: userId={}, 初始资金={}", userId, initialBalance);
        return account;
    }

    /**
     * 获取模拟账户（含持仓）— 只读，不修改数据库
     */
    public Map<String, Object> getAccount(Long userId) {
        SimAccountEntity account = accountMapper.selectOne(
                new LambdaQueryWrapper<SimAccountEntity>().eq(SimAccountEntity::getUserId, userId));
        if (account == null) {
            return null;
        }

        // 获取所有持仓
        List<SimPositionEntity> positions = positionMapper.selectList(
                new LambdaQueryWrapper<SimPositionEntity>()
                        .eq(SimPositionEntity::getUserId, userId)
                        .gt(SimPositionEntity::getTotalShares, BigDecimal.ZERO));

        // 批量获取净值，计算持仓市值（只读，不更新数据库）
        List<String> fundCodes = positions.stream().map(SimPositionEntity::getFundCode).collect(Collectors.toList());
        Map<String, BigDecimal> navMap = batchGetLatestNavs(fundCodes);
        BigDecimal totalPositionValue = calculatePositionsValue(positions, navMap);

        // 计算账户总资产（只读）
        BigDecimal totalAssets = account.getCashBalance().add(totalPositionValue);
        BigDecimal totalProfit = totalAssets.subtract(account.getInitialBalance());
        BigDecimal totalReturnRate = BigDecimal.ZERO;
        if (account.getInitialBalance().compareTo(BigDecimal.ZERO) > 0) {
            totalReturnRate = totalProfit.divide(account.getInitialBalance(), 4, RoundingMode.HALF_UP);
        }

        // 设置计算值（不写入数据库）
        account.setTotalAssets(totalAssets);
        account.setTotalProfit(totalProfit);
        account.setTotalReturnRate(totalReturnRate);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("account", account);
        result.put("positions", positions);
        result.put("positionCount", positions.size());
        return result;
    }

    /**
     * 买入基金
     */
    @Transactional
    public Map<String, Object> buyFund(Long userId, String fundCode, BigDecimal amount) {
        SimAccountEntity account = accountMapper.selectOne(
                new LambdaQueryWrapper<SimAccountEntity>().eq(SimAccountEntity::getUserId, userId).last("FOR UPDATE"));
        if (account == null) {
            throw new BusinessException("请先创建模拟账户");
        }

        // 获取基金信息
        FundInfoEntity fundInfo = getFundInfo(fundCode);
        if (fundInfo == null) {
            throw new BusinessException("基金不存在: " + fundCode);
        }

        // 获取最新净值
        BigDecimal latestNav = getLatestNavValue(fundCode);
        if (latestNav == null || latestNav.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException("无法获取基金净值");
        }

        // 计算手续费（默认0.15%，模拟天天基金打1折后的费率）
        BigDecimal feeRate = watchlistService.getPurchaseFeeRate(fundCode);
        if (feeRate == null || feeRate.compareTo(BigDecimal.ZERO) <= 0) {
            feeRate = new BigDecimal("0.0015"); // 0.15%
        }
        BigDecimal netAmount = amount.divide(BigDecimal.ONE.add(feeRate), 2, RoundingMode.HALF_UP);
        BigDecimal fee = amount.subtract(netAmount);

        // 检查余额
        if (account.getCashBalance().compareTo(amount) < 0) {
            throw new BusinessException("余额不足，当前余额: " + account.getCashBalance());
        }

        // 计算份额
        BigDecimal shares = netAmount.divide(latestNav, 4, RoundingMode.HALF_UP);

        // 判断T+几确认（QDII T+2，其他T+1）
        int fundType = fundInfo.getFundType() != null ? fundInfo.getFundType() : 1;
        int confirmDays = (fundType == 7) ? 2 : 1;
        LocalDate today = LocalDate.now();
        LocalDate confirmDate = today;
        for (int i = 0; i < confirmDays; i++) {
            confirmDate = tradingDayUtil.getNextTradingDay(confirmDate);
        }
        // 模拟交易直接确认，简化流程
        String status = "confirmed";

        // 创建交易记录
        SimTradeEntity trade = new SimTradeEntity();
        trade.setUserId(userId);
        trade.setFundCode(fundCode);
        trade.setFundName(fundInfo.getFundName());
        trade.setTradeType("buy");
        trade.setTradeAmount(amount);
        trade.setTradeShares(shares);
        trade.setTradeNav(latestNav);
        trade.setFee(fee);
        trade.setFeeRate(feeRate != null ? feeRate : BigDecimal.ZERO);
        trade.setTradeTime(LocalDateTime.now());
        trade.setTradeDate(today);
        trade.setStatus(status);
        trade.setConfirmDate(confirmDate);
        tradeMapper.insert(trade);

        // 更新持仓（加权平均成本法）
        updatePositionAfterBuy(userId, fundCode, fundInfo.getFundName(), shares, latestNav, netAmount, today);

        // 扣除现金
        account.setCashBalance(account.getCashBalance().subtract(amount));
        accountMapper.updateById(account);

        log.info("模拟买入: userId={}, 基金={}({}), 金额={}, 份额={}, 净值={}, 手续费={}",
                userId, fundCode, fundInfo.getFundName(), amount, shares, latestNav, fee);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("tradeId", trade.getId());
        result.put("fundCode", fundCode);
        result.put("fundName", fundInfo.getFundName());
        result.put("amount", amount);
        result.put("netAmount", netAmount);
        result.put("shares", shares);
        result.put("nav", latestNav);
        result.put("fee", fee);
        result.put("status", status);
        return result;
    }

    /**
     * 卖出基金
     */
    @Transactional
    public Map<String, Object> sellFund(Long userId, String fundCode, BigDecimal sellShares) {
        SimAccountEntity account = accountMapper.selectOne(
                new LambdaQueryWrapper<SimAccountEntity>().eq(SimAccountEntity::getUserId, userId).last("FOR UPDATE"));
        if (account == null) {
            throw new BusinessException("模拟账户不存在");
        }

        // 查找持仓
        SimPositionEntity position = positionMapper.selectOne(
                new LambdaQueryWrapper<SimPositionEntity>()
                        .eq(SimPositionEntity::getUserId, userId)
                        .eq(SimPositionEntity::getFundCode, fundCode));
        if (position == null || position.getTotalShares().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException("没有该基金的持仓");
        }
        if (position.getTotalShares().compareTo(sellShares) < 0) {
            throw new BusinessException("持仓不足，当前份额: " + position.getTotalShares());
        }

        // 获取最新净值
        BigDecimal latestNav = getLatestNavValue(fundCode);
        if (latestNav == null || latestNav.compareTo(BigDecimal.ZERO) <= 0) {
            throw new BusinessException("无法获取基金净值");
        }

        // 计算卖出金额（模拟不收赎回费，简化处理）
        BigDecimal sellAmount = sellShares.multiply(latestNav).setScale(2, RoundingMode.HALF_UP);

        // 计算已实现盈亏
        BigDecimal costBasis = sellShares.multiply(position.getAvgCostNav()).setScale(2, RoundingMode.HALF_UP);
        BigDecimal realizedProfit = sellAmount.subtract(costBasis);

        // 创建交易记录
        SimTradeEntity trade = new SimTradeEntity();
        trade.setUserId(userId);
        trade.setFundCode(fundCode);
        trade.setFundName(position.getFundName());
        trade.setTradeType("sell");
        trade.setTradeAmount(sellAmount);
        trade.setTradeShares(sellShares);
        trade.setTradeNav(latestNav);
        trade.setFee(BigDecimal.ZERO);
        trade.setFeeRate(BigDecimal.ZERO);
        trade.setTradeTime(LocalDateTime.now());
        trade.setTradeDate(LocalDate.now());
        trade.setStatus("confirmed");
        tradeMapper.insert(trade);

        // 更新持仓
        BigDecimal remainingShares = position.getTotalShares().subtract(sellShares);
        position.setTotalShares(remainingShares);
        position.setSellAmount(position.getSellAmount().add(sellAmount));
        position.setRealizedProfit(position.getRealizedProfit().add(realizedProfit));
        position.setLastTradeDate(LocalDate.now());
        if (remainingShares.compareTo(BigDecimal.ZERO) <= 0) {
            position.setTotalShares(BigDecimal.ZERO);
            position.setMarketValue(BigDecimal.ZERO);
            position.setUnrealizedProfit(BigDecimal.ZERO);
            position.setUnrealizedReturnRate(BigDecimal.ZERO);
        }
        positionMapper.updateById(position);

        // 增加现金
        account.setCashBalance(account.getCashBalance().add(sellAmount));
        accountMapper.updateById(account);

        log.info("模拟卖出: userId={}, 基金={}, 份额={}, 金额={}, 净值={}, 已实现盈亏={}",
                userId, fundCode, sellShares, sellAmount, latestNav, realizedProfit);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("tradeId", trade.getId());
        result.put("fundCode", fundCode);
        result.put("fundName", position.getFundName());
        result.put("sellShares", sellShares);
        result.put("sellAmount", sellAmount);
        result.put("nav", latestNav);
        result.put("realizedProfit", realizedProfit);
        result.put("remainingShares", remainingShares);
        return result;
    }

    /**
     * 获取交易历史
     */
    public Page<SimTradeEntity> getTradeHistory(Long userId, String fundCode, int page, int size) {
        LambdaQueryWrapper<SimTradeEntity> wrapper = new LambdaQueryWrapper<SimTradeEntity>()
                .eq(SimTradeEntity::getUserId, userId)
                .orderByDesc(SimTradeEntity::getTradeTime);
        if (fundCode != null && !fundCode.isEmpty()) {
            wrapper.eq(SimTradeEntity::getFundCode, fundCode);
        }
        return tradeMapper.selectPage(new Page<>(page, size), wrapper);
    }

    /**
     * 获取当前持仓
     */
    public List<Map<String, Object>> getPositions(Long userId) {
        List<SimPositionEntity> positions = positionMapper.selectList(
                new LambdaQueryWrapper<SimPositionEntity>()
                        .eq(SimPositionEntity::getUserId, userId)
                        .gt(SimPositionEntity::getTotalShares, BigDecimal.ZERO)
                        .orderByDesc(SimPositionEntity::getMarketValue));

        // 批量获取净值
        List<String> fundCodes = positions.stream().map(SimPositionEntity::getFundCode).collect(Collectors.toList());
        Map<String, BigDecimal> navMap = batchGetLatestNavs(fundCodes);
        calculatePositionsValue(positions, navMap);

        List<Map<String, Object>> result = new ArrayList<>();
        for (SimPositionEntity pos : positions) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("fundCode", pos.getFundCode());
            item.put("fundName", pos.getFundName());
            item.put("totalShares", pos.getTotalShares());
            item.put("avgCostNav", pos.getAvgCostNav());
            item.put("latestNav", pos.getLatestNav());
            item.put("marketValue", pos.getMarketValue());
            item.put("unrealizedProfit", pos.getUnrealizedProfit());
            item.put("unrealizedReturnRate", pos.getUnrealizedReturnRate());
            item.put("realizedProfit", pos.getRealizedProfit());
            item.put("buyAmount", pos.getBuyAmount());
            item.put("sellAmount", pos.getSellAmount());
            item.put("firstBuyDate", pos.getFirstBuyDate());
            item.put("lastTradeDate", pos.getLastTradeDate());
            result.add(item);
        }
        return result;
    }

    /**
     * 获取收益曲线数据
     */
    public List<SimAccountSnapshotEntity> getEquityCurve(Long userId, int days) {
        LocalDate startDate = LocalDate.now().minusDays(days);
        return snapshotMapper.selectList(
                new LambdaQueryWrapper<SimAccountSnapshotEntity>()
                        .eq(SimAccountSnapshotEntity::getUserId, userId)
                        .ge(SimAccountSnapshotEntity::getSnapshotDate, startDate)
                        .orderByAsc(SimAccountSnapshotEntity::getSnapshotDate));
    }

    /**
     * 获取绩效报告
     */
    public Map<String, Object> getPerformanceReport(Long userId) {
        // 获取所有已确认的交易
        List<SimTradeEntity> trades = tradeMapper.selectList(
                new LambdaQueryWrapper<SimTradeEntity>()
                        .eq(SimTradeEntity::getUserId, userId)
                        .eq(SimTradeEntity::getStatus, "confirmed")
                        .orderByAsc(SimTradeEntity::getTradeTime));

        // 获取账户信息
        SimAccountEntity account = accountMapper.selectOne(
                new LambdaQueryWrapper<SimAccountEntity>().eq(SimAccountEntity::getUserId, userId));

        // 获取快照用于计算最大回撤
        List<SimAccountSnapshotEntity> snapshots = snapshotMapper.selectList(
                new LambdaQueryWrapper<SimAccountSnapshotEntity>()
                        .eq(SimAccountSnapshotEntity::getUserId, userId)
                        .orderByAsc(SimAccountSnapshotEntity::getSnapshotDate));

        Map<String, Object> report = new LinkedHashMap<>();

        // 交易统计
        long totalTrades = trades.size();
        long buyTrades = trades.stream().filter(t -> "buy".equals(t.getTradeType())).count();
        long sellTrades = trades.stream().filter(t -> "sell".equals(t.getTradeType())).count();
        report.put("totalTrades", totalTrades);
        report.put("buyTrades", buyTrades);
        report.put("sellTrades", sellTrades);

        // 盈亏统计
        BigDecimal totalProfit = account != null ? account.getTotalProfit() : BigDecimal.ZERO;
        BigDecimal totalReturnRate = account != null ? account.getTotalReturnRate() : BigDecimal.ZERO;
        report.put("totalProfit", totalProfit);
        report.put("totalReturnRate", totalReturnRate.multiply(new BigDecimal("100")));

        // 胜率（已卖出的交易中盈利的比例）
        // 边回放交易边计算盈亏，确保使用卖出时的成本基础
        List<SimTradeEntity> sellTradesList = new ArrayList<>();
        long winningTrades = 0;
        BigDecimal totalRealizedProfit = BigDecimal.ZERO;

        // 回放交易，记录每次卖出时的盈亏
        Map<String, BigDecimal> fundAvgCostMap = new HashMap<>();
        Map<String, BigDecimal> fundTotalSharesMap = new HashMap<>();
        for (SimTradeEntity trade : trades) {
            String code = trade.getFundCode();
            if ("buy".equals(trade.getTradeType())) {
                BigDecimal existingShares = fundTotalSharesMap.getOrDefault(code, BigDecimal.ZERO);
                BigDecimal existingCost = fundAvgCostMap.getOrDefault(code, BigDecimal.ZERO);
                BigDecimal newShares = trade.getTradeShares();
                BigDecimal newNav = trade.getTradeNav();
                BigDecimal totalShares = existingShares.add(newShares);
                if (totalShares.compareTo(BigDecimal.ZERO) > 0) {
                    BigDecimal weightedCost = existingCost.multiply(existingShares)
                            .add(newNav.multiply(newShares))
                            .divide(totalShares, 4, RoundingMode.HALF_UP);
                    fundAvgCostMap.put(code, weightedCost);
                    fundTotalSharesMap.put(code, totalShares);
                }
            } else if ("sell".equals(trade.getTradeType())) {
                sellTradesList.add(trade);
                // 使用卖出时的成本基础计算盈亏
                BigDecimal avgCost = fundAvgCostMap.getOrDefault(code, trade.getTradeNav());
                BigDecimal costBasis = trade.getTradeShares().multiply(avgCost);
                BigDecimal sellValue = trade.getTradeShares().multiply(trade.getTradeNav());
                BigDecimal profit = sellValue.subtract(costBasis).setScale(2, RoundingMode.HALF_UP);
                totalRealizedProfit = totalRealizedProfit.add(profit);
                if (profit.compareTo(BigDecimal.ZERO) > 0) {
                    winningTrades++;
                }
                // 减少份额
                BigDecimal existingShares = fundTotalSharesMap.getOrDefault(code, BigDecimal.ZERO);
                BigDecimal remaining = existingShares.subtract(trade.getTradeShares());
                if (remaining.compareTo(BigDecimal.ZERO) <= 0) {
                    fundTotalSharesMap.put(code, BigDecimal.ZERO);
                } else {
                    fundTotalSharesMap.put(code, remaining);
                }
            }
        }
        double winRate = sellTradesList.isEmpty() ? 0 : (double) winningTrades / sellTradesList.size() * 100;
        report.put("winRate", Math.round(winRate * 100.0) / 100.0);
        report.put("winningTrades", winningTrades);
        report.put("losingTrades", sellTradesList.size() - winningTrades);
        report.put("totalRealizedProfit", totalRealizedProfit);

        // 平均每笔盈亏
        if (sellTradesList.size() > 0) {
            BigDecimal avgProfitPerTrade = totalRealizedProfit.divide(
                    new BigDecimal(sellTradesList.size()), 2, RoundingMode.HALF_UP);
            report.put("avgProfitPerTrade", avgProfitPerTrade);
        } else {
            report.put("avgProfitPerTrade", BigDecimal.ZERO);
        }

        // 最大回撤
        BigDecimal maxDrawdown = BigDecimal.ZERO;
        BigDecimal peak = BigDecimal.ZERO;
        for (SimAccountSnapshotEntity snapshot : snapshots) {
            if (snapshot.getTotalAssets().compareTo(peak) > 0) {
                peak = snapshot.getTotalAssets();
            }
            if (peak.compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal drawdown = peak.subtract(snapshot.getTotalAssets())
                        .divide(peak, 4, RoundingMode.HALF_UP);
                if (drawdown.compareTo(maxDrawdown) > 0) {
                    maxDrawdown = drawdown;
                }
            }
        }
        report.put("maxDrawdown", maxDrawdown.multiply(new BigDecimal("100")));

        // 持仓天数分析
        long avgHoldingDays = 0;
        if (!sellTradesList.isEmpty()) {
            long totalHoldingDays = 0;
            for (SimTradeEntity sell : sellTradesList) {
                Optional<SimTradeEntity> matchingBuy = trades.stream()
                        .filter(t -> "buy".equals(t.getTradeType()) && t.getFundCode().equals(sell.getFundCode()))
                        .filter(t -> !t.getTradeTime().isAfter(sell.getTradeTime()))
                        .reduce((a, b) -> b.getTradeTime().isAfter(a.getTradeTime()) ? b : a);
                if (matchingBuy.isPresent()) {
                    totalHoldingDays += java.time.temporal.ChronoUnit.DAYS.between(
                            matchingBuy.get().getTradeDate(), sell.getTradeDate());
                }
            }
            avgHoldingDays = totalHoldingDays / sellTradesList.size();
        }
        report.put("avgHoldingDays", avgHoldingDays);

        // 参与基金数
        long uniqueFunds = trades.stream()
                .map(SimTradeEntity::getFundCode)
                .distinct()
                .count();
        report.put("uniqueFunds", uniqueFunds);

        return report;
    }

    /**
     * 每日收盘后更新持仓和快照（每个账户独立事务）
     */
    public void updatePositionsAfterClose() {
        List<SimAccountEntity> accounts = accountMapper.selectList(
                new LambdaQueryWrapper<SimAccountEntity>().eq(SimAccountEntity::getStatus, 1));

        for (SimAccountEntity account : accounts) {
            try {
                updateSingleAccountAfterClose(account);
            } catch (Exception e) {
                log.error("更新模拟账户失败: userId={}", account.getUserId(), e);
            }
        }
        log.info("模拟账户持仓更新完成，共{}个账户", accounts.size());
    }

    @Transactional
    public void updateSingleAccountAfterClose(SimAccountEntity account) {
        Long userId = account.getUserId();
        List<SimPositionEntity> positions = positionMapper.selectList(
                new LambdaQueryWrapper<SimPositionEntity>()
                        .eq(SimPositionEntity::getUserId, userId)
                        .gt(SimPositionEntity::getTotalShares, BigDecimal.ZERO));

        // 批量获取净值并计算市值
        List<String> fundCodes = positions.stream().map(SimPositionEntity::getFundCode).collect(Collectors.toList());
        Map<String, BigDecimal> navMap = batchGetLatestNavs(fundCodes);
        BigDecimal totalPositionValue = calculatePositionsValue(positions, navMap);

        // 更新持仓到数据库
        for (SimPositionEntity pos : positions) {
            if (pos.getLatestNav() != null) {
                positionMapper.updateById(pos);
            }
        }

        // 更新账户
        BigDecimal totalAssets = account.getCashBalance().add(totalPositionValue);
        BigDecimal totalProfit = totalAssets.subtract(account.getInitialBalance());
        BigDecimal totalReturnRate = BigDecimal.ZERO;
        if (account.getInitialBalance().compareTo(BigDecimal.ZERO) > 0) {
            totalReturnRate = totalProfit.divide(account.getInitialBalance(), 4, RoundingMode.HALF_UP);
        }
        account.setTotalAssets(totalAssets);
        account.setTotalProfit(totalProfit);
        account.setTotalReturnRate(totalReturnRate);
        accountMapper.updateById(account);

        // 创建每日快照
        LocalDate today = LocalDate.now();
        SimAccountSnapshotEntity existing = snapshotMapper.selectOne(
                new LambdaQueryWrapper<SimAccountSnapshotEntity>()
                        .eq(SimAccountSnapshotEntity::getUserId, userId)
                        .eq(SimAccountSnapshotEntity::getSnapshotDate, today));

        // 计算日收益
        BigDecimal dailyProfit = BigDecimal.ZERO;
        BigDecimal dailyReturnRate = BigDecimal.ZERO;
        SimAccountSnapshotEntity yesterday = snapshotMapper.selectOne(
                new LambdaQueryWrapper<SimAccountSnapshotEntity>()
                        .eq(SimAccountSnapshotEntity::getUserId, userId)
                        .lt(SimAccountSnapshotEntity::getSnapshotDate, today)
                        .orderByDesc(SimAccountSnapshotEntity::getSnapshotDate)
                        .last("LIMIT 1"));
        if (yesterday != null) {
            dailyProfit = totalAssets.subtract(yesterday.getTotalAssets());
            if (yesterday.getTotalAssets().compareTo(BigDecimal.ZERO) > 0) {
                dailyReturnRate = dailyProfit.divide(yesterday.getTotalAssets(), 4, RoundingMode.HALF_UP);
            }
        }

        // 获取沪深300基准收益
        BigDecimal benchmarkReturn = BigDecimal.ZERO;
        try {
            FundNavDto benchmarkNav = fundDataService.getLatestNav("000300");
            if (benchmarkNav != null && benchmarkNav.getDailyReturn() != null) {
                benchmarkReturn = benchmarkNav.getDailyReturn();
            }
        } catch (Exception e) {
            log.debug("获取基准收益失败: {}", e.getMessage());
        }

        if (existing != null) {
            existing.setTotalAssets(totalAssets);
            existing.setCashBalance(account.getCashBalance());
            existing.setPositionValue(totalPositionValue);
            existing.setDailyProfit(dailyProfit);
            existing.setDailyReturnRate(dailyReturnRate);
            existing.setCumulativeReturnRate(totalReturnRate);
            existing.setBenchmarkReturnRate(benchmarkReturn);
            snapshotMapper.updateById(existing);
        } else {
            SimAccountSnapshotEntity snapshot = new SimAccountSnapshotEntity();
            snapshot.setUserId(userId);
            snapshot.setSnapshotDate(today);
            snapshot.setTotalAssets(totalAssets);
            snapshot.setCashBalance(account.getCashBalance());
            snapshot.setPositionValue(totalPositionValue);
            snapshot.setDailyProfit(dailyProfit);
            snapshot.setDailyReturnRate(dailyReturnRate);
            snapshot.setCumulativeReturnRate(totalReturnRate);
            snapshot.setBenchmarkReturnRate(benchmarkReturn);
            snapshotMapper.insert(snapshot);
        }
    }

    /**
     * 重置模拟账户
     */
    @Transactional
    public void resetAccount(Long userId) {
        tradeMapper.delete(
                new LambdaQueryWrapper<SimTradeEntity>().eq(SimTradeEntity::getUserId, userId));
        positionMapper.delete(
                new LambdaQueryWrapper<SimPositionEntity>().eq(SimPositionEntity::getUserId, userId));
        snapshotMapper.delete(
                new LambdaQueryWrapper<SimAccountSnapshotEntity>().eq(SimAccountSnapshotEntity::getUserId, userId));

        SimAccountEntity account = accountMapper.selectOne(
                new LambdaQueryWrapper<SimAccountEntity>().eq(SimAccountEntity::getUserId, userId));
        if (account != null) {
            account.setCashBalance(account.getInitialBalance());
            account.setTotalAssets(account.getInitialBalance());
            account.setTotalProfit(BigDecimal.ZERO);
            account.setTotalReturnRate(BigDecimal.ZERO);
            accountMapper.updateById(account);
        }
        log.info("模拟账户已重置: userId={}", userId);
    }

    /**
     * 获取收益日历数据
     *
     * @param userId 用户ID
     * @param year   年份
     * @param month  月份
     * @return 日历数据，包含每天的收益和汇总
     */
    public Map<String, Object> getProfitCalendar(Long userId, int year, int month) {
        SimAccountEntity account = accountMapper.selectOne(
                new LambdaQueryWrapper<SimAccountEntity>().eq(SimAccountEntity::getUserId, userId));
        if (account == null) {
            throw new BusinessException("请先创建模拟账户");
        }

        try {
        // 获取当月所有快照
        LocalDate startDate = LocalDate.of(year, month, 1);
        LocalDate endDate = startDate.withDayOfMonth(startDate.lengthOfMonth());
        List<SimAccountSnapshotEntity> snapshots = snapshotMapper.selectList(
                new LambdaQueryWrapper<SimAccountSnapshotEntity>()
                        .eq(SimAccountSnapshotEntity::getUserId, userId)
                        .ge(SimAccountSnapshotEntity::getSnapshotDate, startDate)
                        .le(SimAccountSnapshotEntity::getSnapshotDate, endDate)
                        .orderByAsc(SimAccountSnapshotEntity::getSnapshotDate));

        // 构建日期->收益映射
        Map<String, Map<String, Object>> days = new LinkedHashMap<>();
        BigDecimal monthProfit = BigDecimal.ZERO;
        int profitableDays = 0;
        int lossDays = 0;

        for (SimAccountSnapshotEntity snap : snapshots) {
            Map<String, Object> dayData = new HashMap<>();
            dayData.put("totalAssets", snap.getTotalAssets());
            dayData.put("profit", snap.getDailyProfit());
            dayData.put("profitRate", snap.getDailyReturnRate());
            dayData.put("hasData", true);
            days.put(snap.getSnapshotDate().toString(), dayData);

            if (snap.getDailyProfit() != null) {
                monthProfit = monthProfit.add(snap.getDailyProfit());
                if (snap.getDailyProfit().compareTo(BigDecimal.ZERO) > 0) profitableDays++;
                else if (snap.getDailyProfit().compareTo(BigDecimal.ZERO) < 0) lossDays++;
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("days", days);
        result.put("monthProfit", monthProfit);
        result.put("profitableDays", profitableDays);
        result.put("lossDays", lossDays);
        result.put("totalDays", snapshots.size());
        return result;
        } catch (Exception e) {
            log.error("获取收益日历失败: userId={}, year={}, month={}", userId, year, month, e);
            throw new BusinessException("获取收益日历失败: " + e.getMessage());
        }
    }

    // ========== 内部方法 ==========

    private BigDecimal getLatestNavValue(String fundCode) {
        FundNavDto nav = fundDataService.getLatestNav(fundCode);
        return nav != null ? nav.getUnitNav() : null;
    }

    /**
     * 批量获取最新净值（减少N+1查询）
     */
    private Map<String, BigDecimal> batchGetLatestNavs(List<String> fundCodes) {
        if (fundCodes == null || fundCodes.isEmpty()) {
            return Collections.emptyMap();
        }
        List<FundNavDto> navs = fundDataService.getLatestNavs(fundCodes);
        Map<String, BigDecimal> result = new HashMap<>();
        for (FundNavDto nav : navs) {
            if (nav.getUnitNav() != null) {
                result.put(nav.getFundCode(), nav.getUnitNav());
            }
        }
        return result;
    }

    /**
     * 批量计算持仓市值（使用预取的净值数据）
     */
    private BigDecimal calculatePositionsValue(List<SimPositionEntity> positions, Map<String, BigDecimal> navMap) {
        BigDecimal totalValue = BigDecimal.ZERO;
        for (SimPositionEntity pos : positions) {
            BigDecimal latestNav = navMap.get(pos.getFundCode());
            if (latestNav != null && latestNav.compareTo(BigDecimal.ZERO) > 0) {
                pos.setLatestNav(latestNav);
                BigDecimal marketValue = pos.getTotalShares().multiply(latestNav)
                        .setScale(2, RoundingMode.HALF_UP);
                pos.setMarketValue(marketValue);
                BigDecimal unrealizedProfit = marketValue.subtract(
                        pos.getTotalShares().multiply(pos.getAvgCostNav()).setScale(2, RoundingMode.HALF_UP));
                pos.setUnrealizedProfit(unrealizedProfit);
                if (pos.getBuyAmount().compareTo(BigDecimal.ZERO) > 0) {
                    pos.setUnrealizedReturnRate(unrealizedProfit.divide(pos.getBuyAmount(), 4, RoundingMode.HALF_UP));
                }
                totalValue = totalValue.add(marketValue);
            }
        }
        return totalValue;
    }

    private FundInfoEntity getFundInfo(String fundCode) {
        return fundInfoMapper.selectOne(
                new QueryWrapper<FundInfoEntity>().eq("fund_code", fundCode));
    }

    private void updatePositionAfterBuy(Long userId, String fundCode, String fundName,
                                         BigDecimal shares, BigDecimal nav, BigDecimal amount, LocalDate today) {
        SimPositionEntity position = positionMapper.selectOne(
                new LambdaQueryWrapper<SimPositionEntity>()
                        .eq(SimPositionEntity::getUserId, userId)
                        .eq(SimPositionEntity::getFundCode, fundCode));

        if (position == null) {
            position = new SimPositionEntity();
            position.setUserId(userId);
            position.setFundCode(fundCode);
            position.setFundName(fundName);
            position.setTotalShares(shares);
            position.setAvgCostNav(nav);
            position.setLatestNav(nav);
            position.setMarketValue(amount);
            position.setUnrealizedProfit(BigDecimal.ZERO);
            position.setUnrealizedReturnRate(BigDecimal.ZERO);
            position.setRealizedProfit(BigDecimal.ZERO);
            position.setBuyAmount(amount);
            position.setSellAmount(BigDecimal.ZERO);
            position.setFirstBuyDate(today);
            position.setLastTradeDate(today);
            positionMapper.insert(position);
        } else {
            // 加权平均成本法
            BigDecimal oldShares = position.getTotalShares();
            BigDecimal oldCost = oldShares.multiply(position.getAvgCostNav());
            BigDecimal newCost = shares.multiply(nav);
            BigDecimal totalShares = oldShares.add(shares);
            BigDecimal newAvgCost = oldCost.add(newCost)
                    .divide(totalShares, 4, RoundingMode.HALF_UP);

            position.setTotalShares(totalShares);
            position.setAvgCostNav(newAvgCost);
            position.setLatestNav(nav);
            position.setMarketValue(totalShares.multiply(nav).setScale(2, RoundingMode.HALF_UP));
            position.setBuyAmount(position.getBuyAmount().add(amount));
            position.setLastTradeDate(today);
            positionMapper.updateById(position);
        }
    }
}
