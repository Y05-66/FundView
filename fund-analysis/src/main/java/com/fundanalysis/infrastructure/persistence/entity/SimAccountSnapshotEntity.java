package com.fundanalysis.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 模拟账户每日快照实体
 * <p>每个交易日收盘后自动记录，用于绘制收益曲线和计算绩效指标</p>
 * <p>每个用户+日期唯一 (user_id, snapshot_date)</p>
 */
@Data
@TableName("sim_account_snapshot")
public class SimAccountSnapshotEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 用户ID */
    private Long userId;

    /** 快照日期 */
    private LocalDate snapshotDate;

    /** 总资产 */
    private BigDecimal totalAssets;

    /** 现金余额 */
    private BigDecimal cashBalance;

    /** 持仓市值 */
    private BigDecimal positionValue;

    /** 当日盈亏 = 今日总资产 - 昨日总资产 */
    private BigDecimal dailyProfit;

    /** 当日收益率 = 当日盈亏 / 昨日总资产 */
    private BigDecimal dailyReturnRate;

    /** 累计收益率 = (总资产 - 初始资金) / 初始资金 */
    private BigDecimal cumulativeReturnRate;

    /** 基准收益率（沪深300同期收益，用于对比） */
    private BigDecimal benchmarkReturnRate;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
