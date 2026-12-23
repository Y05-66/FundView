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
     * 获取沪深两市主力资金流向汇总
     *
     * <p>以互斥全覆盖的行业板块主力资金字段（净流入/流入/流出，万元）求和得到
     * 全市场主力资金：净流入 = 流入 - 流出，正值表示主力净买入。</p>
     *
     * @return map 包含 totalNetInflowWan / totalInflowWan / totalOutflowWan / snapshotDate
     */
    Map<String, String> fetchMarketFundFlowSummary();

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
     * Fetch intraday trend data for the last N trading days (分时走势，含成交额)
     * <p>用于成交额对比：从东财 trends2 接口取最近 N 个交易日的分时数据，
     * 每个点包含 date（yyyy-MM-dd）、time（HH:mm）、price、volume、amount（累计成交额，元）。</p>
     *
     * @param secid index secid
     * @param days  需要获取的最近交易日数量（如 5）
     * @return list of {date, time, price, avgPrice, volume, amount}
     */
    List<Map<String, String>> fetchMarketIndexTrendDays(String secid, int days);

    /**
     * Fetch daily OHLC kline for a market index containing real turnover amounts (日线成交额)
     * <p>使用同花顺 {@code d.10jqka.com.cn/v6/line/hs_...(代码前缀)/01/last.js} 接口，
     * 返回最近约 140 个交易日的日线数据，每条含真实成交额（元）。
     * 东财/腾讯日K对指数的 amount 恒为 0，此接口用于 5日/60日均额统计。</p>
     *
     * @param secid East Money index secid, e.g. "1.000001" (上证), "0.399001" (深证)
     * @return list of {date (yyyy-MM-dd), close, amount (元)}，按日期升序
     */
    List<Map<String, String>> fetchMarketIndexDailyAmounts(String secid);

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
     * 按基金代码获取单只基金基本信息（用于按需补录）
     * @param fundCode 基金代码
     * @return 基金基本信息，未找到或获取失败时返回 null
     */
    FundInfo fetchFundByCode(String fundCode);

    /**
     * 检查数据源是否可用
     * @return true 表示数据源正常可用
     */
    boolean isAvailable();
}