package com.fundanalysis.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 基金经理实体
 * <p>对应数据库 fund_manager 表，存储基金经理的基本信息，包括从业年限、学历、
 * 所属公司、管理总规模及个人简介等字段</p>
 */
@Data
@TableName("fund_manager")
public class FundManagerEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String managerId;
    private String managerName;
    private String company;
    private Integer workYears;
    private String education;
    private BigDecimal totalScale;
    private String bio;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;

    @TableField(fill = FieldFill.INSERT_UPDATE)
    private LocalDateTime updatedAt;
}
