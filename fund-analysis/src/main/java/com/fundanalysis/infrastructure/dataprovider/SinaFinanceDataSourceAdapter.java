package com.fundanalysis.infrastructure.dataprovider;

import com.fundanalysis.common.util.TradingDayUtil;
import com.fundanalysis.domain.model.StockPreMarketQuote;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.cert.X509Certificate;
import java.time.Duration;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 新浪财经数据源适配器
 * <p>提供美股盘前和A股集合竞价数据。作为盘前报价的主要数据源，
 * 支持美股盘前交易时段（4:00-9:30 AM ET）和A股集合竞价时段（9:15-9:25）。</p>
 *
 * <p>API特点：</p>
 * <ul>
 *   <li>免费、无需API Key</li>
 *   <li>美股盘前数据准确</li>
 *   <li>A股集合竞价时段返回竞价价格</li>
 *   <li>响应速度快</li>
 * </ul>
 */
@Component
@RequiredArgsConstructor
public class SinaFinanceDataSourceAdapter {

    private static final java.util.logging.Logger log = java.util.logging.Logger.getLogger(SinaFinanceDataSourceAdapter.class.getName());

    private final TradingDayUtil tradingDayUtil;

    private static final HttpClient HTTP_CLIENT = createHttpClient();

    /** 新浪美股API响应解析正则 */
    private static final Pattern SINA_US_PATTERN = Pattern.compile("var hq_str_gb_(\\w+)=\"([^\"]*)\"");

    /** 新浪A股API响应解析正则 */
    private static final Pattern SINA_A_SHARE_PATTERN = Pattern.compile("var hq_str_(sh|sz)(\\d{6})=\"([^\"]*)\"");

