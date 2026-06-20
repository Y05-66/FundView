package com.fundanalysis.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 用户基金提醒持久化实体，对应数据库表 user_alert。
 * <p>
 * 存储用户设置的基金提醒规则，支持多种提醒类型（如净值阈值、涨跌幅阈值等）。
 * 每条提醒关联一只基金，用户可设置是否激活。
 * </p>
 */
@Data
@TableName("user_alert")
public class UserAlertEntity {

    /** 主键ID，数据库自增生成 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 用户ID，关联 sys_user 表 */
    private Long userId;

    /** 基金代码，关联 fund_info 表 */
    private String fundCode;

    /**
     * 提醒类型
     * - nav_above: 净值高于阈值时触发
     * - nav_below: 净值低于阈值时触发
     * - return_above: 涨幅高于阈值时触发
     * - return_below: 跌幅低于阈值时触发
     */
    private String alertType;

    /** 阈值，根据 alertType 不同含义不同（净值或百分比） */
    private BigDecimal thresholdValue;

    /** 是否激活：1=激活，0=停用 */
    private Integer isActive;

    /** 最近一次触发时间 */
    private LocalDateTime lastTriggeredAt;

    /** 记录创建时间，由 MyBatis-Plus 在插入时自动填充 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    /** 记录最后更新时间，由 MyBatis-Plus 在插入和更新时自动填充 */
    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
