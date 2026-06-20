package com.fundanalysis.application.port;

import com.fundanalysis.domain.model.FundHolding;
import com.fundanalysis.domain.model.FundInfo;
import com.fundanalysis.domain.model.FundNav;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public interface FundDataSourcePort {

    String sourceName();

    int priority();

    List<FundInfo> fetchAllFundInfo();

    List<FundNav> fetchNavHistory(String fundCode, LocalDate startDate);

    List<FundHolding> fetchHoldings(String fundCode, String reportDate);

    /**
     * Fetch real-time estimated NAV for a fund
     * @return Map with keys: fundCode, name, nav, estimateNav, estimateReturn, estimateTime
     */
    Map<String, String> fetchRealTimeEstimate(String fundCode);

    /**
     * Fetch fund detail info (setup date, manage company, fee rates, etc.)
     * @return Map with keys: setupDate, manageCompany, custodian, manageFeeRate, custodianFeeRate, totalShares
     */
    Map<String, String> fetchFundDetail(String fundCode);

    /**
     * Fetch real-time stock quotes
     * @param stockCodes list of stock codes (e.g. "600519", "000001")
     * @return Map of stockCode -> quote data (price, changePct, changeAmt, name)
     */
    Map<String, Map<String, String>> fetchStockQuotes(List<String> stockCodes);

    /**
     * Fetch sector/板块 performance data
     * @param type "concept" for concept sectors, "industry" for industry sectors
     * @return list of sector data with name, price, changePct, changeAmt, code
     */
    List<Map<String, String>> fetchSectorPerformance(String type);

    List<Map<String, String>> fetchMarketIndices();

    List<Map<String, String>> fetchMarketIndexKline(String secid, int days);

    /**
     * Fetch intraday 1-minute kline for today
     * @return list of {date, open, close, high, low, volume, amount}
     */
    List<Map<String, String>> fetchMarketIndexMinuteKline(String secid);

    /**
     * Fetch intraday 1-minute kline for a specific date
     * @param secid index secid
     * @param date date in yyyyMMdd format
     * @return list of {date, open, close, high, low, volume, amount}
     */
    List<Map<String, String>> fetchMarketIndexMinuteKline(String secid, String date);

    /**
     * Fetch intraday trend data (分时走势) for today
     * @return list of {time, price, avgPrice}
     */
    List<Map<String, String>> fetchMarketIndexTrend(String secid);

    /**
     * Fetch commodity futures prices (gold, silver, oil, etc.)
     * @return list of commodity data with secid, name, price, changePct, changeAmt, category
     */
    List<Map<String, String>> fetchCommodities();

    /**
     * Fetch hot/popular funds from East Money
     * @param limit number of funds to return
     * @return list of fund data with fundCode, fundName, fundType, dailyReturn
     */
    List<Map<String, String>> fetchHotFunds(int limit);

    boolean isAvailable();
}
