package com.fundanalysis.application.port;

import com.fundanalysis.domain.model.FundHolding;
import com.fundanalysis.domain.model.FundInfo;
import com.fundanalysis.domain.model.FundNav;
import com.fundanalysis.domain.model.StockPreMarketQuote;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 基金数据源端口接口
 * <p>定义系统与外部数据源（如天天基金、东方财富等）之间的数据获取契约。
 * 遵循六边形架构的出站端口模式，领域层通过此接口获取外部数据，
 * 基础设施层提供具体实现（如 {@code TiantianFundDataSourceAdapter}）。</p>
 *
 * @see com.fundanalysis.infrastructure.dataprovider.TiantianFundDataSourceAdapter
 */
public interface FundDataSourcePort {

    /**
     * 获取数据源名称
     * @return 数据源标识名称
     */
    String sourceName();

    /**
     * 获取数据源优先级
     * @return 优先级数值，数值越小优先级越高
     */
    int priority();

    /**
     * 获取所有基金基本信息
     * @return 基金信息列表
     */
    List<FundInfo> fetchAllFundInfo();

    /**
     * 获取基金历史净值数据
     * @param fundCode 基金代码
     * @param startDate 起始日期
     * @return 历史净值列表
     */
    List<FundNav> fetchNavHistory(String fundCode, LocalDate startDate);

    /**
     * 获取基金持仓数据
     * @param fundCode 基金代码
     * @param reportDate 报告日期
     * @return 持仓列表
     */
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

    /**
     * 获取大盘指数实时行情
     * @return 指数数据列表（上证、深证、创业板等）
     */
    List<Map<String, String>> fetchMarketIndices();

    /**
     * 获取指数K线数据
     * @param secid 指数secid标识
     * @param days K线天数
     * @return K线数据列表
     */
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

    /**
     * 获取股票盘前/集合竞价报价
     * <p>在美股盘前时段获取盘前交易价格，在A股集合竞价时段获取竞价价格。
     * 支持多数据源自动降级：新浪财经 → 腾讯 → 东方财富。</p>
     *
     * @param stockCodes 股票代码列表
     * @return Map<stockCode, StockPreMarketQuote> 盘前报价数据
     */
    Map<String, StockPreMarketQuote> fetchPreMarketStockQuotes(List<String> stockCodes);

    /**
     * 检查数据源是否可用
     * @return true 表示数据源正常可用
     */
    boolean isAvailable();
}
