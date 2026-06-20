package com.fundanalysis.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 基金持仓实体
 * <p>对应数据库 fund_holding 表，存储基金的股票持仓信息，包括持仓比例、报告日期及股票市场等字段</p>
 */
@Data
@TableName("fund_holding")
public class FundHoldingEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String fundCode;
    private LocalDate reportDate;
    private String stockCode;
    private String stockName;
    private String stockMarket;
    private BigDecimal holdingRatio;
    private Integer reportType;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
