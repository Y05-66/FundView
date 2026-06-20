package com.fundanalysis.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 用户基金组合实体
 */
@Data
@TableName("user_portfolio")
public class UserPortfolioEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    private String portfolioName;

    private String description;

    private String benchmarkCode;

    private BigDecimal totalAmount;

    private BigDecimal currentValue;

    private BigDecimal totalReturn;

    private Integer status;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
