package com.fundanalysis.api.web;

import com.fundanalysis.api.dto.ApiResponse;
import com.fundanalysis.application.port.FundDataSourcePort;
import com.fundanalysis.application.service.USMarketService;
import com.fundanalysis.common.util.RedisCacheService;
import com.fundanalysis.infrastructure.persistence.entity.UserUsFundEntity;
import com.fundanalysis.infrastructure.persistence.mapper.UserUsFundMapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 美股行情控制器
 *
 * <p>提供美股市场交易时段判断、三大指数行情、美股基金估算涨幅等 REST 查询接口。</p>
 *
 * <p>美股交易时段（东部时间）：</p>
 * <ul>
 *   <li>盘前（Pre-market）：4:00-9:30 ET</li>
 *   <li>盘中（Regular）：9:30-16:00 ET</li>
 *   <li>盘后（After-hours）：16:00-20:00 ET</li>
 * </ul>
 *
 * @see USMarketService 美股行情服务
 */
@Slf4j
@Tag(name = "美股行情", description = "美股盘前/盘中/盘后行情与基金估算")
@RestController
@RequestMapping("/api/v1/market/us")
@RequiredArgsConstructor
public class USMarketController {

    private final USMarketService usMarketService;
    private final FundDataSourcePort dataSource;
    private final UserUsFundMapper userUsFundMapper;
    private final RedisCacheService redisCacheService;
    private final com.fasterxml.jackson.databind.ObjectMapper objectMapper;

    /** Redis缓存key前缀 */
    private static final String CACHE_PREFIX = "us:my-funds:";

    /** 共享HttpClient实例（避免每次请求创建新实例） */
    private static final java.net.http.HttpClient HTTP_CLIENT = java.net.http.HttpClient.newBuilder()
            .connectTimeout(java.time.Duration.ofSeconds(5))
            .build();

    /**
     * 获取当前美股交易时段
     *
     * @return 包含 session（枚举值）和 sessionLabel（中文标签）的响应
     */
    @Operation(summary = "获取当前美股交易时段", description = "返回当前所处的美股交易时段（盘前/盘中/盘后/休市）")
    @GetMapping("/session")
    public ApiResponse<Map<String, String>> getCurrentSession() {
        return ApiResponse.ok(usMarketService.getCurrentSession());
    }

    /**
     * 获取美股三大指数行情
     *
     * <p>返回道琼斯、纳斯达克、标普500的实时行情数据。</p>
     *
     * @return 美股指数行情列表
     */
    @Operation(summary = "获取美股三大指数行情", description = "返回道琼斯、纳斯达克、标普500的实时行情")
    @GetMapping("/indices")
    public ApiResponse<List<Map<String, String>>> getUSIndices() {
        return ApiResponse.ok(usMarketService.getUSIndices());
    }

    /**
     * 获取美股三大指数期货行情
     *
     * <p>返回标普500期货、纳斯达克100期货、道琼斯期货的最新价与涨跌数据，
     * 数据来自新浪外盘期货接口，期货定义在 <code>fund.analysis.us-market.index-futures</code> 配置。</p>
     *
     * @return 指数期货行情列表
     */
    @Operation(summary = "获取美股三大指数期货行情", description = "返回标普500、纳斯达克100、道琼斯期货的最新价与涨跌")
    @GetMapping("/futures")
    public ApiResponse<List<Map<String, Object>>> getUSIndexFutures() {
        return ApiResponse.ok(usMarketService.getUSIndexFutures());
    }

    /**
     * 获取美股基金列表及估算涨幅
     *
     * <p>返回美股基金（market_region='US'）的列表，包含基于持仓的实时估算涨幅。</p>
     *
     * @param limit 返回数量限制，默认 50
     * @return 美股基金列表
     */
    @Operation(summary = "获取美股基金估算涨幅", description = "返回美股基金列表及当前时段的估算涨幅")
    @GetMapping("/funds")
    public ApiResponse<List<Map<String, Object>>> getUSFunds(
            @Parameter(description = "返回数量") @RequestParam(defaultValue = "50") int limit) {
        return ApiResponse.ok(usMarketService.getUSFundEstimates(limit));
    }

    /**
     * 批量获取多只自选美股基金当前估算
     *
     * <p>一次请求批量计算多只基金的估算涨幅（盘前优先，回落普通估算），
     * 服务端并行执行，避免前端逐只请求造成的 N 次网络往返。</p>
     *
     * @param fundCodes 逗号分隔的基金代码列表
     * @return 每只基金的估算结果
     */
    @Operation(summary = "批量获取自选美股基金估算", description = "一次请求批量计算多只基金的估算涨幅，避免逐只请求的多次网络往返")
    @GetMapping("/funds/estimates")
    public ApiResponse<List<Map<String, Object>>> getUSFundEstimates(
            @Parameter(description = "逗号分隔的基金代码列表") @RequestParam String fundCodes) {
        List<String> codes = java.util.Arrays.stream(fundCodes.split(","))
                .map(String::trim)
                .filter(code -> !code.isEmpty())
                .toList();
        return ApiResponse.ok(usMarketService.getUSFundEstimatesByCodes(codes));
    }

