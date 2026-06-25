package com.fundanalysis.application.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fundanalysis.infrastructure.persistence.entity.FundHoldingEntity;
import com.fundanalysis.infrastructure.persistence.entity.FundInfoEntity;
import com.fundanalysis.infrastructure.persistence.entity.FundNavEntity;
import com.fundanalysis.infrastructure.persistence.entity.UserWatchlistEntity;
import com.fundanalysis.infrastructure.persistence.mapper.FundHoldingMapper;
import com.fundanalysis.infrastructure.persistence.mapper.FundInfoMapper;
import com.fundanalysis.infrastructure.persistence.mapper.FundNavMapper;
import com.fundanalysis.infrastructure.persistence.mapper.UserWatchlistMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 组合分析服务
 * <p>
 * 提供用户持仓组合的风险分析和持仓重叠分析功能。
 * 主要职责包括：
 * <ul>
 *   <li>计算组合加权风险指标（收益率、波动率、最大回撤、夏普比率）</li>
 *   <li>分析多只基金之间的持仓重叠情况</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PortfolioAnalysisService {

    /** 用户自选基金 Mapper */
    private final UserWatchlistMapper watchlistMapper;
    /** 基金净值 Mapper */
    private final FundNavMapper fundNavMapper;
    /** 基金持仓 Mapper */
    private final FundHoldingMapper fundHoldingMapper;
    /** 基金信息 Mapper */
    private final FundInfoMapper fundInfoMapper;

    /**
     * 获取用户组合风险指标
     * <p>
     * 基于用户自选基金列表，计算加权组合风险指标：
     * <ul>
     *   <li>组合收益率 = 各基金收益率的等权重平均</li>
     *   <li>组合波动率 = 各基金波动率的等权重平均</li>
     *   <li>组合最大回撤 = 各基金最大回撤中最差的</li>
     *   <li>组合夏普比率 = 各基金夏普比率的等权重平均</li>
     * </ul>
     *
     * @param userId 用户ID
     * @return 包含 portfolioReturn, portfolioVolatility, portfolioMaxDrawdown, portfolioSharpe 的 Map
     */
    public Map<String, Object> getPortfolioRisk(Long userId) {
        Map<String, Object> result = new HashMap<>();

        // 获取用户自选基金
        List<UserWatchlistEntity> watchlist = watchlistMapper.selectList(
                new QueryWrapper<UserWatchlistEntity>()
                        .eq("user_id", userId));

        if (watchlist.isEmpty()) {
            result.put("portfolioReturn", BigDecimal.ZERO);
            result.put("portfolioVolatility", BigDecimal.ZERO);
            result.put("portfolioMaxDrawdown", BigDecimal.ZERO);
            result.put("portfolioSharpe", BigDecimal.ZERO);
            result.put("fundCount", 0);
            return result;
        }

        List<String> fundCodes = watchlist.stream()
                .map(UserWatchlistEntity::getFundCode)
                .distinct()
                .toList();

        int fundCount = fundCodes.size();
        BigDecimal totalReturn = BigDecimal.ZERO;
        BigDecimal totalVolatility = BigDecimal.ZERO;
        BigDecimal totalSharpe = BigDecimal.ZERO;
        BigDecimal worstDrawdown = BigDecimal.ZERO;
        int validCount = 0;

        for (String fundCode : fundCodes) {
            // 获取该基金最新一条净值记录中的 daily_return 作为收益率参考
            FundNavEntity latestNav = fundNavMapper.selectOne(
                    new QueryWrapper<FundNavEntity>()
                            .eq("fund_code", fundCode)
                            .isNotNull("daily_return")
                            .isNotNull("unit_nav")
                            .orderByDesc("nav_date")
                            .last("LIMIT 1"));

            if (latestNav == null || latestNav.getDailyReturn() == null) {
                continue;
            }

            // 获取近30个交易日的净值数据用于计算波动率和最大回撤
            List<FundNavEntity> navHistory = fundNavMapper.selectList(
                    new QueryWrapper<FundNavEntity>()
                            .eq("fund_code", fundCode)
                            .isNotNull("unit_nav")
                            .orderByDesc("nav_date")
                            .last("LIMIT 30"));

            if (navHistory.size() < 2) {
                continue;
            }

            // 反转为时间正序
            List<BigDecimal> navValues = navHistory.stream()
                    .map(FundNavEntity::getUnitNav)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toList());
            Collections.reverse(navValues);

            // 计算波动率（日收益率的标准差）
            BigDecimal volatility = calculateVolatility(navValues);

            // 计算最大回撤
            BigDecimal maxDrawdown = calculateMaxDrawdown(navValues);

            // 计算夏普比率（(年化收益率 - 无风险利率) / 年化波动率，无风险利率假设2.5%年化）
            BigDecimal riskFreeRate = new BigDecimal("0.025");
            // 使用30天平均日收益率年化，而非单日收益
            BigDecimal avgDailyReturn = BigDecimal.ZERO;
            if (navValues.size() >= 2) {
                BigDecimal sumReturn = BigDecimal.ZERO;
                for (int i = 1; i < navValues.size(); i++) {
                    if (navValues.get(i - 1).compareTo(BigDecimal.ZERO) > 0) {
                        sumReturn = sumReturn.add(navValues.get(i).subtract(navValues.get(i - 1))
                                .divide(navValues.get(i - 1), 10, RoundingMode.HALF_UP));
                    }
                }
                avgDailyReturn = sumReturn.divide(new BigDecimal(navValues.size() - 1), 10, RoundingMode.HALF_UP);
            }
            BigDecimal annualizedReturn = avgDailyReturn.multiply(new BigDecimal("252"))
                    .setScale(4, RoundingMode.HALF_UP);
            BigDecimal annualizedVol = volatility.multiply(new BigDecimal("16")) // sqrt(252) ≈ 15.87，取近似16
                    .setScale(4, RoundingMode.HALF_UP);
            BigDecimal sharpe = BigDecimal.ZERO;
            if (annualizedVol.compareTo(BigDecimal.ZERO) > 0) {
                // annualizedReturn 为小数形式（0.252 = 25.2%），annualizedVol 为百分比形式（24 = 24%）
                // 需要统一为同一单位后再计算夏普比率
                sharpe = annualizedReturn.multiply(BigDecimal.valueOf(100)).subtract(riskFreeRate.multiply(BigDecimal.valueOf(100)))
                        .divide(annualizedVol, 4, RoundingMode.HALF_UP);
            }

            totalReturn = totalReturn.add(latestNav.getDailyReturn());
            totalVolatility = totalVolatility.add(volatility);
            totalSharpe = totalSharpe.add(sharpe);

            // 记录最差回撤（正值，越大越差）
            if (maxDrawdown.compareTo(worstDrawdown) > 0) {
                worstDrawdown = maxDrawdown;
            }

            validCount++;
        }

        if (validCount == 0) {
            result.put("portfolioReturn", BigDecimal.ZERO);
            result.put("portfolioVolatility", BigDecimal.ZERO);
            result.put("portfolioMaxDrawdown", BigDecimal.ZERO);
            result.put("portfolioSharpe", BigDecimal.ZERO);
            result.put("fundCount", fundCount);
            return result;
        }

        // 等权重平均
        BigDecimal divisor = new BigDecimal(validCount);
        result.put("portfolioReturn", totalReturn.divide(divisor, 4, RoundingMode.HALF_UP));
        result.put("portfolioVolatility", totalVolatility.divide(divisor, 4, RoundingMode.HALF_UP));
        result.put("portfolioMaxDrawdown", worstDrawdown);
        result.put("portfolioSharpe", totalSharpe.divide(divisor, 4, RoundingMode.HALF_UP));
        result.put("fundCount", fundCount);
        result.put("validFundCount", validCount);

        log.info("组合风险分析完成: 用户={}, 基金数={}, 有效基金数={}", userId, fundCount, validCount);
        return result;
    }

    /**
     * 获取用户组合持仓重叠分析
     * <p>
     * 分析用户自选基金之间的持仓重叠情况：
     * <ul>
     *   <li>获取每只基金最新报告期的前十大持仓</li>
     *   <li>统计被多只基金共同持有的股票</li>
     *   <li>计算每只重叠股票的总持仓占比</li>
     * </ul>
     *
     * @param userId 用户ID
     * @return 重叠持仓列表，每项包含 stockCode, stockName, heldByCount, totalHoldingRatio, fundCodes
     */
    public List<Map<String, Object>> getPortfolioOverlap(Long userId) {
        // 获取用户自选基金
        List<UserWatchlistEntity> watchlist = watchlistMapper.selectList(
                new QueryWrapper<UserWatchlistEntity>()
                        .eq("user_id", userId));

        if (watchlist.isEmpty()) {
            return new ArrayList<>();
        }

        List<String> fundCodes = watchlist.stream()
                .map(UserWatchlistEntity::getFundCode)
                .distinct()
                .toList();

        // 获取最新报告期
        FundHoldingEntity latestHolding = fundHoldingMapper.selectOne(
                new QueryWrapper<FundHoldingEntity>()
                        .in("fund_code", fundCodes)
                        .orderByDesc("report_date")
                        .last("LIMIT 1"));

        if (latestHolding == null) {
            return new ArrayList<>();
        }

        LocalDate latestReportDate = latestHolding.getReportDate();

        // 查询所有自选基金在最新报告期的持仓
        List<FundHoldingEntity> holdings = fundHoldingMapper.selectList(
                new QueryWrapper<FundHoldingEntity>()
                        .in("fund_code", fundCodes)
                        .eq("report_date", latestReportDate));

        if (holdings.isEmpty()) {
            return new ArrayList<>();
        }

        // 按股票代码分组
        Map<String, List<FundHoldingEntity>> stockGroupMap = holdings.stream()
                .collect(Collectors.groupingBy(FundHoldingEntity::getStockCode));

        // 筛选被2只及以上基金持有的股票
        List<Map<String, Object>> overlapList = new ArrayList<>();
        for (Map.Entry<String, List<FundHoldingEntity>> entry : stockGroupMap.entrySet()) {
            List<FundHoldingEntity> stockHoldings = entry.getValue();
            long distinctFundCount = stockHoldings.stream()
                    .map(FundHoldingEntity::getFundCode)
                    .distinct()
                    .count();

            if (distinctFundCount >= 2) {
                Map<String, Object> overlap = new HashMap<>();
                overlap.put("stockCode", entry.getKey());
                overlap.put("stockName", stockHoldings.get(0).getStockName());
                overlap.put("heldByCount", distinctFundCount);
                overlap.put("totalHoldingRatio", stockHoldings.stream()
                        .map(FundHoldingEntity::getHoldingRatio)
                        .filter(Objects::nonNull)
                        .reduce(BigDecimal.ZERO, BigDecimal::add));
                overlap.put("fundCodes", stockHoldings.stream()
                        .map(FundHoldingEntity::getFundCode)
                        .distinct()
                        .toList());
                overlapList.add(overlap);
            }
        }

        // 按持有基金数量降序排列
        overlapList.sort((a, b) -> Long.compare((long) b.get("heldByCount"), (long) a.get("heldByCount")));

        log.info("组合持仓重叠分析完成: 用户={}, 自选基金数={}, 重叠股票数={}", userId, fundCodes.size(), overlapList.size());
        return overlapList;
    }

    /**
     * 计算净值序列的波动率（日收益率标准差）
     */
    private BigDecimal calculateVolatility(List<BigDecimal> navValues) {
        if (navValues.size() < 2) return BigDecimal.ZERO;

        // 计算日收益率
        List<BigDecimal> returns = new ArrayList<>();
        for (int i = 1; i < navValues.size(); i++) {
            if (navValues.get(i - 1).compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal dailyReturn = navValues.get(i)
                        .subtract(navValues.get(i - 1))
                        .multiply(new BigDecimal("100"))
                        .divide(navValues.get(i - 1), 4, RoundingMode.HALF_UP);
                returns.add(dailyReturn);
            }
        }

        if (returns.isEmpty()) return BigDecimal.ZERO;

        // 计算均值
        BigDecimal mean = returns.stream()
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(new BigDecimal(returns.size()), 4, RoundingMode.HALF_UP);

        // 计算方差
        BigDecimal variance = returns.stream()
                .map(r -> r.subtract(mean).pow(2))
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .divide(new BigDecimal(returns.size()), 4, RoundingMode.HALF_UP);

        // 标准差 = sqrt(方差)，使用 BigDecimal 的近似平方根
        return sqrt(variance);
    }

    /**
     * 计算净值序列的最大回撤
     */
    private BigDecimal calculateMaxDrawdown(List<BigDecimal> navValues) {
        if (navValues.isEmpty()) return BigDecimal.ZERO;

        BigDecimal maxNav = navValues.get(0);
        BigDecimal maxDrawdown = BigDecimal.ZERO;

        for (BigDecimal nav : navValues) {
            if (nav.compareTo(maxNav) > 0) {
                maxNav = nav;
            }
            if (maxNav.compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal drawdown = nav.subtract(maxNav)
                        .multiply(new BigDecimal("100"))
                        .divide(maxNav, 4, RoundingMode.HALF_UP);
                if (drawdown.compareTo(maxDrawdown) < 0) {
                    maxDrawdown = drawdown;
                }
            }
        }

        return maxDrawdown.negate();
    }

    /**
     * BigDecimal 近似平方根（牛顿迭代法）
     */
    private BigDecimal sqrt(BigDecimal value) {
        if (value.compareTo(BigDecimal.ZERO) <= 0) return BigDecimal.ZERO;
        BigDecimal x = value.divide(new BigDecimal("2"), 10, RoundingMode.HALF_UP);
        for (int i = 0; i < 50; i++) {
            BigDecimal next = x.add(value.divide(x, 10, RoundingMode.HALF_UP))
                    .divide(new BigDecimal("2"), 10, RoundingMode.HALF_UP);
            if (x.subtract(next).abs().compareTo(new BigDecimal("0.0001")) < 0) {
                break;
            }
            x = next;
        }
        return x.setScale(4, RoundingMode.HALF_UP);
    }
}
