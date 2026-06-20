package com.fundanalysis.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.*;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 健康评分实体
 * <p>对应数据库 health_score 表，存储基金的健康评分数据，包括综合评分、各维度子评分、
 * 评级等级及分析文本等字段</p>
 */
@Data
@TableName("health_score")
public class HealthScoreEntity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String fundCode;
    private LocalDate scoreDate;
    private BigDecimal totalScore;
    private BigDecimal returnScore;
    private BigDecimal riskScore;
    private BigDecimal managerScore;
    private BigDecimal holdingScore;
    private BigDecimal scaleScore;
    private BigDecimal feeScore;
    private String grade;
    private String analysisText;

    @TableField(fill = FieldFill.INSERT)
    private LocalDateTime createdAt;
}
