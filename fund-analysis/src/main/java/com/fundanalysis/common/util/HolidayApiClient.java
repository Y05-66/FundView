package com.fundanalysis.common.util;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 节假日数据远程获取客户端
 *
 * <p>用于自动获取中国法定节假日和调休数据，替代以往人工硬编码年度节假日安排。
 * 数据来源：<a href="https://timor.tech/api/holiday">timor.tech 节假日 API</a>。</p>
 *
 * <p>三级容错机制：</p>
 * <ol>
 *   <li><b>Redis 缓存兜底</b>：已获取的数据写入 Redis（TTL 1 天），重启不丢失</li>
 *   <li><b>内存缓存</b>：避免重复请求第三方 API</li>
 *   <li><b>静态数据兜底</b>：API 与缓存均不可用时，由 {@link TradingDayUtil} 回退到内置静态数据</li>
 * </ol>
 *
 * <p>API 返回格式说明（timor.tech）：</p>
 * <pre>
 * {
 *   "code": 0,
 *   "holiday": {
 *     "01-01": {"holiday": true,  "name": "元旦",       "wage": 3, "date": "2027-01-01"},
 *     "01-31": {"holiday": false, "name": "春节前补班", "wage": 1, "date": "2027-01-31"}
 *   }
 * }
 * </pre>
 * <ul>
 *   <li>{@code holiday: true}  → 法定节假日（A股休市）</li>
 *   <li>{@code holiday: false} → 调休补班工作日（A股正常开市）</li>
 * </ul>
 *
 * @author fund-analysis
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class HolidayApiClient {

    // ==================== 配置项 ====================

    /** 远程节假日 API 是否启用 */
    @Value("${fund.analysis.holiday-api.enabled:true}")
    private boolean enabled = true;

    /** 远程节假日 API 地址模板，{year} 占位符将被替换为年份 */
    @Value("${fund.analysis.holiday-api.url:https://timor.tech/api/holiday/year/{year}}")
    private String apiUrl;

    /** 请求超时时间（秒） */
    @Value("${fund.analysis.holiday-api.timeout-seconds:20}")
    private long timeoutSeconds = 20;

    /** Redis 缓存有效期（天），默认 1 天 */
    @Value("${fund.analysis.holiday-api.cache-ttl-days:1}")
    private long cacheTtlDays = 1;

    /** 请求使用的 User-Agent，规避部分接口的反爬校验 */
    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) "
            + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";

    // ==================== 常量 ====================

    /** Redis 缓存键前缀 */
    private static final String REDIS_KEY_PREFIX = "fund:holiday:data:";

    /** 日期解析格式 */
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ISO_LOCAL_DATE;

    /** 上海时区 */
    private static final java.time.ZoneId CHINA_SHANGHAI = java.time.ZoneId.of("Asia/Shanghai");

    /** 全局共享 HttpClient */
    private static final HttpClient HTTP_CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL)
            .version(HttpClient.Version.HTTP_1_1)
            .build();

    // ==================== 依赖注入 ====================

    /** Redis 操作模板 (通过构造注入，避免与 TradingDayUtil 产生循环依赖) */
    private final StringRedisTemplate redisTemplate;

    /** JSON 解析器 */
    private final ObjectMapper objectMapper;

    // ==================== 缓存 ====================

    /** 内存缓存：年份 → 节假日数据 */
    private final Map<Integer, YearHolidayData> memoryCache = new ConcurrentHashMap<>();

    /** 刷新锁，防止并发重复请求 API */
    private final ReentrantLock refreshLock = new ReentrantLock();

    /**
     * 一年度的节假日数据
     */
    @Data
    @NoArgsConstructor
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class YearHolidayData {

        /** 年份 */
        private int year;

        /** 法定节假日集合（A股休市日） */
        private Set<LocalDate> holidays = new HashSet<>();

        /** 调休补班工作日集合（A股正常开市日） */
        private Set<LocalDate> specialWorkingDays = new HashSet<>();

        /**
         * 全参构造器
         */
        public YearHolidayData(int year, Set<LocalDate> holidays, Set<LocalDate> specialWorkingDays) {
            this.year = year;
            this.holidays = holidays;
            this.specialWorkingDays = specialWorkingDays;
        }

        /** 法定节假日天数 */
        public int getHolidayCount() {
            return holidays == null ? 0 : holidays.size();
        }

        /** 调休工作日天数 */
        public int getSpecialWorkingDayCount() {
            return specialWorkingDays == null ? 0 : specialWorkingDays.size();
        }

        /** 数据是否有效（至少包含一条记录） */
        public boolean isValid() {
            return getHolidayCount() > 0 || getSpecialWorkingDayCount() > 0;
        }
    }

    /**
     * 启动时异步预加载当年和次年的节假日数据，不阻塞应用启动
     */
    @PostConstruct
    public void init() {
        if (!enabled) {
            log.info("节假日远程获取已禁用，使用内置静态数据 (fund.analysis.holiday-api.enabled=false)");
            return;
        }
        CompletableFuture.runAsync(() -> {
            try {
                int currentYear = LocalDate.now(CHINA_SHANGHAI).getYear();
                getYearData(currentYear);
                getYearData(currentYear + 1);
            } catch (Exception e) {
                log.warn("启动时预加载节假日数据失败: {}", e.getMessage());
            }
        });
    }

    /**
     * 获取指定年份的节假日数据
     *
     * <p>优先从内存缓存读取，其次 Redis 缓存，最后调用远程 API。
     * 远程获取失败时返回 null，由调用方回退到内置静态数据。</p>
     *
     * @param year 年份
     * @return 节假日数据，获取失败返回 null
     */
    public YearHolidayData getYearData(int year) {
        if (!enabled) {
            return null;
        }

        // 1. 内存缓存
        YearHolidayData cached = memoryCache.get(year);
        if (cached != null) {
            return cached;
        }

        // 2. Redis 缓存
        cached = loadFromRedis(year);
        if (cached != null) {
            memoryCache.put(year, cached);
            return cached;
        }

        // 3. 远程 API（加锁防止并发重复请求）
        refreshLock.lock();
        try {
            // 双重检查
            cached = memoryCache.get(year);
            if (cached != null) {
                return cached;
            }
            YearHolidayData remote = fetchFromApi(year);
            if (remote != null) {
                memoryCache.put(year, remote);
                saveToRedis(year, remote);
                return remote;
            }
            log.warn("节假日数据获取失败(年份={})，将回退到内置静态数据", year);
            return null;
        } finally {
            refreshLock.unlock();
        }
    }

    /**
     * 仅查询缓存的节假日数据（不触发远程 API 网络请求）
     *
     * <p>用于热路径（如交易日判断），确保该路径永不阻塞在网络上。
     * 内存缓存与 Redis 均未命中时返回 null，由调用方回退到内置静态数据。</p>
     *
     * @param year 年份
     * @return 缓存的节假日数据，未命中返回 null
     */
    public YearHolidayData getCachedYearData(int year) {
        if (!enabled) {
            return null;
        }
        YearHolidayData cached = memoryCache.get(year);
        if (cached != null) {
            return cached;
        }
        cached = loadFromRedis(year);
        if (cached != null) {
            memoryCache.put(year, cached);
        }
        return cached;
    }

    /**
     * 强制刷新指定年份的节假日数据（忽略已有缓存）
     *
     * @param year 年份
     * @return 刷新后的节假日数据，失败返回 null
     */
    public YearHolidayData forceRefreshYear(int year) {
        if (!enabled) {
            log.warn("节假日远程获取已禁用，无法刷新 {} 年数据", year);
            return null;
        }
        refreshLock.lock();
        try {
            YearHolidayData remote = fetchFromApi(year);
            if (remote != null) {
                memoryCache.put(year, remote);
                saveToRedis(year, remote);
            }
            return remote;
        } finally {
            refreshLock.unlock();
        }
    }

    /**
     * 刷新指定年份区间（默认当年和次年）的节假日数据
     *
     * @param years 年份列表，为空时刷新当年及次年
     * @return 成功刷新的年份数量
     */
    public int refresh(int... years) {
        if (years == null || years.length == 0) {
            int currentYear = LocalDate.now(CHINA_SHANGHAI).getYear();
            years = new int[]{currentYear, currentYear + 1};
        }
        int success = 0;
        for (int year : years) {
            YearHolidayData data = forceRefreshYear(year);
            if (data != null) {
                success++;
                log.info("节假日数据刷新成功: {}年, 节假日{}天, 调休工作日{}天",
                        year, data.getHolidayCount(), data.getSpecialWorkingDayCount());
            } else {
                log.warn("节假日数据刷新失败: {}年", year);
            }
        }
        return success;
    }

    /**
     * 清空内存缓存（供测试和运维使用）
     */
    public void clearCache() {
        memoryCache.clear();
    }

    // ==================== 私有方法 ====================

    /**
     * 从 Redis 读取指定年份的节假日数据
     */
    private YearHolidayData loadFromRedis(int year) {
        try {
            String json = redisTemplate.opsForValue().get(REDIS_KEY_PREFIX + year);
            if (json != null) {
                YearHolidayData data = objectMapper.readValue(json, YearHolidayData.class);
                if (data != null && data.isValid() && data.getYear() == year) {
                    return data;
                }
            }
        } catch (Exception e) {
            log.debug("Redis 读取节假日数据失败(年份={}): {}", year, e.getMessage());
        }
        return null;
    }

    /**
     * 缓存节假日数据到 Redis，TTL 1 天
     */
    private void saveToRedis(int year, YearHolidayData data) {
        try {
            String json = objectMapper.writeValueAsString(data);
            redisTemplate.opsForValue().set(REDIS_KEY_PREFIX + year, json, Duration.ofDays(cacheTtlDays));
        } catch (Exception e) {
            log.warn("Redis 缓存节假日数据失败(年份={}): {}", year, e.getMessage());
        }
    }

    /**
     * 调用远程 API 获取指定年份的节假日数据
     *
     * @param year 年份
     * @return 解析后的节假日数据，失败返回 null
     */
    private YearHolidayData fetchFromApi(int year) {
        String targetUrl = apiUrl.replace("{year}", String.valueOf(year));
        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(targetUrl))
                    .timeout(Duration.ofSeconds(timeoutSeconds))
                    .header("User-Agent", USER_AGENT)
                    .header("Accept", "application/json")
                    .GET()
                    .build();

            HttpResponse<String> response = HTTP_CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                log.warn("节假日 API 返回异常状态码: {} (年份={})", response.statusCode(), year);
                return null;
            }
            return parseHolidayResponse(response.body(), year);
        } catch (Exception e) {
            log.warn("节假日 API 请求异常 (url={}, 年份={}): {}", targetUrl, year, e.getMessage());
            return null;
        }
    }

    /**
     * 解析 timor.tech 节假日 API 返回的 JSON
     *
     * @param json 响应体
     * @param year 年份
     * @return 解析结果，格式异常返回 null
     */
    private YearHolidayData parseHolidayResponse(String json, int year) {
        try {
            JsonNode root = objectMapper.readTree(json);
            if (root.path("code").asInt(-1) != 0) {
                log.warn("节假日 API 返回业务错误码: {} (年份={})", root.path("code").asText(null), year);
                return null;
            }
            JsonNode holidayNode = root.path("holiday");
            if (!holidayNode.isObject()) {
                log.warn("节假日 API 返回格式异常: 缺少 holiday 字段 (年份={})", year);
                return null;
            }

            Set<LocalDate> holidays = new HashSet<>();
            Set<LocalDate> specialWorkingDays = new HashSet<>();

            java.util.Iterator<Map.Entry<String, JsonNode>> fields = holidayNode.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                JsonNode item = entry.getValue();

                // 优先使用 date 字段（完整日期），否则使用 key(MM-dd) + 年份拼接
                String dateStr = item.path("date").asText("");
                if (dateStr.isEmpty()) {
                    dateStr = entry.getKey();
                }
                LocalDate date = LocalDate.parse(dateStr, DATE_FORMATTER);
                boolean isHoliday = item.path("holiday").asBoolean(false);

                if (isHoliday) {
                    holidays.add(date);
                } else {
                    specialWorkingDays.add(date);
                }
            }

            YearHolidayData data = new YearHolidayData(year, holidays, specialWorkingDays);
            if (!data.isValid()) {
                log.warn("节假日 API 返回数据为空 (年份={})", year);
                return null;
            }
            return data;
        } catch (Exception e) {
            log.warn("节假日 API 数据解析失败 (年份={}): {}", year, e.getMessage());
            return null;
        }
    }
}