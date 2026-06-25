package com.fundanalysis.application.service;

import com.fundanalysis.infrastructure.persistence.entity.FundInfoEntity;
import com.fundanalysis.infrastructure.persistence.entity.FundNavEntity;
import com.fundanalysis.infrastructure.persistence.mapper.FundInfoMapper;
import com.fundanalysis.infrastructure.persistence.mapper.FundNavMapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;

/**
 * 智能定投回测服务
 * <p>
 * 提供多种智能定投策略的回测能力，帮助用户评估不同定投策略的历史表现。
 * 支持的策略包括：
 * <ul>
 *   <li><b>valuation（估值定投）</b>：根据估值百分位动态调整定投金额，低估多投、高估少投</li>
 *   <li><b>ma（均线定投）</b>：根据均线偏离度调整定投金额，低于均线多投、高于均线少投</li>
 *   <li><b>target_profit（目标止盈）</b>：固定金额定投，达到目标收益率后止盈卖出并重新开始</li>
 *   <li><b>drawdown（回撤补仓）</b>：固定金额定投，出现大幅回撤时加倍补仓</li>
 * </ul>
 * </p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SmartDcaService {

    /** 基金净值 Mapper */
    private final FundNavMapper fundNavMapper;
    /** 基金信息 Mapper */
    private final FundInfoMapper fundInfoMapper;

    /** 数学计算精度上下文 */
    private static final MathContext MC = new MathContext(10, RoundingMode.HALF_UP);
    /** 小数保留位数 */
    private static final int SCALE = 4;

    /**
     * 执行智能定投回测
     * <p>
     * 根据指定的策略和参数，模拟历史定投表现，返回详细的回测结果。
     * </p>
     *
     * @param fundCode 基金代码
     * @param strategy 策略类型：valuation / ma / target_profit / drawdown
     * @param params   策略参数，不同策略需要不同的参数
     * @return 回测结果，包含总投入、最终市值、收益、收益率、年化收益率、最大回撤、操作明细等
     */
    public Map<String, Object> backtestSmartDca(String fundCode, String strategy, Map<String, Object> params) {
        log.info("智能定投回测开始, fundCode={}, strategy={}, params={}", fundCode, strategy, params);

        // 查询基金信息
        FundInfoEntity fundInfo = fundInfoMapper.selectOne(
                new QueryWrapper<FundInfoEntity>().eq("fund_code", fundCode));
        if (fundInfo == null) {
            throw new IllegalArgumentException("基金不存在: " + fundCode);
        }

        // 查询基金净值数据，按日期升序
        List<FundNavEntity> navList = fundNavMapper.selectList(
                new QueryWrapper<FundNavEntity>()
                        .eq("fund_code", fundCode)
                        .eq("is_estimate", 0)
                        .orderByAsc("nav_date"));

        if (navList == null || navList.size() < 30) {
            throw new IllegalArgumentException("净值数据不足，至少需要30个交易日数据");
        }

        // 根据策略类型分发执行
        return switch (strategy) {
            case "valuation" -> backtestValuation(fundCode, navList, params);
            case "ma" -> backtestMa(fundCode, navList, params);
            case "target_profit" -> backtestTargetProfit(fundCode, navList, params);
            case "drawdown" -> backtestDrawdown(fundCode, navList, params);
            default -> throw new IllegalArgumentException("不支持的策略类型: " + strategy);
        };
    }

    /**
     * 估值定投策略回测
     * <p>
     * 使用 NAV 历史百分位作为估值百分位的代理指标：
     * <ul>
     *   <li>NAV 百分位 < pe_low：投资 1.5 倍基础金额（低估多投）</li>
     *   <li>NAV 百分位在 pe_low 和 pe_high 之间：投资 1.0 倍基础金额（正常投入）</li>
     *   <li>NAV 百分位 > pe_high：投资 0.5 倍基础金额（高估少投）</li>
     * </ul>
     * </p>
     */
    private Map<String, Object> backtestValuation(String fundCode, List<FundNavEntity> navList, Map<String, Object> params) {
        BigDecimal peLow = getBigDecimalParam(params, "pe_low", 30);
        BigDecimal peHigh = getBigDecimalParam(params, "pe_high", 70);
        BigDecimal baseAmount = getBigDecimalParam(params, "base_amount", 1000);

        // 每月定投一次（取每月第一个交易日）
        BigDecimal totalInvestment = BigDecimal.ZERO;
        BigDecimal totalShares = BigDecimal.ZERO;
        BigDecimal maxNav = BigDecimal.ZERO;
        BigDecimal maxDrawdown = BigDecimal.ZERO;
        List<Map<String, Object>> operations = new ArrayList<>();
        String lastMonth = "";

        for (int i = 0; i < navList.size(); i++) {
            FundNavEntity nav = navList.get(i);
            String currentMonth = nav.getNavDate().toString().substring(0, 7);

            // 每月第一个交易日执行定投
            if (!currentMonth.equals(lastMonth)) {
                lastMonth = currentMonth;

                // 计算当前 NAV 在历史数据中的百分位
                BigDecimal percentile = calculatePercentile(navList, i);

                // 根据百分位确定投资倍数
                BigDecimal multiplier;
                String reason;
                if (percentile.compareTo(peLow) < 0) {
                    multiplier = new BigDecimal("1.5");
                    reason = "低估区域（百分位" + percentile.setScale(1, RoundingMode.HALF_UP) + "% < " + peLow + "%），加倍投入";
                } else if (percentile.compareTo(peHigh) > 0) {
                    multiplier = new BigDecimal("0.5");
                    reason = "高估区域（百分位" + percentile.setScale(1, RoundingMode.HALF_UP) + "% > " + peHigh + "%），减半投入";
                } else {
                    multiplier = BigDecimal.ONE;
                    reason = "正常区域（百分位" + percentile.setScale(1, RoundingMode.HALF_UP) + "%），正常投入";
                }

                BigDecimal investAmount = baseAmount.multiply(multiplier).setScale(2, RoundingMode.HALF_UP);
                BigDecimal shares = investAmount.divide(nav.getUnitNav(), SCALE, RoundingMode.HALF_UP);

                totalInvestment = totalInvestment.add(investAmount);
                totalShares = totalShares.add(shares);

                Map<String, Object> operation = new LinkedHashMap<>();
                operation.put("date", nav.getNavDate().toString());
                operation.put("amount", investAmount);
                operation.put("nav", nav.getUnitNav());
                operation.put("reason", reason);
                operations.add(operation);
            }

            // 更新最大回撤
            if (nav.getUnitNav().compareTo(maxNav) > 0) {
                maxNav = nav.getUnitNav();
            }
            BigDecimal drawdown = maxNav.subtract(nav.getUnitNav())
                    .divide(maxNav, SCALE, RoundingMode.HALF_UP)
                    .multiply(new BigDecimal("100"));
            if (drawdown.compareTo(maxDrawdown) > 0) {
                maxDrawdown = drawdown;
            }
        }

        // 计算最终结果
        FundNavEntity lastNav = navList.get(navList.size() - 1);
        BigDecimal finalValue = totalShares.multiply(lastNav.getUnitNav()).setScale(2, RoundingMode.HALF_UP);
        BigDecimal profit = finalValue.subtract(totalInvestment);
        BigDecimal cumulativeReturn = BigDecimal.ZERO;
        if (totalInvestment.compareTo(BigDecimal.ZERO) > 0) {
            cumulativeReturn = profit.divide(totalInvestment, SCALE, RoundingMode.HALF_UP)
                    .multiply(new BigDecimal("100")).setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal annualizedReturn = calculateAnnualizedReturn(navList, cumulativeReturn);

        return buildResult(fundCode, "valuation", totalInvestment, finalValue, profit,
                cumulativeReturn, annualizedReturn, maxDrawdown, operations);
    }

    /**
     * 均线定投策略回测
     * <p>
     * 计算 NAV 的 ma_days 日移动平均线：
     * <ul>
     *   <li>NAV 低于均线：投资 1.5 倍基础金额</li>
     *   <li>NAV 高于均线：投资 0.5 倍基础金额</li>
     * </ul>
     * </p>
     */
    private Map<String, Object> backtestMa(String fundCode, List<FundNavEntity> navList, Map<String, Object> params) {
        int maDays = getIntParam(params, "ma_days", 250);
        BigDecimal baseAmount = getBigDecimalParam(params, "base_amount", 1000);

        BigDecimal totalInvestment = BigDecimal.ZERO;
        BigDecimal totalShares = BigDecimal.ZERO;
        BigDecimal maxNav = BigDecimal.ZERO;
        BigDecimal maxDrawdown = BigDecimal.ZERO;
        List<Map<String, Object>> operations = new ArrayList<>();
        String lastMonth = "";

        for (int i = 0; i < navList.size(); i++) {
            FundNavEntity nav = navList.get(i);
            String currentMonth = nav.getNavDate().toString().substring(0, 7);

            // 需要足够的数据计算均线
            if (i < maDays) {
                continue;
            }

            // 每月第一个交易日执行定投
            if (!currentMonth.equals(lastMonth)) {
                lastMonth = currentMonth;

                // 计算 ma_days 日移动平均线
                BigDecimal ma = calculateMA(navList, i, maDays);
                BigDecimal currentNav = nav.getUnitNav();

                BigDecimal multiplier;
                String reason;
                if (currentNav.compareTo(ma) < 0) {
                    multiplier = new BigDecimal("1.5");
                    BigDecimal deviation = ma.subtract(currentNav).divide(ma, SCALE, RoundingMode.HALF_UP)
                            .multiply(new BigDecimal("100")).setScale(1, RoundingMode.HALF_UP);
                    reason = "低于" + maDays + "日均线（偏离" + deviation + "%），加倍投入";
                } else {
                    multiplier = new BigDecimal("0.5");
                    BigDecimal deviation = currentNav.subtract(ma).divide(ma, SCALE, RoundingMode.HALF_UP)
                            .multiply(new BigDecimal("100")).setScale(1, RoundingMode.HALF_UP);
                    reason = "高于" + maDays + "日均线（偏离" + deviation + "%），减半投入";
                }

                BigDecimal investAmount = baseAmount.multiply(multiplier).setScale(2, RoundingMode.HALF_UP);
                BigDecimal shares = investAmount.divide(currentNav, SCALE, RoundingMode.HALF_UP);

                totalInvestment = totalInvestment.add(investAmount);
                totalShares = totalShares.add(shares);

                Map<String, Object> operation = new LinkedHashMap<>();
                operation.put("date", nav.getNavDate().toString());
                operation.put("amount", investAmount);
                operation.put("nav", currentNav);
                operation.put("reason", reason);
                operations.add(operation);
            }

            // 更新最大回撤
            if (nav.getUnitNav().compareTo(maxNav) > 0) {
                maxNav = nav.getUnitNav();
            }
            BigDecimal drawdown = maxNav.subtract(nav.getUnitNav())
                    .divide(maxNav, SCALE, RoundingMode.HALF_UP)
                    .multiply(new BigDecimal("100"));
            if (drawdown.compareTo(maxDrawdown) > 0) {
                maxDrawdown = drawdown;
            }
        }

        FundNavEntity lastNav = navList.get(navList.size() - 1);
        BigDecimal finalValue = totalShares.multiply(lastNav.getUnitNav()).setScale(2, RoundingMode.HALF_UP);
        BigDecimal profit = finalValue.subtract(totalInvestment);
        BigDecimal cumulativeReturn = BigDecimal.ZERO;
        if (totalInvestment.compareTo(BigDecimal.ZERO) > 0) {
            cumulativeReturn = profit.divide(totalInvestment, SCALE, RoundingMode.HALF_UP)
                    .multiply(new BigDecimal("100")).setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal annualizedReturn = calculateAnnualizedReturn(navList, cumulativeReturn);

        return buildResult(fundCode, "ma", totalInvestment, finalValue, profit,
                cumulativeReturn, annualizedReturn, maxDrawdown, operations);
    }

    /**
     * 目标止盈策略回测
     * <p>
     * 每月固定金额定投，当累计收益率达到目标收益率时，全部卖出并重新开始。
     * </p>
     */
    private Map<String, Object> backtestTargetProfit(String fundCode, List<FundNavEntity> navList, Map<String, Object> params) {
        BigDecimal targetReturn = getBigDecimalParam(params, "target_return", 15);
        BigDecimal baseAmount = getBigDecimalParam(params, "base_amount", 1000);

        BigDecimal totalInvestment = BigDecimal.ZERO;
        BigDecimal totalProfit = BigDecimal.ZERO;
        BigDecimal totalShares = BigDecimal.ZERO;
        BigDecimal currentInvestment = BigDecimal.ZERO;
        int sellCount = 0;
        BigDecimal maxNav = BigDecimal.ZERO;
        BigDecimal maxDrawdown = BigDecimal.ZERO;
        List<Map<String, Object>> operations = new ArrayList<>();
        String lastMonth = "";

        for (int i = 0; i < navList.size(); i++) {
            FundNavEntity nav = navList.get(i);
            String currentMonth = nav.getNavDate().toString().substring(0, 7);

            // 检查是否需要止盈（已有持仓且达到目标收益率）
            if (totalShares.compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal currentValue = totalShares.multiply(nav.getUnitNav());
                BigDecimal currentReturn = currentValue.subtract(currentInvestment)
                        .divide(currentInvestment, SCALE, RoundingMode.HALF_UP)
                        .multiply(new BigDecimal("100"));

                if (currentReturn.compareTo(targetReturn) >= 0) {
                    // 止盈卖出
                    BigDecimal profit = currentValue.subtract(currentInvestment);
                    totalProfit = totalProfit.add(profit);
                    totalInvestment = totalInvestment.add(currentInvestment);
                    sellCount++;

                    Map<String, Object> operation = new LinkedHashMap<>();
                    operation.put("date", nav.getNavDate().toString());
                    operation.put("amount", currentValue.negate());
                    operation.put("nav", nav.getUnitNav());
                    operation.put("reason", "止盈卖出（收益率" + currentReturn.setScale(2, RoundingMode.HALF_UP) + "% ≥ 目标" + targetReturn + "%），获利" + profit.setScale(2, RoundingMode.HALF_UP) + "元");
                    operations.add(operation);

                    // 重置持仓
                    totalShares = BigDecimal.ZERO;
                    currentInvestment = BigDecimal.ZERO;
                    maxNav = BigDecimal.ZERO;
                    lastMonth = currentMonth;
                    continue;
                }
            }

            // 每月第一个交易日执行定投
            if (!currentMonth.equals(lastMonth)) {
                lastMonth = currentMonth;

                BigDecimal shares = baseAmount.divide(nav.getUnitNav(), SCALE, RoundingMode.HALF_UP);
                totalShares = totalShares.add(shares);
                currentInvestment = currentInvestment.add(baseAmount);

                Map<String, Object> operation = new LinkedHashMap<>();
                operation.put("date", nav.getNavDate().toString());
                operation.put("amount", baseAmount);
                operation.put("nav", nav.getUnitNav());
                operation.put("reason", "定期定额投入");
                operations.add(operation);
            }

            // 更新最大回撤（基于当前持仓市值）
            if (totalShares.compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal currentValue = totalShares.multiply(nav.getUnitNav());
                if (currentValue.compareTo(maxNav) > 0) {
                    maxNav = currentValue;
                }
                if (maxNav.compareTo(BigDecimal.ZERO) > 0) {
                    BigDecimal drawdown = maxNav.subtract(currentValue)
                            .divide(maxNav, SCALE, RoundingMode.HALF_UP)
                            .multiply(new BigDecimal("100"));
                    if (drawdown.compareTo(maxDrawdown) > 0) {
                        maxDrawdown = drawdown;
                    }
                }
            }
        }

        // 计算最终结果（含未卖出的持仓市值）
        FundNavEntity lastNav = navList.get(navList.size() - 1);
        BigDecimal finalHoldValue = totalShares.multiply(lastNav.getUnitNav());
        BigDecimal finalProfit = totalProfit;
        if (totalShares.compareTo(BigDecimal.ZERO) > 0) {
            finalProfit = finalProfit.add(finalHoldValue.subtract(currentInvestment));
        }
        BigDecimal totalInvested = totalInvestment.add(currentInvestment);
        BigDecimal finalValue = finalHoldValue.add(totalProfit);
        BigDecimal cumulativeReturn = BigDecimal.ZERO;
        if (totalInvested.compareTo(BigDecimal.ZERO) > 0) {
            cumulativeReturn = finalProfit.divide(totalInvested, SCALE, RoundingMode.HALF_UP)
                    .multiply(new BigDecimal("100")).setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal annualizedReturn = calculateAnnualizedReturn(navList, cumulativeReturn);

        Map<String, Object> result = buildResult(fundCode, "target_profit", totalInvested, finalValue,
                finalProfit, cumulativeReturn, annualizedReturn, maxDrawdown, operations);
        result.put("sellCount", sellCount);
        return result;
    }

    /**
     * 回撤补仓策略回测
     * <p>
     * 每月固定金额定投，当 NAV 从近期高点回撤超过 drawdown_pct% 时，加倍投入。
     * </p>
     */
    private Map<String, Object> backtestDrawdown(String fundCode, List<FundNavEntity> navList, Map<String, Object> params) {
        BigDecimal drawdownPct = getBigDecimalParam(params, "drawdown_pct", 10);
        BigDecimal baseAmount = getBigDecimalParam(params, "base_amount", 1000);

        BigDecimal totalInvestment = BigDecimal.ZERO;
        BigDecimal totalShares = BigDecimal.ZERO;
        BigDecimal recentPeak = BigDecimal.ZERO;
        BigDecimal maxNav = BigDecimal.ZERO;
        BigDecimal maxDrawdown = BigDecimal.ZERO;
        boolean drawdownTriggered = false;
        List<Map<String, Object>> operations = new ArrayList<>();
        String lastMonth = "";

        for (int i = 0; i < navList.size(); i++) {
            FundNavEntity nav = navList.get(i);
            String currentMonth = nav.getNavDate().toString().substring(0, 7);

            // 更新近期高点
            if (nav.getUnitNav().compareTo(recentPeak) > 0) {
                recentPeak = nav.getUnitNav();
                drawdownTriggered = false; // 创新高后重置回撤标记
            }

            // 计算当前回撤幅度
            BigDecimal currentDrawdown = BigDecimal.ZERO;
            if (recentPeak.compareTo(BigDecimal.ZERO) > 0) {
                currentDrawdown = recentPeak.subtract(nav.getUnitNav())
                        .divide(recentPeak, SCALE, RoundingMode.HALF_UP)
                        .multiply(new BigDecimal("100"));
            }

            // 每月第一个交易日执行定投
            if (!currentMonth.equals(lastMonth)) {
                lastMonth = currentMonth;

                BigDecimal multiplier;
                String reason;
                if (currentDrawdown.compareTo(drawdownPct) >= 0 && !drawdownTriggered) {
                    multiplier = new BigDecimal("2.0");
                    reason = "回撤补仓（从高点回撤" + currentDrawdown.setScale(1, RoundingMode.HALF_UP) + "% ≥ " + drawdownPct + "%），加倍投入";
                    drawdownTriggered = true;
                } else {
                    multiplier = BigDecimal.ONE;
                    if (currentDrawdown.compareTo(BigDecimal.ZERO) > 0) {
                        reason = "定期定额投入（当前回撤" + currentDrawdown.setScale(1, RoundingMode.HALF_UP) + "%）";
                    } else {
                        reason = "定期定额投入";
                    }
                }

                BigDecimal investAmount = baseAmount.multiply(multiplier).setScale(2, RoundingMode.HALF_UP);
                BigDecimal shares = investAmount.divide(nav.getUnitNav(), SCALE, RoundingMode.HALF_UP);

                totalInvestment = totalInvestment.add(investAmount);
                totalShares = totalShares.add(shares);

                Map<String, Object> operation = new LinkedHashMap<>();
                operation.put("date", nav.getNavDate().toString());
                operation.put("amount", investAmount);
                operation.put("nav", nav.getUnitNav());
                operation.put("reason", reason);
                operations.add(operation);
            }

            // 更新全局最大回撤
            if (nav.getUnitNav().compareTo(maxNav) > 0) {
                maxNav = nav.getUnitNav();
            }
            BigDecimal globalDrawdown = maxNav.subtract(nav.getUnitNav())
                    .divide(maxNav, SCALE, RoundingMode.HALF_UP)
                    .multiply(new BigDecimal("100"));
            if (globalDrawdown.compareTo(maxDrawdown) > 0) {
                maxDrawdown = globalDrawdown;
            }
        }

        FundNavEntity lastNav = navList.get(navList.size() - 1);
        BigDecimal finalValue = totalShares.multiply(lastNav.getUnitNav()).setScale(2, RoundingMode.HALF_UP);
        BigDecimal profit = finalValue.subtract(totalInvestment);
        BigDecimal cumulativeReturn = BigDecimal.ZERO;
        if (totalInvestment.compareTo(BigDecimal.ZERO) > 0) {
            cumulativeReturn = profit.divide(totalInvestment, SCALE, RoundingMode.HALF_UP)
                    .multiply(new BigDecimal("100")).setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal annualizedReturn = calculateAnnualizedReturn(navList, cumulativeReturn);

        return buildResult(fundCode, "drawdown", totalInvestment, finalValue, profit,
                cumulativeReturn, annualizedReturn, maxDrawdown, operations);
    }

    // ==================== 工具方法 ====================

    /**
     * 计算当前 NAV 在历史数据中的百分位（0-100）
     */
    private BigDecimal calculatePercentile(List<FundNavEntity> navList, int currentIndex) {
        BigDecimal currentNav = navList.get(currentIndex).getUnitNav();
        long countBelow = 0;
        for (int i = 0; i <= currentIndex; i++) {
            if (navList.get(i).getUnitNav().compareTo(currentNav) < 0) {
                countBelow++;
            }
        }
        return new BigDecimal(countBelow)
                .divide(new BigDecimal(currentIndex + 1), SCALE, RoundingMode.HALF_UP)
                .multiply(new BigDecimal("100"));
    }

    /**
     * 计算指定位置的 N 日移动平均线
     */
    private BigDecimal calculateMA(List<FundNavEntity> navList, int endIndex, int days) {
        BigDecimal sum = BigDecimal.ZERO;
        int count = 0;
        for (int i = endIndex - days + 1; i <= endIndex; i++) {
            if (i >= 0) {
                sum = sum.add(navList.get(i).getUnitNav());
                count++;
            }
        }
        return sum.divide(new BigDecimal(count), SCALE, RoundingMode.HALF_UP);
    }

    /**
     * 根据净值数据时间跨度计算年化收益率
     */
    private BigDecimal calculateAnnualizedReturn(List<FundNavEntity> navList, BigDecimal cumulativeReturn) {
        if (navList.size() < 2) {
            return BigDecimal.ZERO;
        }
        LocalDate startDate = navList.get(0).getNavDate();
        LocalDate endDate = navList.get(navList.size() - 1).getNavDate();
        long days = java.time.temporal.ChronoUnit.DAYS.between(startDate, endDate);
        if (days <= 0) {
            return BigDecimal.ZERO;
        }
        double years = days / 365.0;
        double cumReturn = cumulativeReturn.doubleValue() / 100.0;
        double annualized = Math.pow(1 + cumReturn, 1.0 / years) - 1;
        return new BigDecimal(annualized * 100).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * 构建回测结果 Map
     */
    private Map<String, Object> buildResult(String fundCode, String strategy,
                                             BigDecimal totalInvestment, BigDecimal finalValue,
                                             BigDecimal profit, BigDecimal cumulativeReturn,
                                             BigDecimal annualizedReturn, BigDecimal maxDrawdown,
                                             List<Map<String, Object>> operations) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("fundCode", fundCode);
        result.put("strategy", strategy);
        result.put("totalInvestment", totalInvestment.setScale(2, RoundingMode.HALF_UP));
        result.put("finalValue", finalValue);
        result.put("profit", profit.setScale(2, RoundingMode.HALF_UP));
        result.put("cumulativeReturn", cumulativeReturn);
        result.put("annualizedReturn", annualizedReturn);
        result.put("maxDrawdown", maxDrawdown.setScale(2, RoundingMode.HALF_UP));
        result.put("operations", operations);
        return result;
    }

    /**
     * 从参数 Map 中获取 BigDecimal 类型参数，不存在则使用默认值
     */
    private BigDecimal getBigDecimalParam(Map<String, Object> params, String key, double defaultValue) {
        Object value = params.get(key);
        if (value == null) {
            return new BigDecimal(defaultValue);
        }
        if (value instanceof BigDecimal) {
            return (BigDecimal) value;
        }
        return new BigDecimal(value.toString());
    }

    /**
     * 从参数 Map 中获取 int 类型参数，不存在则使用默认值
     */
    private int getIntParam(Map<String, Object> params, String key, int defaultValue) {
        Object value = params.get(key);
        if (value == null) {
            return defaultValue;
        }
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        return Integer.parseInt(value.toString());
    }

    /**
     * 基于市场温度计算智能定投金额
     * <p>
     * 根据市场温度计的温度值动态调整定投金额：
     * <ul>
     *   <li>温度 < 20（极度恐惧）：投入 2.0 倍基础金额</li>
     *   <li>温度 20-40（恐惧）：投入 1.5 倍基础金额</li>
     *   <li>温度 40-60（中性）：投入 1.0 倍基础金额</li>
     *   <li>温度 60-80（贪婪）：投入 0.6 倍基础金额</li>
     *   <li>温度 > 80（极度贪婪）：投入 0.3 倍基础金额</li>
     * </ul>
     *
     * @param baseAmount 基础定投金额
     * @param temperature 市场温度（0-100）
     * @return 建议的定投金额
     */
    public BigDecimal calculateSmartDcaAmount(BigDecimal baseAmount, int temperature) {
        BigDecimal multiplier;
        if (temperature < 20) {
            multiplier = new BigDecimal("2.0");
        } else if (temperature < 40) {
            multiplier = new BigDecimal("1.5");
        } else if (temperature < 60) {
            multiplier = new BigDecimal("1.0");
        } else if (temperature < 80) {
            multiplier = new BigDecimal("0.6");
        } else {
            multiplier = new BigDecimal("0.3");
        }
        return baseAmount.multiply(multiplier).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * 获取智能定投建议详情
     *
     * @param baseAmount 基础定投金额
     * @param temperature 市场温度
     * @return 包含建议金额、倍数、情绪描述的 Map
     */
    public Map<String, Object> getSmartDcaSuggestion(BigDecimal baseAmount, int temperature) {
        BigDecimal amount = calculateSmartDcaAmount(baseAmount, temperature);
        BigDecimal multiplier = amount.divide(baseAmount, 2, RoundingMode.HALF_UP);

        String sentiment;
        String advice;
        if (temperature < 20) {
            sentiment = "极度恐惧";
            advice = "市场极度恐惧，正是低位布局的好时机，建议加大定投力度";
        } else if (temperature < 40) {
            sentiment = "恐惧";
            advice = "市场情绪低迷，可以适当增加定投金额";
        } else if (temperature < 60) {
            sentiment = "中性";
            advice = "市场情绪中性，按正常金额定投即可";
        } else if (temperature < 80) {
            sentiment = "贪婪";
            advice = "市场情绪偏热，建议减少定投金额，注意控制仓位";
        } else {
            sentiment = "极度贪婪";
            advice = "市场极度贪婪，建议大幅减少定投，保留现金等待机会";
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("baseAmount", baseAmount);
        result.put("suggestedAmount", amount);
        result.put("multiplier", multiplier);
        result.put("temperature", temperature);
        result.put("sentiment", sentiment);
        result.put("advice", advice);
        return result;
    }
}
