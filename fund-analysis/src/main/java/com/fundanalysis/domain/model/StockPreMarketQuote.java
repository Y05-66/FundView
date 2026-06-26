package com.fundanalysis.domain.model;

import java.math.BigDecimal;

/**
 * 股票盘前/集合竞价报价领域模型
 * <p>表示股票在盘前交易时段（美股）或集合竞价时段（A股）的报价信息，
 * 用于计算基金的盘前估值。</p>
 *
 * @param stockCode     股票代码
 * @param stockName     股票名称
 * @param price         盘前/集合竞价价格
 * @param previousClose 昨收价
 * @param changeAmt     涨跌额
 * @param changePct     涨跌幅（百分比）
 * @param sessionType   会话类型: PRE_MARKET(美股盘前), AUCTION(A股集合竞价), REGULAR(盘中)
 * @param source        数据来源: sina, tencent, eastmoney
 */
public record StockPreMarketQuote(
        String stockCode,
        String stockName,
        BigDecimal price,
        BigDecimal previousClose,
        BigDecimal changeAmt,
        BigDecimal changePct,
        String sessionType,
        String source
) {}
