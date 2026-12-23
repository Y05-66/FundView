package com.fundanalysis.infrastructure.dataprovider;

import com.fundanalysis.common.util.TradingDayUtil;
import com.fundanalysis.domain.model.StockPreMarketQuote;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.util.concurrent.*;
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
    private final ObjectMapper objectMapper;

    private static final HttpClient HTTP_CLIENT = createHttpClient();

    /** 新浪美股API响应解析正则 */
    private static final Pattern SINA_US_PATTERN = Pattern.compile("var hq_str_gb_(\\w+)=\"([^\"]*)\"");

    /** 新浪A股API响应解析正则 */
    private static final Pattern SINA_A_SHARE_PATTERN = Pattern.compile("var hq_str_(sh|sz)(\\d{6})=\"([^\"]*)\"");

    /** 新浪外盘期货API响应解析正则（示例: var hq_str_hf_ES="...";） */
    private static final Pattern SINA_FUTURES_PATTERN = Pattern.compile("var hq_str_(hf_\\w+)=\"([^\"]*)\"");

    /**
     * 新浪排行分页并行拉取线程池。
     * <p>新浪排行接口按成交量排序、每页仅 20 只，凑够候选股票需要翻多页；
     * 串行逐页请求会累积网络延迟（实测 6 页约 4.4s），并行拉取后整体耗时降至约 1s。</p>
     */
    private static final ExecutorService SINA_RANK_POOL = Executors.newFixedThreadPool(8, r -> {
        Thread t = new Thread(r, "sina-rank-fetch");
        t.setDaemon(true);
        return t;
    });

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
     * 自动发现美股热门股票。
     *
     * <p>自动发现采用双数据源容错策略：</p>
     * <ol>
     *   <li><b>东财行情中心排行</b>（首选）：按当日成交额降序拉取全市场美股。该接口在当前部分
     *       网络环境下会被 WAF 拦截，届时自动降级到新浪排行。</li>
     *   <li><b>新浪美股按成交量排行</b>（兜底）：调用新浪美股 US_CategoryService.getList 接口，
     *       按成交量降序(sort=volume)分页拉取全市场美股，当前网络环境稳定可用。</li>
     * </ol>
     *
     * <p>两种来源都会自动过滤权证（代码以 W 结尾）、微小盘壳股（总市值过小）、ETF 等噪音标的，
     * 返回真正有交易热度的股票代码列表。由此个股榜单由系统自动发现，无需维护写死的股票池。</p>
     *
     * @param limit     需要返回的股票数量
     * @param minMc     最低总市值（单位：美元），用于过滤微小盘，可为 0 表示不过滤
     * @return 热门股票代码列表，接口全部异常时返回空列表
     */
    public List<String> fetchUSHotStocks(int limit, double minMc) {
        if (limit <= 0) return new ArrayList<>();

        // 首选东财成交额排行，失败时快速降级到新浪成交量排行
        try {
            List<String> result = fetchUSHotStocksFromEastMoney(limit, minMc);
            if (!result.isEmpty()) {
                log.info("Auto-discovered " + result.size() + " hot US stocks via EastMoney ranking");
                return result;
            }
        } catch (Exception e) {
            log.warning("EastMoney hot ranking unavailable, switch to Sina ranking: " + e.getMessage());
        }

        List<String> sina = fetchUSHotStocksFromSina(limit, minMc);
        if (!sina.isEmpty()) {
            log.info("Auto-discovered " + sina.size() + " hot US stocks via Sina ranking");
        }
        return sina;
    }

    /**
     * 东财自动发现：按当日成交额(fid=f6)降序分页拉取美股排行。
     * 该接口在部分网络环境下会被 WAF 拦截并抛出 IO 异常，由调用方降级到新浪。返回失败时仅告警，不阻塞调用方。
     *
     * @param limit     需要返回的股票数量
     * @param minMc     最低总市值（单位：美元），用于过滤微小盘，可为 0 表示不过滤
     * @return 热门股票代码列表
     */
    private List<String> fetchUSHotStocksFromEastMoney(int limit, double minMc) {
        List<String> result = new ArrayList<>();
        // 分页拉取，每页最多 200 只
        int pageSize = Math.min(Math.max(limit, 50), 200);
        for (int i = 1; i <= 5 && result.size() < limit; i++) {
            String url = "https://push2.eastmoney.com/api/qt/clist/get?"
                    + "pn=" + i + "&pz=" + pageSize
                    + "&po=1&np=1&fltt=2&invt=2&fid=f6"
                    + "&fs=m:105,m:106,m:107"
                    + "&fields=f2,f3,f4,f12,f14,f6,f20";
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                    .header("Referer", "https://quote.eastmoney.com/")
                    // 东财接口在当前网络多被 WAF 拦截，超时缩至 3 秒快速失败、快速降级新浪兜底，避免拖慢榜单响应
                    .timeout(Duration.ofSeconds(3))
                    .GET()
                    .build();
            HttpResponse<String> response;
            try {
                response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            } catch (Exception e) {
                // 连接被 WAF 重置/中断时快速结束东财路径，不必再试后续分页
                log.warning("EastMoney ranking request failed at page " + i + ": " + e.getMessage());
                break;
            }
            String body = response.body();
            if (body == null || body.isBlank()) break;

            JsonNode root;
            try {
                root = objectMapper.readTree(body);
            } catch (Exception e) {
                log.warning("EastMoney ranking response not JSON at page " + i + ": " + e.getMessage());
                break;
            }
            JsonNode dataNode = root.path("data").path("diff");
            if (!dataNode.isArray() || dataNode.isEmpty()) break;

            for (JsonNode item : dataNode) {
                String code = item.path("f12").asText("").trim();
                String name = item.path("f14").asText("").trim();
                String marketCap = item.path("f20").asText("").trim();
                // 过滤: 空代码、非标准美股代码、权证(W结尾)、ETF/指数基金(名称含 ETF 类关键词)、微小盘
                if (!code.matches("^[A-Z]{1,5}$")) continue;
                if (code.endsWith("W")) continue;
                if (name.contains("ETF") || name.contains("ETN") || name.contains("Trust")
                        || name.contains("Leveraged") || name.contains("Inverse")
                        || name.contains("Direxion") || name.contains("ProShares") || name.contains("QQQ")) continue;
                if (minMc > 0 && !marketCap.isEmpty() && !"-".equals(marketCap)) {
                    try {
                        if (Double.parseDouble(marketCap) < minMc) continue;
                    } catch (NumberFormatException ignore) { }
                }
                if (!result.contains(code)) result.add(code);
                if (result.size() >= limit) break;
            }
        }
        return result;
    }

    /**
     * 新浪自动发现：按成交量(sort=volume)降序分页拉取美股排行。
     *
     * <p>接口返回 JSONP 文本：<code>var d=({"count":"18576","data":[...]});</code>，
     * 前置可能带注释头，解析时先抽取最外层括号内的 JSON。该接口在当前网络环境稳定可用，
     * 是东财排行被 WAF 拦截时的兜底数据源。</p>
     *
     * @param limit     需要返回的股票数量
     * @param minMc     最低总市值（单位：美元），用于过滤微小盘，可为 0 表示不过滤
     * @return 热门股票代码列表，接口异常时返回空列表
     */
    private List<String> fetchUSHotStocksFromSina(int limit, double minMc) {
        // 新浪接口支持 num 参数放大单页条数（实测 num=60 稳定返回 60 条，默认 20 条），
        // 相比默认每页 20 条的翻页方式，只需 3 页即可覆盖原 6 页的候选量，进一步压缩翻页网络开销
        int pageSize = Math.max(limit, 60);
        // 兜底页数：即使接口忽略 num 回退到每页 20 条，3 页仍有 60 只原始候选，再配合过滤后不足时逐页深挖
        int maxPages = Math.min(Math.max(limit / pageSize + 2, 3), 30);

        // 并行拉取各页并各自解析，按页序收集结果；串行逐页会累积网络延迟（实测约占总耗时 80%），并行后显著提速
        List<CompletableFuture<List<String>>> futures = new ArrayList<>();
        for (int page = 1; page <= maxPages; page++) {
            final int p = page;
            futures.add(CompletableFuture.supplyAsync(() -> fetchRankingPage(p, limit, minMc, pageSize), SINA_RANK_POOL));
        }

        List<String> result = new ArrayList<>();
        for (CompletableFuture<List<String>> future : futures) {
            if (result.size() >= limit) break;
            try {
                List<String> pageCodes = future.get(6, TimeUnit.SECONDS);
                if (pageCodes == null || pageCodes.isEmpty()) continue;
                for (String code : pageCodes) {
                    if (!result.contains(code)) result.add(code);
                    if (result.size() >= limit) break;
                }
            } catch (Exception e) {
                log.warning("Sina ranking page fetch failed: " + e.getMessage());
            }
        }
        return result;
    }

    /**
     * 拉取新浪排行单页并过滤解析出有效股票代码。
     *
     * @param page 页码（从 1 开始）
     * @param limit 需要的股票总数上限
     * @param minMc 最低总市值过滤值
     * @param pageSize 单页请求条数（新浪接口 num 参数，实测 60 有效）
     * @return 该页过滤后的股票代码列表；接口或解析异常时返回空列表
     */
    private List<String> fetchRankingPage(int page, int limit, double minMc, int pageSize) {
        String url = "https://stock.finance.sina.com.cn/usstock/api/jsonp.php/var%20d=/US_CategoryService.getList?"
                + "category=us&sort=volume&page=" + page + "&num=" + pageSize;
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                .header("Referer", "https://finance.sina.com.cn/")
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build();
        HttpResponse<String> response;
        try {
            response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (Exception e) {
            log.warning("Sina ranking request failed at page " + page + ": " + e.getMessage());
            return new ArrayList<>();
        }
        String body = response.body();
        if (body == null || body.isBlank()) return new ArrayList<>();

        // JSONP: 最外层括号内即 JSON 对象
        int open = body.indexOf('(');
        int close = body.lastIndexOf(')');
        if (open < 0 || close <= open) {
            log.warning("Sina ranking response not JSONP at page " + page);
            return new ArrayList<>();
        }
        JsonNode root;
        try {
            root = objectMapper.readTree(body.substring(open + 1, close));
        } catch (Exception e) {
            log.warning("Sina ranking response not JSON at page " + page + ": " + e.getMessage());
            return new ArrayList<>();
        }
        JsonNode dataNode = root.path("data");
        if (!dataNode.isArray() || dataNode.isEmpty()) return new ArrayList<>();

        // 过滤逻辑与串行版本保持一致
        List<String> pageCodes = new ArrayList<>();
        for (JsonNode item : dataNode) {
            String code = item.path("symbol").asText("").trim();
            String name = item.path("name").asText("").trim();
            String market = item.path("market").asText("").trim();
            String marketCap = item.path("mktcap").asText("").trim();
            // 过滤: 非标准美股代码、权证(W结尾)、ETF/指数基金、非纽交所/纳斯达克标的、微小盘
            if (!code.matches("^[A-Z]{1,5}$")) continue;
            if (code.endsWith("W")) continue;
            if (name.contains("ETF") || name.contains("ETN") || name.contains("Trust")
                    || name.contains("Leveraged") || name.contains("Inverse")
                    || name.contains("Direxion") || name.contains("ProShares") || name.contains("QQQ")) continue;
            if (!market.isEmpty() && !"NASDAQ".equalsIgnoreCase(market) && !"NYSE".equalsIgnoreCase(market)) continue;
            if (minMc > 0 && !marketCap.isEmpty()) {
                try {
                    if (Double.parseDouble(marketCap) < minMc) continue;
                } catch (NumberFormatException ignore) { }
            }
            pageCodes.add(code);
            if (pageCodes.size() >= limit) break;
        }
        return pageCodes;
    }

    /**
     * 获取美股盘前/盘后/夜盘报价
     *
     * <p>新浪美股API格式: http://hq.sinajs.cn/list=gb_aapl,gb_tsm</p>
     * <p>响应格式: var hq_str_gb_aapl="名称,当前价,涨跌额,昨收,开盘价,最高,最低,成交量,成交额,...";</p>
     * <p>根据当前美股交易时段自动返回盘前、盘中、盘后或夜盘价格：</p>
     * <ul>
     *   <li>夜盘 (21:00-次日4:00 ET): 返回夜盘交易价格</li>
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
            case NIGHT -> sessionType = "NIGHT";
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
            // 字段21=盘前/盘后/暗盘实时价, 字段22=盘前涨跌幅(%), 字段23=盘前涨跌额,
            // 字段24=盘前时间, 字段25=盘中时间, 字段26=昨收
            //
            // 重要：新浪API的行为随美股交易时段变化：
            // - 盘前/盘后：字段1=昨收，字段21=盘前实时价
            // - 盘中：字段1=实时价，字段21可能为0或空
            // - 休市（非交易日）：字段1=收盘价，字段21=暗盘实时价（暗盘交易）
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
                    // 1. 盘前/盘后/夜盘时段 且 字段21有值 → 使用盘前/盘后/夜盘实时价
                    // 2. 休市（非交易日）时段 且 字段21有值 → 使用暗盘实时价（美股暗盘交易）
                    // 3. 盘中时段 → 使用字段1（实时价）+ 字段26（昨收）
                    // 4. 无暗盘价 → 使用字段1（收盘价）+ 字段26（昨收）
                    boolean useOverlayQuote = preMarketPrice != null
                            && preMarketPrice.compareTo(BigDecimal.ZERO) != 0
                            && ("PRE_MARKET".equals(sessionType)
                                || "AFTER_HOURS".equals(sessionType)
                                || "NIGHT".equals(sessionType)
                                || "CLOSED".equals(sessionType));

                    // 休市时段使用暗盘价时，对外呈现时段标记为 DARK（暗盘）
                    String resolvedSessionType = sessionType;
                    if (useOverlayQuote && "CLOSED".equals(sessionType)) {
                        resolvedSessionType = "DARK";
                    }

                    if (useOverlayQuote) {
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

                    // 根据当前时段设置 sessionType（休市暗盘时为 DARK）
                    StockPreMarketQuote quote = new StockPreMarketQuote(
                            code, name, currentPrice, previousClose, changeAmt, changePct,
                            resolvedSessionType, "sina"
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
     * 获取美股三大指数期货行情（标普500 / 纳斯达克100 / 道琼斯）。
     *
     * <p>新浪外盘期货API格式: <a href="https://hq.sinajs.cn/list=hf_ES,hf_NQ,hf_YM">...</a></p>
     * <p>响应格式: var hq_str_hf_ES="最新价,,买一价,卖一价,最高价,最低价,时间,昨收价,今开价,...,日期,名称,0";</p>
     * <p>实测字段对照（与富途/财联社交叉验证一致）：</p>
     * <ul>
     *   <li>字段0 = 最新价</li>
     *   <li>字段4 = 最高价</li>
     *   <li>字段5 = 最低价</li>
     *   <li>字段6 = 时间（如 15:36:48，北京时间）</li>
     *   <li>字段7 = 昨收价</li>
     *   <li>字段8 = 今开价</li>
     * </ul>
     * <p>中文名称字段为 GBK 编码返回，为避免编码转换问题，展示名称由调用方从外部配置预定义，本方法不解析名称。</p>
     *
     * @param futuresCodes 新浪外盘期货代码列表（如 hf_ES,hf_NQ,hf_YM）
     * @return 期货行情列表（含最新价/涨跌/涨跌幅/最高/最低/今开/时间），仅返回有有效价格的期货
     */
    public List<Map<String, Object>> fetchUSFutures(List<String> futuresCodes) {
        List<Map<String, Object>> result = new ArrayList<>();
        if (futuresCodes == null || futuresCodes.isEmpty()) return result;

        try {
            String url = "https://hq.sinajs.cn/list=" + String.join(",", futuresCodes);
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

            Matcher matcher = SINA_FUTURES_PATTERN.matcher(body);
            while (matcher.find()) {
                String code = matcher.group(1).toUpperCase();
                String data = matcher.group(2);
                if (data.isEmpty()) continue;

                String[] fields = data.split(",");
                if (fields.length < 9) continue;

                try {
                    BigDecimal latest = parseBigDecimal(fields[0]);  // 最新价
                    BigDecimal prevClose = parseBigDecimal(fields[7]); // 昨收价
                    if (latest == null || prevClose == null || prevClose.compareTo(BigDecimal.ZERO) == 0) continue;

                    BigDecimal changeAmt = latest.subtract(prevClose);
                    BigDecimal changePct = changeAmt.multiply(BigDecimal.valueOf(100))
                            .divide(prevClose, 2, java.math.RoundingMode.HALF_UP);

                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("code", code);
                    item.put("price", latest.toPlainString());
                    item.put("changePct", changePct.toPlainString());
                    item.put("changeAmt", changeAmt.toPlainString());
                    item.put("high", fields[4]);
                    item.put("low", fields[5]);
                    item.put("open", fields[8]);
                    item.put("time", fields[6]);
                    result.add(item);
                } catch (Exception e) {
                    log.warning("Failed to parse Sina futures quote for " + code + ": " + e.getMessage());
                }
            }

            log.info("Fetched " + result.size() + " US index futures from Sina");
        } catch (Exception e) {
            log.warning("Sina futures quotes failed: " + e.getMessage());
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