    /**
     * 获取美股指数分时走势
     *
     * @param secid 指数 secid（如 100.DJIA 表示道琼斯）
     * @return 分时走势数据列表
     */
    @Operation(summary = "获取美股指数分时走势")
    @GetMapping("/indices/{secid}/trend")
    public ApiResponse<List<Map<String, String>>> getUSIndexTrend(
            @Parameter(description = "指数secid，如 100.DJIA") @PathVariable String secid) {
        try {
            List<Map<String, String>> result = dataSource.fetchMarketIndexTrend(secid);
            return ApiResponse.ok(result);
        } catch (Exception e) {
            log.error("US index trend error for {}: {}", secid, e.getMessage(), e);
            return ApiResponse.error(500, "分时数据获取失败: " + e.getMessage());
        }
    }

    /**
     * 获取美股指数K线历史数据
     *
     * @param secid 指数 secid（如 100.DJIA 表示道琼斯）
     * @param days  历史天数（30/90/180/365）
     * @return K线数据列表
     */
    @Operation(summary = "获取美股指数K线历史数据")
    @GetMapping("/indices/{secid}/kline")
    public ApiResponse<List<Map<String, String>>> getUSIndexKline(
            @Parameter(description = "指数secid，如 100.DJIA") @PathVariable String secid,
            @Parameter(description = "历史天数: 1, 30, 90, 180, 365") @RequestParam(defaultValue = "30") int days) {
        return ApiResponse.ok(dataSource.fetchMarketIndexKline(secid, days));
    }

    /**
     * 获取美股指数上一个交易日的分时走势
     *
     * @param secid 指数 secid（如 100.DJIA 表示道琼斯）
     * @return 分时走势数据列表
     */
    @Operation(summary = "获取美股指数分时走势")
    @GetMapping("/indices/{secid}/intraday")
    public ApiResponse<List<Map<String, String>>> getUSIndexIntraday(
            @Parameter(description = "指数secid，如 100.DJIA") @PathVariable String secid) {
        try {
            // 从腾讯API获取分时数据
            String tencentCode = switch (secid) {
                case "100.DJIA" -> "us.DJI";
                case "100.NDX" -> "us.IXIC";
                case "100.SPX" -> "us.INX";
                default -> secid;
            };

            // 验证secid格式，防止URL注入
            if (!secid.matches("^[0-9]+\\.[A-Z0-9.]+$")) {
                return ApiResponse.error(400, "无效的指数ID");
            }

            String url = "https://web.ifzq.gtimg.cn/appstock/app/minute/query?code=" + tencentCode;
            java.net.http.HttpRequest request = java.net.http.HttpRequest.newBuilder()
                    .uri(java.net.URI.create(url))
                    .header("User-Agent", "Mozilla/5.0")
                    .timeout(java.time.Duration.ofSeconds(5))
                    .GET()
                    .build();

            java.net.http.HttpResponse<String> response = HTTP_CLIENT.send(request, java.net.http.HttpResponse.BodyHandlers.ofString());

            com.fasterxml.jackson.databind.JsonNode root = objectMapper.readTree(response.body());
            com.fasterxml.jackson.databind.JsonNode data = root.get("data");

            List<Map<String, String>> result = new java.util.ArrayList<>();
            if (data != null) {
                data.fields().forEachRemaining(entry -> {
                    com.fasterxml.jackson.databind.JsonNode stockData = entry.getValue();
                    if (stockData.has("data") && stockData.get("data").has("data")) {
                        com.fasterxml.jackson.databind.JsonNode minuteData = stockData.get("data").get("data");
                        String date = stockData.get("data").has("date") ? stockData.get("data").get("date").asText() : "";
                        if (minuteData.isArray()) {
                            for (com.fasterxml.jackson.databind.JsonNode point : minuteData) {
                                String[] parts = point.asText().split(" ");
                                if (parts.length >= 2) {
                                    Map<String, String> item = new java.util.LinkedHashMap<>();
                                    // 格式: "HHMM price volume amount"
                                    String time = parts[0];
                                    if (time.length() == 4) {
                                        time = time.substring(0, 2) + ":" + time.substring(2);
                                    }
                                    item.put("time", time);
                                    item.put("price", parts[1]);
                                    item.put("date", date);
                                    result.add(item);
                                }
                            }
                        }
                    }
                });
            }

            return ApiResponse.ok(result);
        } catch (Exception e) {
            log.error("US index intraday error for {}: {}", secid, e.getMessage(), e);
            return ApiResponse.ok(List.of());
        }
    }

