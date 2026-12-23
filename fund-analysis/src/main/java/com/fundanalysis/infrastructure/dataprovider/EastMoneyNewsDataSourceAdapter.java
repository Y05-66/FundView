package com.fundanalysis.infrastructure.dataprovider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.net.ssl.SSLContext;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 东方财富 7x24 财经快讯数据源适配器
 * <p>
 * 提供"消息面"数据源：实时财经快讯（政策、产业、公司、国际市场等），
 * 供 AI 选基等场景结合当前消息面进行上涨潜力分析。
 * </p>
 * <p>
 * 数据源为东方财富 np-listapi（getFastNewsList 接口），无需鉴权、无需签名参数。
 * 每条快讯携带摘要文本和关联板块代码（stockList，形如 "90.BKxxxx"，东财板块内码），
 * 可由上层映射为板块名称。采用 10 分钟内存缓存避免高频调用触发限流。
 * </p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EastMoneyNewsDataSourceAdapter {

    /**
     * 快讯列表接口。参数：pageSize 请求条数；req_trace 为随机请求跟踪串（服务端必填）。
     */
    private static final String FAST_NEWS_URL_TEMPLATE =
            "https://np-listapi.eastmoney.com/comm/web/getFastNewsList"
                    + "?client=web&biz=web_724&fastColumn=102&sortEnd=&pageSize=%d&req_trace=%s";

    /** 无关联板块时的降级处理标记（不做额外校验） */
    private static final String USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";

    /** 快讯缓存过期时间：10 分钟 */
    private static final long NEWS_CACHE_TTL_MS = 600_000;

    private final ObjectMapper objectMapper;

    /** 全局共享 HttpClient（兼容东方财富的 TLS 握手情况） */
    private static final HttpClient HTTP_CLIENT = createHttpClient();

    private volatile List<Map<String, String>> newsCache;
    private volatile long newsCacheTime = 0;

    private static HttpClient createHttpClient() {
        try {
            SSLContext sslContext = SSLContext.getInstance("TLS");
            sslContext.init(null, new javax.net.ssl.TrustManager[]{
                new javax.net.ssl.X509TrustManager() {
                    public java.security.cert.X509Certificate[] getAcceptedIssuers() { return null; }
                    public void checkClientTrusted(java.security.cert.X509Certificate[] certs, String authType) {}
                    public void checkServerTrusted(java.security.cert.X509Certificate[] certs, String authType) {}
                }
            }, new java.security.SecureRandom());
            log.warn("东方财富快讯适配器已禁用 SSL 证书验证（仅用于公开资讯数据）。");
            return HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(10))
                    .followRedirects(HttpClient.Redirect.NORMAL)
                    .sslContext(sslContext)
                    .build();
        } catch (Exception e) {
            log.warn("创建快讯 HttpClient 失败，使用默认配置: {}", e.getMessage());
            return HttpClient.newBuilder()
                    .connectTimeout(Duration.ofSeconds(10))
                    .build();
        }
    }

    /**
     * 获取最新财经快讯
     *
     * @param limit 需要的条数（底层按 max(limit,30) 拉取以便过滤）
     * @return 快讯列表，每条含：time（showTime）、title、summary、sectors（关联板块 secid 列表，可空）
     */
    public List<Map<String, String>> fetchMarketNews(int limit) {
        if (newsCache != null && System.currentTimeMillis() - newsCacheTime < NEWS_CACHE_TTL_MS) {
            return newsCache;
        }

        int pageSize = Math.max(limit, 30);
        String url = String.format(FAST_NEWS_URL_TEMPLATE, pageSize,
                UUID.randomUUID().toString().replace("-", ""));

        List<Map<String, String>> result = new ArrayList<>();
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(url))
                    .header("User-Agent", USER_AGENT)
                    .header("Referer", "https://finance.eastmoney.com/")
                    .header("Accept", "application/json, text/plain, */*")
                    .timeout(Duration.ofSeconds(15))
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            JsonNode root = objectMapper.readTree(response.body());
            JsonNode data = root.get("data");
            if (data != null && data.has("fastNewsList")) {
                for (JsonNode item : data.get("fastNewsList")) {
                    if (item == null || !item.has("summary")) {
                        continue;
                    }
                    Map<String, String> news = new LinkedHashMap<>();
                    news.put("time", item.has("showTime") ? item.get("showTime").asText() : "");
                    news.put("title", item.has("title") ? item.get("title").asText() : "");
                    news.put("summary", item.get("summary").asText(""));

                    // 关联板块代码（形如 90.BK0428）
                    List<String> sectorSecids = new ArrayList<>();
                    JsonNode stockList = item.get("stockList");
                    if (stockList != null && stockList.isArray()) {
                        for (JsonNode node : stockList) {
                            String val = node.asText("").trim();
                            if (!val.isBlank() && !"null".equalsIgnoreCase(val)) {
                                sectorSecids.add(val);
                            }
                        }
                    }
                    news.put("sectors", String.join(",", sectorSecids));
                    result.add(news);
                }
            }
        } catch (Exception e) {
            log.warn("获取东方财富快讯失败: {}", e.getMessage());
        }

        if (!result.isEmpty()) {
            newsCache = result;
            newsCacheTime = System.currentTimeMillis();
            log.info("获取到 {} 条东方财富财经快讯", result.size());
            return result;
        }
        // 抓取失败时退回过期缓存
        if (newsCache != null) {
            log.info("快讯抓取失败，使用 {} 分钟前的过期缓存", NEWS_CACHE_TTL_MS / 60_000);
            return newsCache;
        }
        return result;
    }
}