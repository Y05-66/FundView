package com.fundanalysis.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 组合持仓明细实体
 */
@Data
@TableName("user_portfolio_item")
public class UserPortfolioItemEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long portfolioId;

    private String fundCode;

    private String fundName;

    private BigDecimal weight;

    private BigDecimal investedAmount;

    private BigDecimal currentShares;

    private BigDecimal currentValue;

    private BigDecimal returnRate;

    private BigDecimal buyNav;

    private BigDecimal latestNav;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
