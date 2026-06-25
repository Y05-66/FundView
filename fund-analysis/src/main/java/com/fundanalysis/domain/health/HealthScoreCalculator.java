package com.fundanalysis.domain.health;

import com.fundanalysis.domain.analysis.CalculationContext;
import com.fundanalysis.domain.analysis.RiskCalculator;
import com.fundanalysis.domain.analysis.ReturnCalculator;
import com.fundanalysis.domain.model.FundInfo;
import com.fundanalysis.domain.model.FundNav;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * 基金健康评分计算器
 *
 * <p>综合评估基金的"健康状况"，通过六个维度的加权评分得出总分（0-100分），
 * 并对应 A/B/C/D 四个等级。帮助投资者快速了解基金的整体质量。</p>
 *
 * <p>六大评估维度及其权重：</p>
 * <ol>
 *   <li><b>收益能力（25%）</b>：基于年化收益率，评估基金的赚钱能力</li>
 *   <li><b>风险控制（25%）</b>：基于波动率和最大回撤，评估基金的风险管理水平</li>
 *   <li><b>经理能力（20%）</b>：基于基金存续年限，间接评估管理团队的经验</li>
 *   <li><b>持仓质量（15%）</b>：基于持仓集中度和行业分布（暂用默认值）</li>
 *   <li><b>规模适配（10%）</b>：基于基金净资产规模，评估是否在最优管理区间</li>
 *   <li><b>费率竞争力（5%）</b>：基于管理费率，评估费用是否合理</li>
 * </ol>
 *
 * <p>等级划分：AAA（≥90分，优秀）、AA（≥80分，优良）、A（≥70分，良好）、
 * BBB（≥60分，中等）、BB（≥50分，一般）、B（&lt;50分，较差）</p>
 *
 * @see HealthDimension 健康维度枚举，定义各维度的权重
 * @see ReturnCalculator 收益率计算器，用于收益维度评分
 * @see RiskCalculator 风险计算器，用于风险维度评分
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class HealthScoreCalculator {

    /** 评分结果的小数精度位数 */
    private static final int SCORE_SCALE = 2;

    /** 收益率计算器，注入使用 */
    private final ReturnCalculator returnCalculator;

    /** 风险计算器，注入使用 */
    private final RiskCalculator riskCalculator;

    /**
     * 计算基金健康评分
     *
     * <p>依次计算六个维度的单项分数，再按各维度权重加权求和得到总分。
     * 总分会被限制在 0-100 范围内，并自动判定等级。</p>
     *
     * @param context 计算上下文，包含基金信息、净值序列等所需数据
     * @return 健康评分结果，包含总分、各维度分数和等级
     */
    public HealthScoreResult calculate(CalculationContext context) {
        // 计算六个维度的单项分数
        BigDecimal returnScore = calculateReturnScore(context);
        BigDecimal riskScore = calculateRiskScore(context);
        BigDecimal managerScore = calculateManagerScore(context);
        BigDecimal holdingScore = calculateHoldingScore(context);
        BigDecimal scaleScore = calculateScaleScore(context);
        BigDecimal feeScore = calculateFeeScore(context);

        // 按各维度权重加权求和
        // 总分 = 收益分*0.25 + 风险分*0.25 + 经理分*0.20 + 持仓分*0.15 + 规模分*0.10 + 费率分*0.05
        BigDecimal totalScore = returnScore.multiply(BigDecimal.valueOf(HealthDimension.RETURN.getWeight()))
                .add(riskScore.multiply(BigDecimal.valueOf(HealthDimension.RISK.getWeight())))
                .add(managerScore.multiply(BigDecimal.valueOf(HealthDimension.MANAGER.getWeight())))
                .add(holdingScore.multiply(BigDecimal.valueOf(HealthDimension.HOLDING.getWeight())))
                .add(scaleScore.multiply(BigDecimal.valueOf(HealthDimension.SCALE.getWeight())))
                .add(feeScore.multiply(BigDecimal.valueOf(HealthDimension.FEE.getWeight())))
                .setScale(SCORE_SCALE, RoundingMode.HALF_UP);

        // 确保总分在 0-100 范围内
        totalScore = totalScore.max(BigDecimal.ZERO).min(BigDecimal.valueOf(100));
        // 根据总分判定等级（A/B/C/D）
        String grade = HealthScoreResult.determineGrade(totalScore);

        return new HealthScoreResult(
                totalScore, returnScore, riskScore, managerScore,
                holdingScore, scaleScore, feeScore, grade
        );
    }

    /**
     * 计算收益能力维度分数
     *
     * <p>基于基金年化收益率进行阶梯评分，收益率越高分数越高。
     * 评分映射规则：</p>
     * <ul>
     *   <li>年化收益 >= 20%：95分</li>
     *   <li>年化收益 15%~20%：85分</li>
     *   <li>年化收益 10%~15%：75分</li>
     *   <li>年化收益 5%~10%：65分</li>
     *   <li>年化收益 0%~5%：55分</li>
     *   <li>年化收益 -5%~0%：45分</li>
     *   <li>年化收益 -10%~-5%：35分</li>
     *   <li>年化收益 < -10%：25分</li>
     * </ul>
     *
     * @param context 计算上下文
     * @return 收益能力分数（0-100）；数据不足时返回默认值50
     */
    private BigDecimal calculateReturnScore(CalculationContext context) {
        List<FundNav> navSeries = context.getNavSeries();
        // 至少需要30个交易日的数据才能进行有意义的收益评估
        if (navSeries == null || navSeries.size() < 30) {
            return BigDecimal.valueOf(50); // 数据不足时返回中间分数
        }

        // 调用收益率计算器获取年化收益率
        BigDecimal annualizedReturn = returnCalculator.calculateAnnualizedReturn(navSeries);
        double ret = annualizedReturn.doubleValue();

        // 阶梯评分：收益率越高，分数越高
        double score;
        if (ret >= 20) score = 95;
        else if (ret >= 15) score = 85;
        else if (ret >= 10) score = 75;
        else if (ret >= 5) score = 65;
        else if (ret >= 0) score = 55;
        else if (ret >= -5) score = 45;
        else if (ret >= -10) score = 35;
        else score = 25;

        return BigDecimal.valueOf(score).setScale(SCORE_SCALE, RoundingMode.HALF_UP);
    }

    /**
     * 计算风险控制维度分数
     *
     * <p>综合波动率和最大回撤两个指标进行评分：</p>
     * <ul>
     *   <li>波动率得分 = max(0, 100 - 波动率 * 3)，波动率越低得分越高</li>
     *   <li>回撤得分 = max(0, 100 - 最大回撤 * 2)，回撤越小得分越高</li>
     *   <li>最终得分 = (波动率得分 + 回撤得分) / 2</li>
     * </ul>
     *
     * @param context 计算上下文
     * @return 风险控制分数（0-100）；数据不足时返回默认值50
     */
    private BigDecimal calculateRiskScore(CalculationContext context) {
        List<FundNav> navSeries = context.getNavSeries();
        if (navSeries == null || navSeries.size() < 30) {
            return BigDecimal.valueOf(50);
        }

        // 计算波动率和最大回撤
        BigDecimal volatility = riskCalculator.calculateVolatility(navSeries);
        RiskCalculator.MaxDrawdownResult drawdownResult = riskCalculator.calculateMaxDrawdown(navSeries);
        BigDecimal maxDrawdown = drawdownResult.maxDrawdown();

        double vol = volatility.doubleValue();
        double dd = maxDrawdown.doubleValue();

        // 波动率得分：波动率每增加1%，扣3分（波动率越低越好）
        double volScore = Math.max(0, 100 - vol * 3);
        // 回撤得分：回撤每增加1%，扣2分（回撤越小越好）
        double ddScore = Math.max(0, 100 - dd * 2);

        // 两项得分取平均值作为风险维度总分
        double score = (volScore + ddScore) / 2;
        return BigDecimal.valueOf(Math.min(100, Math.max(0, score)))
                .setScale(SCORE_SCALE, RoundingMode.HALF_UP);
    }

    /**
     * 计算经理能力维度分数
     *
     * <p>当前实现使用基金存续年限作为基金经理经验的代理指标（启发式方法）。
     * 存续时间越长，通常意味着管理团队经历了更多市场周期的考验。</p>
     *
     * <p>评分映射：</p>
     * <ul>
     *   <li>存续 >= 10年：90分（资深管理团队）</li>
     *   <li>存续 >= 5年：75分（经验丰富）</li>
     *   <li>存续 >= 3年：60分（有一定经验）</li>
     *   <li>存续 < 3年：45分（新基金/新团队）</li>
     * </ul>
     *
     * @param context 计算上下文
     * @return 经理能力分数（0-100）；基金信息不可用时返回默认值50
     */
    private BigDecimal calculateManagerScore(CalculationContext context) {
        FundInfo fundInfo = context.getFundInfo();
        if (fundInfo == null) {
            return BigDecimal.valueOf(50);
        }

        // 成立日期不可用时返回默认分数
        if (fundInfo.setupDate() == null) {
            return BigDecimal.valueOf(50);
        }

        // 计算基金存续年限
        long years = java.time.temporal.ChronoUnit.YEARS.between(
                fundInfo.setupDate(), java.time.LocalDate.now());

        // 按存续年限阶梯评分
        double score;
        if (years >= 10) score = 90;
        else if (years >= 5) score = 75;
        else if (years >= 3) score = 60;
        else score = 45;

        return BigDecimal.valueOf(score).setScale(SCORE_SCALE, RoundingMode.HALF_UP);
    }

    /**
     * 计算持仓质量维度分数
     *
     * <p>当前为占位实现，返回默认分数60。
     * 后续将基于持仓集中度、行业分布、重仓股质量等数据进行评估。</p>
     *
     * @param context 计算上下文
     * @return 持仓质量分数（暂返回固定值60）
     */
    private BigDecimal calculateHoldingScore(CalculationContext context) {
        // 默认分数，后续将接入实际持仓数据进行评估
        return BigDecimal.valueOf(60).setScale(SCORE_SCALE, RoundingMode.HALF_UP);
    }

    /**
     * 计算规模适配维度分数
     *
     * <p>基金规模对业绩有重要影响：规模太小可能面临清盘风险，
     * 规模太大则可能影响基金经理的操作灵活性。最优管理区间通常在5-100亿元。</p>
     *
     * <p>评分映射（单位：亿元）：</p>
     * <ul>
     *   <li>5亿~100亿：90分（最优区间）</li>
     *   <li>2亿~5亿 或 100亿~200亿：75分（偏小或偏大）</li>
     *   <li>1亿~2亿 或 > 200亿：60分（较小或过大）</li>
     *   <li>< 1亿：40分（迷你基金，有清盘风险）</li>
     * </ul>
     *
     * @param context 计算上下文
     * @return 规模适配分数（0-100）；基金信息不可用时返回默认值50
     */
    private BigDecimal calculateScaleScore(CalculationContext context) {
        FundInfo fundInfo = context.getFundInfo();
        if (fundInfo == null || fundInfo.netAsset() == null) {
            return BigDecimal.valueOf(50);
        }

        // 获取基金净资产规模（单位：亿元）
        double scale = fundInfo.netAsset().doubleValue();

        // 按规模区间评分：5-100亿为最优区间
        double score;
        if (scale >= 5 && scale <= 100) score = 90;
        else if (scale >= 2 && scale < 5) score = 75;
        else if (scale > 100 && scale <= 200) score = 75;
        else if (scale >= 1 && scale < 2) score = 60;
        else if (scale > 200) score = 60;
        else score = 40;

        return BigDecimal.valueOf(score).setScale(SCORE_SCALE, RoundingMode.HALF_UP);
    }

    /**
     * 计算费率竞争力维度分数
     *
     * <p>管理费率直接影响投资者的实际收益，费率越低对投资者越有利。
     * 评分采用阶梯映射，费率越低分数越高。</p>
     *
     * <p>评分映射（管理费率）：</p>
     * <ul>
     *   <li><= 0.5%：95分（费率极低，如指数基金）</li>
     *   <li>0.5%~1.0%：80分（费率较低）</li>
     *   <li>1.0%~1.5%：65分（费率适中）</li>
     *   <li>1.5%~2.0%：50分（费率较高）</li>
     *   <li>> 2.0%：35分（费率过高）</li>
     * </ul>
     *
     * @param context 计算上下文
     * @return 费率竞争力分数（0-100）；基金信息不可用时返回默认值50
     */
    private BigDecimal calculateFeeScore(CalculationContext context) {
        FundInfo fundInfo = context.getFundInfo();
        if (fundInfo == null || fundInfo.manageFeeRate() == null) {
            return BigDecimal.valueOf(50);
        }

        // 将管理费率从小数转换为百分比（如 0.015 -> 1.5%）
        double feeRate = fundInfo.manageFeeRate().doubleValue() * 100;

        // 按费率区间评分：费率越低，分数越高
        double score;
        if (feeRate <= 0.5) score = 95;
        else if (feeRate <= 1.0) score = 80;
        else if (feeRate <= 1.5) score = 65;
        else if (feeRate <= 2.0) score = 50;
        else score = 35;

        return BigDecimal.valueOf(score).setScale(SCORE_SCALE, RoundingMode.HALF_UP);
    }
}
