package com.fundanalysis.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 模拟交易记录实体
 * <p>记录每笔买入/卖出交易的详细信息，用于交易历史展示和绩效分析</p>
 */
@Data
@TableName("sim_trade")
public class SimTradeEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 用户ID */
    private Long userId;

    /** 基金代码 */
    private String fundCode;

    /** 基金名称 */
    private String fundName;

    /** 交易类型: buy=买入, sell=卖出 */
    private String tradeType;

    /** 交易金额（含手续费），单位: 元 */
    private BigDecimal tradeAmount;

    /** 交易份额（买入时=净金额/净值，卖出时=卖出份额） */
    private BigDecimal tradeShares;

    /** 成交净值 */
    private BigDecimal tradeNav;

    /** 手续费，单位: 元 */
    private BigDecimal fee;

    /** 手续费率 */
    private BigDecimal feeRate;

    /** 交易时间 */
    private LocalDateTime tradeTime;

    /** 交易日期（用于按日统计） */
    private LocalDate tradeDate;

    /** 交易状态: confirmed=已确认, pending=待确认, cancelled=已撤销 */
    private String status;

    /** 确认日期（T+1或T+2后的交易日） */
    private LocalDate confirmDate;

    /** 备注 */
    private String note;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
