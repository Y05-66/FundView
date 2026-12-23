package com.fundanalysis.domain.model;

/**
 * 基金类型枚举
 *
 * <p>定义基金按投资方向分类的枚举类型，每种类型对应一个整数编码和中文描述。
 * 基金类型决定了基金的基本投资策略和风险收益特征：</p>
 * <ul>
 *   <li><b>股票型（STOCK）</b>：主要投资于股票市场，风险和收益较高</li>
 *   <li><b>混合型（MIXED）</b>：同时投资股票和债券，风险收益适中</li>
 *   <li><b>债券型（BOND）</b>：主要投资债券市场，风险和收益较低</li>
 *   <li><b>货币型（MONEY）</b>：投资短期货币工具，风险最低，流动性最好</li>
 *   <li><b>另类（ALTERNATIVE）</b>：投资商品、房地产等另类资产</li>
 *   <li><b>FOF</b>：基金中的基金，投资其他基金而非直接投资股票债券</li>
 *   <li><b>QDII</b>：合格境内机构投资者基金，投资海外市场</li>
 * </ul>
 *
 * <p>编码值与数据库 {@code fund_info.fund_type} 字段一一对应，
 * 用于基金筛选、排名等功能中按类型进行分类处理。</p>
 */
public enum FundType {
    /** 未分类基金，类型暂未识别或数据源未提供 */
    UNKNOWN(0, "未分类"),
    /** 股票型基金，主要投资股票，风险收益较高 */
    STOCK(1, "股票型"),
    /** 混合型基金，股债混合配置，风险收益适中 */
    MIXED(2, "混合型"),
    /** 债券型基金，主要投资债券，风险收益较低 */
    BOND(3, "债券型"),
    /** 货币型基金，投资短期货币工具，风险最低 */
    MONEY(4, "货币型"),
    /** 另类投资基金，投资商品、REITs等另类资产 */
    ALTERNATIVE(5, "另类"),
    /** FOF（Fund of Funds），投资其他基金的基金 */
    FOF(6, "FOF"),
    /** QDII基金，合格境内机构投资者，可投资海外市场 */
    QDII(7, "QDII");

    /** 基金类型编码，与数据库存储值对应 */
    private final int code;

    /** 基金类型中文描述，用于前端展示 */
    private final String description;

    FundType(int code, String description) {
        this.code = code;
        this.description = description;
    }

    /**
     * 获取基金类型编码
     *
     * @return 类型编码整数值
     */
    public int getCode() {
        return code;
    }

    /**
     * 获取基金类型中文描述
     *
     * @return 中文描述字符串，如 "股票型"
     */
    public String getDescription() {
        return description;
    }

    /**
     * 根据类型编码查找对应的枚举值
     *
     * <p>遍历所有枚举值，匹配给定的编码。如果编码不存在则抛出异常，
     * 通常在数据库数据转换时调用。</p>
     *
     * @param code 基金类型编码
     * @return 对应的 FundType 枚举值
     * @throws IllegalArgumentException 如果编码不在已知范围内
     */
    public static FundType fromCode(int code) {
        for (FundType type : values()) {
            if (type.code == code) {
                return type;
            }
        }
        throw new IllegalArgumentException("Unknown FundType code: " + code);
    }
}