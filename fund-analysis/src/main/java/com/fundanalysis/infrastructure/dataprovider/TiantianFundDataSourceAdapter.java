package com.fundanalysis.infrastructure.dataprovider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fundanalysis.application.port.FundDataSourcePort;
import com.fundanalysis.common.util.TradingDayUtil;
import com.fundanalysis.config.FundAnalysisProperties;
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

    /** 外部配置（指数代码映射、市场区域等，代码不写死业务数据） */
    private final FundAnalysisProperties fundAnalysisProperties;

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
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .sslContext(sslContext)
                    .build();
        } catch (Exception e) {
            log.warn("Failed to create custom SSL context, using default: {}", e.getMessage());
            return HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(30))
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .build();
        }
    }

    /** 大盘指数数据缓存，包含上证、深证、创业板等主要指数的实时行情 */
    private volatile List<Map<String, String>> marketIndexCache;
    /** 大盘指数缓存最近一次更新的时间戳（毫秒） */
    private volatile long marketIndexCacheTime = 0;
    /** 大盘指数缓存过期时间：3秒（后台调度器每5秒刷新一次，需小于调度间隔才能保证每次都真的抓取） */
    private static final long MARKET_CACHE_TTL_MS = 3_000;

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

    /** 热门基金缓存过期时间：5分钟（rankhandler 冷连接首次请求约 2s，调大 TTL 降低重拉频率） */
    private static final long HOT_FUNDS_CACHE_TTL_MS = 300_000;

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
    /** 基金全量历史净值数据接口地址（一次性返回成立以来所有净值，取代lsjz分页抓取） */
    private static final String PINGZHONGDATA_URL = "https://fund.eastmoney.com/pingzhongdata/%s.js";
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
                Integer fundType = mapFundType(typeName, name);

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
     * 按基金代码获取单只基金基本信息（用于按需补录）。
     * <p>
     * 从基金代码搜索 JavaScript 文件中匹配指定代码的行，
     * 解析出基金名称和类型后封装为 {@link FundInfo}。
     * </p>
     *
     * @param fundCode 基金代码（6位数字）
     * @return 基金基本信息，未找到或获取失败时返回 null
     */
    @Override
    public FundInfo fetchFundByCode(String fundCode) {
        log.info("Fetching fund info for {} by code search", fundCode);
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(FUND_LIST_URL))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            String body = response.body();

            Pattern pattern = Pattern.compile("\\[\"(\\d{6})\",\"([^\"]*)\",\"([^\"]*)\",\"([^\"]*)\"[^\\]]*\\]");
            Matcher matcher = pattern.matcher(body);

            while (matcher.find()) {
                String code = matcher.group(1);
                if (!fundCode.equals(code)) continue;

                String name = matcher.group(3);
                String typeName = matcher.group(4);
                Integer fundType = mapFundType(typeName, name);

                log.info("Found fund {}: {} ({})", code, name, typeName);
                return new FundInfo(
                        null, code, name, fundType, typeName,
                        null, null, null, null,
                        null, null, null, null, null,
                        1, null, null, null
                );
            }

            log.warn("Fund {} not found in East Money fund list", fundCode);
        } catch (Exception e) {
            log.error("Failed to fetch fund info for {}: {}", fundCode, e.getMessage());
        }
        return null;
    }

    /**
     * 获取指定基金的历史净值数据。
     * <p>
     * 调用东方财富 pingzhongdata 静态接口，单次 HTTP 请求即可返回基金成立以来的全部历史净值数据，
     * 取代原 lsjz 接口每页固定20条的分页抓取方式，将获取耗时从数秒级降至亚秒级。
     * </p>
     * <p>
     * 响应数据字段映射：
     * <ul>
     *   <li>Data_netWorthTrend -> 单位净值+日涨跌幅数组：x为毫秒时间戳，y为单位净值，equityReturn为日涨跌幅(%)</li>
     *   <li>Data_ACWorthTrend -> 累计净值数组：[时间戳, 累计净值]</li>
     * </ul>
     * </p>
     *
     * @param fundCode  基金代码（6位数字）
     * @param startDate 起始日期，获取该日期之后的净值数据；为 null 时获取所有历史数据
     * @return 净值数据列表，按日期降序排列（最新在前），获取失败时返回空列表
     */
    @Override
    public List<FundNav> fetchNavHistory(String fundCode, LocalDate startDate) {
        log.info("Fetching NAV history for fund {} via pingzhongdata", fundCode);
        List<FundNav> navList = new ArrayList<>();

        try {
            String url = String.format(PINGZHONGDATA_URL, fundCode);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("Referer", "http://fundf10.eastmoney.com/")
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .timeout(Duration.ofSeconds(10))
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            String js = response.body();

            String netWorthJson = extractJsArray(js, "Data_netWorthTrend");
            String acWorthJson = extractJsArray(js, "Data_ACWorthTrend");
            if (netWorthJson == null || netWorthJson.isEmpty()) {
                log.warn("No netWorthTrend data for fund {}", fundCode);
                return navList;
            }

            // 累计净值索引：日期 -> 累计净值
            Map<LocalDate, BigDecimal> cumNavMap = new HashMap<>();
            if (acWorthJson != null && !acWorthJson.isEmpty()) {
                JsonNode acArr = objectMapper.readTree(acWorthJson);
                for (JsonNode pair : acArr) {
                    if (pair.isArray() && pair.size() >= 2) {
                        long ts = pair.get(0).asLong();
                        BigDecimal cum = parseBigDecimal(pair.get(1).asText());
                        if (cum != null) {
                            cumNavMap.put(java.time.Instant.ofEpochMilli(ts)
                                    .atZone(java.time.ZoneId.of("Asia/Shanghai")).toLocalDate(), cum);
                        }
                    }
                }
            }

            JsonNode trendArr = objectMapper.readTree(netWorthJson);
            for (JsonNode item : trendArr) {
                JsonNode xNode = item.get("x");
                JsonNode yNode = item.get("y");
                if (xNode == null || yNode == null) continue;

                long ts = xNode.asLong();
                LocalDate navDate = java.time.Instant.ofEpochMilli(ts)
                        .atZone(java.time.ZoneId.of("Asia/Shanghai")).toLocalDate();

                if (startDate != null && navDate.isBefore(startDate)) continue;

                BigDecimal unitNav = parseBigDecimal(yNode.asText());
                if (unitNav == null) continue;

                BigDecimal cumNav = cumNavMap.get(navDate);
                BigDecimal dailyReturn = null;
                JsonNode retNode = item.get("equityReturn");
                if (retNode != null && !retNode.isNull()) {
                    dailyReturn = parseBigDecimal(retNode.asText());
                }

                navList.add(new FundNav(null, fundCode, navDate, unitNav, cumNav, dailyReturn, null));
            }

            // 按日期降序排列（最新在前），保持与原有接口返回顺序一致
            navList.sort((a, b) -> b.navDate().compareTo(a.navDate()));
            log.info("Fetched {} NAV records for fund {} in single request", navList.size(), fundCode);
        } catch (Exception e) {
            log.error("Failed to fetch NAV for fund {} via pingzhongdata", fundCode, e);
        }

        return navList;
    }

    /**
     * 从 JS 文件中提取指定变量的 JSON 数组内容。
     *
     * @param js      整个 JS 文件内容
     * @param varName 变量名（如 Data_netWorthTrend）
     * @return 正则提取出的数组 JSON 字符串（含方括号），变量不存在时返回 null
     */
    private String extractJsArray(String js, String varName) {
        Matcher m = Pattern.compile(Pattern.quote(varName) + "\\s*=\\s*(\\[[\\s\\S]*?\\]);")
                .matcher(js);
        return m.find() ? m.group(1) : null;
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
        return fetchHoldingsInternal(fundCode, reportDate, new HashSet<>());
    }

    private List<FundHolding> fetchHoldingsInternal(String fundCode, String reportDate, Set<String> visited) {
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
                List<FundHolding> qdiiResult = fetchQDIIHoldings(fundCode);
                if (!qdiiResult.isEmpty()) {
                    return qdiiResult;
                }
                // QDII 也无数据，可能是 ETF 联接基金，尝试穿透到目标 ETF 持仓
                return fetchFeederFundHoldings(fundCode, visited);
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

            if (holdings.isEmpty()) {
                // 标准/QDII 解析均无数据，可能是 ETF 联接基金，尝试穿透到目标 ETF 持仓
                return fetchFeederFundHoldings(fundCode, visited);
            }

            log.info("Fetched {} holdings for fund {}", holdings.size(), fundCode);
        } catch (Exception e) {
            log.error("Failed to fetch holdings for fund {}", fundCode, e);
        }

        return holdings;
    }

    /**
     * 获取 ETF 联接基金的穿透持仓数据。
     *
     * <p>ETF 联接基金（如 XX ETF 发起式联接）不直接持有股票，而是把绝大部分资产投资于其
     * 跟踪的目标 ETF（通常占 90% 以上），因此股票持仓接口返回空。此时通过东方财富移动端接口
     * 识别其目标 ETF 代码，并递归获取目标 ETF 的持仓数据，实现穿透展示。</p>
     *
     * @param fundCode 联接基金代码
     * @param visited  已访问基金代码集合，防止循环穿透
     * @return 穿透后的持仓数据列表，无关联 ETF 或获取失败时返回空列表
     */
    private List<FundHolding> fetchFeederFundHoldings(String fundCode, Set<String> visited) {
        try {
            if (!visited.add(fundCode)) {
                log.warn("Feeder fund penetration cycle detected for fund {}", fundCode);
                return Collections.emptyList();
            }

            String targetEtfCode = fetchFeederTargetEtfCode(fundCode);
            if (targetEtfCode == null || targetEtfCode.isEmpty()) {
                return Collections.emptyList();
            }

            log.info("Fund {} is an ETF feeder fund, penetrating target ETF {}", fundCode, targetEtfCode);

            List<FundHolding> etfHoldings = fetchHoldingsInternal(targetEtfCode, null, visited);
            if (etfHoldings.isEmpty()) {
                log.warn("Target ETF {} has no holdings for feeder fund {}", targetEtfCode, fundCode);
                return Collections.emptyList();
            }

            List<FundHolding> result = new ArrayList<>();
            for (FundHolding holding : etfHoldings) {
                result.add(new FundHolding(
                        null, fundCode, holding.reportDate(),
                        holding.stockCode(), holding.stockName(), holding.stockMarket(),
                        holding.holdingRatio(), holding.reportType()));
            }
            log.info("Penetrated {} holdings from ETF {} for feeder fund {}", result.size(), targetEtfCode, fundCode);
            return result;
        } catch (Exception e) {
            log.error("Failed to fetch feeder fund holdings for {}", fundCode, e);
            return Collections.emptyList();
        }
    }

    /**
     * 通过东方财富移动端接口查询联接基金关联的目标 ETF 代码。
     *
     * <p>接口：fundmobapi.eastmoney.com/FundMNewApi/FundMNInverstPosition
     * 响应中 {@code ETFCODE} 字段即为该联接基金投资的目标 ETF 代码（如 "159570"），
     * 普通基金无该字段。</p>
     *
     * @param fundCode 联接基金代码
     * @return 目标 ETF 代码；非联接基金或查询失败时返回 null
     */
    private String fetchFeederTargetEtfCode(String fundCode) {
        try {
            String url = String.format(
                    "https://fundmobapi.eastmoney.com/FundMNewApi/FundMNInverstPosition?FCODE=%s&deviceid=abc&plat=Iphone&product=EFund&version=6.5.5",
                    fundCode);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (iPhone; CPU iPhone OS 16_0 like Mac OS X)")
                    .header("Referer", "http://fund.eastmoney.com/")
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                log.warn("Failed to fetch target ETF for fund {}, status: {}", fundCode, response.statusCode());
                return null;
            }

            JsonNode root = objectMapper.readTree(response.body());
            JsonNode datas = root.path("Datas");
            String etfCode = datas.path("ETFCODE").asText("");
            if (etfCode.isEmpty()) {
                log.info("Fund {} is not an ETF feeder fund (no ETFCODE)", fundCode);
            }
            return etfCode.isEmpty() ? null : etfCode;
        } catch (Exception e) {
            log.warn("Failed to fetch target ETF code for fund {}: {}", fundCode, e.getMessage());
            return null;
        }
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

            // Pattern 1: 标准 HTML 表格格式（逐行匹配，避免跨列错位）
            Pattern qdiiRowPattern = Pattern.compile(
                    "<tr[^>]*>(.*?)</tr>", Pattern.DOTALL);
            Matcher rowMatcher = qdiiRowPattern.matcher(body);

            while (rowMatcher.find()) {
                String row = rowMatcher.group(1);
                // 股票代码：必须出现在 <a href> 文本中，防止匹配到无关字母
                Matcher codeMatcher = Pattern.compile(
                        "<a[^>]*>([A-Z]{1,5}|\\d{5,6})</a>").matcher(row);
                if (!codeMatcher.find()) continue;
                String stockCode = codeMatcher.group(1);

                // 股票名称：取第二个 <a> 的文本
                Matcher aMatcher = Pattern.compile("<a[^>]*>([^<]+)</a>").matcher(row);
                int aIndex = 0;
                String stockName = null;
                while (aMatcher.find()) {
                    if (aIndex == 1) { stockName = aMatcher.group(1).trim(); break; }
                    aIndex++;
                }
                if (stockName == null || stockName.isEmpty()) continue;

                // 持仓比例：取最后一个带 % 的数字
                BigDecimal ratio = null;
                Matcher ratioMatcher = Pattern.compile("<td[^>]*>\\s*([\\d.]+)%").matcher(row);
                while (ratioMatcher.find()) {
                    ratio = parseBigDecimal(ratioMatcher.group(1));
                }

                if (ratio != null && ratio.compareTo(BigDecimal.ZERO) > 0) {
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
                case NIGHT -> usSessionType = "NIGHT";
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
                    "https://fund.eastmoney.com/data/rankhandler.aspx?op=ph&dt=kf&ft=%s&rs=&gs=0&sc=%s&st=%s&pi=1&pn=%d",
                    fundType, sortField, sortType, pageSize);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .header("Referer", "https://fund.eastmoney.com/data/fundranking.html")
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
                        // rankhandler 接口不返回类型字段（fields[17] 是申购状态而非类型码），
                        // 新设 T/D/美元份额该字段为空会导致类型显示"未知"，故按基金名称关键词推断类型
                        String typeCode = String.valueOf(mapFundTypeByFundName(fields[1]));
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

        // Try Tencent rank API first (stable, no WAF issue), fallback to Eastmoney
        List<Map<String, String>> result = fetchSectorFromTencent(type);
        if (result.isEmpty()) {
            result = fetchSectorFromEastmoney(type);
        }

        if (!result.isEmpty()) {
            sectorCache.put(type, result);
            sectorCacheTime.put(type, System.currentTimeMillis());
            log.info("Fetched {} {} sectors", result.size(), type);
            return result;
        }

        // API failed or returned empty: return stale cache if available
        if (cached != null && !cached.isEmpty()) {
            log.info("Using stale cache for {} sectors ({} items)", type, cached.size());
            return cached;
        }
        return result;
    }

    @Override
    public Map<String, String> fetchMarketFundFlowSummary() {
        Map<String, String> empty = Map.of(
                "totalNetInflowWan", "0",
                "totalInflowWan", "0",
                "totalOutflowWan", "0",
                "snapshotDate", "");
        try {
            // 行业板块互斥且覆盖全部两市股票，主力资金字段求和即为全市场口径
            List<Map<String, String>> industries = fetchSectorPerformance("industry");
            if (industries == null || industries.isEmpty()) {
                return empty;
            }
            double netInflow = 0;
            double inflow = 0;
            double outflow = 0;
            for (Map<String, String> s : industries) {
                netInflow += parseWan(s.get("mainNetInflow"));
                inflow += parseWan(s.get("mainInflow"));
                outflow += parseWan(s.get("mainOutflow"));
            }
            String date = java.time.LocalDate.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd"));
            Map<String, String> result = new LinkedHashMap<>();
            result.put("totalNetInflowWan", String.valueOf(Math.round(netInflow)));
            result.put("totalInflowWan", String.valueOf(Math.round(inflow)));
            result.put("totalOutflowWan", String.valueOf(Math.round(outflow)));
            result.put("snapshotDate", date);
            log.info("两市主力资金汇总: 净流入{}万元 流入{}万元 流出{}万元",
                    Math.round(netInflow), Math.round(inflow), Math.round(outflow));
            return result;
        } catch (Exception e) {
            log.warn("Failed to fetch market fund flow summary: {}", e.getMessage());
            return empty;
        }
    }

    /** 解析资金字段（万元），"-" 或非法值按 0 处理 */
    private double parseWan(String raw) {
        if (raw == null) return 0;
        try {
            return Double.parseDouble(raw.trim());
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    /**
     * 从腾讯自选股获取板块行情（行业/概念板块，涨跌齐备，全量分页）。
     *
     * <p>接口：proxy.finance.qq.com/cgi/cgi-bin/rank/pt/getRank，本机稳定可用，
     * 不会像东财 push2 那样被 WAF 拦截。概念板块约 800+ 个，行业板块几十个。</p>
     */
    private List<Map<String, String>> fetchSectorFromTencent(String type) {
        List<Map<String, String>> result = new ArrayList<>();
        try {
            String boardType = "concept".equals(type) ? "gn" : "hy";
            int offset = 0;
            int total = Integer.MAX_VALUE;
            int maxIterations = 8; // 每页 200，最多拉取 1600 条，足以覆盖全部板块
            for (int i = 0; i < maxIterations && result.size() < total; i++) {
                String url = String.format(
                        "https://proxy.finance.qq.com/cgi/cgi-bin/rank/pt/getRank?board_type=%s&sort_type=priceRatio&direct=down&offset=%d&count=200",
                        boardType, offset);

                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                        .header("Referer", "https://gu.qq.com/")
                        .header("Accept", "application/json, text/plain, */*")
                        .timeout(Duration.ofSeconds(5))
                        .GET()
                        .build();

                HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
                String body = response.body();
                if (body == null || body.isBlank()) break;
                JsonNode root = objectMapper.readTree(body);
                JsonNode data = root.get("data");
                if (data == null) break;
                if (data.has("total")) {
                    total = data.get("total").asInt();
                }
                JsonNode list = data.get("rank_list");
                if (list == null || !list.isArray() || list.isEmpty()) break;
                int before = result.size();
                for (JsonNode item : list) {
                    Map<String, String> sector = new LinkedHashMap<>();
                    sector.put("code", item.has("code") ? item.get("code").asText() : "");
                    sector.put("name", item.has("name") ? item.get("name").asText() : "");
                    sector.put("price", item.has("zxj") ? item.get("zxj").asText() : "-");
                    sector.put("changePct", item.has("zdf") ? item.get("zdf").asText() : "-");
                    sector.put("changeAmt", item.has("zd") ? item.get("zd").asText() : "-");
                    // 主力资金流向（单位：万元，腾讯接口返回，正数净流入/负数净流出）
                    sector.put("mainNetInflow", item.has("zljlr") ? item.get("zljlr").asText() : "-");
                    sector.put("mainInflow", item.has("zllr") ? item.get("zllr").asText() : "-");
                    sector.put("mainOutflow", item.has("zllc") ? item.get("zllc").asText() : "-");
                    sector.put("turnoverRate", item.has("hsl") ? item.get("hsl").asText() : "-");
                    // 领涨股信息（可选，用于前端增强展示）
                    JsonNode lzg = item.get("lzg");
                    if (lzg != null && lzg.has("name")) {
                        sector.put("leader", lzg.get("name").asText());
                    }
                    result.add(sector);
                }
                if (result.size() == before) break; // 本页无新数据，防止死循环
                offset += list.size();
            }
        } catch (Exception e) {
            log.warn("Failed to fetch {} sector performance from Tencent: {}", type, e.getMessage());
        }
        return result;
    }

    /** 从东方财富获取板块行情（东财 push2 接口，可能被 WAF 拦截，作为兜底） */
    private List<Map<String, String>> fetchSectorFromEastmoney(String type) {
        List<Map<String, String>> result = new ArrayList<>();
        try {
            String fs = "concept".equals(type) ? "m:90+t:3" : "m:90+t:2";
            // 分页拉取全量板块，避免只取到涨幅榜前列而漏掉下跌板块
            int page = 1;
            int total = Integer.MAX_VALUE;
            int maxPages = 10; // 每页最多 200 条，10 页足够覆盖全部板块（含下跌板块）
            while (page <= maxPages && result.size() < total) {
                String url = String.format(
                        "https://push2.eastmoney.com/api/qt/clist/get?pn=%d&pz=200&po=1&np=1&fltt=2&invt=2&fid=f3&fs=%s&fields=f2,f3,f4,f12,f14",
                        page, fs);

                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")
                        .header("Referer", "https://quote.eastmoney.com/")
                        .header("Accept", "application/json, text/plain, */*")
                        .timeout(Duration.ofSeconds(5))
                        .GET()
                        .build();

                HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
                String body = response.body();
                if (body == null || body.isBlank()) break;
                JsonNode root = objectMapper.readTree(body);
                JsonNode data = root.get("data");
                if (data == null) break;
                if (data.has("total")) {
                    total = data.get("total").asInt();
                }
                JsonNode diff = data.get("diff");
                if (diff == null || diff.isEmpty()) break;
                int before = result.size();
                for (JsonNode item : diff) {
                    Map<String, String> sector = new LinkedHashMap<>();
                    sector.put("code", item.has("f12") ? item.get("f12").asText() : "");
                    sector.put("name", item.has("f14") ? item.get("f14").asText() : "");
                    sector.put("price", item.has("f2") ? item.get("f2").asText() : "-");
                    sector.put("changePct", item.has("f3") ? item.get("f3").asText() : "-");
                    sector.put("changeAmt", item.has("f4") ? item.get("f4").asText() : "-");
                    // 资金字段占位（东财本环境常被拦截，且 fields 未请求资金数据，统一以 "-" 兜底）
                    sector.put("mainNetInflow", "-");
                    sector.put("mainInflow", "-");
                    sector.put("mainOutflow", "-");
                    sector.put("turnoverRate", "-");
                    result.add(sector);
                }
                if (result.size() == before) break; // 本页无新数据，防止死循环
                page++;
            }
        } catch (Exception e) {
            log.warn("Failed to fetch {} sector performance from Eastmoney: {}", type, e.getMessage());
        }
        return result;
    }

    @Override
    public List<Map<String, String>> fetchMarketIndices() {
        if (marketIndexCache != null && System.currentTimeMillis() - marketIndexCacheTime < MARKET_CACHE_TTL_MS) {
            return marketIndexCache;
        }

        // 期望的全市场指数 secid 来自外部配置（fund.analysis.index-code.expected-secids），代码不写死具体指数
        Set<String> expectedIndexSecids = new HashSet<>(fundAnalysisProperties.getIndexCode().getExpectedSecids());
        List<Map<String, String>> result = new ArrayList<>();

        // 腾讯首次尝试：一次请求即可拿到全部指数，本机约 300ms 稳定返回
        Set<String> missingSecids = new HashSet<>(expectedIndexSecids);
        try {
            List<Map<String, String>> tencentResult = fetchMarketIndicesFromTencent();
            if (!tencentResult.isEmpty()) {
                Set<String> fetchedSecids = new HashSet<>();
                for (Map<String, String> index : tencentResult) {
                    result.add(index);
                    fetchedSecids.add(index.get("secid"));
                }
                missingSecids.removeAll(fetchedSecids);
                if (missingSecids.isEmpty()) {
                    log.info("Fetched all {} market indices from Tencent (primary)", result.size());
                } else {
                    log.info("Fetched {} market indices from Tencent, still missing {}: {}",
                            result.size(), missingSecids.size(), missingSecids);
                }
            }
        } catch (Exception e) {
            log.warn("Tencent market indices failed, trying East Money: {}", e.getMessage());
        }

        // 海外指数（如韩国 KOSPI）优先用新浪补充（快且稳定，约 100ms），
        // 避免进入东财补充后被 WAF 拦截还要白等重试；
        // 海外指数定义来自外部配置（fund.analysis.index-code.overseas-indices）
        for (FundAnalysisProperties.IndexMapping overseas : fundAnalysisProperties.getIndexCode().getOverseasIndices()) {
            String overseasSecid = overseas.getTarget();
            if (missingSecids.contains(overseasSecid)) {
                try {
                    List<Map<String, String>> overseasList = fetchOverseasIndicesFromSina();
                    boolean hasOverseas = overseasList.stream().anyMatch(i -> overseasSecid.equals(i.get("secid")));
                    if (hasOverseas) {
                        result.addAll(overseasList);
                        missingSecids.remove(overseasSecid);
                    }
                } catch (Exception ex) {
                    log.warn("Failed to fetch overseas index {} via Sina: {}", overseasSecid, ex.getMessage());
                }
            }
        }

        // 缺失的指数用东财补充（本机被 WAF 拦截时仅作兜底，正常情况下东财即可覆盖）
        if (!missingSecids.isEmpty()) {
            Set<String> stillMissing = new HashSet<>(missingSecids);
            try {
                String url = "https://push2.eastmoney.com/api/qt/ulist.np/get?fltt=2&invt=2"
                        + "&fields=f2,f3,f4,f6,f12,f13,f14"
                        + "&secids=" + String.join(",", missingSecids);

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
                            String market = item.has("f13") ? item.get("f13").asText() : "";
                            String code = item.has("f12") ? item.get("f12").asText() : "";
                            String secid = market + "." + code;
                            if (!missingSecids.contains(secid)) continue;
                            Map<String, String> index = new LinkedHashMap<>();
                            index.put("secid", secid);
                            index.put("code", code);
                            index.put("name", item.has("f14") ? item.get("f14").asText() : "");
                            index.put("price", item.has("f2") ? item.get("f2").asText() : "-");
                            index.put("changePct", item.has("f3") ? item.get("f3").asText() : "-");
                            index.put("changeAmt", item.has("f4") ? item.get("f4").asText() : "-");
                            // f6 为成交额：A股指数（市场 1/0）返回单位是万元，海外指数（市场 100/124）单位及量级与A股不一致，
                            // 值会异常巨大（如美股数十万亿），统一置空避免前端误展示或误汇总
                            String amount = item.has("f6") ? item.get("f6").asText() : "-";
                            if ("100".equals(market) || "124".equals(market)) {
                                amount = "-";
                            }
                            index.put("amount", amount);
                            result.add(index);
                            stillMissing.remove(secid);
                        }
                    }
                }
                if (!stillMissing.isEmpty()) {
                    log.info("Filled {} indices from East Money, still missing {}: {}",
                            missingSecids.size() - stillMissing.size(), stillMissing.size(), stillMissing);
                } else {
                    log.info("Filled all missing indices from East Money");
                }
            } catch (Exception e) {
                log.warn("East Money market API failed: {}", e.getMessage());
            }
        }

        if (!result.isEmpty()) {
            // A股成交额统计指数 secid 集合来自外部配置（fund.analysis.index-code.cn-amount-secids），
            // 为上榜指数统一标记 cnAmount=true，供前端汇总沪深两市实时成交额使用
            Set<String> cnAmountSecids = new HashSet<>(fundAnalysisProperties.getIndexCode().getCnAmountSecids());
            for (Map<String, String> index : result) {
                index.put("cnAmount", cnAmountSecids.contains(index.get("secid")) ? "true" : "false");
            }
            marketIndexCache = result;
            marketIndexCacheTime = System.currentTimeMillis();
        }

        return result;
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
        // 新浪财经对单个海外指数请求快速稳定（本机已验证可达，约 100ms 内返回），
        // 东财 push2 接口在本机环境会被 WAF 拦截且自带 2 次重试等待，故先新浪、东财仅兜底。
        List<Map<String, String>> result2 = fetchOverseasIndicesFromSinaFallback();
        if (!result2.isEmpty()) {
            return result2;
        }

        // 海外指数定义来自外部配置（fund.analysis.index-code.overseas-indices）
        List<FundAnalysisProperties.IndexMapping> overseasMappings = fundAnalysisProperties.getIndexCode().getOverseasIndices();
        List<Map<String, String>> result = new ArrayList<>();

        // 使用 OkHttp（与 AI 模块相同），解决 Windows SSL/TLS 握手问题
        okhttp3.OkHttpClient okClient = getOrCreateOkHttpClient();

        for (FundAnalysisProperties.IndexMapping indexInfo : overseasMappings) {
            String secid = indexInfo.getTarget();
            String code = indexInfo.getTarget().split("\\.").length > 1
                    ? indexInfo.getTarget().split("\\.")[1] : indexInfo.getTarget();
            String name = indexInfo.getName();
            // 重试最多 2 次（东方财富 API 连接不稳定）
            for (int retry = 0; retry < 2; retry++) {
                try {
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
                    index.put("secid", secid);
                    index.put("code", code);
                    index.put("name", name);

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
                    log.warn("Retry {}/2 failed to fetch {} from East Money: {}", retry + 1, name, e.getMessage());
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
     * @return 海外指数（如韩国KOSPI）行情
     */
    private List<Map<String, String>> fetchOverseasIndicesFromSinaFallback() {
        List<Map<String, String>> result = new ArrayList<>();
        // 海外指数（新浪代码 → 东财 secid + 名称）来自外部配置（fund.analysis.index-code.overseas-indices），
        // 代码不写死具体指数
        List<FundAnalysisProperties.IndexMapping> overseasMappings = fundAnalysisProperties.getIndexCode().getOverseasIndices();
        if (overseasMappings.isEmpty()) return result;

        // 新浪接口使用 code 字段（如 b_KOSPI）；其余字段从配置映射读取
        String[][] indices = new String[overseasMappings.size()][3];
        for (int i = 0; i < overseasMappings.size(); i++) {
            FundAnalysisProperties.IndexMapping m = overseasMappings.get(i);
            indices[i][0] = m.getCode();
            indices[i][1] = m.getTarget();
            indices[i][2] = m.getName();
        }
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

        // 腾讯指数代码及其 secid/名称映射全部来自外部配置（fund.analysis.index-code.tencent-mappings），
        // 代码不写死具体指数及展示名称
        List<FundAnalysisProperties.IndexMapping> mappings = fundAnalysisProperties.getIndexCode().getTencentMappings();
        if (mappings.isEmpty()) return result;

        String codes = mappings.stream()
                .map(FundAnalysisProperties.IndexMapping::getCode)
                .collect(Collectors.joining(","));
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
        // 由外部配置构建 secid 与展示名称映射
        Map<String, String> secidMap = new HashMap<>();
        Map<String, String> nameMap = new HashMap<>();
        for (FundAnalysisProperties.IndexMapping m : mappings) {
            secidMap.put(m.getCode(), m.getTarget());
            nameMap.put(m.getCode(), m.getName() != null && !m.getName().isBlank() ? m.getName() : m.getCode());
        }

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
            // 腾讯 f37 字段对海外指数返回的量级与A股不一致（如美股数十万亿），统一置空避免前端误展示或误汇总
            String amount = f.length > 37 ? f[37] : "-";
            String market = secid.contains(".") ? secid.substring(0, secid.indexOf(".")) : "";
            if ("100".equals(market) || "124".equals(market)) {
                amount = "-";
            }
            index.put("amount", amount);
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

        // 腾讯 fqkline 快速稳定，东财 push2his 在本机被 WAF 拦截，故腾讯优先、东财仅作兜底
        List<Map<String, String>> result = new ArrayList<>();
        try {
            result = fetchKlineFromTencent(secid, days);
            if (!result.isEmpty()) {
                klineCache.put(cacheKey, new CachedKline(result, System.currentTimeMillis()));
                log.info("Fetched {} kline records for {} ({} days)", result.size(), secid, days);
                return result;
            }
        } catch (Exception e) {
            log.warn("Tencent kline failed for {}: {}", secid, e.getMessage());
        }

        // 兜底：East Money（本机常被 WAF 拦截，仅当腾讯异常时使用）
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
                    .timeout(Duration.ofSeconds(3))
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
            log.warn("East Money kline failed for {}: {}", secid, e.getMessage());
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

    /**
     * 东财 secid → 腾讯代码 映射来自外部配置（fund.analysis.index-code.secid-to-tencent），
     * 用于分时/分钟/K线等腾讯 API，代码不写死具体指数映射
     */
    private String toTencentCode(String secid) {
        return fundAnalysisProperties.getIndexCode().getSecidToTencent().stream()
                .filter(m -> secid.equals(m.getCode()))
                .map(FundAnalysisProperties.IndexMapping::getTarget)
                .findFirst()
                .orElse(secid);
    }

    /**
     * 东财 secid → 同花顺指数代码（hs_ 前缀）来自外部配置（fund.analysis.index-code.secid-to-ths），
     * 暂无映射时返回空串，代码不写死具体映射
     */
    private String toThsCode(String secid) {
        return fundAnalysisProperties.getIndexCode().getSecidToThs().stream()
                .filter(m -> secid.equals(m.getCode()))
                .map(FundAnalysisProperties.IndexMapping::getTarget)
                .findFirst()
                .orElse(null);
    }

    @Override
    public List<Map<String, String>> fetchMarketIndexDailyAmounts(String secid) {
        // 日线成交额属于盘后静态数据（盘中也可能不含当日记录），两次外部调用合计约 1s。
        // 5日/60日均额依赖的是历史全天数据，分钟级缓存对准确性无影响且可避免每次 Redis 过期后重拉。
        String cacheKey = secid + ":daily";
        CachedKline cached = klineCache.get(cacheKey);
        if (cached != null && System.currentTimeMillis() - cached.timestamp() < KLINE_CACHE_TTL_MS) {
            return cached.data();
        }

        String thsCode = toThsCode(secid);
        if (thsCode == null) {
            log.warn("No THS mapping for secid {}, skip daily amounts", secid);
            return new ArrayList<>();
        }
        List<Map<String, String>> result = new ArrayList<>();
        try {
            String url = "https://d.10jqka.com.cn/v6/line/" + thsCode + "/01/last.js";

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .header("Referer", "http://www.10jqka.com.cn/")
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            String body = response.body();
            if (body == null || body.isBlank()) return result;

            int jsonStart = body.indexOf('{');
            int jsonEnd = body.lastIndexOf('}');
            if (jsonStart < 0 || jsonEnd <= jsonStart) return result;
            String json = body.substring(jsonStart, jsonEnd + 1);
            JsonNode root = objectMapper.readTree(json);
            JsonNode data = root.path("data");
            if (!data.isTextual() || data.asText().isBlank()) return result;

            // 每条格式: 日期,开,高,低,收,成交量(手),成交额(元),涨跌幅,...
            for (String line : data.asText().split(";")) {
                if (line.isBlank()) continue;
                String[] parts = line.split(",");
                if (parts.length < 7) continue;
                String rawDate = parts[0].trim();
                if (rawDate.length() != 8) continue;
                String isoDate = rawDate.substring(0, 4) + "-" + rawDate.substring(4, 6) + "-" + rawDate.substring(6, 8);
                String close = parts[4].trim();
                String amount = parts[6].trim();
                Map<String, String> day = new LinkedHashMap<>();
                day.put("date", isoDate);
                day.put("close", close);
                day.put("amount", amount);
                result.add(day);
            }
            log.info("Fetched {} daily amount records for {} via THS ({})", result.size(), secid, thsCode);
            if (!result.isEmpty()) {
                klineCache.put(cacheKey, new CachedKline(result, System.currentTimeMillis()));
            }
        } catch (Exception e) {
            log.warn("THS daily amounts failed for {}: {}", secid, e.getMessage());
        }
        return result;
    }

    @Override
    public List<Map<String, String>> fetchMarketIndexMinuteKline(String secid) {
        // 腾讯 minute/query 快速稳定（约 300ms），东财 push2his 在本机被 WAF 拦截需超时等待约 5s，
        // 故腾讯优先、东财仅作兜底。
        List<Map<String, String>> result = new ArrayList<>();
        try {
            result = fetchMinuteFromTencent(secid);
            if (!result.isEmpty()) {
                log.info("Fetched {} minute kline records for {} from Tencent", result.size(), secid);
                return result;
            }
        } catch (Exception e) {
            log.warn("Tencent minute kline failed for {}, trying East Money", secid);
        }

        // 兜底：East Money push2his（本机常被 WAF 拦截，仅当腾讯异常时使用）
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
                    .timeout(Duration.ofSeconds(3))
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
            }
        } catch (Exception e) {
            log.warn("East Money minute kline failed for {}: {}", secid, e.getMessage());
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
                    .timeout(Duration.ofSeconds(3))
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
    public List<Map<String, String>> fetchMarketIndexTrendDays(String secid, int days) {
        // 内存缓存：历史分时数据（含上一交易日）相对固定，5 分钟 TTL 可避免 Redis 30s 过期后重拉腾讯接口，
        // 显著降低成交量对比接口的冷请求耗时
        String cacheKey = secid + ":trenddays";
        CachedKline cached = klineCache.get(cacheKey);
        if (cached != null && System.currentTimeMillis() - cached.timestamp() < KLINE_CACHE_TTL_MS) {
            return cached.data();
        }
        // Tencent day/query 是本机网络环境下唯一稳定快速的数据源（约 300ms），
        // 而东财 push2 trends2 常被 WAF 拦截需超时等待约 1s，故腾讯优先、东财仅作兜底。
        List<Map<String, String>> result = fetchTrendDaysFromTencent(secid);
        if (!result.isEmpty()) {
            klineCache.put(cacheKey, new CachedKline(result, System.currentTimeMillis()));
            log.info("Fetched {} multi-day trend points for {} ({} days) via Tencent", result.size(), secid, days);
            return result;
        }
        // 兜底：East Money trends2（返回数据天数更多，仅当腾讯异常时使用）
        try {
            String url = "https://push2.eastmoney.com/api/qt/stock/trends2/get?"
                    + "secid=" + secid
                    + "&fields1=f1,f2,f3,f4,f5,f6,f7,f8,f9,f10,f11,f12,f13"
                    + "&fields2=f51,f52,f53,f54,f55,f56,f57,f58"
                    + "&ndays=" + Math.max(1, days);

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .header("Referer", "https://quote.eastmoney.com/")
                    .timeout(Duration.ofSeconds(3))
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
                            // 每行格式: 时间,最新价,均价,涨跌,涨跌幅,成交量,成交额,...
                            String[] parts = text.split(",");
                            if (parts.length >= 7) {
                                Map<String, String> point = new LinkedHashMap<>();
                                String timeField = parts[0].trim();
                                if (!timeField.isEmpty()) {
                                    // ndays>1 时时间形如 "2026-12-18 09:30"，单日可能为 "09:30"
                                    if (timeField.contains(" ")) {
                                        int sp = timeField.indexOf(' ');
                                        point.put("date", timeField.substring(0, sp));
                                        point.put("time", timeField.substring(sp + 1));
                                    } else {
                                        point.put("date", LocalDate.now().format(DateTimeFormatter.ISO_LOCAL_DATE));
                                        point.put("time", timeField);
                                    }
                                    point.put("price", parts[1]);
                                    point.put("avgPrice", parts[2]);
                                    point.put("volume", parts[5]);
                                    point.put("amount", parts[6]);
                                    result.add(point);
                                }
                            }
                        }
                    }
                }
            }
            log.info("Fetched {} multi-day trend points for {} ({} days) via East Money", result.size(), secid, days);
        } catch (Exception e) {
            log.warn("East Money multi-day trend failed for {}: {}", secid, e.getMessage());
        }
        return result;
    }

    /**
     * Fetch intraday trend data for the last few trading days from Tencent day/query.
     *
     * <p>腾讯 day/query 接口一次返回最近约 5 个交易日的完整分时数据，
     * 每条格式为 {@code HHMM price volume amount}，其中 amount 为当日累计成交额（元），
     * 与东财 trends2 的多日数据结构不同但口径一致（均为累计值，直接取目标时刻最后一条即可）。</p>
     *
     * @param secid East Money index secid, e.g. "1.000001"
     * @return list of {date (yyyy-MM-dd), time (HH:mm), price, avgPrice, volume, amount}
     */
    private List<Map<String, String>> fetchTrendDaysFromTencent(String secid) {
        List<Map<String, String>> result = new ArrayList<>();
        try {
            String code = toTencentCode(secid);
            String url = "https://web.ifzq.gtimg.cn/appstock/app/day/query?code=" + code;

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0")
                    .header("Referer", "http://gu.qq.com/")
                    .timeout(Duration.ofSeconds(5))
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            String body = response.body();
            if (body == null || body.isBlank()) return result;

            int jsonStart = body.indexOf('{');
            if (jsonStart < 0) return result;
            String json = body.substring(jsonStart);
            JsonNode root = objectMapper.readTree(json);
            // Response: {"code":0,"data":{"sh000001":{"data":[{"date":"20261218","data":["0930 price vol amount",...]},...]}}}
            JsonNode days = root.path("data").path(code).path("data");
            if (!days.isArray()) return result;

            for (JsonNode dayNode : days) {
                String rawDate = dayNode.path("date").asText("");
                if (rawDate.length() != 8) continue;
                String isoDate = rawDate.substring(0, 4) + "-" + rawDate.substring(4, 6) + "-" + rawDate.substring(6, 8);
                JsonNode dayData = dayNode.path("data");
                if (!dayData.isArray()) continue;
                for (JsonNode item : dayData) {
                    String line = item.asText("");
                    if (line.isEmpty()) continue;
                    String[] parts = line.split(" ");
                    if (parts.length < 4) continue;
                    // Format: "HHMM price volume amount"
                    String time = parts[0];
                    String price = parts[1];
                    String vol = parts[2];
                    String amt = parts[3];
                    if (time.length() == 4) {
                        time = time.substring(0, 2) + ":" + time.substring(2);
                    }
                    Map<String, String> point = new LinkedHashMap<>();
                    point.put("date", isoDate);
                    point.put("time", time);
                    point.put("price", price);
                    point.put("avgPrice", price);
                    point.put("volume", vol);
                    point.put("amount", amt);
                    result.add(point);
                }
            }
            log.info("Tencent day/query returned {} points for {}", result.size(), secid);
        } catch (Exception e) {
            log.warn("Tencent multi-day trend failed for {}: {}", secid, e.getMessage());
        }
        return result;
    }

    @Override
    public List<Map<String, String>> fetchMarketIndexTrend(String secid) {
        // 腾讯 minute/query 快速稳定（约 300ms），东财 trends2 在本机被 WAF 拦截需超时等待约 1s，
        // 故腾讯优先、东财仅作兜底。
        List<Map<String, String>> result = new ArrayList<>();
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
            if (!result.isEmpty()) {
                log.info("Fetched {} trend points for {} from Tencent", result.size(), secid);
                return result;
            }
        } catch (Exception e) {
            log.warn("Tencent trend failed for {}, trying East Money", secid);
        }

        // 兜底：East Money trends2
        try {
            String url = "https://push2.eastmoney.com/api/qt/stock/trends2/get?"
                    + "secid=" + secid
                    + "&fields1=f1,f2,f3,f4,f5,f6,f7,f8,f9,f10,f11,f12,f13"
                    + "&fields2=f51,f52,f53,f54,f55,f56,f57,f58";

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                    .header("Referer", "https://quote.eastmoney.com/")
                    .timeout(Duration.ofSeconds(3))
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
            }
        } catch (Exception e) {
            log.error("Failed to fetch trend for {} from all sources", secid, e);
        }
        return result;
    }

    private Integer mapFundType(String typeName, String fundName) {
        if (typeName == null || typeName.isBlank()) return mapFundTypeByFundName(fundName);
        String t = typeName;
        // 一级类型优先
        if (t.contains("货币")) return 4;
        if (t.contains("另类") || t.contains("REIT") || t.contains("Reits")) return 5;
        if (t.contains("FOF") || t.contains("基金中基金")) return 6;
        if (t.contains("QDII") || t.contains("国际") || t.contains("美元")) return 7;
        if (t.contains("固收") || t.contains("信用债") || t.contains("债券")) return 3;
        if (t.contains("股票")) return 1;
        if (t.contains("混合")) return 2;
        // 复合子类型：根据基金名称辅助判断
        String n = fundName == null ? "" : fundName;
        if (t.contains("指数") || t.contains("ETF") || t.contains("量化") || t.contains("主题")) {
            if (n.contains("黄金") || n.contains("白银") || n.contains("原油") || n.contains("豆粕")
                    || n.contains("期货") || n.contains("商品") || n.contains("REIT")) {
                return 5;
            }
            if (n.contains("债") || n.contains("国开") || n.contains("政金") || n.contains("农发")
                    || n.contains("利率") || n.contains("存单") || n.contains("短融") || n.contains("信用")) {
                return 3;
            }
            if (n.contains("混合") || n.contains("FOF")) {
                return 2;
            }
            // 指数型/ETF/主题基金默认为股票型
            return 1;
        }
        return mapFundTypeByFundName(fundName);
    }

    private Integer mapFundTypeByFundName(String fundName) {
        if (fundName == null || fundName.isBlank()) return 0;
        String n = fundName;
        // QDII 优先：官方类型名形如 "QDII-混合偏股"/"指数型-海外股票"，
        // 名称中含 QDII/美元/海外/全球 的按 QDII（7）归类，否则 QDII-混合基金会误判为混合型
        if (n.contains("QDII") || n.contains("美元") || n.contains("海外") || n.contains("全球")) {
            return 7;
        }
        if (n.contains("黄金") || n.contains("白银") || n.contains("原油") || n.contains("豆粕")
                || n.contains("期货") || n.contains("商品") || n.contains("REIT")) {
            return 5;
        }
        if (n.contains("混合")) return 2;
        if (n.contains("债") || n.contains("国开") || n.contains("政金") || n.contains("农发")
                || n.contains("利率") || n.contains("存单") || n.contains("短融") || n.contains("信用")) {
            return 3;
        }
        if (n.contains("货币")) return 4;
        if (n.contains("FOF")) return 6;
        if (n.contains("指数") || n.contains("ETF") || n.contains("量化") || n.contains("股票")) {
            return 1;
        }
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
            case "0" -> "未分类";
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
        // rankhandler 响应时间与 pn 成正比（pn=100 需约 2.6s，pn=20 仅需几百 ms），
        // 因此按实际需要的 limit 请求，避免一次性拉取超量数据拖慢首屏
        int pageSize = Math.max(1, Math.min(limit, 100));
        int pages = 1;

        for (int page = 1; page <= pages; page++) {
            try {
                // 使用 HTTPS 访问东方财富排行接口：HTTP 明文请求会触发风控返回"无访问权限"
                String url = String.format(
                        "https://fund.eastmoney.com/data/rankhandler.aspx?op=ph&dt=kf&ft=%s&rs=&gs=0&sc=%s&st=%s&pi=%d&pn=%d",
                        "all", "rzdf", "desc", page, pageSize);

                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(url))
                        .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36")
                        .header("Referer", "https://fund.eastmoney.com/data/fundranking.html")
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
                            // rankhandler 接口不返回类型字段（fields[3] 是净值日期而非类型码），
                            // 按基金名称关键词推断类型，避免 T/D/美元份额类型显示"未知"
                            String fundTypeCode = String.valueOf(mapFundTypeByFundName(fields[1]));
                            fund.put("fundType", fundTypeCode);
                            fund.put("fundTypeName", getFundTypeName(fundTypeCode));
                            fund.put("dailyReturn", fields.length > 6 ? fields[6] : "");
                            // fields[3] 是净值日期，fields[16] 才是成立日期
                            fund.put("navDate", fields.length > 3 ? fields[3] : "");
                            fund.put("setupDate", fields.length > 16 ? fields[16] : "");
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