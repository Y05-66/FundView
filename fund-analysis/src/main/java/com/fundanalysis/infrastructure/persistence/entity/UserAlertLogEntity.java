package com.fundanalysis.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 用户提醒触发日志持久化实体，对应数据库表 user_alert_log。
 * <p>
 * 记录每次提醒触发的详细信息，包括触发时的数值和通知消息。
 * 用户可通过此日志查看历史提醒记录。
 * </p>
 */
@Data
@TableName("user_alert_log")
public class UserAlertLogEntity {

    /** 主键ID，数据库自增生成 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 关联的提醒规则ID，对应 user_alert 表的 id */
    private Long alertId;

    /** 用户ID，关联 sys_user 表 */
    private Long userId;

    /** 基金代码，关联 fund_info 表 */
    private String fundCode;

    /** 触发时的实际数值（净值或涨跌幅） */
    private BigDecimal triggerValue;

    /** 提醒消息内容 */
    private String message;

    /** 是否已读：1=已读，0=未读 */
    private Integer isRead;

    /** 记录创建时间，由 MyBatis-Plus 在插入时自动填充 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
