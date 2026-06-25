package com.fundanalysis.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 模拟交易账户实体
 * <p>每个用户一个模拟账户，初始资金100万</p>
 */
@Data
@TableName("sim_account")
public class SimAccountEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 用户ID */
    private Long userId;

    /** 账户名称，默认"模拟账户" */
    private String accountName;

    /** 初始资金，默认1000000.00 */
    private BigDecimal initialBalance;

    /** 可用现金余额（买入扣除，卖出增加） */
    private BigDecimal cashBalance;

    /** 总资产 = 现金余额 + 持仓市值 */
    private BigDecimal totalAssets;

    /** 总盈亏 = 总资产 - 初始资金 */
    private BigDecimal totalProfit;

    /** 总收益率 = 总盈亏 / 初始资金 */
    private BigDecimal totalReturnRate;

    /** 账户状态: 1=正常, 2=已归档 */
    private Integer status;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
