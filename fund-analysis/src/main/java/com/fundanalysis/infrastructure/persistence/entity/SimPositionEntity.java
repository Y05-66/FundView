package com.fundanalysis.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 模拟持仓实体
 * <p>记录用户在每只基金上的持仓状态，采用加权平均成本法计算成本</p>
 * <p>每个用户+基金组合唯一 (user_id, fund_code)</p>
 */
@Data
@TableName("sim_position")
public class SimPositionEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 用户ID */
    private Long userId;

    /** 基金代码 */
    private String fundCode;

    /** 基金名称 */
    private String fundName;

    /** 持有总份额 */
    private BigDecimal totalShares;

    /** 持仓成本净值（加权平均成本法） */
    private BigDecimal avgCostNav;

    /** 最新净值（用于计算市值） */
    private BigDecimal latestNav;

    /** 持仓市值 = 总份额 × 最新净值 */
    private BigDecimal marketValue;

    /** 未实现盈亏 = 市值 - (总份额 × 成本净值) */
    private BigDecimal unrealizedProfit;

    /** 未实现收益率 = 未实现盈亏 / 累计买入金额 × 100 */
    private BigDecimal unrealizedReturnRate;

    /** 已实现盈亏（历史卖出产生的盈亏累计） */
    private BigDecimal realizedProfit;

    /** 累计买入金额 */
    private BigDecimal buyAmount;

    /** 累计卖出金额 */
    private BigDecimal sellAmount;

    /** 首次买入日期 */
    private LocalDate firstBuyDate;

    /** 最近交易日期 */
    private LocalDate lastTradeDate;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
