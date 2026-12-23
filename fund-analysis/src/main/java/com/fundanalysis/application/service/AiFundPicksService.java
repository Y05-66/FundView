package com.fundanalysis.application.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fundanalysis.api.dto.AiFundPickDto;
import com.fundanalysis.api.dto.AiFundPicksResponse;
import com.fundanalysis.application.port.AiPort;
import com.fundanalysis.application.port.FundDataSourcePort;
import com.fundanalysis.common.util.RedisCacheService;
import com.fundanalysis.domain.model.ChatMessage;
import com.fundanalysis.infrastructure.dataprovider.EastMoneyNewsDataSourceAdapter;
import com.fundanalysis.infrastructure.persistence.entity.FundInfoEntity;
import com.fundanalysis.infrastructure.persistence.entity.FundNavEntity;
import com.fundanalysis.infrastructure.persistence.mapper.FundInfoMapper;
import com.fundanalysis.infrastructure.persistence.mapper.FundNavMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * AI 选基服务
 * <p>
 * 流程：量化初筛（收益动量、20/60日均线趋势、板块热点匹配等指标）-> 构建候选池
 * -> 注入大盘指数行情与热门板块涨幅 -> AI 二次分析未来上涨潜力打分 -> 返回建议。
 * 结果缓存至 Redis，避免频繁调用 AI 消耗额度。
 * </p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiFundPicksService {

    private static final String CACHE_KEY = "ai:fund-picks:v2";

    private final FundInfoMapper fundInfoMapper;
    private final FundNavMapper fundNavMapper;
    private final AiPort aiPort;
    private final RedisCacheService redisCacheService;
    private final ObjectMapper objectMapper;
    /** 大盘指数、板块涨幅等实时行情数据源 */
    private final FundDataSourcePort dataSource;
    /** 基金名称 -> 主题板块匹配 */
    private final SectorClassificationService sectorClassificationService;
    /** 财经快讯数据源：为 AI 分析提供"消息面"维度 */
    private final EastMoneyNewsDataSourceAdapter newsDataSource;

    /** 候选池基金数量上限（按净资产排序取前 N） */
    @Value("${ai.fund-picks.pool-size:300}")
    private int poolSize;

    /** 每只基金取用的净值样本数（约 260 个交易日 = 1 年） */
    @Value("${ai.fund-picks.history-limit:260}")
    private int historyLimit;

    /** 参与计算所需的最少净值样本数 */
    @Value("${ai.fund-picks.min-history:200}")
    private int minHistory;

    /** 发送给 AI 分析的候选数量 */
    @Value("${ai.fund-picks.ai-top-n:40}")
    private int aiTopN;

    /** 最终推荐结果的基金数量 */
    @Value("${ai.fund-picks.result-top-n:10}")
    private int resultTopN;

    /** 结果缓存时间（分钟） */
    @Value("${ai.fund-picks.cache-minutes:30}")
    private long cacheMinutes;

    /** 收益动量评分权重 */
    @Value("${ai.fund-picks.return-weight:0.5}")
    private double returnWeight;

    /** 趋势评分权重 */
    @Value("${ai.fund-picks.trend-weight:0.25}")
    private double trendWeight;

    /** 板块热点评分权重 */
    @Value("${ai.fund-picks.sector-weight:0.25}")
    private double sectorWeight;

    /** 取用的热门概念/行业板块数量（按当日涨幅榜前 N） */
    @Value("${ai.fund-picks.hot-sector-top-n:10}")
    private int hotSectorTopN;

    /** 是否向 AI 注入财经快讯作为消息面数据 */
    @Value("${ai.fund-picks.news-enabled:true}")
    private boolean newsEnabled;

    /** 注入 AI 的财经快讯条数 */
    @Value("${ai.fund-picks.news-top-n:15}")
    private int newsTopN;

    /**
     * 获取 AI 选基结果
     *
     * @param refresh 是否强制刷新（跳过缓存重新调用 AI）
     */
    public AiFundPicksResponse analyzeFundPicks(boolean refresh) {
        if (!refresh) {
            AiFundPicksResponse cached = redisCacheService.get(CACHE_KEY, AiFundPicksResponse.class);
            if (cached != null && cached.getPicks() != null && !cached.getPicks().isEmpty()) {
                return cached;
            }
        }

        AiFundPicksResponse result = analyzeWithAi();
        redisCacheService.set(CACHE_KEY, result, cacheMinutes, TimeUnit.MINUTES);
        return result;
    }

    /**
     * 量化初筛 + AI 分析主流程
     */
    private AiFundPicksResponse analyzeWithAi() {
        List<AiFundPickDto> candidates = quantifyCandidates();
        if (candidates.isEmpty()) {
            return AiFundPicksResponse.builder()
                    .summary("当前没有满足条件的上涨潜力候选基金，可能历史净值数据不完整，请稍后再试。")
                    .updatedAt(LocalDateTime.now())
                    .picks(Collections.emptyList())
                    .build();
        }

        List<AiFundPickDto> pickList;
        String summary;
        try {
            Map<String, AiFundPickDto> aiResult = callAiAnalysis(candidates);
            if (aiResult == null || aiResult.isEmpty()) {
                throw new IllegalStateException("AI 分析结果为空");
            }
            pickList = candidates.stream().map(c -> {
                AiFundPickDto ai = aiResult.get(c.getFundCode());
                if (ai != null) {
                    c.setBuyScore(ai.getBuyScore());
                    c.setLevel(ai.getLevel());
                    c.setReason(ai.getReason());
                    c.setRiskTip(ai.getRiskTip());
                } else {
                    applyFallbackScore(c);
                }
                return c;
            }).sorted(Comparator.comparing(AiFundPickDto::getBuyScore,
                    Comparator.nullsLast(Comparator.reverseOrder())))
                    .collect(Collectors.toList());
            summary = "AI 已结合当前大盘行情、热点板块与趋势动量，对候选基金的未来上涨潜力完成分析，以下按评分由高到低排列，仅供参考。";
        } catch (Exception e) {
            log.warn("AI 选基分析失败，返回量化初筛结果: {}", e.getMessage());
            candidates.forEach(this::applyFallbackScore);
            candidates.sort(Comparator.comparing(AiFundPickDto::getBuyScore,
                    Comparator.nullsLast(Comparator.reverseOrder())));
            pickList = candidates;
            summary = "AI 服务暂不可用，以下为量化潜力候选基金，按上涨潜力评分由高到低排列，仅供参考。";
        }
        return AiFundPicksResponse.builder()
                .summary(summary)
                .updatedAt(LocalDateTime.now())
                .picks(pickList.stream().limit(resultTopN).collect(Collectors.toList()))
                .build();
    }

    /**
     * 量化初筛：综合收益动量、均线趋势、板块热点计算上涨潜力评分，取评分最高的基金进入候选池
     */
    private List<AiFundPickDto> quantifyCandidates() {
        List<FundInfoEntity> pool = fundInfoMapper.selectList(
                new QueryWrapper<FundInfoEntity>()
                        .in("fund_type", Arrays.asList(1, 2))
                        .eq("status", 1)
                        .isNotNull("net_asset")
                        .orderByDesc("net_asset")
                        .last("LIMIT " + poolSize));

        List<AiFundPickDto> candidates = new ArrayList<>();
        for (FundInfoEntity fund : pool) {
            List<FundNavEntity> navs = fundNavMapper.selectList(
                    new QueryWrapper<FundNavEntity>()
                            .eq("fund_code", fund.getFundCode())
                            .eq("is_estimate", 0)
                            .isNotNull("unit_nav")
                            .gt("unit_nav", 0)
                            .orderByDesc("nav_date")
                            .last("LIMIT " + historyLimit));

            if (navs.size() < minHistory) {
                continue;
            }
            // 时间倒序 -> 正序
            navs.sort(Comparator.comparing(FundNavEntity::getNavDate));

            AiFundPickDto dto = buildDto(fund, navs);
            if (dto != null) {
                candidates.add(dto);
            }
        }

        // 加载当前热门板块，为候选基金计算板块热点分
        List<String> hotSectors = loadHotSectors();
        applyQuantScores(candidates, hotSectors);

        // 按上涨潜力量化评分从高到低排序，取评分最高的送入 AI 深度分析
        candidates.sort(Comparator.comparing(AiFundPickDto::getQuantScore,
                Comparator.nullsLast(Comparator.reverseOrder())));
        return candidates.stream()
                .limit(Math.max(aiTopN, 10))
                .collect(Collectors.toList());
    }

    /**
     * 计算单只基金的基础指标：区间收益、位置分位、回撤、均线趋势、所属板块
     */
    private AiFundPickDto buildDto(FundInfoEntity fund, List<FundNavEntity> navs) {
        int size = navs.size();
        BigDecimal latest = navs.get(size - 1).getUnitNav();
        if (latest == null || latest.compareTo(BigDecimal.ZERO) <= 0) {
            return null;
        }
        LocalDate latestDate = navs.get(size - 1).getNavDate();

        BigDecimal max = BigDecimal.ZERO;
        BigDecimal min = latest;
        for (FundNavEntity nav : navs) {
            BigDecimal v = nav.getUnitNav();
            if (v == null) {
                continue;
            }
            if (v.compareTo(max) > 0) {
                max = v;
            }
            if (v.compareTo(min) < 0) {
                min = v;
            }
        }
        if (max.compareTo(min) == 0) {
            return null;
        }

        double position = latest.subtract(min)
                .divide(max.subtract(min), 4, RoundingMode.HALF_UP).doubleValue() * 100;
        double drawdown = latest.subtract(max)
                .divide(max, 4, RoundingMode.HALF_UP).doubleValue() * 100;

        // 均线趋势：最新净值站上 20 日/60 日均线各加 10 分
        BigDecimal ma20 = calcMovingAverage(navs, 20);
        BigDecimal ma60 = calcMovingAverage(navs, 60);
        double trend = 0;
        if (ma20 != null && latest.compareTo(ma20) > 0) {
            trend += 10;
        }
        if (ma60 != null && latest.compareTo(ma60) > 0) {
            trend += 10;
        }

        List<String> sectors = sectorClassificationService.detectSectorsFull(fund);

        return AiFundPickDto.builder()
                .fundCode(fund.getFundCode())
                .fundName(fund.getFundName())
                .fundType(fund.getFundType())
                .fundTypeName(convertTypeName(fund.getFundType()))
                .latestNav(latest)
                .navDate(latestDate)
                .positionPercent(round1(position))
                .drawdownPercent(round1(drawdown))
                .return1m(calcPeriodReturn(navs, 22))
                .return3m(calcPeriodReturn(navs, 66))
                .return6m(calcPeriodReturn(navs, 130))
                .ma20(ma20)
                .ma60(ma60)
                .trendScore((int) Math.round(trend))
                .sectors(sectors)
                .build();
    }

    /**
     * 计算最近 window 个交易日净值的简单移动平均线
     */
    private BigDecimal calcMovingAverage(List<FundNavEntity> navs, int window) {
        int size = navs.size();
        if (size < window) {
            return null;
        }
        BigDecimal sum = BigDecimal.ZERO;
        int cnt = 0;
        for (int i = size - window; i < size; i++) {
            BigDecimal v = navs.get(i).getUnitNav();
            if (v == null) {
                continue;
            }
            sum = sum.add(v);
            cnt++;
        }
        if (cnt == 0) {
            return null;
        }
        return sum.divide(BigDecimal.valueOf(cnt), 4, RoundingMode.HALF_UP);
    }

    /**
     * 计算最近 interval 个交易日前到最新净值的区间收益（%）
     */
    private BigDecimal calcPeriodReturn(List<FundNavEntity> navs, int interval) {
        int size = navs.size();
        if (size <= interval) {
            return null;
        }
        BigDecimal cur = navs.get(size - 1).getUnitNav();
        BigDecimal prev = navs.get(size - 1 - interval).getUnitNav();
        if (cur == null || prev == null || prev.compareTo(BigDecimal.ZERO) <= 0) {
            return null;
        }
        return cur.subtract(prev).multiply(BigDecimal.valueOf(100))
                .divide(prev, 2, RoundingMode.HALF_UP);
    }

    /**
     * 为全部候选基金计算综合量化潜力评分（0-100）= 收益动量 + 趋势 + 板块热点
     */
    private void applyQuantScores(List<AiFundPickDto> candidates, List<String> hotSectors) {
        if (candidates.isEmpty()) {
            return;
        }

        // 1. 收益动量：近1月/3月/6月加权收益后在候选池内做 min-max 归一化
        double[] weighted = new double[candidates.size()];
        double minW = Double.MAX_VALUE;
        double maxW = -Double.MAX_VALUE;
        for (int i = 0; i < candidates.size(); i++) {
            double w = weightedReturn(candidates.get(i));
            weighted[i] = w;
            minW = Math.min(minW, w);
            maxW = Math.max(maxW, w);
        }
        double span = maxW - minW;

        for (int i = 0; i < candidates.size(); i++) {
            AiFundPickDto c = candidates.get(i);
            double momentum = span <= 0 ? 50 : (weighted[i] - minW) / span * 100;
            double trendPercent = (c.getTrendScore() != null ? c.getTrendScore() : 0) / 20.0 * 100;
            double sectorPercent = calcSectorHotScore(c, hotSectors);
            double score = momentum * returnWeight + trendPercent * trendWeight + sectorPercent * sectorWeight;
            c.setQuantScore(Math.max(0, Math.min(100, (int) Math.round(score))));
        }
    }

    /**
     * 近1月/3月/6月加权收益（动量权重：1月40%、3月35%、6月25%）
     */
    private double weightedReturn(AiFundPickDto c) {
        double r = 0;
        if (c.getReturn1m() != null) {
            r += c.getReturn1m().doubleValue() * 0.4;
        }
        if (c.getReturn3m() != null) {
            r += c.getReturn3m().doubleValue() * 0.35;
        }
        if (c.getReturn6m() != null) {
            r += c.getReturn6m().doubleValue() * 0.25;
        }
        return r;
    }

    /**
     * 板块热点得分（0-100）：命中热门板块越靠前得分越高
     */
    private double calcSectorHotScore(AiFundPickDto c, List<String> hotSectors) {
        List<String> sectors = c.getSectors();
        if (sectors == null || sectors.isEmpty()) {
            return 0;
        }
        int best = -1;
        for (int i = 0; i < hotSectors.size(); i++) {
            String hot = hotSectors.get(i);
            if (hot == null || hot.isBlank()) {
                continue;
            }
            for (String s : sectors) {
                if (hot.equals(s)) {
                    if (best < 0 || i < best) {
                        best = i;
                    }
                }
            }
        }
        if (best < 0) {
            return 0;
        }
        int total = Math.max(1, hotSectors.size());
        return Math.max(0, 100 - (double) best / total * 100);
    }

    /**
     * 加载当前热门板块名称集合（概念涨幅榜前 N + 行业涨幅榜前 N，按排名先后排列）
     */
    private List<String> loadHotSectors() {
        Set<String> hot = new LinkedHashSet<>();
        appendHotSectors(hot, "concept");
        appendHotSectors(hot, "industry");
        log.info("AI 选基取用热点板块: {}", hot);
        return new ArrayList<>(hot);
    }

    private void appendHotSectors(Set<String> target, String type) {
        List<Map<String, String>> sectors = safeFetchSectors(type);
        sectors.stream()
                .limit(hotSectorTopN)
                .map(s -> s.get("name"))
                .filter(n -> n != null && !n.isBlank())
                .forEach(target::add);
    }

    private List<Map<String, String>> safeFetchSectors(String type) {
        try {
            return dataSource.fetchSectorPerformance(type);
        } catch (Exception e) {
            log.warn("获取{}板块涨幅失败: {}", type, e.getMessage());
            return Collections.emptyList();
        }
    }

    /**
     * 调用 AI 对候选基金做未来上涨潜力分析：注入大盘行情、热点板块与量化指标
     *
     * @return fundCode -> AI 结论（score/level/reason/riskTip）
     */
    private Map<String, AiFundPickDto> callAiAnalysis(List<AiFundPickDto> candidates) {
        StringBuilder context = new StringBuilder();
        context.append("【当前大盘指数行情】\n");
        appendMarketContext(context);
        context.append("\n【当前热点板块】\n");
        appendSectorGroup(context, "concept", "热门概念板块");
        appendSectorGroup(context, "industry", "热门行业板块");
        context.append("\n【近期市场消息面（财经快讯）】\n");
        appendNewsContext(context);

        List<Map<String, Object>> input = new ArrayList<>();
        for (AiFundPickDto c : candidates) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("fundCode", c.getFundCode());
            m.put("fundName", c.getFundName());
            m.put("latestNav", c.getLatestNav());
            m.put("sectors", c.getSectors());
            m.put("trendScore", c.getTrendScore());
            m.put("quantScore", c.getQuantScore());
            m.put("return1m", c.getReturn1m());
            m.put("return3m", c.getReturn3m());
            m.put("return6m", c.getReturn6m());
            m.put("positionPercent", c.getPositionPercent());
            m.put("drawdownPercent", c.getDrawdownPercent());
            input.add(m);
        }
        context.append("\n【候选基金量化指标】\n").append(safeToJson(input));

        ChatMessage system = new ChatMessage("system", AI_PROMPT);
        ChatMessage user = new ChatMessage("user", context.toString());
        String aiText = aiPort.chat(List.of(system, user));

        return parseAiResult(aiText);
    }

    /**
     * 在上下文中追加近期财经快讯（消息面），并将快讯关联板块代码解析为板块名称
     */
    private void appendNewsContext(StringBuilder sb) {
        if (!newsEnabled) {
            sb.append("- 未开启消息面数据（配置 news-enabled=false）。\n");
            return;
        }
        try {
            List<Map<String, String>> newsList = newsDataSource.fetchMarketNews(newsTopN);
            if (newsList == null || newsList.isEmpty()) {
                sb.append("- 财经快讯获取失败（数据源暂不可用）。\n");
                return;
            }
            Map<String, String> sectorNames = buildSectorCodeNameMap();
            int added = 0;
            for (Map<String, String> news : newsList) {
                if (added >= newsTopN) {
                    break;
                }
                String time = news.getOrDefault("time", "").trim();
                String summary = news.getOrDefault("summary", "").trim();
                if (summary.isBlank()) {
                    continue;
                }
                sb.append("- ").append(time.isBlank() ? "" : "[" + time + "] ").append(summary);
                String newsSectors = resolveNewsSectors(news.getOrDefault("sectors", ""), sectorNames);
                if (!newsSectors.isBlank()) {
                    sb.append("（关联板块：").append(newsSectors).append("）");
                }
                sb.append("\n");
                added++;
            }
            log.info("AI 选基注入 {} 条财经快讯作为消息面", added);
        } catch (Exception e) {
            log.warn("获取/注入财经快讯失败: {}", e.getMessage());
            sb.append("- 财经快讯获取失败。\n");
        }
    }

    /**
     * 构建板块代码 -> 板块名称映射（概念+行业板块）
     */
    private Map<String, String> buildSectorCodeNameMap() {
        Map<String, String> map = new HashMap<>();
        for (String type : Arrays.asList("concept", "industry")) {
            for (Map<String, String> s : safeFetchSectors(type)) {
                String code = s.getOrDefault("code", "");
                String name = s.getOrDefault("name", "");
                if (!code.isBlank() && !name.isBlank()) {
                    map.putIfAbsent(code, name);
                }
            }
        }
        return map;
    }

    /**
     * 将快讯的关联板块 secid（形如 90.BK0428）解析为可读板块名称；不可映射时返回空串
     */
    private String resolveNewsSectors(String secids, Map<String, String> sectorNames) {
        if (secids == null || secids.isBlank()) {
            return "";
        }
        List<String> names = new ArrayList<>();
        for (String secid : secids.split(",")) {
            String code = secid.contains(".") ? secid.substring(secid.indexOf('.') + 1) : secid;
            String name = sectorNames.get(code);
            if (name != null && !names.contains(name)) {
                names.add(name);
            }
        }
        return String.join("/", names);
    }

    /**
     * 在上下文中追加大盘指数实时行情
     */
    private void appendMarketContext(StringBuilder sb) {
        try {
            List<Map<String, String>> indices = dataSource.fetchMarketIndices();
            if (indices == null || indices.isEmpty()) {
                sb.append("- 大盘指数行情获取失败（数据源暂不可用）。\n");
                return;
            }
            for (Map<String, String> index : indices) {
                sb.append("- ").append(index.getOrDefault("name", ""))
                        .append("（").append(index.getOrDefault("code", "")).append("）：")
                        .append("点位 ").append(index.getOrDefault("price", "--"))
                        .append("，涨跌幅 ").append(index.getOrDefault("changePct", "--")).append("%\n");
            }
        } catch (Exception e) {
            log.warn("获取大盘指数行情失败: {}", e.getMessage());
            sb.append("- 大盘指数行情获取失败。\n");
        }
    }

    /**
     * 在上下文中追加指定类型的板块涨幅排行（涨幅榜前列）
     */
    private void appendSectorGroup(StringBuilder sb, String type, String title) {
        try {
            List<Map<String, String>> sectors = dataSource.fetchSectorPerformance(type);
            if (sectors == null || sectors.isEmpty()) {
                return;
            }
            sb.append(title).append("（当日涨幅前 ").append(Math.min(hotSectorTopN, sectors.size())).append("）：\n");
            sectors.stream().limit(hotSectorTopN).forEach(s -> sb.append("- ")
                    .append(s.getOrDefault("name", "")).append("：涨跌幅 ")
                    .append(s.getOrDefault("changePct", "--")).append("%\n"));
        } catch (Exception e) {
            log.warn("获取{}板块涨幅失败: {}", type, e.getMessage());
        }
    }

    /**
     * 解析 AI 返回的 JSON 对象：{"summary":"...","picks":[...]}
     */
    private Map<String, AiFundPickDto> parseAiResult(String aiText) {
        if (aiText == null || aiText.isBlank()) {
            return Collections.emptyMap();
        }
        String json = aiText;
        int start = json.indexOf('{');
        int end = json.lastIndexOf('}');
        if (start >= 0 && end > start) {
            json = json.substring(start, end + 1);
        }
        try {
            JsonNode root = objectMapper.readTree(json);
            JsonNode picks = root.has("picks") ? root.get("picks") : root;
            if (!picks.isArray()) {
                return Collections.emptyMap();
            }

            Map<String, AiFundPickDto> result = new HashMap<>();
            for (JsonNode node : picks) {
                if (node == null || !node.has("fundCode")) {
                    continue;
                }
                String code = node.get("fundCode").asText();
                Integer score = (node.has("buyScore") && !node.get("buyScore").isNull())
                        ? Math.max(0, Math.min(100, node.get("buyScore").asInt())) : null;
                String level = node.has("level") ? node.get("level").asText("") : "";
                String reason = node.has("reason") ? node.get("reason").asText("") : "";
                String riskTip = node.has("riskTip") ? node.get("riskTip").asText("") : "";
                result.put(code, AiFundPickDto.builder()
                        .buyScore(score)
                        .level(normalizeLevel(level))
                        .reason(reason)
                        .riskTip(riskTip)
                        .build());
            }
            return result;
        } catch (Exception e) {
            log.warn("解析 AI 选基结果失败: {}", e.getMessage());
            return Collections.emptyMap();
        }
    }

    /**
     * 归一化 AI 返回的建议级别
     */
    private String normalizeLevel(String level) {
        if (level == null || level.isBlank()) {
            return "谨慎关注";
        }
        if (level.contains("强")) {
            return "强烈推荐";
        }
        if (level.contains("推荐") || level.contains("买入")) {
            return "推荐";
        }
        return "谨慎关注";
    }

    /**
     * AI 不可用时按量化潜力评分兜底
     */
    private void applyFallbackScore(AiFundPickDto c) {
        int score = c.getQuantScore() != null ? c.getQuantScore() : 50;
        c.setBuyScore(Math.max(0, Math.min(100, score)));
        c.setLevel(score >= 70 ? "推荐" : "谨慎关注");
        if (c.getReason() == null || c.getReason().isBlank()) {
            List<String> sectors = c.getSectors();
            String sectorDesc = sectors == null || sectors.isEmpty()
                    ? "无明确板块归属" : String.join("/", (CharSequence[]) sectors.toArray(new String[0]));
            c.setReason("量化潜力候选：所属板块[" + sectorDesc + "]受当前行情关注，收益动量与趋势占优，可结合自身风险偏好进一步研究。");
        }
        if (c.getRiskTip() == null || c.getRiskTip().isBlank()) {
            c.setRiskTip("上涨潜力基于历史动量与当前行情推断，不构成未来收益保证，请注意追高风险。");
        }
    }

    private String safeToJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            return String.valueOf(value);
        }
    }

    private BigDecimal round1(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return BigDecimal.ZERO;
        }
        return BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP);
    }

    private String convertTypeName(Integer type) {
        if (type == null) {
            return "";
        }
        return switch (type) {
            case 1 -> "股票型";
            case 2 -> "混合型";
            case 3 -> "债券型";
            case 4 -> "货币型";
            case 5 -> "另类";
            case 6 -> "FOF";
            case 7 -> "QDII";
            default -> "其他";
        };
    }

    private static final String AI_PROMPT = """
            你是 FundView 系统的专业基金分析师，擅长结合宏观行情、板块热点、消息面与趋势动量，研判基金的未来上涨潜力。
            用户提供了当前的大盘指数行情、热点板块涨幅、近期财经快讯消息面，以及若干只候选基金的量化指标。

            候选基金指标说明：
            - sectors：基金名称/子类型匹配出的所属板块或主题
            - trendScore：趋势得分（0-20，越高说明净值越站上20日/60日均线）
            - return1m/return3m/return6m：近1月/3月/6月收益（%）
            - positionPercent：近1年净值位置分位（高=接近区间高点）
            - drawdownPercent：距近1年高点回撤（%）
            - quantScore：系统预先给出的上涨潜力量化综合评分（0-100）

            分析要点：
            1. 只寻找未来最可能出现较大涨幅的基金，而不是"跌得多、位置低"的基金；低位但趋势走坏的基金请谨慎。
            2. 优先关注当前行情热点度高（所属板块位列涨幅榜前列）、收益动量强（近1月/3月/6月收益持续向好）、趋势明确（净值站上20日/60日均线）的基金。
            3. 结合大盘指数环境综合判断：指数走强、热点板块聚集的顺势板块更可能产生超额收益；指数偏弱或热点分散时要控制仓位，防范追高回撤。
            4. 结合消息面（财经快讯）分析：快讯往往提前反映政策、产业、公司层面变化，若某板块同时出现热点行情叠加政策扶持、产业升级、公司业绩等利好消息，上涨持续性更强；若消息面出现利空（监管收紧、业绩暴雷、行业景气下行等），应调低评分并加强风险提示。
            5. 结合板块景气度分析持续性：热点若同时具备政策、产业周期等支撑更可能延续，若仅为短期脉冲式上涨则需降低评分并加强风险提示。
            6. 不要虚构候选之外的基金，也不要分析缺失指标的基金（指标可能为 null）。

            输出要求（必须严格遵守）：
            1. 只输出一个 JSON 对象，不要输出任何其他文字、注释或 markdown 代码块标记。
            2. JSON 结构固定为：{"summary":"总体上涨潜力研判与入场节奏建议，不超过80字","picks":[...]}
            3. picks 数组中每个元素格式：{"fundCode":"基金代码","buyScore":0到100的整数评分（越高代表未来上涨潜力越被看好）,"level":"强烈推荐 或 推荐 或 谨慎关注","reason":"判断依据与上涨潜力分析，不超过80字","riskTip":"风险提示，不超过40字"}
            4. 输入中的每只基金都要在 picks 中出现。
            """;
}