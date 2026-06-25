package com.fundanalysis.application.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fundanalysis.common.util.RedisCacheService;
import com.fundanalysis.common.util.TradingDayUtil;
import com.fundanalysis.infrastructure.persistence.entity.FundInfoEntity;
import com.fundanalysis.infrastructure.persistence.entity.FundNavEntity;
import com.fundanalysis.infrastructure.persistence.mapper.FundInfoMapper;
import com.fundanalysis.infrastructure.persistence.mapper.FundNavMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 行业轮动分析服务
 * 分析板块资金流向、动量指标和轮动模式
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SectorRotationService {

    private final FundInfoMapper fundInfoMapper;
    private final FundNavMapper fundNavMapper;
    private final SectorClassificationService sectorClassificationService;
    private final TradingDayUtil tradingDayUtil;
    private final RedisCacheService redisCacheService;

    /** Redis 缓存前缀 */
    private static final String CACHE_PREFIX = "sector:rotation:";
    /** 缓存有效期：30分钟（轮动数据基于实际净值，每天只更新一次） */
    private static final long CACHE_TTL_MINUTES = 30;

    /** 板块-基金代码映射缓存：避免每次查询重复执行 JSON_CONTAINS */
    private volatile Map<String, List<String>> sectorFundCodesCache = null;
    private volatile long sectorFundCodesCacheTime = 0;
    private static final long SECTOR_CODES_CACHE_TTL = 30 * 60 * 1000; // 30分钟

    /**
     * 获取板块轮动数据
     * @param type "concept" 或 "industry"
     * @param days 分析天数
     */
    public Map<String, Object> getSectorRotationData(String type, int days) {
        String cacheKey = CACHE_PREFIX + "data:" + type + ":" + days;

        // 尝试从 Redis 获取缓存
        try {
            Map<String, Object> cached = redisCacheService.get(cacheKey, new TypeReference<Map<String, Object>>() {});
            if (cached != null && !cached.isEmpty()) {
                log.debug("板块轮动数据命中Redis缓存: {}", cacheKey);
                return cached;
            }
        } catch (Exception e) {
            log.debug("Redis缓存读取失败: {}", e.getMessage());
        }

        // 获取板块历史收益数据
        Map<String, List<BigDecimal>> sectorReturns = getSectorHistoricalReturns(type, days);

        // 计算各板块的动量指标
        List<Map<String, Object>> sectors = new ArrayList<>();
        for (Map.Entry<String, List<BigDecimal>> entry : sectorReturns.entrySet()) {
            String sectorName = entry.getKey();
            List<BigDecimal> returns = entry.getValue();
            if (returns.isEmpty()) continue;

            Map<String, Object> sector = new LinkedHashMap<>();
            sector.put("name", sectorName);

            // 累计收益
            BigDecimal totalReturn = calculateCumulativeReturn(returns);
            sector.put("totalReturn", totalReturn);

            // 分段收益
            BigDecimal return5d = calculateCumulativeReturn(returns, 5);
            BigDecimal return10d = calculateCumulativeReturn(returns, 10);
            BigDecimal return20d = calculateCumulativeReturn(returns, 20);
            sector.put("return5d", return5d);
            sector.put("return10d", return10d);
            sector.put("return20d", return20d);

            // 动量得分：短期(5d)权重40% + 中期(10d)权重35% + 长期(20d)权重25%
            BigDecimal momentum = BigDecimal.ZERO;
            if (returns.size() >= 5) {
                momentum = momentum.add(return5d.multiply(new BigDecimal("0.4")));
            }
            if (returns.size() >= 10) {
                momentum = momentum.add(return10d.multiply(new BigDecimal("0.35")));
            }
            if (returns.size() >= 20) {
                momentum = momentum.add(return20d.multiply(new BigDecimal("0.25")));
            }
            sector.put("momentum", momentum.setScale(4, RoundingMode.HALF_UP));

            // 资金流向：短期vs长期
            String flowDirection = "stable";
            if (returns.size() >= 10 && returns.size() >= 5) {
                int cmp = return5d.compareTo(return10d);
                if (cmp > 0) flowDirection = "accelerating";  // 短期 > 长期 = 加速流入
                else if (cmp < 0) flowDirection = "decelerating"; // 短期 < 长期 = 减速流入
            }
            sector.put("flowDirection", flowDirection);

            // 最近一天收益
            sector.put("latestReturn", returns.isEmpty() ? BigDecimal.ZERO : returns.get(returns.size() - 1));

            // 收益率序列（用于画sparkline）
            sector.put("returnHistory", returns);

            sectors.add(sector);
        }

        // 按动量排序
        sectors.sort((a, b) -> {
            BigDecimal ma = (BigDecimal) a.get("momentum");
            BigDecimal mb = (BigDecimal) b.get("momentum");
            return mb.compareTo(ma);
        });

        // 添加排名
        for (int i = 0; i < sectors.size(); i++) {
            sectors.get(i).put("rank", i + 1);
        }

        // 计算四象限分类
        Map<String, Object> signals = calculateRotationSignals(sectors);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sectors", sectors);
        result.put("signals", signals);
        result.put("days", days);
        result.put("type", type);
        result.put("sectorCount", sectors.size());

        // 写入 Redis 缓存
        try {
            long ttlMinutes = tradingDayUtil.isTradingDay(LocalDate.now()) ? CACHE_TTL_MINUTES : 30;
            redisCacheService.set(cacheKey, result, ttlMinutes, TimeUnit.MINUTES);
        } catch (Exception e) {
            log.debug("Redis缓存写入失败: {}", e.getMessage());
        }

        return result;
    }

    /**
     * 获取板块资金流向数据
     */
    public Map<String, Object> getSectorFlowData(String type) {
        String cacheKey = CACHE_PREFIX + "flow:" + type;

        // 尝试从 Redis 获取缓存
        try {
            Map<String, Object> cached = redisCacheService.get(cacheKey, new TypeReference<Map<String, Object>>() {});
            if (cached != null && !cached.isEmpty()) {
                log.debug("板块资金流向命中Redis缓存: {}", cacheKey);
                return cached;
            }
        } catch (Exception e) {
            log.debug("Redis缓存读取失败: {}", e.getMessage());
        }

        Map<String, List<BigDecimal>> sectorReturns = getSectorHistoricalReturns(type, 20);

        List<Map<String, Object>> sectors = new ArrayList<>();
        for (Map.Entry<String, List<BigDecimal>> entry : sectorReturns.entrySet()) {
            String sectorName = entry.getKey();
            List<BigDecimal> returns = entry.getValue();
            if (returns.isEmpty()) continue;

            Map<String, Object> sector = new LinkedHashMap<>();
            sector.put("name", sectorName);
            sector.put("return1d", getRecentReturn(returns, 1));
            sector.put("return5d", calculateCumulativeReturn(returns, 5));
            sector.put("return10d", calculateCumulativeReturn(returns, 10));
            sector.put("return20d", calculateCumulativeReturn(returns, 20));

            // 流向判断
            BigDecimal shortTerm = calculateCumulativeReturn(returns, 5);
            BigDecimal longTerm = calculateCumulativeReturn(returns, 20);
            String flow;
            if (shortTerm.compareTo(BigDecimal.ZERO) > 0 && longTerm.compareTo(BigDecimal.ZERO) > 0) {
                flow = shortTerm.compareTo(longTerm) > 0 ? "accelerating" : "stable";
            } else if (shortTerm.compareTo(BigDecimal.ZERO) > 0 && longTerm.compareTo(BigDecimal.ZERO) <= 0) {
                flow = "turning_up";  // 由弱转强
            } else if (shortTerm.compareTo(BigDecimal.ZERO) <= 0 && longTerm.compareTo(BigDecimal.ZERO) > 0) {
                flow = "turning_down"; // 由强转弱
            } else {
                flow = "weak"; // 持续弱势
            }
            sector.put("flowDirection", flow);

            sectors.add(sector);
        }

        // 按5日收益排序
        sectors.sort((a, b) -> {
            BigDecimal ra = (BigDecimal) a.get("return5d");
            BigDecimal rb = (BigDecimal) b.get("return5d");
            return rb.compareTo(ra);
        });

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("sectors", sectors);
        result.put("type", type);

        // 写入 Redis 缓存
        try {
            long ttlMinutes = tradingDayUtil.isTradingDay(LocalDate.now()) ? CACHE_TTL_MINUTES : 30;
            redisCacheService.set(cacheKey, result, ttlMinutes, TimeUnit.MINUTES);
        } catch (Exception e) {
            log.debug("Redis缓存写入失败: {}", e.getMessage());
        }

        return result;
    }

    /**
     * 获取板块热力图数据
     */
    public Map<String, Object> getSectorHeatmap(String type, int days) {
        String cacheKey = CACHE_PREFIX + "heatmap:" + type + ":" + days;

        // 尝试从 Redis 获取缓存
        try {
            Map<String, Object> cached = redisCacheService.get(cacheKey, new TypeReference<Map<String, Object>>() {});
            if (cached != null && !cached.isEmpty()) {
                log.debug("板块热力图命中Redis缓存: {}", cacheKey);
                return cached;
            }
        } catch (Exception e) {
            log.debug("Redis缓存读取失败: {}", e.getMessage());
        }

        Map<String, List<BigDecimal>> sectorReturns = getSectorHistoricalReturns(type, days);

        // 获取日期列表
        List<String> dateList = new ArrayList<>();
        LocalDate date = LocalDate.now();
        for (int i = days - 1; i >= 0; i--) {
            LocalDate d = date.minusDays(i);
            if (tradingDayUtil.isTradingDay(d)) {
                dateList.add(d.toString());
            }
        }

        // 构建热力图数据：sectors x dates
        List<Map<String, Object>> heatmapData = new ArrayList<>();
        for (Map.Entry<String, List<BigDecimal>> entry : sectorReturns.entrySet()) {
            String sectorName = entry.getKey();
            List<BigDecimal> returns = entry.getValue();

            for (int i = 0; i < Math.min(returns.size(), dateList.size()); i++) {
                Map<String, Object> cell = new LinkedHashMap<>();
                cell.put("sector", sectorName);
                cell.put("date", dateList.get(i));
                cell.put("value", returns.get(i));
                heatmapData.add(cell);
            }
        }

        // 按累计收益排序板块名
        List<String> sortedSectors = sectorReturns.entrySet().stream()
                .sorted((a, b) -> {
                    BigDecimal sa = calculateCumulativeReturn(a.getValue());
                    BigDecimal sb = calculateCumulativeReturn(b.getValue());
                    return sb.compareTo(sa);
                })
                .map(Map.Entry::getKey)
                .collect(Collectors.toList());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("data", heatmapData);
        result.put("sectors", sortedSectors);
        result.put("dates", dateList);
        result.put("type", type);

        // 写入 Redis 缓存
        try {
            long ttlMinutes = tradingDayUtil.isTradingDay(LocalDate.now()) ? CACHE_TTL_MINUTES : 30;
            redisCacheService.set(cacheKey, result, ttlMinutes, TimeUnit.MINUTES);
        } catch (Exception e) {
            log.debug("Redis缓存写入失败: {}", e.getMessage());
        }

        return result;
    }

    // ========== 内部方法 ==========

    /**
     * 获取板块历史日收益率（使用SQL聚合优化）
     */
    private Map<String, List<BigDecimal>> getSectorHistoricalReturns(String type, int days) {
        String cacheKey = CACHE_PREFIX + type + ":" + days;

        // 尝试从 Redis 获取缓存
        try {
            Map<String, List<BigDecimal>> cached = redisCacheService.get(cacheKey,
                    new TypeReference<Map<String, List<BigDecimal>>>() {});
            if (cached != null && !cached.isEmpty()) {
                log.debug("板块轮动数据命中Redis缓存: {}", cacheKey);
                return cached;
            }
        } catch (Exception e) {
            log.debug("Redis缓存读取失败: {}", e.getMessage());
        }

        // 获取最近N个交易日的日期
        List<LocalDate> tradingDays = new ArrayList<>();
        LocalDate date = LocalDate.now();
        while (tradingDays.size() < days) {
            if (tradingDayUtil.isTradingDay(date)) {
                tradingDays.add(date);
            }
            date = date.minusDays(1);
        }
        Collections.reverse(tradingDays);

        if (tradingDays.isEmpty()) return Collections.emptyMap();

        LocalDate startDate = tradingDays.get(0);

        // 使用板块-基金代码映射缓存，避免 N+1 JSON_CONTAINS 子查询
        Map<String, Map<LocalDate, BigDecimal>> sectorDateAvg = new LinkedHashMap<>();
        Map<String, List<String>> sectorCodesMap = getSectorFundCodesMap(type);

        for (Map.Entry<String, List<String>> entry : sectorCodesMap.entrySet()) {
            String sector = entry.getKey();
            List<String> fundCodes = entry.getValue();
            if (fundCodes.isEmpty()) continue;

            // 分批查询：用 SUM + COUNT 代替 AVG，确保多批次合并时计算正确的加权平均
            Map<LocalDate, BigDecimal> dateSums = new LinkedHashMap<>();
            Map<LocalDate, Long> dateCounts = new LinkedHashMap<>();
            int batchSize = 500;
            for (int i = 0; i < fundCodes.size(); i += batchSize) {
                List<String> batch = fundCodes.subList(i, Math.min(i + batchSize, fundCodes.size()));
                List<Map<String, Object>> results = fundNavMapper.selectMaps(
                        new QueryWrapper<FundNavEntity>()
                                .in("fund_code", batch)
                                .ge("nav_date", startDate)
                                .isNotNull("daily_return")
                                .eq("is_estimate", 0)
                                .select("nav_date", "SUM(daily_return) as sum_return", "COUNT(*) as cnt")
                                .groupBy("nav_date")
                                .orderByAsc("nav_date"));

                for (Map<String, Object> row : results) {
                    LocalDate navDate = row.get("nav_date") instanceof LocalDate
                            ? (LocalDate) row.get("nav_date")
                            : LocalDate.parse(row.get("nav_date").toString());
                    BigDecimal sumReturn = row.get("sum_return") instanceof BigDecimal
                            ? (BigDecimal) row.get("sum_return")
                            : new BigDecimal(row.get("sum_return").toString());
                    long count = ((Number) row.get("cnt")).longValue();
                    dateSums.merge(navDate, sumReturn, BigDecimal::add);
                    dateCounts.merge(navDate, count, Long::sum);
                }
            }

            // 计算加权平均：总和 / 总数
            Map<LocalDate, BigDecimal> dateAvgs = new LinkedHashMap<>();
            for (Map.Entry<LocalDate, BigDecimal> sumEntry : dateSums.entrySet()) {
                LocalDate navDate = sumEntry.getKey();
                long count = dateCounts.getOrDefault(navDate, 1L);
                dateAvgs.put(navDate, sumEntry.getValue()
                        .divide(new BigDecimal(count), 4, RoundingMode.HALF_UP));
            }

            if (!dateAvgs.isEmpty()) {
                sectorDateAvg.put(sector, dateAvgs);
            }
        }

        // 转换为最终格式：sector -> List<dailyAvg>
        Map<String, List<BigDecimal>> sectorReturns = new LinkedHashMap<>();
        for (Map.Entry<String, Map<LocalDate, BigDecimal>> entry : sectorDateAvg.entrySet()) {
            String sectorName = entry.getKey();
            Map<LocalDate, BigDecimal> dateAvgs = entry.getValue();

            List<BigDecimal> dailyAvg = new ArrayList<>();
            for (LocalDate tradeDate : tradingDays) {
                BigDecimal avg = dateAvgs.getOrDefault(tradeDate, BigDecimal.ZERO);
                dailyAvg.add(avg);
            }
            sectorReturns.put(sectorName, dailyAvg);
        }

        // 写入 Redis 缓存（交易时段10分钟，非交易时段30分钟）
        try {
            long ttlMinutes = tradingDayUtil.isTradingDay(LocalDate.now()) ? CACHE_TTL_MINUTES : 30;
            redisCacheService.set(cacheKey, sectorReturns, ttlMinutes, TimeUnit.MINUTES);
            log.debug("板块轮动数据写入Redis缓存: {}, TTL={}分钟", cacheKey, ttlMinutes);
        } catch (Exception e) {
            log.debug("Redis缓存写入失败: {}", e.getMessage());
        }

        return sectorReturns;
    }

    /**
     * 获取板块-基金代码映射（带缓存）
     * <p>
     * 预先查询所有活跃基金的 tags，按板块分组缓存。
     * 避免每次请求都执行 40+ 次 JSON_CONTAINS 子查询。
     */
    private Map<String, List<String>> getSectorFundCodesMap(String type) {
        if (sectorFundCodesCache != null && System.currentTimeMillis() - sectorFundCodesCacheTime < SECTOR_CODES_CACHE_TTL) {
            return sectorFundCodesCache;
        }

        Map<String, List<String>> result = new LinkedHashMap<>();
        // 根据类型选择正确的板块定义：concept 用概念板块，industry 用行业板块
        List<SectorClassificationService.SectorInfo> allSectors = "industry".equals(type)
                ? sectorClassificationService.getIndustrySectors()
                : sectorClassificationService.getAllSectors();

        if ("concept".equals(type)) {
            // 批量加载所有活跃股票/混合型基金的 tags
            List<FundInfoEntity> funds = fundInfoMapper.selectList(
                    new QueryWrapper<FundInfoEntity>()
                            .eq("status", 1)
                            .in("fund_type", 1, 2)
                            .select("fund_code", "fund_name", "tags"));

            for (SectorClassificationService.SectorInfo sector : allSectors) {
                List<String> matchedCodes = new ArrayList<>();
                for (FundInfoEntity fund : funds) {
                    if (fund.getTags() != null && fund.getTags().contains("\"" + sector.name() + "\"")) {
                        matchedCodes.add(fund.getFundCode());
                    }
                }
                if (!matchedCodes.isEmpty()) {
                    result.put(sector.name(), matchedCodes);
                }
            }
        } else {
            // industry 类型：关键词匹配
            List<FundInfoEntity> funds = fundInfoMapper.selectList(
                    new QueryWrapper<FundInfoEntity>()
                            .eq("status", 1)
                            .in("fund_type", 1, 2)
                            .select("fund_code", "fund_name"));

            for (SectorClassificationService.SectorInfo sector : allSectors) {
                List<String> keywords = sector.keywords();
                if (keywords == null || keywords.isEmpty()) continue;
                List<String> matchedCodes = new ArrayList<>();
                for (FundInfoEntity fund : funds) {
                    String name = fund.getFundName();
                    if (name != null) {
                        for (String kw : keywords) {
                            if (name.contains(kw)) {
                                matchedCodes.add(fund.getFundCode());
                                break;
                            }
                        }
                    }
                }
                if (!matchedCodes.isEmpty()) {
                    result.put(sector.name(), matchedCodes);
                }
            }
        }

        sectorFundCodesCache = result;
        sectorFundCodesCacheTime = System.currentTimeMillis();
        log.info("刷新板块-基金代码映射缓存: {} 个板块", result.size());
        return result;
    }

    /**
     * 转义SQL字符串中的特殊字符
     */
    private String escapeSql(String value) {
        if (value == null) return "";
        return value.replace("\\", "\\\\")
                    .replace("'", "\\'")
                    .replace("\"", "\\\"")
                    .replace("%", "\\%")
                    .replace("_", "\\_");
    }

    private List<String> parseSectors(FundInfoEntity fund, String type) {
        List<String> sectors = new ArrayList<>();
        if ("concept".equals(type) && fund.getTags() != null && !fund.getTags().isEmpty()) {
            try {
                String tags = fund.getTags().trim();
                if (tags.startsWith("[")) {
                    // 使用Jackson解析JSON数组
                    com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
                    List<String> parsed = mapper.readValue(tags, new com.fasterxml.jackson.core.type.TypeReference<List<String>>() {});
                    if (parsed != null) {
                        sectors.addAll(parsed);
                    }
                }
            } catch (Exception e) {
                // ignore parse errors
            }
        } else if ("industry".equals(type)) {
            // 用SectorClassificationService的关键词匹配
            List<String> matched = sectorClassificationService.detectSectors(fund.getFundName());
            if (matched != null && !matched.isEmpty()) {
                sectors.addAll(matched);
            }
        }
        return sectors;
    }

    private BigDecimal calculateCumulativeReturn(List<BigDecimal> returns) {
        return calculateCumulativeReturn(returns, returns.size());
    }

    private BigDecimal calculateCumulativeReturn(List<BigDecimal> returns, int period) {
        if (returns == null || returns.isEmpty()) return BigDecimal.ZERO;
        int start = Math.max(0, returns.size() - period);
        BigDecimal cumulative = BigDecimal.ONE;
        for (int i = start; i < returns.size(); i++) {
            // 复合收益：(1 + r1) * (1 + r2) * ... - 1
            BigDecimal rate = returns.get(i).divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP);
            cumulative = cumulative.multiply(BigDecimal.ONE.add(rate));
        }
        return cumulative.subtract(BigDecimal.ONE).multiply(new BigDecimal("100"))
                .setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal getRecentReturn(List<BigDecimal> returns, int n) {
        if (returns == null || returns.isEmpty()) return BigDecimal.ZERO;
        int start = Math.max(0, returns.size() - n);
        return returns.subList(start, returns.size()).stream()
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * 计算四象限轮动信号
     */
    private Map<String, Object> calculateRotationSignals(List<Map<String, Object>> sectors) {
        if (sectors.isEmpty()) return Collections.emptyMap();

        // 计算动量和收益的中位数
        List<BigDecimal> momentums = sectors.stream()
                .map(s -> (BigDecimal) s.get("momentum"))
                .sorted()
                .collect(Collectors.toList());
        BigDecimal medianMomentum = momentums.get(momentums.size() / 2);

        List<BigDecimal> returns20d = sectors.stream()
                .map(s -> (BigDecimal) s.get("return20d"))
                .sorted()
                .collect(Collectors.toList());
        BigDecimal medianReturn = returns20d.get(returns20d.size() / 2);

        // 四象限分类
        List<String> leading = new ArrayList<>();    // 高动量 + 高收益 = 领涨
        List<String> weakening = new ArrayList<>();  // 高动量 + 低收益 = 走弱
        List<String> improving = new ArrayList<>();  // 低动量 + 高收益 = 改善
        List<String> lagging = new ArrayList<>();    // 低动量 + 低收益 = 滞后

        for (Map<String, Object> sector : sectors) {
            String name = (String) sector.get("name");
            BigDecimal momentum = (BigDecimal) sector.get("momentum");
            BigDecimal ret20d = (BigDecimal) sector.get("return20d");

            boolean highMomentum = momentum.compareTo(medianMomentum) >= 0;
            boolean highReturn = ret20d.compareTo(medianReturn) >= 0;

            if (highMomentum && highReturn) leading.add(name);
            else if (highMomentum && !highReturn) weakening.add(name);
            else if (!highMomentum && highReturn) improving.add(name);
            else lagging.add(name);
        }

        Map<String, Object> signals = new LinkedHashMap<>();
        signals.put("leading", leading);
        signals.put("weakening", weakening);
        signals.put("improving", improving);
        signals.put("lagging", lagging);

        // 轮动速度：板块排名变化的标准差
        signals.put("rotationSpeed", calculateRotationSpeed(sectors));

        return signals;
    }

    private String calculateRotationSpeed(List<Map<String, Object>> sectors) {
        // 简化：基于动量分化的程度判断轮动速度
        if (sectors.size() < 5) return "slow";

        BigDecimal maxMomentum = (BigDecimal) sectors.get(0).get("momentum");
        BigDecimal minMomentum = (BigDecimal) sectors.get(sectors.size() - 1).get("momentum");
        BigDecimal spread = maxMomentum.subtract(minMomentum);

        if (spread.compareTo(new BigDecimal("5")) > 0) return "fast";
        if (spread.compareTo(new BigDecimal("2")) > 0) return "normal";
        return "slow";
    }
}
