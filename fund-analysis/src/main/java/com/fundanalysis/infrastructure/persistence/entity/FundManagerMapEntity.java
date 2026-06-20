package com.fundanalysis.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 基金-经理映射持久化实体类，对应数据库表 fund_manager_map。
 * <p>
 * 记录基金经理与基金之间的任职关系，支持历史任职记录追踪。
 * </p>
 */
@Data
@TableName("fund_manager_map")
public class FundManagerMapEntity {

    /** 主键ID，数据库自增生成 */
    @TableId(type = IdType.AUTO)
    private Long id;

    /** 基金代码 */
    private String fundCode;

    /** 经理ID */
    private String managerId;

    /** 任职开始日期 */
    private LocalDate startDate;

    /** 任职结束日期 */
    private LocalDate endDate;

    /** 是否现任: 0-否 1-是 */
    private Integer isCurrent;

    /** 记录创建时间，由 MyBatis-Plus 在插入时自动填充 */
    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
