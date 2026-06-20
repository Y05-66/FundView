package com.fundanalysis.domain.model;

import java.math.BigDecimal;

/**
 * 基金经理领域模型
 * <p>表示基金经理的核心信息，包括从业年限、学历、所属公司、管理总规模及个人简介等</p>
 */
public record FundManager(
        Long id,
        String managerId,
        String managerName,
        String company,
        Integer workYears,
        String education,
        BigDecimal totalScale,
        String bio
) {}