    private static HttpClient createHttpClient() {
        try {
            SSLContext sslContext = SSLContext.getInstance("TLS");
            sslContext.init(null, new TrustManager[]{
                    new X509TrustManager() {
                        public void checkClientTrusted(X509Certificate[] chain, String authType) {}
                        public void checkServerTrusted(X509Certificate[] chain, String authType) {}
                        public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
                    }
            }, new java.security.SecureRandom());
            return HttpClient.newBuilder()
                    .sslContext(sslContext)
                    .connectTimeout(Duration.ofSeconds(5))
                    .build();
        } catch (Exception e) {
            log.warning("Failed to create SSL HttpClient, using default: " + e.getMessage());
            return HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(5))
                    .build();
        }
    }

    /**
     * 批量获取股票盘前/集合竞价报价
     *
     * @param stockCodes 股票代码列表
     * @return Map<stockCode, StockPreMarketQuote>
     */
    public Map<String, StockPreMarketQuote> fetchPreMarketQuotes(List<String> stockCodes) {
        Map<String, StockPreMarketQuote> result = new HashMap<>();
        if (stockCodes == null || stockCodes.isEmpty()) return result;

        // 按市场分离
        List<String> aShareCodes = new ArrayList<>();
        List<String> usShareCodes = new ArrayList<>();

        for (String code : stockCodes) {
            if (code.matches("^[A-Z]{1,5}$")) {
                usShareCodes.add(code);
            } else if (code.matches("^\\d{6}$")) {
                aShareCodes.add(code);
            }
        }

        // 分别获取
        if (!usShareCodes.isEmpty()) {
            result.putAll(fetchUSPreMarketQuotes(usShareCodes));
        }
        if (!aShareCodes.isEmpty()) {
            result.putAll(fetchAShareAuctionQuotes(aShareCodes));
        }

        return result;
    }

    /**
     * 获取美股盘前/盘后报价
     *
     * <p>新浪美股API格式: http://hq.sinajs.cn/list=gb_aapl,gb_tsm</p>
     * <p>响应格式: var hq_str_gb_aapl="名称,当前价,涨跌额,昨收,开盘价,最高,最低,成交量,成交额,...";</p>
     * <p>根据当前美股交易时段自动返回盘前、盘中或盘后价格：</p>
     * <ul>
     *   <li>盘前 (4:00-9:30 ET): 返回盘前交易价格</li>
     *   <li>盘中 (9:30-16:00 ET): 返回盘中实时价格</li>
     *   <li>盘后 (16:00-20:00 ET): 返回盘后交易价格</li>
     * </ul>
     *
     * @param stockCodes 美股代码列表（如 AAPL, TSM）
     * @return 美股报价数据，sessionType 根据当前时段自动设置
     */
    private Map<String, StockPreMarketQuote> fetchUSPreMarketQuotes(List<String> stockCodes) {
        Map<String, StockPreMarketQuote> result = new HashMap<>();
        if (stockCodes == null || stockCodes.isEmpty()) return result;

        // 检测当前美股交易时段
        TradingDayUtil.UsSession usSession = tradingDayUtil.getUsSession();
        String sessionType;
        switch (usSession) {
            case PRE_MARKET -> sessionType = "PRE_MARKET";
            case REGULAR -> sessionType = "REGULAR";
            case AFTER_HOURS -> sessionType = "AFTER_HOURS";
            default -> sessionType = "CLOSED";
        }

        try {
            // 构建请求代码: AAPL -> gb_aapl
            StringBuilder codes = new StringBuilder();
            for (int i = 0; i < stockCodes.size(); i++) {
                if (i > 0) codes.append(",");
                codes.append("gb_").append(stockCodes.get(i).toLowerCase());
            }

            String url = "https://hq.sinajs.cn/list=" + codes;
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                    .header("Referer", "https://finance.sina.com.cn/")
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            String body = response.body();
            if (body == null || body.isBlank()) return result;

            // 解析响应
            // 新浪美股API格式 (共36个字段):
            // 字段0=名称, 字段1=昨收/当前价, 字段2=涨跌幅(%), 字段3=时间戳, 字段4=涨跌额,
            // 字段5=今开, 字段6=最高, 字段7=最低, ...
            // 字段21=盘前/盘后实时价, 字段22=盘前涨跌幅(%), 字段23=盘前涨跌额,
            // 字段24=盘前时间, 字段25=盘中时间, 字段26=昨收
            //
            // 重要：新浪API的行为随美股交易时段变化：
            // - 盘前/盘后：字段1=昨收，字段21=盘前实时价
            // - 盘中：字段1=实时价，字段21可能为0或空
            // - 休市：字段1=收盘价
            Matcher matcher = SINA_US_PATTERN.matcher(body);
            while (matcher.find()) {
                String code = matcher.group(1).toUpperCase();
                String data = matcher.group(2);
                if (data.isEmpty()) continue;

                String[] fields = data.split(",");
                if (fields.length < 27) continue;

                try {
                    String name = fields[0];
                    BigDecimal yesterdayClose = parseBigDecimal(fields[26]);  // 昨收（字段26）
                    BigDecimal realtimePrice = parseBigDecimal(fields[1]);    // 当前价/昨收
                    BigDecimal preMarketPrice = parseBigDecimal(fields[21]);  // 盘前/盘后实时价

                    BigDecimal currentPrice;
                    BigDecimal changeAmt;
                    BigDecimal changePct;
                    BigDecimal previousClose;

                    // 判断使用哪组数据：
                    // 1. 盘前/盘后时段 且 字段21有值 → 使用盘前/盘后数据
                    // 2. 盘中时段 → 使用字段1（实时价）+ 字段26（昨收）
                    // 3. 休市 → 使用字段1（收盘价）+ 字段26（昨收）
                    boolean usePreMarketData = preMarketPrice != null
                            && preMarketPrice.compareTo(BigDecimal.ZERO) != 0
                            && ("PRE_MARKET".equals(sessionType) || "AFTER_HOURS".equals(sessionType));

                    if (usePreMarketData) {
                        // 盘前/盘后：使用字段21的实时价格
                        currentPrice = preMarketPrice;
                        previousClose = yesterdayClose;
                        changeAmt = parseBigDecimal(fields[23]);
                        changePct = parseBigDecimal(fields[22]);

                        // 自行计算缺失的涨跌额/幅
                        if (changeAmt == null && previousClose != null && previousClose.compareTo(BigDecimal.ZERO) != 0) {
                            changeAmt = currentPrice.subtract(previousClose);
                        }
                        if (changePct == null && changeAmt != null && previousClose != null && previousClose.compareTo(BigDecimal.ZERO) != 0) {
                            changePct = changeAmt.multiply(BigDecimal.valueOf(100))
                                    .divide(previousClose, 2, java.math.RoundingMode.HALF_UP);
                        }
                    } else {
                        // 盘中/休市：使用字段1作为当前价，字段26作为昨收
                        currentPrice = realtimePrice;
                        previousClose = yesterdayClose;
                        changeAmt = parseBigDecimal(fields[4]);
                        changePct = parseBigDecimal(fields[2]);

                        if (currentPrice == null) continue;

                        // 自行计算缺失的涨跌额/幅（基于昨收）
                        if (changeAmt == null && previousClose != null && previousClose.compareTo(BigDecimal.ZERO) != 0) {
                            changeAmt = currentPrice.subtract(previousClose);
                        }
                        if (changePct == null && changeAmt != null && previousClose != null && previousClose.compareTo(BigDecimal.ZERO) != 0) {
                            changePct = changeAmt.multiply(BigDecimal.valueOf(100))
                                    .divide(previousClose, 2, java.math.RoundingMode.HALF_UP);
                        }
                    }

                    if (currentPrice == null || previousClose == null || previousClose.compareTo(BigDecimal.ZERO) == 0) {
                        continue;
                    }

                    // 根据当前时段设置 sessionType
                    StockPreMarketQuote quote = new StockPreMarketQuote(
                            code, name, currentPrice, previousClose, changeAmt, changePct,
                            sessionType, "sina"
                    );
                    result.put(code, quote);
                } catch (Exception e) {
                    log.warning("Failed to parse Sina US quote for " + code + ": " + e.getMessage());
                }
            }

            log.info("Fetched " + result.size() + " US pre-market quotes from Sina");
        } catch (Exception e) {
            log.warning("Sina US pre-market quotes failed: " + e.getMessage());
        }

        return result;
    }

    /**
     * 获取A股集合竞价/盘中报价
     *
     * <p>新浪A股API格式: http://hq.sinajs.cn/list=sh600519,sz000001</p>
     * <p>响应格式: var hq_str_sh600519="名称,今开,昨收,当前价,最高,最低,买一,卖一,成交量,成交额,...";</p>
     * <p>根据当前A股交易时段自动返回集合竞价或盘中价格：</p>
     * <ul>
     *   <li>集合竞价 (9:15-9:25): 返回竞价产生的开盘价</li>
     *   <li>盘中 (9:30-11:30, 13:00-15:00): 返回实时价格</li>
     * </ul>
     *
     * @param stockCodes A股代码列表（如 600519, 000001）
     * @return A股报价数据，sessionType 根据当前时段自动设置
     */
    private Map<String, StockPreMarketQuote> fetchAShareAuctionQuotes(List<String> stockCodes) {
        Map<String, StockPreMarketQuote> result = new HashMap<>();
        if (stockCodes == null || stockCodes.isEmpty()) return result;

        // 检测当前A股交易时段
        TradingDayUtil.AShareSession aSession = tradingDayUtil.getAShareSession();
        String sessionType;
        switch (aSession) {
            case AUCTION -> sessionType = "AUCTION";
            case TRADING -> sessionType = "TRADING";
            default -> sessionType = "CLOSED";
        }

        try {
            // 构建请求代码: 600519 -> sh600519, 000001 -> sz000001
            StringBuilder codes = new StringBuilder();
            for (int i = 0; i < stockCodes.size(); i++) {
                String code = stockCodes.get(i);
                String prefix = code.startsWith("6") ? "sh" : "sz";
                if (i > 0) codes.append(",");
                codes.append(prefix).append(code);
            }

            String url = "https://hq.sinajs.cn/list=" + codes;
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                    .header("Referer", "https://finance.sina.com.cn/")
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            String body = response.body();
            if (body == null || body.isBlank()) return result;

            // 解析响应
            Matcher matcher = SINA_A_SHARE_PATTERN.matcher(body);
            while (matcher.find()) {
                String market = matcher.group(1); // sh or sz
                String code = matcher.group(2);
                String data = matcher.group(3);
                if (data.isEmpty()) continue;

                String[] fields = data.split(",");
                if (fields.length < 4) continue;

                try {
                    String name = fields[0];
                    BigDecimal openPrice = parseBigDecimal(fields[1]);  // 今开
                    BigDecimal previousClose = parseBigDecimal(fields[2]);  // 昨收
                    BigDecimal currentPrice = parseBigDecimal(fields[3]);  // 当前价

                    if (currentPrice == null || previousClose == null || previousClose.compareTo(BigDecimal.ZERO) == 0) {
                        continue;
                    }

                    // 在集合竞价时段，currentPrice 就是竞价产生的开盘价
                    // 如果 currentPrice 为0（集合竞价未开始），使用 openPrice
                    BigDecimal price = currentPrice.compareTo(BigDecimal.ZERO) != 0 ? currentPrice : openPrice;
                    if (price == null || price.compareTo(BigDecimal.ZERO) == 0) {
                        continue;
                    }

                    BigDecimal changeAmt = price.subtract(previousClose);
                    BigDecimal changePct = changeAmt.multiply(BigDecimal.valueOf(100))
                            .divide(previousClose, 2, java.math.RoundingMode.HALF_UP);

                    // 根据当前时段设置 sessionType
                    StockPreMarketQuote quote = new StockPreMarketQuote(
                            code, name, price, previousClose, changeAmt, changePct,
                            sessionType, "sina"
                    );
                    result.put(code, quote);
                } catch (Exception e) {
                    log.warning("Failed to parse Sina A-share quote for " + code + ": " + e.getMessage());
                }
            }

            log.info("Fetched " + result.size() + " A-share quotes from Sina (session=" + sessionType + ")");
        } catch (Exception e) {
            log.warning("Sina A-share auction quotes failed: " + e.getMessage());
        }

        return result;
    }

    /**
     * 安全解析BigDecimal，处理空字符串和非数字情况
     */
    private BigDecimal parseBigDecimal(String value) {
        if (value == null || value.isEmpty() || value.equals("-")) return null;
        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
