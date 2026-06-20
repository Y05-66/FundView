package com.fundanalysis.domain.health;

/**
 * 健康度维度枚举
 * <p>定义基金健康评分的六大评估维度及其权重：收益能力(25%)、风险控制(25%)、
 * 经理能力(20%)、持仓质量(15%)、规模适配(10%)、费率竞争力(5%)</p>
 */
public enum HealthDimension {

    RETURN("收益能力", 0.25),
    RISK("风险控制", 0.25),
    MANAGER("经理能力", 0.20),
    HOLDING("持仓质量", 0.15),
    SCALE("规模适配", 0.10),
    FEE("费率竞争力", 0.05);

    private final String description;
    private final double weight;

    HealthDimension(String description, double weight) {
        this.description = description;
        this.weight = weight;
    }

    public String getDescription() {
        return description;
    }

    public double getWeight() {
        return weight;
    }
}
