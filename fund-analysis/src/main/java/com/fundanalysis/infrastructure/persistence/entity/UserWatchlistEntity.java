package com.fundanalysis.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@TableName("user_watchlist")
public class UserWatchlistEntity {
    @TableId(type = IdType.AUTO)
    private Long id;
    private Long userId;
    private String fundCode;
    private Integer sortOrder;
    private BigDecimal purchaseAmount;
    private BigDecimal purchaseNav;
    private LocalDate purchaseDate;
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    /** 定投开关（0=关闭 1=开启） */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private Integer autoInvestEnabled;
    /** 定投金额（元） */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private BigDecimal autoInvestAmount;
    /** 定投频率（daily=每天, mon/tue/wed/thu/fri=每周几） */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String autoInvestFrequency;
    /** 上次定投执行日期 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private LocalDate autoInvestLastDate;

    /**
     * 买入状态
     * - pending: 待确认（买入后等待确认）
     * - confirmed: 已确认（资金已计入账户资产）
     * - cancelled: 已取消（撤销操作）
     */
    private String purchaseStatus;

    /** 预计确认日期（根据交易规则计算） */
    private LocalDate confirmDate;

    /** 买入时间（用于判断3点前/后） */
    private LocalDateTime purchaseTime;

    /**
     * 操作类型
     * - manual: 手动修改持仓（直接生效）
     * - buy: 买入（需要等待确认）
     * - auto_invest: 定投（需要等待确认）
     */
    private String operationType;
}
