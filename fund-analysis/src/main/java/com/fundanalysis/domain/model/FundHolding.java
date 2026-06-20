package com.fundanalysis.domain.model;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 基金持仓领域模型
 * <p>表示基金在特定报告期的股票持仓信息，包括股票代码、名称、所属市场及持仓比例等</p>
 */
public record FundHolding(
        Long id,
        String fundCode,
        LocalDate reportDate,
        String stockCode,
        String stockName,
        String stockMarket,
        BigDecimal holdingRatio,
        Integer reportType
) {}
