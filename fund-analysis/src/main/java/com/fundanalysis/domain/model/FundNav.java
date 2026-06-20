package com.fundanalysis.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 基金净值领域模型（不可变记录类）
 *
 * <p>封装基金每个交易日的净值数据，包括单位净值、累计净值、日收益率和累计收益率。
 * 该类是收益率计算、风险评估、健康评分等分析功能的核心数据来源。</p>
 *
 * <p>字段说明：</p>
 * <ul>
 *   <li><b>单位净值（unitNav）</b>：基金每份的净资产价值，是最常用的净值指标</li>
 *   <li><b>累计净值（cumNav）</b>：单位净值 + 基金成立以来的累计分红金额，反映基金的真实总收益</li>
 *   <li><b>日收益率（dailyReturn）</b>：当日净值相对前一日的变化百分比（%），如 1.23 表示上涨1.23%</li>
 *   <li><b>累计收益率（accReturn）</b>：从基金成立以来的总收益率百分比（%）</li>
 * </ul>
 *
 * <p>特殊标记：当 {@code isEstimate} 为 true 时，表示该净值数据为盘中估值（非最终确认值），
 * 数据来源于基金持仓的实时股票行情推算。实际净值通常在交易日19:00后由基金公司公布。</p>
 *
 * @param id           数据库主键ID
 * @param fundCode     基金代码，与 {@link FundInfo#fundCode} 对应
 * @param navDate      净值日期，即该条净值数据对应的交易日
 * @param unitNav      单位净值（元），基金每份的价格
 * @param cumNav       累计净值（元），包含历史分红的净值
 * @param dailyReturn  日收益率（%），当日涨跌幅百分比
 * @param accReturn    累计收益率（%），自成立以来的总收益率
 */
public record FundNav(
        Long id,
        String fundCode,
        LocalDate navDate,
        BigDecimal unitNav,
        BigDecimal cumNav,
        BigDecimal dailyReturn,
        BigDecimal accReturn
) {}
