package com.fundanalysis.domain.health;

import java.math.BigDecimal;

/**
 * 健康评分结果
 * <p>以不可变记录封装基金的综合健康评分及各维度子评分（收益、风险、经理、持仓、规模、费率），
 * 并根据总分自动确定评级等级（AAA ~ B）</p>
 */
public record HealthScoreResult(
        BigDecimal totalScore,
        BigDecimal returnScore,
        BigDecimal riskScore,
        BigDecimal managerScore,
        BigDecimal holdingScore,
        BigDecimal scaleScore,
        BigDecimal feeScore,
        String grade
) {
    public static String determineGrade(BigDecimal totalScore) {
        if (totalScore == null) return "B";
        double score = totalScore.doubleValue();
        if (score >= 90) return "AAA";
        if (score >= 80) return "AA";
        if (score >= 70) return "A";
        if (score >= 60) return "BBB";
        if (score >= 50) return "BB";
        return "B";
    }
}
