package com.fundanalysis.infrastructure.dataprovider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fundanalysis.application.port.FundDataSourcePort;
import com.fundanalysis.common.util.TradingDayUtil;
import com.fundanalysis.domain.model.FundHolding;
import com.fundanalysis.domain.model.FundInfo;
import com.fundanalysis.domain.model.FundNav;
import com.fundanalysis.domain.model.StockPreMarketQuote;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.net.ssl.SSLContext;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 天天基金数据源适配器。
 * <p>
 * 本类是 {@link FundDataSourcePort} 出站端口的基础设施层实现，负责从东方财富（East Money）
 * 的天天基金网抓取基金相关数据。这是系统唯一的外部数据源适配器。
 * </p>
 * <p>
 * 数据获取范围：
 * <ul>
 *   <li>基金基本信息列表（代码、名称、类型等）</li>
 *   <li>基金历史净值数据（单位净值、累计净值、日涨跌幅）</li>
 *   <li>基金最新净值（用于判断实际净值是否已公布）</li>
 *   <li>基金持仓数据（股票代码、名称、持仓比例）</li>
 *   <li>大盘指数行情</li>
 *   <li>板块涨跌排行</li>
 *   <li>热门基金</li>
 *   <li>个股实时行情</li>
 *   <li>K线数据</li>
 * </ul>
 * </p>
 * <p>
 * 缓存策略：采用基于 ConcurrentHashMap 的内存缓存，不同数据类型设置不同的 TTL（过期时间），
 * 通过 volatile 关键字保证多线程可见性。缓存由定时任务和首次请求时懒加载触发刷新。
 * </p>
 * <p>
 * 技术要点：
 * <ul>
 *   <li>使用 Java 21 HttpClient 发送 HTTP 请求</li>
 *   <li>处理东方财富的 JSONP 响应格式（jQuery 回调包装）</li>
 *   <li>使用正则表达式解析基金列表的 JavaScript 变量格式</li>
 *   <li>使用正则表达式解析持仓数据的 HTML 表格格式</li>
 *   <li>请求间添加延迟以避免被限流</li>
 * </ul>
 * </p>
 *
 * @see FundDataSourcePort
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TiantianFundDataSourceAdapter implements FundDataSourcePort {

    /** Jackson JSON 序列化/反序列化器 */
    private final ObjectMapper objectMapper;

    /** 新浪财经盘前数据适配器 */
    private final SinaFinanceDataSourceAdapter sinaFinanceAdapter;

    /** 交易日工具类 */
    private final TradingDayUtil tradingDayUtil;

    /**
     * 全局共享的 Java 21 HttpClient 实例。
     * 连接超时设为30秒，使用宽松的 SSL 配置以兼容部分服务器的 TLS 问题。
     */
    private static final HttpClient HTTP_CLIENT = createHttpClient();

    /**
     * 创建 HttpClient 实例，配置宽松的 SSL 上下文。
     * <p>
     * <b>安全说明（Security Note）：</b>此方法禁用了 SSL 证书验证（TrustAllCertificates）。
     * 这是一个<b>有意为之</b>的设计决策，原因是：
     * <ul>
     *   <li>东方财富（East Money）部分 API 服务器在 Windows 环境下存在 TLS 握手兼容性问题</li>
     *   <li>东方财富的某些 CDN 节点使用自签名或过期证书</li>
     *   <li>如果不跳过验证，大量 HTTPS 请求会因证书校验失败而中断</li>
     * </ul>
     * 此 HttpClient 仅用于调用东方财富公开 API（基金净值、行情等非敏感数据），
     * 不涉及用户密码、支付信息等敏感数据的传输。
     * </p>
     *
     * @return 配置好的 HttpClient 实例
     */
    private static HttpClient createHttpClient() {
        try {
            // 宽松 SSL 上下文：解决东方财富 API 在 Windows 下的 TLS 握手兼容性问题。
            // 注意：这会禁用证书验证，仅限用于东方财富等公开数据 API，不要用于敏感数据传输。
            SSLContext sslContext = SSLContext.getInstance("TLS");
            sslContext.init(null, new javax.net.ssl.TrustManager[]{
                new javax.net.ssl.X509TrustManager() {
                    public java.security.cert.X509Certificate[] getAcceptedIssuers() { return null; }
                    public void checkClientTrusted(java.security.cert.X509Certificate[] certs, String authType) {}
                    public void checkServerTrusted(java.security.cert.X509Certificate[] certs, String authType) {}
                }
            }, new java.security.SecureRandom());
            log.warn("SSL 证书验证已禁用（TrustAllCertificates）。" +
                    "此配置仅用于兼容东方财富 API 的 TLS 握手问题，仅传输公开数据。" +
                    "生产环境如需与敏感数据服务通信，请使用默认 SSLContext。");
            return HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(30))
                    .sslContext(sslContext)
                    .build();
        } catch (Exception e) {
            log.warn("Failed to create custom SSL context, using default: {}", e.getMessage());
            return HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(30))
                    .build();
        }
    }

    /** 大盘指数数据缓存，包含上证、深证、创业板等主要指数的实时行情 */
    private volatile List<Map<String, String>> marketIndexCache;
    /** 大盘指数缓存最近一次更新的时间戳（毫秒） */
    private volatile long marketIndexCacheTime = 0;
    /** 大盘指数缓存过期时间：30秒（前端10秒轮询，大部分请求命中缓存） */
    private static final long MARKET_CACHE_TTL_MS = 30_000;

    /** 共享的 OkHttp 客户端，避免每次请求重新创建 */
    private volatile okhttp3.OkHttpClient okHttpClient;

    private okhttp3.OkHttpClient getOrCreateOkHttpClient() {
        if (okHttpClient == null) {
            synchronized (this) {
                if (okHttpClient == null) {
                    okHttpClient = new okhttp3.OkHttpClient.Builder()
                            .connectTimeout(3, java.util.concurrent.TimeUnit.SECONDS)
                            .readTimeout(3, java.util.concurrent.TimeUnit.SECONDS)
                            .retryOnConnectionFailure(false)
                            .build();
                }
            }
        }
        return okHttpClient;
    }

    /** K线数据缓存，key 为指数/股票代码，value 为缓存的K线数据及时间戳 */
    private final Map<String, CachedKline> klineCache = new ConcurrentHashMap<>();
    /** K线数据缓存过期时间：5分钟 */
    private static final long KLINE_CACHE_TTL_MS = 300_000;

    /**
     * K线缓存条目记录，封装K线数据列表和缓存时间戳。
     * 使用 Java record 实现不可变数据结构。
     */
    private record CachedKline(List<Map<String, String>> data, long timestamp) {}

    /**
     * 板块涨跌数据缓存
     * <p>key 为板块类型（concept/industry），value 为板块列表。
     * 使用 ConcurrentHashMap 替代 HashMap，保证多线程并发读写安全。
     * 避免 HashMap 在并发 resize 时可能出现的死循环问题。</p>
     */
    private final Map<String, List<Map<String, String>>> sectorCache = new ConcurrentHashMap<>();

    /**
     * 各板块缓存的最近更新时间戳
     * <p>key 为板块类型，value 为缓存时间戳。与 sectorCache 配合使用，
     * 判断缓存是否过期。使用 ConcurrentHashMap 保证线程安全。</p>
     */
    private final Map<String, Long> sectorCacheTime = new ConcurrentHashMap<>();

    /** 板块数据缓存过期时间：30分钟 */
    private static final long SECTOR_CACHE_TTL_MS = 1800_000;

    /**
     * 热门基金数据缓存
     * <p>使用 volatile 保证引用的可见性。由于整个列表会被替换（而非修改），
     * volatile 可以保证线程安全。</p>
     */
    private volatile List<Map<String, String>> hotFundsCache;

    /** 热门基金缓存最近更新时间戳 */
    private volatile long hotFundsCacheTime = 0;

    /** 热门基金缓存过期时间：1分钟 */
    private static final long HOT_FUNDS_CACHE_TTL_MS = 60_000;

    /**
     * 个股实时行情缓存
     * <p>key 为股票代码，value 为行情数据 Map。
     * 使用 ConcurrentHashMap 替代 HashMap，保证多线程并发读写安全。
     * 多个请求可能同时查询不同股票的行情，需要线程安全的缓存。</p>
     */
    private final Map<String, Map<String, String>> stockQuoteCache = new ConcurrentHashMap<>();

    /** 个股行情缓存最近更新时间戳 */
    private volatile long stockQuoteCacheTime = 0;

    /** 个股行情缓存过期时间：15秒 */
    private static final long STOCK_QUOTE_CACHE_TTL_MS = 15_000;

    /** 大宗商品数据缓存 */
    private volatile List<Map<String, String>> commodityCache;
    /** 大宗商品缓存最近更新时间戳 */
    private volatile long commodityCacheTime = 0;
    /** 大宗商品缓存过期时间：30秒 */
    private static final long COMMODITY_CACHE_TTL_MS = 30_000;

    /**
     * 应用启动后异步预加载板块数据缓存。
     * <p>
     * 延迟3秒后执行，避免与应用启动过程争抢资源。
     * 同时预加载概念板块和行业板块数据。
     * </p>
     */
    @jakarta.annotation.PostConstruct
    public void preloadSectorCache() {
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            try {
                Thread.sleep(3000);
                fetchSectorPerformance("concept");
                fetchSectorPerformance("industry");
                log.info("Sector cache preloaded on startup");
            } catch (Exception e) {
                log.warn("Failed to preload sector cache: {}", e.getMessage());
            }
        });
    }

    /**
     * 定时刷新板块数据缓存，每15分钟执行一次（首次延迟1分钟）。
     * <p>
     * 刷新失败时仅记录调试日志，不影响系统正常运行（使用过期缓存兜底）。
     * </p>
     */
    @org.springframework.scheduling.annotation.Scheduled(fixedDelay = 900_000, initialDelay = 60_000) // 每15分钟刷新一次
    public void refreshSectorCache() {
        try {
            fetchSectorPerformance("concept");
            fetchSectorPerformance("industry");
            log.debug("Sector cache refreshed by scheduler");
        } catch (Exception e) {
            log.debug("Sector cache refresh failed: {}", e.getMessage());
        }
    }

    /** 基金列表数据接口地址，返回包含所有基金代码和名称的 JavaScript 文件 */
    private static final String FUND_LIST_URL = "http://fund.eastmoney.com/js/fundcode_search.js";
    /** 基金历史净值查询接口地址（JSONP 格式） */
    private static final String NAV_API_URL = "http://api.fund.eastmoney.com/f10/lsjz";
    /** 日期格式化器，用于解析和格式化 yyyy-MM-dd 格式的日期字符串 */
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    /**
     * 返回数据源名称标识，值为 "tiantian"（天天基金）。
     * 该标识用于配置项 {@code fund.analysis.data-source.primary} 中指定首选数据源。
     *
     * @return 数据源名称 "tiantian"
     */
    @Override
    public String sourceName() {
        return "tiantian";
    }

    /**
     * 返回数据源优先级，数值越小优先级越高。
     * 当存在多个数据源适配器时，优先使用优先级最高的。
     *
     * @return 优先级值 1（最高优先级）
     */
    @Override
    public int priority() {
        return 1;
    }

    /**
     * 从天天基金网获取所有基金的基本信息列表。
     * <p>
     * 数据源为东方财富的基金代码搜索 JavaScript 文件，内容格式为：
     * {@code ["000001","HXCZHH","华夏成长混合","混合型-偏股","HUAXIACHENGZHANGHUNHE"]}
     * 使用正则表达式逐行解析，提取基金代码、名称和类型。
     * </p>
     * <p>
     * 注意：返回的 FundInfo 对象仅包含基本信息字段，其他字段（如管理费、托管费等）
     * 为 null，需要后续通过其他接口单独获取。
     * </p>
     *
     * @return 基金信息列表，获取失败时返回空列表
     */
    @Override
    public List<FundInfo> fetchAllFundInfo() {
        log.info("Fetching all fund info from East Money API...");
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(FUND_LIST_URL))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            String body = response.body();

            List<FundInfo> funds = new ArrayList<>();
            Pattern pattern = Pattern.compile("\\[\"(\\d{6})\",\"([^\"]*)\",\"([^\"]*)\",\"([^\"]*)\"[^\\]]*\\]");
            Matcher matcher = pattern.matcher(body);

            while (matcher.find()) {
                String code = matcher.group(1);
                String name = matcher.group(3);
                String typeName = matcher.group(4);
                Integer fundType = mapFundType(typeName);

                FundInfo fund = new FundInfo(
                        null, code, name, fundType, typeName,
                        null, null, null, null,
                        null, null, null, null, null,
                        1, null, null, null
                );
                funds.add(fund);
            }

            log.info("Fetched {} funds from East Money", funds.size());
            return funds;
        } catch (Exception e) {
            log.error("Failed to fetch fund list", e);
            return Collections.emptyList();
        }
    }

    /**
     * 获取指定基金的历史净值数据。
     * <p>
     * 调用东方财富历史净值 API（JSONP 格式），分页获取数据。每页20条记录，
     * 通过 pageIndex 递增翻页，最多获取200页（约4000条记录）。
     * </p>
     * <p>
     * JSONP 响应处理：去除 jQuery({...}) 包装，提取纯 JSON 数据。
     * 每页请求间添加150毫秒延迟，避免触发限流。
     * </p>
     * <p>
     * 响应数据字段映射：
     * <ul>
     *   <li>FSRQ -> 净值日期</li>
     *   <li>DWJZ -> 单位净值（unitNav）</li>
     *   <li>LJJZ -> 累计净值（cumNav）</li>
     *   <li>JZZZL -> 日涨跌幅（dailyReturn）</li>
     * </ul>
     * </p>
     *
     * @param fundCode  基金代码（6位数字）
     * @param startDate 起始日期，获取该日期之后的净值数据；为 null 时获取所有历史数据
     * @return 净值数据列表，按日期降序排列（最新在前），获取失败时返回空列表
     */
    @Override
    public List<FundNav> fetchNavHistory(String fundCode, LocalDate startDate) {
        log.info("Fetching NAV history for fund {}", fundCode);
        List<FundNav> navList = new ArrayList<>();

        try {
            int pageIndex = 1;
            int pageSize = 20;
            boolean hasMore = true;

            while (hasMore && pageIndex <= 200) {
                String url = String.format("%s?callback=jQuery&fundCode=%s&pageIndex=%d&pageSize=%d",
                        NAV_API_URL, fundCode, pageIndex, pageSize);

                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .header("Referer", "http://fundf10.eastmoney.com/")
                        .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                        .GET()
                        .build();

                HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
                String responseBody = response.body();
                // Strip JSONP callback wrapper: jQuery({...});
                if (responseBody.startsWith("jQuery")) {
                    int start = responseBody.indexOf('(');
                    int end = responseBody.lastIndexOf(')');
                    if (start > 0 && end > start) {
                        responseBody = responseBody.substring(start + 1, end);
                    }
                }
                JsonNode root = objectMapper.readTree(responseBody);
                JsonNode data = root.get("Data");
                if (data == null || data.isNull()) break;

                JsonNode list = data.get("LSJZList");
                if (list == null || !list.isArray() || list.isEmpty()) break;

                for (JsonNode item : list) {
                    String dateStr = item.get("FSRQ").asText();
                    LocalDate navDate = LocalDate.parse(dateStr, DATE_FMT);

                    if (startDate != null && navDate.isBefore(startDate)) {
                        hasMore = false;
                        break;
                    }

                    BigDecimal unitNav = parseBigDecimal(item.get("DWJZ").asText());
                    BigDecimal cumNav = parseBigDecimal(item.get("LJJZ").asText());
                    BigDecimal dailyReturn = parseBigDecimal(item.get("JZZZL").asText());

                    if (unitNav != null) {
                        navList.add(new FundNav(null, fundCode, navDate, unitNav, cumNav, dailyReturn, null));
                    }
                }

                if (list.size() < pageSize) hasMore = false;
                pageIndex++;
                Thread.sleep(150);
            }

            log.info("Fetched {} NAV records for fund {}", navList.size(), fundCode);
        } catch (Exception e) {
            log.error("Failed to fetch NAV for fund {}", fundCode, e);
        }

        return navList;
    }

    /**
     * 获取基金最新一条净值数据，用于判断实际净值是否已公布。
     * <p>
     * 直接调用历史净值 API，设置 pageSize=1 只取第一条记录（最新日期）。
     * 在交易日19:00后使用此方法检查实际净值是否已替代估值数据。
     * </p>
     *
     * @param fundCode 基金代码（6位数字）
     * @return 最新的净值数据对象，获取失败或无数据时返回 null
     */
    public FundNav fetchLatestNav(String fundCode) {
        try {
            String url = String.format("%s?callback=jQuery&fundCode=%s&pageIndex=1&pageSize=1",
                    NAV_API_URL, fundCode);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("Referer", "http://fundf10.eastmoney.com/")
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .timeout(Duration.ofSeconds(3))
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            String responseBody = response.body();

            if (responseBody.startsWith("jQuery")) {
                int start = responseBody.indexOf('(');
                int end = responseBody.lastIndexOf(')');
                if (start > 0 && end > start) {
                    responseBody = responseBody.substring(start + 1, end);
                }
            }

            JsonNode root = objectMapper.readTree(responseBody);
            JsonNode data = root.get("Data");
            if (data == null || data.isNull()) return null;

            JsonNode list = data.get("LSJZList");
            if (list == null || !list.isArray() || list.isEmpty()) return null;

            JsonNode item = list.get(0);
            String dateStr = item.get("FSRQ").asText();
            LocalDate navDate = LocalDate.parse(dateStr, DATE_FMT);
            BigDecimal unitNav = parseBigDecimal(item.get("DWJZ").asText());
            BigDecimal cumNav = parseBigDecimal(item.get("LJJZ").asText());
            BigDecimal dailyReturn = parseBigDecimal(item.get("JZZZL").asText());

            if (unitNav != null) {
                return new FundNav(null, fundCode, navDate, unitNav, cumNav, dailyReturn, null);
            }
        } catch (Exception e) {
            log.debug("Failed to fetch latest NAV for {}: {}", fundCode, e.getMessage());
        }
        return null;
    }

    /**
     * 获取基金的股票持仓数据。
     * <p>
     * 从东方财富基金档案页面抓取持仓信息，解析 HTML 表格中的股票代码、名称和持仓比例。
     * 返回前20大重仓股。
     * </p>
     * <p>
     * 解析策略：
     * <ol>
     *   <li>首先尝试从 HTML 表格行（{@code <tr>}）中解析持仓数据</li>
     *   <li>如果失败，尝试从 apidata 变量的 content div 中解析</li>
     *   <li>使用正则表达式匹配股票代码（6位数字）、名称和持仓比例</li>
     * </ol>
     * </p>
     *
     * @param fundCode   基金代码（6位数字）
     * @param reportDate 报告日期（如 "2024-06-30"），当前实现中未使用，获取最新披露数据
     * @return 持仓数据列表，获取失败时返回空列表
     */
    @Override
    public List<FundHolding> fetchHoldings(String fundCode, String reportDate) {
        log.info("Fetching holdings for fund {}", fundCode);
        List<FundHolding> holdings = new ArrayList<>();

        try {
            // 先尝试标准的 A 股基金持仓获取
            String url = String.format(
                    "http://fundf10.eastmoney.com/FundArchivesDatas.aspx?type=jjcc&code=%s&topline=20",
                    fundCode);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .header("Referer", "http://fundf10.eastmoney.com/")
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            String body = response.body();

            // 如果标准方式没有数据，尝试 QDII 基金的持仓获取
            if (body == null || body.isEmpty() || !body.contains("jjcc")) {
                log.info("Standard holdings fetch failed for {}, trying QDII method", fundCode);
                return fetchQDIIHoldings(fundCode);
            }

            // Parse HTML table rows: <td>stock code</td><td>stock name</td>...<td>holding ratio</td>
            // Pattern: content in apidata variable
            Pattern tablePattern = Pattern.compile("<td[^>]*><a[^>]*>(\\d{6})</a></td><td[^>]*><a[^>]*>([^<]+)</a></td>.*?<td[^>]*>([\\d.]+)%</td>",
                    Pattern.DOTALL);
            Matcher matcher = tablePattern.matcher(body);

            // Also try simpler pattern for the content
            if (!matcher.find()) {
                // Try alternative pattern: content from apidata variable
                Pattern altPattern = Pattern.compile("content_\\d+\"[^>]*>(.*?)</div>", Pattern.DOTALL);
                Matcher altMatcher = altPattern.matcher(body);

                while (altMatcher.find()) {
                    String content = altMatcher.group(1);
                    // Parse stock code, name, ratio from HTML
                    Pattern rowPattern = Pattern.compile(
                            "<td[^>]*>.*?(\\d{6}).*?</td>.*?<td[^>]*>.*?<a[^>]*>([^<]+)</a>.*?</td>.*?<td[^>]*>([\\d.]+)%</td>",
                            Pattern.DOTALL);
                    Matcher rowMatcher = rowPattern.matcher(content);
                    while (rowMatcher.find()) {
                        String stockCode = rowMatcher.group(1);
                        String stockName = rowMatcher.group(2).trim();
                        BigDecimal ratio = parseBigDecimal(rowMatcher.group(3));

                        FundHolding holding = new FundHolding(
                                null, fundCode, LocalDate.now(),
                                stockCode, stockName,
                                stockCode.startsWith("6") ? "SH" : "SZ",
                                ratio, 1);
                        holdings.add(holding);
                    }
                }
            } else {
                // Process with the first pattern
                do {
                    String stockCode = matcher.group(1);
                    String stockName = matcher.group(2).trim();
                    BigDecimal ratio = parseBigDecimal(matcher.group(3));

                    FundHolding holding = new FundHolding(
                            null, fundCode, LocalDate.now(),
                            stockCode, stockName,
                            stockCode.startsWith("6") ? "SH" : "SZ",
                            ratio, 1);
                    holdings.add(holding);
                } while (matcher.find());
            }

            // If regex didn't work, try a more flexible approach
            if (holdings.isEmpty()) {
                Pattern flexiblePattern = Pattern.compile(
                        "(\\d{6})</a>.*?<a[^>]*>([^<]+)</a>.*?([\\d.]+)%",
                        Pattern.DOTALL);
                Matcher flexMatcher = flexiblePattern.matcher(body);
                while (flexMatcher.find()) {
                    String stockCode = flexMatcher.group(1);
                    String stockName = flexMatcher.group(2).trim();
                    BigDecimal ratio = parseBigDecimal(flexMatcher.group(3));

                    if (ratio != null && ratio.compareTo(BigDecimal.ZERO) > 0) {
                        FundHolding holding = new FundHolding(
                                null, fundCode, LocalDate.now(),
                                stockCode, stockName,
                                stockCode.startsWith("6") ? "SH" : "SZ",
                                ratio, 1);
                        holdings.add(holding);
                    }
                }
            }

            log.info("Fetched {} holdings for fund {}", holdings.size(), fundCode);
        } catch (Exception e) {
            log.error("Failed to fetch holdings for fund {}", fundCode, e);
        }

        return holdings;
    }

    /**
     * 获取 QDII 基金的持仓数据
     *
     * <p>QDII 基金投资海外市场，持仓股票代码格式与 A 股不同：
     * <ul>
     *   <li>美股：字母代码（如 AAPL、MSFT）</li>
     *   <li>港股：5位数字代码（如 09988、00700）</li>
     * </ul>
     * </p>
     *
     * @param fundCode 基金代码
     * @return 持仓数据列表
     */
    private List<FundHolding> fetchQDIIHoldings(String fundCode) {
        log.info("Fetching QDII holdings for fund {}", fundCode);
        List<FundHolding> holdings = new ArrayList<>();

        try {
            // 尝试从天天基金获取 QDII 基金持仓
            String url = String.format(
                    "http://fundf10.eastmoney.com/FundArchivesDatas.aspx?type=jjcc&code=%s&topline=20&year=&month=",
                    fundCode);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .header("Referer", "http://fundf10.eastmoney.com/")
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            String body = response.body();

            if (body == null || body.isEmpty()) {
                log.warn("QDII holdings response is empty for fund {}", fundCode);
                return holdings;
            }

            // 解析 QDII 基金持仓 - 支持多种股票代码格式
            // 美股：字母代码（如 AAPL、MSFT、GOOGL）
            // 港股：5位数字代码（如 09988、00700）
            // A股：6位数字代码（如 600519）

            // Pattern 1: 标准 HTML 表格格式
            Pattern qdiiPattern = Pattern.compile(
                    "<td[^>]*>.*?([A-Z]{1,5}|\\d{5,6}).*?</td>.*?<td[^>]*>.*?<a[^>]*>([^<]+)</a>.*?</td>.*?<td[^>]*>([\\d.]+)%</td>",
                    Pattern.DOTALL);
            Matcher matcher = qdiiPattern.matcher(body);

            while (matcher.find()) {
                String stockCode = matcher.group(1).trim();
                String stockName = matcher.group(2).trim();
                BigDecimal ratio = parseBigDecimal(matcher.group(3));

                if (ratio != null && ratio.compareTo(BigDecimal.ZERO) > 0) {
                    // 确定市场类型
                    String market = determineMarket(stockCode);

                    FundHolding holding = new FundHolding(
                            null, fundCode, LocalDate.now(),
                            stockCode, stockName, market, ratio, 1);
                    holdings.add(holding);
                }
            }

            // Pattern 2: 更灵活的匹配
            if (holdings.isEmpty()) {
                Pattern flexiblePattern = Pattern.compile(
                        "([A-Z]{2,5}|\\d{5,6})</a>.*?<a[^>]*>([^<]+)</a>.*?([\\d.]+)%",
                        Pattern.DOTALL);
                Matcher flexMatcher = flexiblePattern.matcher(body);

                while (flexMatcher.find()) {
                    String stockCode = flexMatcher.group(1).trim();
                    String stockName = flexMatcher.group(2).trim();
                    BigDecimal ratio = parseBigDecimal(flexMatcher.group(3));

                    if (ratio != null && ratio.compareTo(BigDecimal.ZERO) > 0) {
                        String market = determineMarket(stockCode);

                        FundHolding holding = new FundHolding(
                                null, fundCode, LocalDate.now(),
                                stockCode, stockName, market, ratio, 1);
                        holdings.add(holding);
                    }
                }
            }

            // Pattern 3: 尝试从 JSON 数据中解析
            if (holdings.isEmpty()) {
                Pattern jsonPattern = Pattern.compile(
                        "\"stockCode\"\\s*:\\s*\"([^\"]+)\".*?\"stockName\"\\s*:\\s*\"([^\"]+)\".*?\"ratio\"\\s*:\\s*([\\d.]+)",
                        Pattern.DOTALL);
                Matcher jsonMatcher = jsonPattern.matcher(body);

                while (jsonMatcher.find()) {
                    String stockCode = jsonMatcher.group(1).trim();
                    String stockName = jsonMatcher.group(2).trim();
                    BigDecimal ratio = parseBigDecimal(jsonMatcher.group(3));

                    if (ratio != null && ratio.compareTo(BigDecimal.ZERO) > 0) {
                        String market = determineMarket(stockCode);

                        FundHolding holding = new FundHolding(
                                null, fundCode, LocalDate.now(),
                                stockCode, stockName, market, ratio, 1);
                        holdings.add(holding);
                    }
                }
            }

            log.info("Fetched {} QDII holdings for fund {}", holdings.size(), fundCode);
        } catch (Exception e) {
            log.error("Failed to fetch QDII holdings for fund {}", fundCode, e);
        }

        return holdings;
    }

    /**
     * 根据股票代码确定市场类型
     *
     * @param stockCode 股票代码
     * @return 市场类型（SH/SZ/HK/US）
     */
    private String determineMarket(String stockCode) {
        if (stockCode == null || stockCode.isEmpty()) {
            return "UNKNOWN";
        }

        // 美股：纯字母代码
        if (stockCode.matches("^[A-Z]{1,5}$")) {
            return "US";
        }

        // 港股：5位数字，通常以 0 开头
        if (stockCode.matches("^\\d{5}$")) {
            return "HK";
        }

        // A 股：6位数字
        if (stockCode.matches("^\\d{6}$")) {
            return stockCode.startsWith("6") ? "SH" : "SZ";
        }

        return "UNKNOWN";
    }

    @Override
    public Map<String, String> fetchRealTimeEstimate(String fundCode) {
        log.debug("Fetching real-time estimate for fund {}", fundCode);
        Map<String, String> result = new HashMap<>();

        try {
            String url = String.format("http://fundgz.1234567.com.cn/js/%s.js", fundCode);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .header("Referer", "http://fund.eastmoney.com/")
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            String body = response.body();

            // Parse JSONP: jsonpgz({"fundcode":"000001","name":"...","dwjz":"1.0","gsz":"1.01","gszzl":"0.50","gztime":"2026-05-24 15:00"});
            Pattern pattern = Pattern.compile("jsonpgz\\((.+)\\);");
            Matcher matcher = pattern.matcher(body);

            if (matcher.find()) {
                String json = matcher.group(1);
                JsonNode node = objectMapper.readTree(json);

                result.put("fundCode", node.has("fundcode") ? node.get("fundcode").asText() : fundCode);
                result.put("name", node.has("name") ? node.get("name").asText() : "");
                result.put("nav", node.has("dwjz") ? node.get("dwjz").asText() : "");
                result.put("estimateNav", node.has("gsz") ? node.get("gsz").asText() : "");
                result.put("estimateReturn", node.has("gszzl") ? node.get("gszzl").asText() : "");
                result.put("estimateTime", node.has("gztime") ? node.get("gztime").asText() : "");
                result.put("navDate", node.has("jzrq") ? node.get("jzrq").asText() : "");
            }

            log.debug("Fetched estimate for fund {}: {}", fundCode, result);
        } catch (java.net.ConnectException | java.net.http.HttpTimeoutException e) {
            log.debug("Estimate API timeout/rate-limit for {}: {}", fundCode, e.getMessage());
        } catch (Exception e) {
            log.debug("Failed to fetch real-time estimate for fund {}: {}", fundCode, e.getMessage());
        }

        return result;
    }

    @Override
    public Map<String, StockPreMarketQuote> fetchPreMarketStockQuotes(List<String> stockCodes) {
        Map<String, StockPreMarketQuote> result = new HashMap<>();
        if (stockCodes == null || stockCodes.isEmpty()) return result;

        // 优先使用新浪财经（盘前数据最准确）
        try {
            result = sinaFinanceAdapter.fetchPreMarketQuotes(stockCodes);
            if (!result.isEmpty()) {
                log.info("Fetched {} pre-market quotes from Sina", result.size());
                return result;
            }
        } catch (Exception e) {
            log.warn("Sina pre-market quotes failed: {}", e.getMessage());
        }

        // 新浪失败时，使用腾讯+东方财富作为备选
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

        // 获取A股行情（集合竞价时段返回竞价价格）
        if (!aShareCodes.isEmpty()) {
            // 检测当前A股交易时段
            TradingDayUtil.AShareSession aSession = tradingDayUtil.getAShareSession();
            String aSessionType;
            switch (aSession) {
                case AUCTION -> aSessionType = "AUCTION";
                case TRADING -> aSessionType = "TRADING";
                default -> aSessionType = "CLOSED";
            }

            Map<String, Map<String, String>> aQuotes = fetchAShareQuotes(aShareCodes);
            for (Map.Entry<String, Map<String, String>> entry : aQuotes.entrySet()) {
                Map<String, String> q = entry.getValue();
                BigDecimal price = parseBigDecimal(q.get("price"));
                BigDecimal changePct = parseBigDecimal(q.get("changePct"));
                BigDecimal changeAmt = parseBigDecimal(q.get("changeAmt"));
                if (price != null) {
                    result.put(entry.getKey(), new StockPreMarketQuote(
                            entry.getKey(), q.getOrDefault("name", ""),
                            price, null, changeAmt, changePct,
                            aSessionType, "eastmoney"
                    ));
                }
            }
        }

        // 获取美股行情（盘前/盘后时段腾讯API可能返回对应价格）
        if (!usShareCodes.isEmpty()) {
            // 检测当前美股交易时段
            TradingDayUtil.UsSession usSession = tradingDayUtil.getUsSession();
            String usSessionType;
            switch (usSession) {
                case PRE_MARKET -> usSessionType = "PRE_MARKET";
                case REGULAR -> usSessionType = "REGULAR";
                case AFTER_HOURS -> usSessionType = "AFTER_HOURS";
                default -> usSessionType = "CLOSED";
            }

            Map<String, Map<String, String>> usQuotes = fetchUSShareQuotes(usShareCodes);
            for (Map.Entry<String, Map<String, String>> entry : usQuotes.entrySet()) {
                Map<String, String> q = entry.getValue();
                BigDecimal price = parseBigDecimal(q.get("price"));
                BigDecimal changePct = parseBigDecimal(q.get("changePct"));
                BigDecimal changeAmt = parseBigDecimal(q.get("changeAmt"));
                if (price != null) {
                    result.put(entry.getKey(), new StockPreMarketQuote(
                            entry.getKey(), q.getOrDefault("name", ""),
                            price, null, changeAmt, changePct,
                            usSessionType, "tencent"
                    ));
                }
            }
        }

        return result;
    }

    /**
     * 安全解析BigDecimal
     */
    private BigDecimal parseBigDecimal(String value) {
        if (value == null || value.isEmpty() || value.equals("-")) return null;
        try {
            return new BigDecimal(value.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    @Override
    public boolean isAvailable() {
        return true;
    }

    @Override
    public Map<String, Map<String, String>> fetchStockQuotes(List<String> stockCodes) {
        Map<String, Map<String, String>> result = new HashMap<>();
        if (stockCodes == null || stockCodes.isEmpty()) return result;

        // Check cache first
        long now = System.currentTimeMillis();
        if (now - stockQuoteCacheTime < STOCK_QUOTE_CACHE_TTL_MS && !stockQuoteCache.isEmpty()) {
            Map<String, Map<String, String>> cachedResult = new HashMap<>();
            List<String> missingCodes = new ArrayList<>();
            for (String code : stockCodes) {
                Map<String, String> cached = stockQuoteCache.get(code);
                if (cached != null) {
                    cachedResult.put(code, cached);
                } else {
                    missingCodes.add(code);
                }
            }
            if (missingCodes.isEmpty()) {
                return cachedResult;
            }
            // Partial cache hit - merge cached and fetch missing
            Map<String, Map<String, String>> fresh = fetchStockQuotesFromApi(missingCodes);
            cachedResult.putAll(fresh);
            stockQuoteCache.putAll(fresh);
            return cachedResult;
        }

        // Cache miss - fetch all from API
        result = fetchStockQuotesFromApi(stockCodes);
        if (!result.isEmpty()) {
            stockQuoteCache.putAll(result);
            stockQuoteCacheTime = now;
        }
        return result;
    }

    /**
     * 从 API 获取股票行情数据（支持 A 股、港股、美股）
     *
     * <p>根据股票代码格式自动识别市场类型：</p>
     * <ul>
     *   <li>A 股：6位数字代码（如 600519）</li>
     *   <li>港股：5位数字代码（如 00700）</li>
     *   <li>美股：1-5位字母代码（如 AAPL、TSM）</li>
     * </ul>
     *
     * @param stockCodes 股票代码列表
     * @return 股票行情数据，key 为股票代码，value 为行情数据 Map
     */
    private Map<String, Map<String, String>> fetchStockQuotesFromApi(List<String> stockCodes) {
        Map<String, Map<String, String>> result = new HashMap<>();
        if (stockCodes == null || stockCodes.isEmpty()) return result;

        // 按市场类型分离股票代码
        List<String> aShareCodes = new ArrayList<>();   // A 股
        List<String> hkShareCodes = new ArrayList<>();  // 港股
        List<String> usShareCodes = new ArrayList<>();  // 美股

        for (String code : stockCodes) {
            if (code.matches("^[A-Z]{1,5}$")) {
                usShareCodes.add(code);  // 纯字母 = 美股
            } else if (code.matches("^\\d{5}$")) {
                hkShareCodes.add(code);  // 5位数字 = 港股
            } else if (code.matches("^\\d{6}$")) {
                aShareCodes.add(code);   // 6位数字 = A 股
            }
        }

        // 分别获取各市场行情
        if (!aShareCodes.isEmpty()) {
            Map<String, Map<String, String>> aShareQuotes = fetchAShareQuotes(aShareCodes);
            result.putAll(aShareQuotes);
        }

        if (!hkShareCodes.isEmpty()) {
            Map<String, Map<String, String>> hkShareQuotes = fetchHKShareQuotes(hkShareCodes);
            result.putAll(hkShareQuotes);
        }

        if (!usShareCodes.isEmpty()) {
            Map<String, Map<String, String>> usShareQuotes = fetchUSShareQuotes(usShareCodes);
            result.putAll(usShareQuotes);
        }

        return result;
    }

    /**
     * 获取 A 股行情数据
     *
     * <p>使用东方财富 API 获取 A 股实时行情。</p>
     *
     * @param stockCodes A 股股票代码列表
     * @return 行情数据 Map
     */
    private Map<String, Map<String, String>> fetchAShareQuotes(List<String> stockCodes) {
        Map<String, Map<String, String>> result = new HashMap<>();
        if (stockCodes == null || stockCodes.isEmpty()) return result;

        try {
            StringBuilder secids = new StringBuilder();
            for (int i = 0; i < stockCodes.size(); i++) {
                String code = stockCodes.get(i);
                String market = code.startsWith("6") ? "1" : "0";
                if (i > 0) secids.append(",");
                secids.append(market).append(".").append(code);
            }

            String url = String.format(
                    "https://push2.eastmoney.com/api/qt/ulist.np/get?fltt=2&invt=2&fields=f2,f3,f4,f12,f13,f14&secids=%s",
                    secids);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .header("Referer", "https://quote.eastmoney.com/")
                    .timeout(Duration.ofSeconds(3))
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            JsonNode root = objectMapper.readTree(response.body());
            JsonNode data = root.get("data");
            if (data != null && data.has("diff")) {
                for (JsonNode item : data.get("diff")) {
                    Map<String, String> quote = new HashMap<>();
                    String code = item.has("f12") ? item.get("f12").asText() : "";
                    quote.put("price", item.has("f2") ? item.get("f2").asText() : "-");
                    quote.put("changePct", item.has("f3") ? item.get("f3").asText() : "-");
                    quote.put("changeAmt", item.has("f4") ? item.get("f4").asText() : "-");
                    quote.put("name", item.has("f14") ? item.get("f14").asText() : "");
                    result.put(code, quote);
                }
            }
            log.info("Fetched {} A-share quotes from East Money", result.size());
        } catch (Exception e) {
            log.warn("East Money A-share quotes failed: {}, trying Tencent fallback", e.getMessage());
        }

        // 东方财富失败时，用腾讯 API 回退
        if (result.isEmpty()) {
            result = fetchAShareQuotesFromTencent(stockCodes);
        }

        return result;
    }

    /**
     * 腾讯财经 API 获取 A 股行情（回退方案）
     */
    private Map<String, Map<String, String>> fetchAShareQuotesFromTencent(List<String> stockCodes) {
        Map<String, Map<String, String>> result = new HashMap<>();
        if (stockCodes == null || stockCodes.isEmpty()) return result;

        try {
            StringBuilder codes = new StringBuilder();
            for (int i = 0; i < stockCodes.size(); i++) {
                String code = stockCodes.get(i);
                String prefix = code.startsWith("6") ? "sh" : "sz";
                if (i > 0) codes.append(",");
                codes.append(prefix).append(code);
            }

            String url = "http://qt.gtimg.cn/q=" + codes;
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0")
                    .timeout(Duration.ofSeconds(3))
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            String body = response.body();
            if (body == null || body.isBlank()) return result;

            String[] lines = body.split(";");
            for (String line : lines) {
                line = line.trim();
                if (line.isEmpty()) continue;
                int eq = line.indexOf("=\"");
                int end = line.lastIndexOf("\"");
                if (eq < 0 || end <= eq) continue;
                String data = line.substring(eq + 2, end);
                if (data.isEmpty()) continue;
                String[] f = data.split("~");
                if (f.length < 35) continue;

                String code = f[2];
                Map<String, String> quote = new HashMap<>();
                quote.put("price", f[3].isEmpty() ? "-" : f[3]);
                quote.put("changeAmt", f[31].isEmpty() ? "-" : f[31]);
                quote.put("changePct", f[32].isEmpty() ? "-" : f[32]);
                quote.put("name", f[1]);
                result.put(code, quote);
            }
            if (!result.isEmpty()) {
                log.info("Fetched {} A-share quotes from Tencent (fallback)", result.size());
            }
        } catch (Exception e) {
            log.warn("Tencent A-share quotes fallback also failed: {}", e.getMessage());
        }

        return result;
    }

    /**
     * 获取港股行情数据
     *
     * <p>使用腾讯财经 API 获取港股实时行情。
     * 港股代码格式：5位数字（如 00700、09988）。</p>
     *
     * @param stockCodes 港股股票代码列表
     * @return 行情数据 Map
     */
    private Map<String, Map<String, String>> fetchHKShareQuotes(List<String> stockCodes) {
        Map<String, Map<String, String>> result = new HashMap<>();
        if (stockCodes == null || stockCodes.isEmpty()) return result;

        try {
            // 港股使用腾讯的 API
            StringBuilder codes = new StringBuilder();
            for (int i = 0; i < stockCodes.size(); i++) {
                String code = stockCodes.get(i);
                if (i > 0) codes.append(",");
                codes.append("hk").append(code);
            }

            String url = "http://qt.gtimg.cn/q=" + codes;
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0")
                    .timeout(Duration.ofSeconds(3))
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            String body = response.body();
            if (body != null && !body.isBlank()) {
                // 腾讯格式: v_hk00700="100~腾讯控股~00700~428.60~...~涨跌额~涨跌幅~..."
                // 字段: 1=名称, 3=现价, 4=昨收, 31=涨跌额, 32=涨跌幅
                String[] lines = body.split(";");
                for (String line : lines) {
                    line = line.trim();
                    if (!line.contains("~")) continue;

                    // 提取代码: v_hk00700 -> 00700
                    int start = line.indexOf("_hk");
                    if (start < 0) continue;
                    int end = line.indexOf("=");
                    if (end < 0) continue;
                    String stockCode = line.substring(start + 3, end);

                    // 提取引号内的值
                    int q1 = line.indexOf("\"");
                    int q2 = line.lastIndexOf("\"");
                    if (q1 < 0 || q2 <= q1) continue;
                    String val = line.substring(q1 + 1, q2);
                    String[] fields = val.split("~");
                    if (fields.length < 33) continue;

                    Map<String, String> quote = new HashMap<>();
                    quote.put("name", fields.length > 1 ? fields[1] : "");
                    quote.put("price", fields.length > 3 && !fields[3].isEmpty() ? fields[3] : "-");
                    quote.put("changeAmt", fields.length > 31 && !fields[31].isEmpty() ? fields[31] : "-");
                    quote.put("changePct", fields.length > 32 && !fields[32].isEmpty() ? fields[32] : "-");
                    result.put(stockCode, quote);
                }
                log.info("Fetched {} HK-share quotes from Tencent", result.size());
            }
        } catch (Exception e) {
            log.warn("Tencent HK-share quotes failed: {}, trying East Money fallback", e.getMessage());
        }

        // 腾讯失败时，用东财 API 回退
        if (result.isEmpty()) {
            result = fetchShareQuotesFromEastMoney(stockCodes, "116");
        }

        return result;
    }

    /**
     * 获取美股行情数据
     *
     * <p>使用腾讯财经 API 获取美股实时行情。
     * 美股代码格式：1-5位字母（如 AAPL、TSM、MSFT）。</p>
     *
     * @param stockCodes 美股股票代码列表
     * @return 行情数据 Map
     */
    private Map<String, Map<String, String>> fetchUSShareQuotes(List<String> stockCodes) {
        Map<String, Map<String, String>> result = new HashMap<>();
        if (stockCodes == null || stockCodes.isEmpty()) return result;

        try {
            // 美股使用腾讯的 API
            StringBuilder codes = new StringBuilder();
            for (int i = 0; i < stockCodes.size(); i++) {
                String code = stockCodes.get(i);
                if (i > 0) codes.append(",");
                codes.append("us").append(code);
            }

            String url = "http://qt.gtimg.cn/q=" + codes;
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0")
                    .timeout(Duration.ofSeconds(3))
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            String body = response.body();
            if (body != null && !body.isBlank()) {
                // 腾讯格式: v_usTSM="200~台积电~TSM.N~423.93~421.07~...~涨跌额~涨跌幅~..."
                // 字段: 1=名称, 3=现价, 4=昨收, 31=涨跌额, 32=涨跌幅
                String[] lines = body.split(";");
                for (String line : lines) {
                    line = line.trim();
                    if (!line.contains("~")) continue;

                    // 提取代码: v_usTSM -> TSM
                    int start = line.indexOf("_us");
                    if (start < 0) continue;
                    int end = line.indexOf("=");
                    if (end < 0) continue;
                    String stockCode = line.substring(start + 3, end);

                    // 提取引号内的值
                    int q1 = line.indexOf("\"");
                    int q2 = line.lastIndexOf("\"");
                    if (q1 < 0 || q2 <= q1) continue;
                    String val = line.substring(q1 + 1, q2);
                    String[] fields = val.split("~");
                    if (fields.length < 33) continue;

                    Map<String, String> quote = new HashMap<>();
                    quote.put("name", fields.length > 1 ? fields[1] : "");
                    quote.put("price", fields.length > 3 && !fields[3].isEmpty() ? fields[3] : "-");
                    quote.put("changeAmt", fields.length > 31 && !fields[31].isEmpty() ? fields[31] : "-");
                    quote.put("changePct", fields.length > 32 && !fields[32].isEmpty() ? fields[32] : "-");
                    result.put(stockCode, quote);
                }
                log.info("Fetched {} US-share quotes from Tencent", result.size());
            }
        } catch (Exception e) {
            log.warn("Tencent US-share quotes failed: {}, trying East Money fallback", e.getMessage());
        }

        // 腾讯失败时，用东财 API 回退
        if (result.isEmpty()) {
            result = fetchShareQuotesFromEastMoney(stockCodes, "105");
        }

        return result;
    }

    /**
     * 东财 API 获取港股/美股行情（回退方案）
     * @param stockCodes 股票代码列表
     * @param marketPrefix 市场前缀：116=港股，105=美股
     */
    private Map<String, Map<String, String>> fetchShareQuotesFromEastMoney(List<String> stockCodes, String marketPrefix) {
        Map<String, Map<String, String>> result = new HashMap<>();
        if (stockCodes == null || stockCodes.isEmpty()) return result;

        try {
            StringBuilder secids = new StringBuilder();
            for (int i = 0; i < stockCodes.size(); i++) {
                if (i > 0) secids.append(",");
                secids.append(marketPrefix).append(".").append(stockCodes.get(i));
            }

            String url = "https://push2.eastmoney.com/api/qt/ulist.np/get?fltt=2&invt=2"
                    + "&fields=f2,f3,f4,f12,f13,f14&secids=" + secids;

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .header("Referer", "https://quote.eastmoney.com/")
                    .timeout(Duration.ofSeconds(3))
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            JsonNode root = objectMapper.readTree(response.body());
            JsonNode data = root.get("data");
            if (data != null && data.has("diff")) {
                for (JsonNode item : data.get("diff")) {
                    Map<String, String> quote = new HashMap<>();
                    String code = item.has("f12") ? item.get("f12").asText() : "";
                    quote.put("price", item.has("f2") ? item.get("f2").asText() : "-");
                    quote.put("changePct", item.has("f3") ? item.get("f3").asText() : "-");
                    quote.put("changeAmt", item.has("f4") ? item.get("f4").asText() : "-");
                    quote.put("name", item.has("f14") ? item.get("f14").asText() : "");
                    result.put(code, quote);
                }
            }
            if (!result.isEmpty()) {
                log.info("Fetched {} quotes from East Money (fallback, market={})", result.size(), marketPrefix);
            }
        } catch (Exception e) {
            log.warn("East Money fallback also failed (market={}): {}", marketPrefix, e.getMessage());
        }

        return result;
    }

    /**
     * 批量获取QDII基金净值数据（腾讯基金API）
     * 一次请求可获取50只基金数据，响应时间约0.25秒
     *
     * @param fundCodes 基金代码列表
     * @return Map<基金代码, Map<navDate, dailyReturn, nav>>
     */
    public Map<String, Map<String, String>> fetchQDIIFundNav(List<String> fundCodes) {
        Map<String, Map<String, String>> result = new HashMap<>();
        if (fundCodes == null || fundCodes.isEmpty()) return result;

        try {
            // 腾讯基金API格式: jj + 基金代码
            StringBuilder codes = new StringBuilder();
            for (int i = 0; i < fundCodes.size(); i++) {
                if (i > 0) codes.append(",");
                codes.append("jj").append(fundCodes.get(i));
            }

            String url = "http://qt.gtimg.cn/q=" + codes;
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0")
                    .timeout(Duration.ofSeconds(3))
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            String body = response.body();
            if (body == null || body.isBlank()) return result;

            // 解析: v_jj019454="019454~名称~0.0000~0.0000~~4.0970~4.0970~3.7846~2026-06-15~";
            // 字段: [0]=code [5]=nav [6]=cumNav [7]=dailyReturn% [8]=navDate
            String[] lines = body.split(";");
            for (String line : lines) {
                line = line.trim();
                if (!line.contains("~")) continue;

                int start = line.indexOf("=\"");
                int end = line.lastIndexOf("\"");
                if (start < 0 || end <= start) continue;
                String data = line.substring(start + 2, end);
                String[] fields = data.split("~");
                if (fields.length < 9) continue;

                String code = fields[0];
                String nav = fields[5];
                String dailyReturn = fields[7];
                String navDate = fields[8];

                if (navDate == null || navDate.isEmpty() || "0.0000".equals(nav)) continue;

                Map<String, String> fundData = new HashMap<>();
                fundData.put("navDate", navDate);
                fundData.put("dailyReturn", dailyReturn);
                fundData.put("nav", nav);
                result.put(code, fundData);
            }

            if (!result.isEmpty()) {
                log.debug("腾讯基金API获取 {} 只QDII基金数据", result.size());
            }
        } catch (Exception e) {
            log.warn("腾讯基金API获取QDII数据失败: {}", e.getMessage());
        }

        return result;
    }

    @Override
    public Map<String, String> fetchFundDetail(String fundCode) {
        log.info("Fetching fund detail for {}", fundCode);
        Map<String, String> result = new HashMap<>();

        try {
            String url = String.format("http://fundf10.eastmoney.com/jbgk_%s.html", fundCode);
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            String body = response.body();

            // 成立日期/规模: "2001年12月18日 / 32.368亿份"
            Pattern setupPattern = Pattern.compile("成立日期.*?<td>(\\d{4})年(\\d{1,2})月(\\d{1,2})日", Pattern.DOTALL);
            Matcher setupMatcher = setupPattern.matcher(body);
            if (setupMatcher.find()) {
                String date = String.format("%s-%02d-%02d",
                        setupMatcher.group(1),
                        Integer.parseInt(setupMatcher.group(2)),
                        Integer.parseInt(setupMatcher.group(3)));
                result.put("setupDate", date);
            }

            // 总份额: from 份额规模 section
            Pattern sharePattern = Pattern.compile("份额规模.*?>([\\d.]+)亿份", Pattern.DOTALL);
            Matcher shareMatcher = sharePattern.matcher(body);
            if (shareMatcher.find()) {
                result.put("totalShares", shareMatcher.group(1));
            }

            // 管理人
            Pattern companyPattern = Pattern.compile("管理人.*?<a[^>]*>([^<]+)</a>", Pattern.DOTALL);
            Matcher companyMatcher = companyPattern.matcher(body);
            if (companyMatcher.find()) {
                result.put("manageCompany", companyMatcher.group(1).trim());
            }

            // 托管人
            Pattern custodianPattern = Pattern.compile("基金托管人.*?<a[^>]*>([^<]+)</a>", Pattern.DOTALL);
            Matcher custodianMatcher = custodianPattern.matcher(body);
            if (custodianMatcher.find()) {
                result.put("custodian", custodianMatcher.group(1).trim());
            }

            // 管理费率: "1.20%（每年）"
            Pattern feePattern = Pattern.compile("管理费率.*?<td>([\\d.]+)%", Pattern.DOTALL);
            Matcher feeMatcher = feePattern.matcher(body);
            if (feeMatcher.find()) {
                result.put("manageFeeRate", feeMatcher.group(1));
            }

            // 托管费率
            Pattern custodianFeePattern = Pattern.compile("托管费率.*?<td>([\\d.]+)%", Pattern.DOTALL);
            Matcher custodianFeeMatcher = custodianFeePattern.matcher(body);
            if (custodianFeeMatcher.find()) {
                result.put("custodianFeeRate", custodianFeeMatcher.group(1));
            }

            // 申购费率（买入费率）
            Pattern purchaseFeePattern = Pattern.compile("申购费率.*?<td>([\\d.]+)%", Pattern.DOTALL);
            Matcher purchaseFeeMatcher = purchaseFeePattern.matcher(body);
            if (purchaseFeeMatcher.find()) {
                result.put("purchaseFeeRate", purchaseFeeMatcher.group(1));
            }
            // 如果没有找到申购费率，尝试匹配"买入费率"
            if (!result.containsKey("purchaseFeeRate")) {
                Pattern buyFeePattern = Pattern.compile("买入费率.*?<td>([\\d.]+)%", Pattern.DOTALL);
                Matcher buyFeeMatcher = buyFeePattern.matcher(body);
                if (buyFeeMatcher.find()) {
                    result.put("purchaseFeeRate", buyFeeMatcher.group(1));
                }
            }

            // 净资产规模: "95.44亿元" - use DOTALL to match across lines
            Pattern scalePattern = Pattern.compile("净资产规模</th><td>([\\d.]+)亿元", Pattern.DOTALL);
            Matcher scaleMatcher = scalePattern.matcher(body);
            if (scaleMatcher.find()) {
                result.put("netAsset", scaleMatcher.group(1));
            }
            if (!result.containsKey("netAsset")) {
                Pattern altScalePattern = Pattern.compile("基金规模.*?<td>([\\d.]+)亿元", Pattern.DOTALL);
                Matcher altScaleMatcher = altScalePattern.matcher(body);
                if (altScaleMatcher.find()) {
                    result.put("netAsset", altScaleMatcher.group(1));
                }
            }

            log.info("Fetched fund detail for {}: {}", fundCode, result);
        } catch (Exception e) {
            log.error("Failed to fetch fund detail for {}", fundCode, e);
        }

        return result;
    }

    /**
     * Fetch hot/popular fund rankings from East Money
     * @param sortField: zzf(涨幅), 1z(1周), 1y(1年), etc.
     * @param sortType: desc or asc
     * @param fundType: all, gp(股票), hh(混合), zq(债券)
     * @param pageSize: number of results
     */
    public List<Map<String, String>> fetchHotFunds(String sortField, String sortType, String fundType, int pageSize) {
        log.info("Fetching hot funds: sort={}, type={}, size={}", sortField, fundType, pageSize);
        List<Map<String, String>> result = new ArrayList<>();

        try {
            String url = String.format(
                    "http://fund.eastmoney.com/data/rankhandler.aspx?op=ph&dt=kf&ft=%s&rs=&gs=0&sc=%s&st=%s&pi=1&pn=%d",
                    fundType, sortField, sortType, pageSize);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .header("Referer", "http://fund.eastmoney.com/data/fundranking.html")
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            String body = response.body();

            // Parse: var rankData = {datas:["code,name,...","code,name,..."],allRecords:123}
            Pattern dataPattern = Pattern.compile("datas:\\[(.*?)\\]", Pattern.DOTALL);
            Matcher dataMatcher = dataPattern.matcher(body);

            if (dataMatcher.find()) {
                String datasStr = dataMatcher.group(1);
                Pattern itemPattern = Pattern.compile("\"([^\"]+)\"");
                Matcher itemMatcher = itemPattern.matcher(datasStr);

                while (itemMatcher.find()) {
                    String row = itemMatcher.group(1);
                    String[] fields = row.split(",");
                    if (fields.length >= 10) {
                        Map<String, String> fund = new LinkedHashMap<>();
                        fund.put("fundCode", fields[0]);
                        fund.put("fundName", fields[1]);
                        // fields[3] is NAV date
                        fund.put("navDate", fields.length > 3 ? fields[3] : "");
                        // fields[17] is fund type code
                        String typeCode = fields.length > 17 ? fields[17] : "";
                        fund.put("fundType", typeCode);
                        fund.put("fundTypeName", getFundTypeName(typeCode));
                        // Daily return
                        fund.put("dailyReturn", fields.length > 6 ? fields[6] : "");
                        // 1-week return
                        fund.put("return1w", fields.length > 7 ? fields[7] : "");
                        // 1-month return
                        fund.put("return1m", fields.length > 8 ? fields[8] : "");
                        // 3-month return
                        fund.put("return3m", fields.length > 9 ? fields[9] : "");
                        // 6-month return
                        fund.put("return6m", fields.length > 10 ? fields[10] : "");
                        // 1-year return
                        fund.put("return1y", fields.length > 11 ? fields[11] : "");
                        result.add(fund);
                    }
                }
            }

            log.info("Fetched {} hot funds", result.size());
        } catch (Exception e) {
            log.error("Failed to fetch hot funds", e);
        }

        return result;
    }

    /**
     * Fetch fund rating from East Money
     */
    public Map<String, String> fetchFundRating(String fundCode) {
        log.debug("Fetching rating for fund {}", fundCode);
        Map<String, String> result = new HashMap<>();

        try {
            String url = String.format("http://fundf10.eastmoney.com/FundArchivesDatas.aspx?type=jjjl&code=%s", fundCode);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .header("Referer", "http://fundf10.eastmoney.com/")
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            String body = response.body();

            // Parse rating info from HTML - look for star ratings
            // East Money typically shows: 近1年收益率, 近1年排名, 评级 etc.
            Pattern returnPattern = Pattern.compile("近1年.*?([\\-\\d.]+)%", Pattern.DOTALL);
            Matcher returnMatcher = returnPattern.matcher(body);
            if (returnMatcher.find()) {
                result.put("return1y", returnMatcher.group(1));
            }

            Pattern rankPattern = Pattern.compile("近1年.*?(\\d+)/(\\d+)", Pattern.DOTALL);
            Matcher rankMatcher = rankPattern.matcher(body);
            if (rankMatcher.find()) {
                result.put("rank", rankMatcher.group(1));
                result.put("totalFunds", rankMatcher.group(2));
            }

            // Look for star rating
            Pattern starPattern = Pattern.compile("star(\\d)", Pattern.DOTALL);
            Matcher starMatcher = starPattern.matcher(body);
            if (starMatcher.find()) {
                result.put("rating", starMatcher.group(1));
            }

            result.put("fundCode", fundCode);
        } catch (Exception e) {
            log.error("Failed to fetch rating for fund {}", fundCode, e);
        }

        return result;
    }

    @Override
    public List<Map<String, String>> fetchSectorPerformance(String type) {
        // Return cache if still valid
        Long cachedTime = sectorCacheTime.get(type);
        List<Map<String, String>> cached = sectorCache.get(type);
        if (cachedTime != null && cached != null && !cached.isEmpty()
                && System.currentTimeMillis() - cachedTime < SECTOR_CACHE_TTL_MS) {
            return cached;
        }

        // Try fetching from API
        List<Map<String, String>> result = new ArrayList<>();
        try {
            String fs = "concept".equals(type) ? "m:90+t:3" : "m:90+t:2";
            // pz=200 减少单次请求量，降低被限流概率
            String url = String.format(
                    "https://push2.eastmoney.com/api/qt/clist/get?pn=1&pz=200&po=1&np=1&fltt=2&invt=2&fid=f3&fs=%s&fields=f2,f3,f4,f12,f14",
                    fs);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                    .header("Referer", "https://quote.eastmoney.com/")
                    .header("Accept", "application/json, text/plain, */*")
                    .timeout(Duration.ofSeconds(15))
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            String body = response.body();
            if (body != null && !body.isBlank()) {
                JsonNode root = objectMapper.readTree(body);
                JsonNode data = root.get("data");
                if (data != null && data.has("diff")) {
                    for (JsonNode item : data.get("diff")) {
                        Map<String, String> sector = new LinkedHashMap<>();
                        sector.put("code", item.has("f12") ? item.get("f12").asText() : "");
                        sector.put("name", item.has("f14") ? item.get("f14").asText() : "");
                        sector.put("price", item.has("f2") ? item.get("f2").asText() : "-");
                        sector.put("changePct", item.has("f3") ? item.get("f3").asText() : "-");
                        sector.put("changeAmt", item.has("f4") ? item.get("f4").asText() : "-");
                        result.add(sector);
                    }
                }
            }
            if (!result.isEmpty()) {
                sectorCache.put(type, result);
                sectorCacheTime.put(type, System.currentTimeMillis());
                log.info("Fetched {} {} sectors", result.size(), type);
                return result;
            }
        } catch (Exception e) {
            log.warn("Failed to fetch {} sector performance: {}", type, e.getMessage());
        }

        // API failed or returned empty: return stale cache if available
        if (cached != null && !cached.isEmpty()) {
            log.info("Using stale cache for {} sectors ({} items)", type, cached.size());
            return cached;
        }
        return result;
    }

    // 所有期望的大盘指数 secid
    private static final Set<String> EXPECTED_INDEX_SECIDS = Set.of(
            "1.000001", "0.399001", "0.399006", "1.000016", "1.000688",
            "100.HSI", "124.HSTECH", "100.DJIA", "100.NDX", "100.SPX",
            "100.KS11");

    @Override
    public List<Map<String, String>> fetchMarketIndices() {
        if (marketIndexCache != null && System.currentTimeMillis() - marketIndexCacheTime < MARKET_CACHE_TTL_MS) {
            return marketIndexCache;
        }

        List<Map<String, String>> result = new ArrayList<>();
        try {
            String url = "https://push2.eastmoney.com/api/qt/ulist.np/get?fltt=2&invt=2"
                    + "&fields=f2,f3,f4,f6,f12,f13,f14"
                    + "&secids=1.000001,0.399001,0.399006,1.000016,1.000688,100.HSI,124.HSTECH,100.DJIA,100.NDX,100.SPX,100.KS11";

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .header("Referer", "https://quote.eastmoney.com/")
                    .timeout(Duration.ofSeconds(3))
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            String body = response.body();
            if (body != null && !body.isBlank()) {
                JsonNode root = objectMapper.readTree(body);
                JsonNode data = root.get("data");
                if (data != null && data.has("diff")) {
                    JsonNode diff = data.get("diff");
                    for (JsonNode item : diff) {
                        Map<String, String> index = new LinkedHashMap<>();
                        String market = item.has("f13") ? item.get("f13").asText() : "";
                        String code = item.has("f12") ? item.get("f12").asText() : "";
                        index.put("secid", market + "." + code);
                        index.put("code", code);
                        index.put("name", item.has("f14") ? item.get("f14").asText() : "");
                        index.put("price", item.has("f2") ? item.get("f2").asText() : "-");
                        index.put("changePct", item.has("f3") ? item.get("f3").asText() : "-");
                        index.put("changeAmt", item.has("f4") ? item.get("f4").asText() : "-");
                        index.put("amount", item.has("f6") ? item.get("f6").asText() : "-");
                        result.add(index);
                    }
                }
            }
            if (!result.isEmpty()) {
                log.info("Fetched {} market indices from East Money", result.size());
            }
        } catch (Exception e) {
            log.warn("East Money market API failed, trying Tencent fallback: {}", e.getMessage());
        }

        // 检查缺失的指数，用腾讯数据补充
        Set<String> fetchedSecids = result.stream()
                .map(i -> i.get("secid"))
                .collect(Collectors.toSet());
        Set<String> missingSecids = new HashSet<>(EXPECTED_INDEX_SECIDS);
        missingSecids.removeAll(fetchedSecids);

        if (!missingSecids.isEmpty()) {
            log.info("Missing {} indices from East Money, trying Tencent fallback: {}", missingSecids.size(), missingSecids);
            try {
                List<Map<String, String>> tencentResult = fetchMarketIndicesFromTencent();
                if (!tencentResult.isEmpty()) {
                    // 只补充缺失的指数
                    for (Map<String, String> index : tencentResult) {
                        if (missingSecids.contains(index.get("secid"))) {
                            result.add(index);
                        }
                    }
                    log.info("补充了 {} 个指数 from Tencent", tencentResult.stream()
                            .filter(i -> missingSecids.contains(i.get("secid"))).count());
                }
            } catch (Exception e) {
                log.warn("Tencent fallback failed: {}", e.getMessage());
            }
        }

        // 如果仍然完全没有数据，尝试全部从腾讯获取
        if (result.isEmpty()) {
            try {
                result = fetchMarketIndicesFromTencent();
                if (!result.isEmpty()) {
                    log.info("Fetched all {} market indices from Tencent (full fallback)", result.size());
                }
            } catch (Exception e) {
                log.error("Failed to fetch market indices from all sources", e);
            }
        }

        // 补充韩国指数（如果仍然缺失，使用新浪财经）
        if (!result.isEmpty()) {
            boolean hasKospi = result.stream().anyMatch(i -> "100.KS11".equals(i.get("secid")));

            if (!hasKospi) {
                try {
                    List<Map<String, String>> overseas = fetchOverseasIndicesFromSina();
                    for (Map<String, String> index : overseas) {
                        String secid = index.get("secid");
                        if ("100.KS11".equals(secid) && !hasKospi) {
                            result.add(index);
                        }
                    }
                } catch (Exception e) {
                    log.warn("Failed to fetch overseas indices: {}", e.getMessage());
                }
            }
        }

        if (!result.isEmpty()) {
            marketIndexCache = result;
            marketIndexCacheTime = System.currentTimeMillis();
        }

        return result;
    }

    /**
     * 获取商品期货行情（黄金、白银、石油等）
     * 使用腾讯 API 获取国际商品期货数据，同时计算国内人民币金价/银价
     */
    public List<Map<String, String>> fetchCommodities() {
        // Return cache if still valid
        if (commodityCache != null && System.currentTimeMillis() - commodityCacheTime < COMMODITY_CACHE_TTL_MS) {
            return commodityCache;
        }

        List<Map<String, String>> result = new ArrayList<>();
        try {
            // 腾讯 API 商品代码 - 贵金属、能源、有色金属、农产品
            // hf_XAU/hf_XAG: 伦敦金/银; hf_GC/hf_SI: COMEX金/银; hf_CL/hf_OIL: WTI/布伦特原油
            // hf_HG: COMEX铜; hf_NG: 天然气; hf_CAD/hf_AHD/hf_NID/hf_PBD/hf_SND: LME铜/铝/镍/铅/锡
            // hf_C/hf_S/hf_W: CBOT玉米/大豆/小麦; hf_SM/hf_BO: 豆粕/豆油
            String codes = "hf_XAU,hf_XAG,hf_GC,hf_SI,hf_CL,hf_OIL,hf_HG,hf_NG,"
                    + "hf_CAD,hf_AHD,hf_NID,hf_PBD,hf_SND,"
                    + "hf_C,hf_S,hf_W,hf_SM,hf_BO";
            String url = "http://qt.gtimg.cn/q=" + codes;

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0")
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            String body = response.body();
            if (body == null || body.isBlank()) return result;

            // 商品代码到中文名称的映射
            Map<String, String> nameMap = Map.ofEntries(
                    Map.entry("hf_XAU", "伦敦金"),
                    Map.entry("hf_XAG", "伦敦银"),
                    Map.entry("hf_GC", "COMEX黄金"),
                    Map.entry("hf_SI", "COMEX白银"),
                    Map.entry("hf_CL", "WTI原油"),
                    Map.entry("hf_OIL", "布伦特原油"),
                    Map.entry("hf_HG", "COMEX铜"),
                    Map.entry("hf_NG", "天然气"),
                    Map.entry("hf_CAD", "LME铜"),
                    Map.entry("hf_AHD", "LME铝"),
                    Map.entry("hf_NID", "LME镍"),
                    Map.entry("hf_PBD", "LME铅"),
                    Map.entry("hf_SND", "LME锡"),
                    Map.entry("hf_C", "CBOT玉米"),
                    Map.entry("hf_S", "CBOT大豆"),
                    Map.entry("hf_W", "CBOT小麦"),
                    Map.entry("hf_SM", "CBOT豆粕"),
                    Map.entry("hf_BO", "CBOT豆油")
            );

            // 分类映射
            Map<String, String> categoryMap = Map.ofEntries(
                    Map.entry("hf_XAU", "precious"),
                    Map.entry("hf_XAG", "precious"),
                    Map.entry("hf_GC", "precious"),
                    Map.entry("hf_SI", "precious"),
                    Map.entry("hf_CL", "energy"),
                    Map.entry("hf_OIL", "energy"),
                    Map.entry("hf_NG", "energy"),
                    Map.entry("hf_HG", "metal"),
                    Map.entry("hf_CAD", "metal"),
                    Map.entry("hf_AHD", "metal"),
                    Map.entry("hf_NID", "metal"),
                    Map.entry("hf_PBD", "metal"),
                    Map.entry("hf_SND", "metal"),
                    Map.entry("hf_C", "agriculture"),
                    Map.entry("hf_S", "agriculture"),
                    Map.entry("hf_W", "agriculture"),
                    Map.entry("hf_SM", "agriculture"),
                    Map.entry("hf_BO", "agriculture")
            );

            // 先解析所有国际商品，同时记录伦敦金/银价格用于换算
            double xauPrice = 0, xauPrev = 0, xagPrice = 0, xagPrev = 0;
            String xauTime = "", xauChangePct = "0", xagChangePct = "0";

            String[] lines = body.split(";");
            for (String line : lines) {
                // 格式: v_hf_GC="price,changePct,prevClose,open,high,low,time,..."
                int eqIdx = line.indexOf('=');
                if (eqIdx < 0) continue;

                String varName = line.substring(0, eqIdx).trim();
                String code = varName.replace("v_", "");
                if (!nameMap.containsKey(code)) continue;

                int start = line.indexOf('"');
                int end = line.lastIndexOf('"');
                if (start < 0 || end <= start) continue;

                String data = line.substring(start + 1, end);
                String[] fields = data.split(",");
                if (fields.length < 7) continue;

                try {
                    Map<String, String> item = new HashMap<>();
                    item.put("secid", code);
                    item.put("code", code);
                    item.put("name", nameMap.get(code));
                    item.put("price", fields[0]);
                    item.put("changePct", fields[1]);
                    // fields[7] 是前结算价，用它计算涨跌额才能和 changePct 符号一致
                    item.put("changeAmt", fields.length > 7 ? String.format("%.2f", Double.parseDouble(fields[0]) - Double.parseDouble(fields[7])) : "0.00");
                    item.put("prevClose", fields.length > 7 ? fields[7] : fields[2]);
                    item.put("open", fields[3]);
                    item.put("high", fields[4]);
                    item.put("low", fields[5]);
                    item.put("time", fields[6]);
                    item.put("category", categoryMap.getOrDefault(code, "other"));
                    result.add(item);

                    // 记录伦敦金/银价格（fields[7] 是前结算价）
                    if ("hf_XAU".equals(code)) {
                        xauPrice = Double.parseDouble(fields[0]);
                        xauPrev = fields.length > 7 ? Double.parseDouble(fields[7]) : Double.parseDouble(fields[2]);
                        xauTime = fields[6];
                        xauChangePct = fields[1];
                    } else if ("hf_XAG".equals(code)) {
                        xagPrice = Double.parseDouble(fields[0]);
                        xagPrev = fields.length > 7 ? Double.parseDouble(fields[7]) : Double.parseDouble(fields[2]);
                        xagChangePct = fields[1];
                    }
                } catch (NumberFormatException ignored) {}
            }

            // 获取美元人民币汇率，计算国内金价（元/克）
            // 1盎司 = 31.1035克
            try {
                double usdcny = fetchUsdcnyRate();
                if (usdcny > 0 && xauPrice > 0) {
                    // 国内金价 = 伦敦金价(美元/盎司) × 汇率 / 31.1035
                    double domesticGold = xauPrice * usdcny / 31.1035;
                    double domesticGoldPrev = xauPrev * usdcny / 31.1035;

                    Map<String, String> goldCny = new HashMap<>();
                    goldCny.put("secid", "CNY_GOLD");
                    goldCny.put("code", "CNY_GOLD");
                    goldCny.put("name", "国内金价");
                    goldCny.put("price", String.format("%.2f", domesticGold));
                    goldCny.put("changePct", xauChangePct);  // 涨跌幅与国际金价一致
                    goldCny.put("changeAmt", String.format("%.2f", domesticGold - domesticGoldPrev));
                    goldCny.put("prevClose", String.format("%.2f", domesticGoldPrev));
                    goldCny.put("open", "-");
                    goldCny.put("high", "-");
                    goldCny.put("low", "-");
                    goldCny.put("time", xauTime);
                    goldCny.put("category", "precious");
                    goldCny.put("unit", "元/克");
                    // 插入到伦敦金之后
                    int insertIdx = result.indexOf(result.stream().filter(i -> "hf_XAU".equals(i.get("code"))).findFirst().orElse(null));
                    if (insertIdx >= 0) {
                        result.add(insertIdx + 1, goldCny);
                    } else {
                        result.add(0, goldCny);
                    }

                    // 国内银价
                    if (xagPrice > 0) {
                        double domesticSilver = xagPrice * usdcny / 31.1035;
                        double domesticSilverPrev = xagPrev * usdcny / 31.1035;

                        Map<String, String> silverCny = new HashMap<>();
                        silverCny.put("secid", "CNY_SILVER");
                        silverCny.put("code", "CNY_SILVER");
                        silverCny.put("name", "国内银价");
                        silverCny.put("price", String.format("%.2f", domesticSilver));
                        silverCny.put("changePct", xagChangePct);  // 涨跌幅与国际银价一致
                        silverCny.put("changeAmt", String.format("%.2f", domesticSilver - domesticSilverPrev));
                        silverCny.put("prevClose", String.format("%.2f", domesticSilverPrev));
                        silverCny.put("open", "-");
                        silverCny.put("high", "-");
                        silverCny.put("low", "-");
                        silverCny.put("time", xauTime);
                        silverCny.put("category", "precious");
                        silverCny.put("unit", "元/克");
                        int insertIdx2 = result.indexOf(result.stream().filter(i -> "hf_XAG".equals(i.get("code"))).findFirst().orElse(null));
                        if (insertIdx2 >= 0) {
                            result.add(insertIdx2 + 1, silverCny);
                        }
                    }
                }
            } catch (Exception e) {
                log.warn("Failed to calculate domestic gold/silver price: {}", e.getMessage());
            }

            log.info("Fetched {} commodity prices", result.size());
        } catch (Exception e) {
            log.error("Failed to fetch commodity data", e);
        }

        // Update cache
        if (!result.isEmpty()) {
            commodityCache = result;
            commodityCacheTime = System.currentTimeMillis();
        }

        return result;
    }

    /**
     * 获取美元人民币汇率（通过新浪 API）
     */
    private double fetchUsdcnyRate() {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("https://hq.sinajs.cn/list=fx_susdcny"))
                    .header("User-Agent", "Mozilla/5.0")
                    .header("Referer", "https://finance.sina.com.cn")
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            String body = response.body();
            // 格式: var hq_str_fx_susdcny="time,buy,sell,high,low,...";
            if (body != null && body.contains("\"")) {
                int start = body.indexOf('"');
                int end = body.lastIndexOf('"');
                if (start >= 0 && end > start) {
                    String data = body.substring(start + 1, end);
                    String[] fields = data.split(",");
                    if (fields.length > 1) {
                        double rate = Double.parseDouble(fields[1]); // 买入价
                        log.debug("USD/CNY rate: {}", rate);
                        return rate;
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Failed to fetch USD/CNY rate: {}", e.getMessage());
        }
        return 0;
    }

    /**
     * 获取日韩指数数据（腾讯 API 不支持）。
     * <p>
     * 优先使用东方财富 API（数据更准确），使用 OkHttp 解决 Windows SSL/TLS 握手问题。
     * 每个指数最多重试 3 次以应对东方财富 API 的连接不稳定性。
     * 如果东方财富 API 全部失败，回退到新浪财经 API。
     * </p>
     *
     * @return 韩国KOSPI指数
     */
    private List<Map<String, String>> fetchOverseasIndicesFromSina() {
        List<Map<String, String>> result = new ArrayList<>();
        // 使用东方财富 API 获取韩国指数
        String[][] indices = {
            {"100.KS11", "KS11", "韩国KOSPI"}
        };

        // 使用 OkHttp（与 AI 模块相同），解决 Windows SSL/TLS 握手问题
        okhttp3.OkHttpClient okClient = getOrCreateOkHttpClient();

        for (String[] indexInfo : indices) {
            // 重试最多 2 次（东方财富 API 连接不稳定）
            for (int retry = 0; retry < 2; retry++) {
                try {
                    String secid = indexInfo[0];
                    String url = "https://push2.eastmoney.com/api/qt/stock/get?secid=" + secid
                            + "&fields=f43,f44,f45,f46,f58,f60,f169,f170";

                    okhttp3.Request request = new okhttp3.Request.Builder()
                            .url(url)
                            .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                            .header("Referer", "https://quote.eastmoney.com/")
                            .build();

                    // 使用 try-with-resources 确保 OkHttp Response 关闭，防止连接泄漏
                    okhttp3.Response response = okClient.newCall(request).execute();
                    String body;
                    try (okhttp3.Response autoClose = response) {
                        body = autoClose.body() != null ? autoClose.body().string() : null;
                    }
                    if (body == null || body.isBlank()) continue;

                    JsonNode root = objectMapper.readTree(body);
                    JsonNode data = root.get("data");
                    if (data == null) continue;

                    Map<String, String> index = new LinkedHashMap<>();
                    index.put("secid", indexInfo[0]);
                    index.put("code", indexInfo[1]);
                    index.put("name", indexInfo[2]);

                    // 东方财富 API 返回的值需要除以 100
                    double price = data.has("f43") ? data.get("f43").asDouble() / 100.0 : 0;
                    double changeAmt = data.has("f169") ? data.get("f169").asDouble() / 100.0 : 0;
                    double changePct = data.has("f170") ? data.get("f170").asDouble() / 100.0 : 0;

                    index.put("price", String.format("%.2f", price));
                    index.put("changeAmt", String.format("%.2f", changeAmt));
                    index.put("changePct", String.format("%.2f", changePct));
                    index.put("amount", "-");

                    result.add(index);
                    break; // 成功，跳出重试循环
                } catch (Exception e) {
                    log.warn("Retry {}/2 failed to fetch {} from East Money: {}", retry + 1, indexInfo[2], e.getMessage());
                    if (retry < 1) {
                        try { Thread.sleep(500); } catch (InterruptedException ignored) {}
                    }
                }
            }
        }

        if (!result.isEmpty()) {
            log.info("Fetched {} overseas indices from East Money", result.size());
        } else {
            // 回退到新浪财经
            result = fetchOverseasIndicesFromSinaFallback();
        }
        return result;
    }

    /**
     * 新浪财经 API 回退方案，当东方财富 API 不可用时使用。
     *
     * @return 韩国KOSPI指数
     */
    private List<Map<String, String>> fetchOverseasIndicesFromSinaFallback() {
        List<Map<String, String>> result = new ArrayList<>();
        String[][] indices = {
            {"b_KOSPI", "100.KS11", "韩国KOSPI"}
        };
        String codes = String.join(",", java.util.Arrays.stream(indices).map(i -> i[0]).toList());
        try {
            String url = "https://hq.sinajs.cn/list=" + codes;
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0")
                    .header("Referer", "https://finance.sina.com.cn/")
                    .timeout(Duration.ofSeconds(3))
                    .GET()
                    .build();
            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            String body = response.body();
            if (body == null || body.isBlank()) return result;

            String[] lines = body.split(";");
            int idx = 0;
            for (String line : lines) {
                line = line.trim();
                if (line.isEmpty() || idx >= indices.length) continue;
                int eq = line.indexOf("=\"");
                int end = line.lastIndexOf("\"");
                if (eq < 0 || end <= eq) { idx++; continue; }
                String data = line.substring(eq + 2, end);
                if (data.isEmpty()) { idx++; continue; }
                String[] f = data.split(",");
                if (f.length < 4) { idx++; continue; }

                Map<String, String> index = new LinkedHashMap<>();
                index.put("secid", indices[idx][1]);
                index.put("code", indices[idx][1].split("\\.")[1]);
                index.put("name", indices[idx][2]);
                index.put("price", f[1]);
                index.put("changeAmt", f[2]);
                index.put("changePct", f[3]);
                index.put("amount", "-");
                result.add(index);
                idx++;
            }
            if (!result.isEmpty()) {
                log.info("Fetched {} overseas indices from Sina (fallback)", result.size());
            }
        } catch (Exception e) {
            log.warn("Failed to fetch overseas indices from Sina fallback: {}", e.getMessage());
        }
        return result;
    }

    private List<Map<String, String>> fetchMarketIndicesFromTencent() throws Exception {
        List<Map<String, String>> result = new ArrayList<>();
        String codes = "sh000001,sz399001,sz399006,sh000016,sh000688,hkHSI,hkHSTECH,us.DJI,us.IXIC,us.INX,kri_KS11";
        String url = "http://qt.gtimg.cn/q=" + codes;

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("User-Agent", "Mozilla/5.0")
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build();

        HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
        String body = response.body();
        if (body == null || body.isBlank()) return result;

        // Tencent format: v_code="fields~separated~by~tilde"
        // Fields: 1=name, 3=price, 4=yesterdayClose, 5=open, 31=changeAmt, 32=changePct
        String[] lines = body.split(";");
        // secid mapping for trend/minute APIs
        Map<String, String> secidMap = Map.ofEntries(
                Map.entry("sh000001", "1.000001"), Map.entry("sz399001", "0.399001"),
                Map.entry("sz399006", "0.399006"),
                Map.entry("sh000016", "1.000016"), Map.entry("sh000688", "1.000688"),
                Map.entry("hkHSI", "100.HSI"), Map.entry("hkHSTECH", "124.HSTECH"),
                Map.entry("us.DJI", "100.DJIA"), Map.entry("us.IXIC", "100.NDX"),
                Map.entry("us.INX", "100.SPX"),
                Map.entry("kri_KS11", "100.KS11"));
        Map<String, String> nameMap = Map.ofEntries(
                Map.entry("sh000001", "上证指数"), Map.entry("sz399001", "深证成指"),
                Map.entry("sz399006", "创业板指"),
                Map.entry("sh000016", "上证50"), Map.entry("sh000688", "科创50"),
                Map.entry("hkHSI", "恒生指数"), Map.entry("hkHSTECH", "恒生科技"),
                Map.entry("us.DJI", "道琼斯"), Map.entry("us.IXIC", "纳斯达克"),
                Map.entry("us.INX", "标普500"),
                Map.entry("kri_KS11", "韩国KOSPI"));

        for (String line : lines) {
            line = line.trim();
            if (!line.startsWith("v_")) continue;
            int eq = line.indexOf('=');
            if (eq < 0) continue;
            String codeKey = line.substring(2, eq);
            String val = line.substring(eq + 1).replace("\"", "").trim();
            if (val.isEmpty()) continue;
            String[] f = val.split("~");
            if (f.length < 35) continue;

            Map<String, String> index = new LinkedHashMap<>();
            String secid = secidMap.getOrDefault(codeKey, "");
            String name = nameMap.getOrDefault(codeKey, f.length > 1 ? f[1] : codeKey);
            index.put("secid", secid);
            index.put("code", codeKey);
            index.put("name", name);
            index.put("price", f.length > 3 ? f[3] : "-");
            index.put("changePct", f.length > 32 ? f[32] : "-");
            index.put("changeAmt", f.length > 31 ? f[31] : "-");
            index.put("amount", f.length > 37 ? f[37] : "-");
            result.add(index);
        }
        return result;
    }

    @Override
    public List<Map<String, String>> fetchMarketIndexKline(String secid, int days) {
        String cacheKey = secid + ":" + days;
        CachedKline cached = klineCache.get(cacheKey);
        if (cached != null && System.currentTimeMillis() - cached.timestamp() < KLINE_CACHE_TTL_MS) {
            return cached.data();
        }

        List<Map<String, String>> result = new ArrayList<>();
        try {
            LocalDate endDate = LocalDate.now();
            LocalDate startDate = endDate.minusDays(days);
            String beg = startDate.format(DateTimeFormatter.ofPattern("yyyyMMdd"));
            String end = endDate.format(DateTimeFormatter.ofPattern("yyyyMMdd"));

            String url = String.format(
                    "https://push2his.eastmoney.com/api/qt/stock/kline/get?"
                    + "secid=%s&fields1=f1,f2,f3,f4,f5,f6,f7,f8,f9,f10,f11,f12,f13"
                    + "&fields2=f51,f52,f53,f54,f55,f56,f57&klt=101&fqt=1&beg=%s&end=%s",
                    secid, beg, end);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .header("Referer", "https://quote.eastmoney.com/")
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            JsonNode root = objectMapper.readTree(response.body());
            JsonNode data = root.get("data");
            if (data != null && data.has("klines")) {
                JsonNode klines = data.get("klines");
                for (JsonNode kline : klines) {
                    String[] parts = kline.asText().split(",");
                    if (parts.length >= 7) {
                        Map<String, String> day = new LinkedHashMap<>();
                        day.put("date", parts[0]);
                        day.put("open", parts[1]);
                        day.put("close", parts[2]);
                        day.put("high", parts[3]);
                        day.put("low", parts[4]);
                        day.put("volume", parts[5]);
                        day.put("amount", parts[6]);
                        result.add(day);
                    }
                }
            }
            klineCache.put(cacheKey, new CachedKline(result, System.currentTimeMillis()));
            log.info("Fetched {} kline records for {} ({} days)", result.size(), secid, days);
        } catch (Exception e) {
            log.warn("East Money kline failed for {}, trying Tencent: {}", secid, e.getMessage());
            result = fetchKlineFromTencent(secid, days);
        }
        return result;
    }

    /**
     * 从腾讯API获取K线数据（备选方案）
     */
    private List<Map<String, String>> fetchKlineFromTencent(String secid, int days) {
        List<Map<String, String>> result = new ArrayList<>();
        try {
            String tencentCode = toTencentCode(secid);
            String url = String.format(
                    "https://web.ifzq.gtimg.cn/appstock/app/fqkline/get?param=%s,day,,,%d,qfq",
                    tencentCode, days);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            String body = response.body();
            if (body == null || body.isBlank()) return result;

            JsonNode root = objectMapper.readTree(body);
            JsonNode data = root.get("data");
            if (data == null) return result;

            // 遍历所有key找到day数据
            data.fields().forEachRemaining(entry -> {
                JsonNode stockData = entry.getValue();
                if (stockData.has("day")) {
                    JsonNode dayArray = stockData.get("day");
                    for (JsonNode day : dayArray) {
                        if (day.isArray() && day.size() >= 5) {
                            Map<String, String> record = new LinkedHashMap<>();
                            record.put("date", day.get(0).asText());
                            record.put("open", day.get(1).asText());
                            record.put("close", day.get(2).asText());
                            record.put("high", day.get(3).asText());
                            record.put("low", day.get(4).asText());
                            record.put("volume", day.size() > 5 ? day.get(5).asText() : "0");
                            record.put("amount", "0");
                            synchronized (result) {
                                result.add(record);
                            }
                        }
                    }
                }
            });

            if (!result.isEmpty()) {
                log.info("Fetched {} kline records from Tencent for {}", result.size(), secid);
            }
        } catch (Exception e) {
            log.warn("Tencent kline also failed for {}: {}", secid, e.getMessage());
        }
        return result;
    }

    // Map East Money secid to Tencent code for trend/minute APIs
    private static final Map<String, String> SECID_TO_TENCENT = Map.ofEntries(
            Map.entry("1.000001", "sh000001"), Map.entry("0.399001", "sz399001"),
            Map.entry("0.399006", "sz399006"),
            Map.entry("1.000016", "sh000016"), Map.entry("1.000688", "sh000688"),
            Map.entry("100.HSI", "hkHSI"), Map.entry("124.HSTECH", "hkHSTECH"),
            Map.entry("100.DJIA", "us.DJI"), Map.entry("100.NDX", "us.IXIC"),
            Map.entry("100.SPX", "us.INX"),
            Map.entry("100.KS11", "kri_KS11"));

    private String toTencentCode(String secid) {
        return SECID_TO_TENCENT.getOrDefault(secid, secid);
    }

    @Override
    public List<Map<String, String>> fetchMarketIndexMinuteKline(String secid) {
        List<Map<String, String>> result = new ArrayList<>();
        try {
            String today = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyyMMdd"));
            String url = String.format(
                    "https://push2his.eastmoney.com/api/qt/stock/kline/get?"
                    + "secid=%s&fields1=f1,f2,f3,f4,f5,f6,f7,f8,f9,f10,f11,f12,f13"
                    + "&fields2=f51,f52,f53,f54,f55,f56,f57&klt=1&fqt=1&beg=%s&end=%s",
                    secid, today, today);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .header("Referer", "https://quote.eastmoney.com/")
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            String body = response.body();
            if (body != null && !body.isBlank()) {
                JsonNode root = objectMapper.readTree(body);
                JsonNode data = root.get("data");
                if (data != null && data.has("klines")) {
                    JsonNode klines = data.get("klines");
                    for (JsonNode kline : klines) {
                        String[] parts = kline.asText().split(",");
                        if (parts.length >= 7) {
                            Map<String, String> point = new LinkedHashMap<>();
                            point.put("date", parts[0]);
                            point.put("open", parts[1]);
                            point.put("close", parts[2]);
                            point.put("high", parts[3]);
                            point.put("low", parts[4]);
                            point.put("volume", parts[5]);
                            point.put("amount", parts[6]);
                            result.add(point);
                        }
                    }
                }
            }
            if (!result.isEmpty()) {
                log.info("Fetched {} minute kline records for {} from East Money", result.size(), secid);
                return result;
            }
        } catch (Exception e) {
            log.warn("East Money minute kline failed for {}, trying Tencent", secid);
        }

        // Fallback: Tencent
        try {
            result = fetchMinuteFromTencent(secid);
            log.info("Fetched {} minute kline records for {} from Tencent", result.size(), secid);
        } catch (Exception e) {
            log.error("Failed to fetch minute kline for {} from all sources", secid, e);
        }
        return result;
    }

    @Override
    public List<Map<String, String>> fetchMarketIndexMinuteKline(String secid, String date) {
        List<Map<String, String>> result = new ArrayList<>();
        try {
            String url = String.format(
                    "https://push2his.eastmoney.com/api/qt/stock/kline/get?"
                    + "secid=%s&fields1=f1,f2,f3,f4,f5,f6,f7,f8,f9,f10,f11,f12,f13"
                    + "&fields2=f51,f52,f53,f54,f55,f56,f57&klt=1&fqt=1&beg=%s&end=%s",
                    secid, date, date);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .header("Referer", "https://quote.eastmoney.com/")
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            String body = response.body();
            if (body != null && !body.isBlank()) {
                JsonNode root = objectMapper.readTree(body);
                JsonNode data = root.get("data");
                if (data != null && data.has("klines")) {
                    JsonNode klines = data.get("klines");
                    for (JsonNode kline : klines) {
                        String[] parts = kline.asText().split(",");
                        if (parts.length >= 7) {
                            Map<String, String> point = new LinkedHashMap<>();
                            point.put("date", parts[0]);
                            point.put("open", parts[1]);
                            point.put("close", parts[2]);
                            point.put("high", parts[3]);
                            point.put("low", parts[4]);
                            point.put("volume", parts[5]);
                            point.put("amount", parts[6]);
                            result.add(point);
                        }
                    }
                }
            }
            log.info("Fetched {} minute kline records for {} on date {}", result.size(), secid, date);
        } catch (Exception e) {
            log.warn("Failed to fetch minute kline for {} on date {}: {}", secid, date, e.getMessage());
        }
        return result;
    }

    private List<Map<String, String>> fetchMinuteFromTencent(String secid) throws Exception {
        List<Map<String, String>> result = new ArrayList<>();
        String code = toTencentCode(secid);
        String url = "https://web.ifzq.gtimg.cn/appstock/app/minute/query?_var=min_data_" + code + "&code=" + code;

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("User-Agent", "Mozilla/5.0")
                .timeout(Duration.ofSeconds(5))
                .GET()
                .build();

        HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
        String body = response.body();
        if (body == null || body.isBlank()) return result;

        // Response: min_data_code={"code":0,"data":{"code":{"data":{"data":["0930 4138.81 5255832 12596703270.90",...]}}}}
        int jsonStart = body.indexOf('{');
        if (jsonStart < 0) return result;
        String json = body.substring(jsonStart);
        JsonNode root = objectMapper.readTree(json);
        JsonNode dataNode = root.path("data").path(code).path("data").path("data");
        if (!dataNode.isArray()) return result;

        // Get yesterday close for open price reference
        JsonNode qtNode = root.path("data").path(code).path("qt").path(code);
        String prevClose = qtNode.isArray() && qtNode.size() > 4 ? qtNode.get(4).asText("0") : "0";

        for (JsonNode item : dataNode) {
            String line = item.asText("");
            if (line.isEmpty()) continue;
            String[] parts = line.split(" ");
            if (parts.length < 4) continue;
            // Format: "HHMM price volume amount"
            String time = parts.length > 0 ? parts[0] : "";
            String price = parts.length > 1 ? parts[1] : "0";
            String vol = parts.length > 2 ? parts[2] : "0";
            String amt = parts.length > 3 ? parts[3] : "0";
            if (time.length() == 4) {
                time = time.substring(0, 2) + ":" + time.substring(2);
            }
            Map<String, String> point = new LinkedHashMap<>();
            point.put("date", LocalDate.now().format(DATE_FMT) + " " + time);
            point.put("open", price);
            point.put("close", price);
            point.put("high", price);
            point.put("low", price);
            point.put("volume", vol);
            point.put("amount", amt);
            result.add(point);
        }
        return result;
    }

    @Override
    public List<Map<String, String>> fetchMarketIndexTrend(String secid) {
        List<Map<String, String>> result = new ArrayList<>();
        try {
            String url = "https://push2.eastmoney.com/api/qt/stock/trends2/get?"
                    + "secid=" + secid
                    + "&fields1=f1,f2,f3,f4,f5,f6,f7,f8,f9,f10,f11,f12,f13"
                    + "&fields2=f51,f52,f53,f54,f55,f56,f57,f58";

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .header("Referer", "https://quote.eastmoney.com/")
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            String body = response.body();
            if (body != null && !body.isEmpty()) {
                JsonNode root = objectMapper.readTree(body);
                JsonNode data = root.path("data");
                if (!data.isMissingNode()) {
                    JsonNode trends = data.path("trends");
                    if (trends.isArray()) {
                        for (JsonNode trend : trends) {
                            String text = trend.asText("");
                            if (text.isEmpty()) continue;
                            String[] parts = text.split(",");
                            if (parts.length >= 6) {
                                Map<String, String> point = new LinkedHashMap<>();
                                point.put("time", parts[0]);
                                point.put("price", parts[1]);
                                point.put("avgPrice", parts.length > 2 ? parts[2] : parts[1]);
                                point.put("volume", parts[5]);
                                result.add(point);
                            }
                        }
                    }
                }
            }
            if (!result.isEmpty()) {
                log.info("Fetched {} trend points for {} from East Money", result.size(), secid);
                return result;
            }
        } catch (Exception e) {
            log.warn("East Money trend failed for {}, trying Tencent", secid);
        }

        // Fallback: Tencent minute data as trend
        try {
            List<Map<String, String>> minuteData = fetchMinuteFromTencent(secid);
            for (Map<String, String> m : minuteData) {
                Map<String, String> point = new LinkedHashMap<>();
                String dt = m.getOrDefault("date", "");
                String time = dt.contains(" ") ? dt.split(" ")[1] : dt;
                point.put("time", time);
                point.put("price", m.getOrDefault("close", "0"));
                point.put("avgPrice", m.getOrDefault("close", "0"));
                point.put("volume", m.getOrDefault("volume", "0"));
                result.add(point);
            }
            log.info("Fetched {} trend points for {} from Tencent", result.size(), secid);
        } catch (Exception e) {
            log.error("Failed to fetch trend for {} from all sources", secid, e);
        }
        return result;
    }

    private Integer mapFundType(String typeName) {
        if (typeName == null) return 0;
        if (typeName.contains("股票")) return 1;
        if (typeName.contains("混合")) return 2;
        if (typeName.contains("债券")) return 3;
        if (typeName.contains("货币")) return 4;
        if (typeName.contains("另类") || typeName.contains("商品")) return 5;
        if (typeName.contains("FOF") || typeName.contains("基金中基金")) return 6;
        if (typeName.contains("QDII") || typeName.contains("国际")) return 7;
        return 0;
    }

    private String getFundTypeName(String typeCode) {
        if (typeCode == null || typeCode.isBlank()) return "未知";
        return switch (typeCode) {
            case "1" -> "股票型";
            case "2" -> "混合型";
            case "3" -> "债券型";
            case "4" -> "货币型";
            case "5" -> "另类";
            case "6" -> "FOF";
            case "7" -> "QDII";
            case "8" -> "QDII";
            default -> "未知";
        };
    }

    @Override
    public List<Map<String, String>> fetchHotFunds(int limit) {
        // Return cached data if still fresh
        if (hotFundsCache != null && System.currentTimeMillis() - hotFundsCacheTime < HOT_FUNDS_CACHE_TTL_MS) {
            return hotFundsCache.size() > limit ? hotFundsCache.subList(0, limit) : hotFundsCache;
        }

        List<Map<String, String>> result = new ArrayList<>();
        int pageSize = 100;
        int pages = (limit + pageSize - 1) / pageSize;

        for (int page = 1; page <= pages; page++) {
            try {
                String url = String.format(
                        "http://fund.eastmoney.com/data/rankhandler.aspx?op=ph&dt=kf&ft=%s&rs=&gs=0&sc=%s&st=%s&pi=%d&pn=%d",
                        "all", "rzdf", "desc", page, pageSize);

                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                        .header("Referer", "http://fund.eastmoney.com/data/fundranking.html")
                        .timeout(Duration.ofSeconds(10))
                        .GET()
                        .build();

                HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
                String body = response.body();

                java.util.regex.Pattern dataPattern = java.util.regex.Pattern.compile("datas:\\[(.*?)\\]", java.util.regex.Pattern.DOTALL);
                java.util.regex.Matcher dataMatcher = dataPattern.matcher(body);

                if (dataMatcher.find()) {
                    String datasStr = dataMatcher.group(1);
                    java.util.regex.Pattern itemPattern = java.util.regex.Pattern.compile("\"([^\"]+)\"");
                    java.util.regex.Matcher itemMatcher = itemPattern.matcher(datasStr);

                    while (itemMatcher.find()) {
                        String row = itemMatcher.group(1);
                        String[] fields = row.split(",");
                        if (fields.length >= 10) {
                            Map<String, String> fund = new LinkedHashMap<>();
                            fund.put("fundCode", fields[0]);
                            fund.put("fundName", fields[1]);
                            String fundTypeCode = fields.length > 3 ? fields[3] : "";
                            fund.put("fundType", fundTypeCode);
                            fund.put("fundTypeName", getFundTypeName(fundTypeCode));
                            fund.put("dailyReturn", fields.length > 6 ? fields[6] : "");
                            fund.put("setupDate", fields.length > 4 ? fields[4] : "");
                            result.add(fund);
                        }
                    }
                }

                if (result.size() >= limit) break;
                Thread.sleep(200);
            } catch (Exception e) {
                log.debug("Failed to fetch hot funds page {}: {}", page, e.getMessage());
                break;
            }
        }

        // Update cache
        if (!result.isEmpty()) {
            hotFundsCache = result;
            hotFundsCacheTime = System.currentTimeMillis();
            log.info("Fetched {} hot funds from East Money", result.size());
        }

        return result.size() > limit ? result.subList(0, limit) : result;
    }
}
