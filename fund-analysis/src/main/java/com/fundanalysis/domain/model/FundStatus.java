package com.fundanalysis.domain.model;

/**
 * 基金状态枚举
 *
 * <p>定义基金当前运营状态的枚举类型，每种状态对应一个整数编码和中文描述。
 * 基金状态影响用户对该基金的申购、赎回等操作权限：</p>
 * <ul>
 *   <li><b>正常（ACTIVE）</b>：基金正常运作，可自由申购和赎回</li>
 *   <li><b>暂停申购（SUSPENDED_PURCHASE）</b>：基金暂停接受新申购，但仍可赎回</li>
 *   <li><b>暂停赎回（SUSPENDED_REDEMPTION）</b>：基金暂停赎回操作，可能因流动性问题</li>
 *   <li><b>清盘（LIQUIDATED）</b>：基金已终止运作，进入清算程序</li>
 * </ul>
 *
 * <p>编码值与数据库 {@code fund_info.status} 字段一一对应。</p>
 */
public enum FundStatus {
    /** 正常运作状态，可自由申购和赎回 */
    ACTIVE(1, "正常"),
    /** 暂停申购，不接受新资金进入，但仍可赎回 */
    SUSPENDED_PURCHASE(2, "暂停申购"),
    /** 暂停赎回，资金暂时无法退出，可能因重大事件触发 */
    SUSPENDED_REDEMPTION(3, "暂停赎回"),
    /** 已清盘，基金终止运作，资产进入清算分配阶段 */
    LIQUIDATED(4, "清盘");

    /** 状态编码，与数据库存储值对应 */
    private final int code;

    /** 状态中文描述，用于前端展示 */
    private final String description;

    FundStatus(int code, String description) {
        this.code = code;
        this.description = description;
    }

    /**
     * 获取基金状态编码
     *
     * @return 状态编码整数值
     */
    public int getCode() {
        return code;
    }

    /**
     * 获取基金状态中文描述
     *
     * @return 中文描述字符串，如 "正常"
     */
    public String getDescription() {
        return description;
    }

    /**
     * 根据状态编码查找对应的枚举值
     *
     * <p>遍历所有枚举值，匹配给定的编码。如果编码不存在则抛出异常，
     * 通常在数据库数据转换时调用。</p>
     *
     * @param code 基金状态编码
     * @return 对应的 FundStatus 枚举值
     * @throws IllegalArgumentException 如果编码不在已知范围内
     */
    public static FundStatus fromCode(int code) {
        for (FundStatus status : values()) {
            if (status.code == code) {
                return status;
            }
        }
        throw new IllegalArgumentException("Unknown FundStatus code: " + code);
    }
}