    /**
     * 获取美股行业板块涨幅（GICS 11 大行业 ETF 代理）
     *
     * <p>使用 State Street 标普 11 只 GICS 行业 ETF 作为行业板块数据源，
     * 全时段可用（夜盘/盘前/盘中/盘后），无实时报价时降级标记延后报价。</p>
     *
     * @return 板块涨幅列表，按涨幅降序
     */
    @Operation(summary = "获取美股行业板块涨幅", description = "基于 GICS 11 大行业 ETF 的板块涨幅，支持夜盘/盘前/盘中/盘后全时段")
    @GetMapping("/sectors")
    public ApiResponse<List<Map<String, Object>>> getUSSectors() {
        return ApiResponse.ok(usMarketService.getUSSectorPerformance());
    }

    /**
     * 获取热门美股个股涨幅榜单
     *
     * @param sort  排序方式：desc=涨幅榜（默认），asc=跌幅榜
     * @param limit 返回数量，默认 20，最大 50
     * @return 个股涨跌榜列表
     */
    @Operation(summary = "获取美股个股涨幅榜单", description = "基于热门美股股票池的个股涨幅排行，支持夜盘/盘前/盘中/盘后全时段")
    @GetMapping("/stocks")
    public ApiResponse<List<Map<String, Object>>> getUSStockRank(
            @Parameter(description = "排序方式: desc=涨幅榜, asc=跌幅榜") @RequestParam(defaultValue = "desc") String sort,
            @Parameter(description = "返回数量") @RequestParam(defaultValue = "20") int limit) {
        return ApiResponse.ok(usMarketService.getUSStockRank(sort, limit));
    }

    // ==================== 用户自选美股基金 ====================

    /**
     * 获取用户的自选美股基金列表（带Redis缓存）
     */
    @Operation(summary = "获取自选美股基金", description = "获取当前用户添加的自选美股基金列表")
    @GetMapping("/my-funds")
    public ApiResponse<List<Map<String, String>>> getMyFunds(HttpServletRequest request) {
        Long userId = getUserId(request);
        if (userId == null) {
            return ApiResponse.ok(List.of());
        }

        // 先查Redis缓存
        String cacheKey = CACHE_PREFIX + userId;
        List<Map<String, String>> cached = redisCacheService.get(cacheKey,
                new com.fasterxml.jackson.core.type.TypeReference<>() {});
        if (cached != null) {
            return ApiResponse.ok(cached);
        }

        // 缓存未命中，查数据库
        List<UserUsFundEntity> list = userUsFundMapper.selectList(
                new QueryWrapper<UserUsFundEntity>().eq("user_id", userId).orderByAsc("created_at"));
        List<Map<String, String>> result = list.stream().map(e -> {
            Map<String, String> m = new java.util.LinkedHashMap<>();
            m.put("fundCode", e.getFundCode());
            m.put("fundName", e.getFundName());
            return m;
        }).collect(Collectors.toList());

        // 写入Redis缓存（30分钟过期）
        redisCacheService.set(cacheKey, result, 30, TimeUnit.MINUTES);

        return ApiResponse.ok(result);
    }

    /**
     * 添加自选美股基金（自动清除缓存）
     */
    @Operation(summary = "添加自选美股基金")
    @PostMapping("/my-funds")
    public ApiResponse<String> addMyFund(HttpServletRequest request,
            @RequestParam String fundCode, @RequestParam(defaultValue = "") String fundName) {
        Long userId = getUserId(request);
        if (userId == null) {
            return ApiResponse.error(401, "请先登录");
        }
        // 检查是否已存在
        Long count = userUsFundMapper.selectCount(
                new QueryWrapper<UserUsFundEntity>()
                        .eq("user_id", userId).eq("fund_code", fundCode));
        if (count > 0) {
            return ApiResponse.ok("已存在");
        }
        UserUsFundEntity entity = new UserUsFundEntity();
        entity.setUserId(userId);
        entity.setFundCode(fundCode);
        entity.setFundName(fundName);
        userUsFundMapper.insert(entity);

        // 清除缓存
        redisCacheService.delete(CACHE_PREFIX + userId);

        return ApiResponse.ok("添加成功");
    }

    /**
     * 删除自选美股基金（自动清除缓存）
     */
    @Operation(summary = "删除自选美股基金")
    @DeleteMapping("/my-funds/{fundCode}")
    public ApiResponse<String> removeMyFund(HttpServletRequest request,
            @PathVariable String fundCode) {
        Long userId = getUserId(request);
        if (userId == null) {
            return ApiResponse.error(401, "请先登录");
        }
        userUsFundMapper.delete(
                new QueryWrapper<UserUsFundEntity>()
                        .eq("user_id", userId).eq("fund_code", fundCode));

        // 清除缓存
        redisCacheService.delete(CACHE_PREFIX + userId);

        return ApiResponse.ok("删除成功");
    }

    /**
     * 从请求中获取用户ID
     */
    private Long getUserId(HttpServletRequest request) {
        Object userId = request.getAttribute("userId");
        if (userId instanceof Long) return (Long) userId;
        if (userId instanceof Integer) return ((Integer) userId).longValue();
        if (userId instanceof String) {
            try { return Long.parseLong((String) userId); } catch (NumberFormatException e) { return null; }
        }
        return null;
    }
}