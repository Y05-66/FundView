package com.fundanalysis.application.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fundanalysis.common.util.TradingDayUtil;
import com.fundanalysis.config.FundAnalysisProperties;
import com.fundanalysis.infrastructure.persistence.entity.FundHoldingEntity;
import com.fundanalysis.infrastructure.persistence.entity.FundInfoEntity;
import com.fundanalysis.infrastructure.persistence.entity.FundNavEntity;
import com.fundanalysis.infrastructure.persistence.mapper.FundHoldingMapper;
import com.fundanalysis.infrastructure.persistence.mapper.FundInfoMapper;
import com.fundanalysis.infrastructure.persistence.mapper.FundNavMapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class SectorClassificationService {

    private final FundInfoMapper fundInfoMapper;
    private final FundNavMapper fundNavMapper;
    private final FundHoldingMapper fundHoldingMapper;
    private final ObjectMapper objectMapper;
    private final TradingDayUtil tradingDayUtil;
    private final FundAnalysisProperties fundAnalysisProperties;

    /**
     * 概念板块关键词映射：板块名 → 关键词列表
     * <p>来自外部配置 fund.analysis.sector.concept-keywords，代码不写死板块数据。</p>
     */
    private Map<String, List<String>> conceptKeywords() {
        return fundAnalysisProperties.getSector().getConceptKeywords();
    }

    /**
     * 行业板块关键词映射：板块名 → 关键词列表
     * <p>来自外部配置 fund.analysis.sector.industry-keywords。</p>
     */
    private Map<String, List<String>> industryKeywords() {
        return fundAnalysisProperties.getSector().getIndustryKeywords();
    }

    /**
     * 基金子类型 → 板块 映射
     * <p>来自外部配置 fund.analysis.sector.sub-type-to-sector。</p>
     */
    private Map<String, List<String>> subTypeToSector() {
        return fundAnalysisProperties.getSector().getSubTypeToSector();
    }

    /**
     * 重仓股名称关键词 → 板块 映射（持仓穿透兜底）
     * <p>来自外部配置 fund.analysis.sector.stock-keywords。</p>
     */
    private Map<String, List<String>> stockKeywords() {
        return fundAnalysisProperties.getSector().getStockKeywords();
    }

    /**
     * 基金类型兜底名称映射：类型码 → 名称
     * <p>来自外部配置 fund.analysis.sector.fallback-type-name。</p>
     */
    private String fallbackTypeName(Integer typeCode) {
        return fundAnalysisProperties.getSector().getFallbackTypeName().getOrDefault(typeCode, "未分类");
    }

    /**
     * 基金会类型兜底标签集合（用于过滤 tags 中的"混合型/股票型"等非板块标签）
     * <p>来自外部配置 fund.analysis.sector.fallback-type-labels。</p>
     */
    private Set<String> fallbackTypeLabels() {
        return fundAnalysisProperties.getSector().getFallbackTypeLabels();
    }

    /**
     * 获取热门板块关键词列表（前端用于热门筛选与标记）
     * <p>来自外部配置 fund.analysis.sector.hot-keywords。</p>
     */
    public List<String> getHotKeywords() {
        List<String> keywords = fundAnalysisProperties.getSector().getHotKeywords();
        return keywords != null ? keywords : List.of();
    }

    /**
     * 获取所有概念板块列表
     */
    public List<SectorInfo> getAllSectors() {
        return conceptKeywords().entrySet().stream()
                .map(e -> new SectorInfo(e.getKey(), e.getValue()))
                .toList();
    }

    /**
     * 获取行业板块列表
     */
    public List<SectorInfo> getIndustrySectors() {
        return industryKeywords().entrySet().stream()
                .map(e -> new SectorInfo(e.getKey(), e.getValue()))
                .toList();
    }

    /**
     * 获取基金所属板块
     */
    public List<String> detectSectors(String fundName) {
        if (fundName == null) return List.of();

        List<String> sectors = new ArrayList<>();
        for (Map.Entry<String, List<String>> entry : conceptKeywords().entrySet()) {
            for (String keyword : entry.getValue()) {
                if (fundName.contains(keyword)) {
                    sectors.add(entry.getKey());
                    break;
                }
            }
        }
        return sectors;
    }

    /**
     * 获取板块基金列表
     */
    public Map<String, List<FundInfoEntity>> getSectorFunds() {
        List<FundInfoEntity> allFunds = fundInfoMapper.selectList(
                new QueryWrapper<FundInfoEntity>()
                        .eq("status", 1)
                        .in("fund_type", 1, 2)  // 只看股票型和混合型
        );

        Map<String, List<FundInfoEntity>> sectorMap = new LinkedHashMap<>();

        for (FundInfoEntity fund : allFunds) {
            List<String> sectors = detectSectors(fund.getFundName());
            for (String sector : sectors) {
                sectorMap.computeIfAbsent(sector, k -> new ArrayList<>()).add(fund);
            }
        }

        // Sort by fund count descending
        return sectorMap.entrySet().stream()
                .sorted((a, b) -> b.getValue().size() - a.getValue().size())
                .collect(Collectors.toMap(
                        Map.Entry::getKey,
                        Map.Entry::getValue,
                        (e1, e2) -> e1,
                        LinkedHashMap::new
                ));
    }

    /**
     * 获取板块统计
     */
    public Map<String, Integer> getSectorStatistics() {
        Map<String, List<FundInfoEntity>> sectorFunds = getSectorFunds();
        return sectorFunds.entrySet().stream()
                .collect(Collectors.toMap(
                        Map.Entry::getKey,
                        e -> e.getValue().size(),
                        (e1, e2) -> e1,
                        LinkedHashMap::new
                ));
    }

    /**
     * 获取指定板块的基金列表（附带最近交易日涨跌幅）
     * <p>宽松匹配策略（宁可多选，不要求精确）：
     * 1) 基金名称 / tags 包含板块名或该板块关键词；
     * 2) 板块名模糊继承：板块名中包含本地已定义板块名或其关键词时，并入该本地板块的基金；
     * 3) 持仓穿透：重仓股名称包含板块名或相关关键词的基金，视为持有关联股票。</p>
     */
    public List<Map<String, Object>> getFundsBySector(String sector) {
        if (sector == null || sector.isBlank()) return List.of();

        // 该板块对应的名称关键词（概念或行业板块映射，没有时仅按名称包含匹配）
        List<String> matchedKeywords = conceptKeywords().get(sector);
        if (matchedKeywords == null) matchedKeywords = industryKeywords().get(sector);
        final List<String> keywords = matchedKeywords == null ? List.of() : matchedKeywords;

        List<FundInfoEntity> allFunds = fundInfoMapper.selectList(
                new QueryWrapper<FundInfoEntity>()
                        .eq("status", 1)
                        .in("fund_type", 1, 2)
        );
        if (allFunds.isEmpty()) return List.of();

        // 1. 直接匹配（高相关，板块区分度的主要来源）：
        //    相关度分数越低越优先：0=名称含板块名原文，1=名称含该板块关键词，2=tags与板块名互含
        //    命中充足时不再向下扩张，避免不同板块展示成同一批基金
        Map<String, Integer> matchedScores = new LinkedHashMap<>();
        for (FundInfoEntity fund : allFunds) {
            String name = fund.getFundName();
            if (name == null) continue;
            int score = Integer.MAX_VALUE;
            if (name.contains(sector)) {
                score = 0;
            } else {
                for (String keyword : keywords) {
                    if (keyword != null && !keyword.isBlank() && name.contains(keyword)) {
                        score = 1;
                        break;
                    }
                }
            }
            if (score > 2 && fund.getTags() != null && !fund.getTags().isBlank()) {
                try {
                    List<String> tags = objectMapper.readValue(fund.getTags(),
                            new TypeReference<List<String>>() {});
                    for (String tag : tags) {
                        if (tag != null && tag.length() >= 2 && (sector.contains(tag) || tag.contains(sector))) {
                            score = 2;
                            break;
                        }
                    }
                } catch (Exception ignored) {}
            }
            if (score < Integer.MAX_VALUE) {
                matchedScores.merge(fund.getFundCode(), score, Math::min);
            }
        }

        // 只有直接匹配为空时，才逐步放宽（保证有内容的同时避免全军同质）
        if (matchedScores.isEmpty()) {
            List<String> relatedKeywords = new ArrayList<>();
            collectSectorRelatedKeywords(sector, conceptKeywords(), relatedKeywords);
            collectSectorRelatedKeywords(sector, industryKeywords(), relatedKeywords);

            // 2. 板块名模糊继承：板块名包含本地板块名或其关键词时，并入该板块下按名称命中的基金
            if (!relatedKeywords.isEmpty()) {
                for (FundInfoEntity fund : allFunds) {
                    String name = fund.getFundName();
                    if (name == null) continue;
                    for (String keyword : relatedKeywords) {
                        if (name.contains(keyword)) {
                            matchedScores.put(fund.getFundCode(), 3);
                            break;
                        }
                    }
                }
            }

            // 3. 持仓穿透：重仓股名称包含板块名或相关关键词，视为持有关联股票（最低相关度兜底）
            List<String> stockWords = new ArrayList<>();
            stockWords.add(sector);
            stockWords.addAll(keywords);
            stockWords.addAll(relatedKeywords);
            for (String fundCode : findFundsByHoldingStock(stockWords)) {
                matchedScores.putIfAbsent(fundCode, 4);
            }
        }

        if (matchedScores.isEmpty()) return List.of();
        List<FundInfoEntity> matched = allFunds.stream()
                .filter(fund -> matchedScores.containsKey(fund.getFundCode()))
                .toList();

        // 4. 批量取最近交易日净值涨跌（与板块业绩口径一致）
        LocalDate today = LocalDate.now();
        LocalDate queryDate = tradingDayUtil.isTradingDay(today) ? today : tradingDayUtil.getPreviousTradingDay(today);
        List<String> fundCodes = matched.stream().map(FundInfoEntity::getFundCode).toList();
        Map<String, FundNavEntity> navMap = fundNavMapper.selectList(
                new QueryWrapper<FundNavEntity>()
                        .in("fund_code", fundCodes)
                        .eq("nav_date", queryDate)
        ).stream().collect(Collectors.toMap(FundNavEntity::getFundCode, n -> n, (a, b) -> a));

        // 4.1 批量取近1周/1月/1年区间收益
        Map<String, Map<String, Object>> periodMap = new HashMap<>();
        try {
            for (Map<String, Object> row : fundNavMapper.getPeriodReturnsByFundCodes(fundCodes)) {
                periodMap.put(String.valueOf(row.get("fundCode")), row);
            }
        } catch (Exception e) {
            log.debug("批量查询板块基金区间收益失败: {}", e.getMessage());
        }

        // 5. 组装结果
        List<Map<String, Object>> result = new ArrayList<>();
        for (FundInfoEntity fund : matched) {
            Map<String, Object> item = new LinkedHashMap<>();
            int score = matchedScores.getOrDefault(fund.getFundCode(), 0);
            item.put("fundCode", fund.getFundCode());
            item.put("fundName", fund.getFundName());
            item.put("fundType", fund.getFundType());
            item.put("fundTypeName", fallbackTypeName(fund.getFundType()));
            item.put("fundSubType", fund.getFundSubType());
            item.put("tags", fund.getTags());
            item.put("matchScore", score);
            FundNavEntity nav = navMap.get(fund.getFundCode());
            if (nav != null && nav.getDailyReturn() != null) {
                item.put("dailyReturn", nav.getDailyReturn().toPlainString());
                item.put("navDate", String.valueOf(nav.getNavDate()));
            } else {
                item.put("dailyReturn", null);
                item.put("navDate", String.valueOf(queryDate));
            }
            item.put("unitNav", nav != null && nav.getUnitNav() != null ? nav.getUnitNav().toPlainString() : null);
            item.put("cumNav", nav != null && nav.getCumNav() != null ? nav.getCumNav().toPlainString() : null);
            item.put("accReturn", nav != null && nav.getAccReturn() != null ? nav.getAccReturn().toPlainString() : null);
            Map<String, Object> period = periodMap.get(fund.getFundCode());
            if (period != null) {
                item.put("return1w", period.get("return1w"));
                item.put("return1m", period.get("return1m"));
                item.put("return1y", period.get("return1y"));
            } else {
                item.put("return1w", null);
                item.put("return1m", null);
                item.put("return1y", null);
            }
            result.add(item);
        }

        // 6. 排序：相关度优先（分数低在前），同级按涨跌幅降序（无涨跌幅的排最后）
        result.sort((a, b) -> {
            int sa = (Integer) a.get("matchScore");
            int sb = (Integer) b.get("matchScore");
            if (sa != sb) return sa - sb;
            String ra = (String) a.get("dailyReturn");
            String rb = (String) b.get("dailyReturn");
            if (ra == null && rb == null) return 0;
            if (ra == null) return 1;
            if (rb == null) return -1;
            return new BigDecimal(rb).compareTo(new BigDecimal(ra));
        });

        // 7. 只返回最相关的前 60 只，保证不同板块的首屏内容有区分度
        if (result.size() > 60) {
            result = new ArrayList<>(result.subList(0, 60));
        }

        return result;
    }

    /**
     * 采集与给定板块名模糊相关的本地板块关键词（板块名包含本地板块名或其长度>=2的关键词）
     */
    private void collectSectorRelatedKeywords(String sector, Map<String, List<String>> keywordMap, List<String> out) {
        for (Map.Entry<String, List<String>> entry : keywordMap.entrySet()) {
            String blockName = entry.getKey();
            if (blockName.equals(sector)) continue;
            boolean related = sector.contains(blockName);
            if (!related) {
                for (String word : entry.getValue()) {
                    if (word != null && word.length() >= 2 && sector.contains(word)) {
                        related = true;
                        break;
                    }
                }
            }
            if (related) out.addAll(entry.getValue());
        }
    }

    /**
     * 持仓穿透：查找重仓股名称包含任一相关词的基金
     */
    private Set<String> findFundsByHoldingStock(List<String> relatedWords) {
        Set<String> result = new HashSet<>();
        List<String> validWords = relatedWords.stream()
                .filter(w -> w != null && w.trim().length() >= 2)
                .distinct()
                .toList();
        if (validWords.isEmpty()) return result;

        // 分批构造 LIKE 查询，避免 SQL 过长
        for (int i = 0; i < validWords.size(); i += 15) {
            List<String> batch = validWords.subList(i, Math.min(i + 15, validWords.size()));
            StringJoiner joiner = new StringJoiner(" OR ");
            for (String word : batch) {
                joiner.add("stock_name LIKE '%" + word.replace("'", "''") + "%'");
            }
            QueryWrapper<FundHoldingEntity> wrapper = new QueryWrapper<>();
            wrapper.select("DISTINCT fund_code");
            wrapper.apply("(" + joiner + ")");
            List<FundHoldingEntity> holdings = fundHoldingMapper.selectList(wrapper);
            for (FundHoldingEntity holding : holdings) {
                if (holding.getFundCode() != null) {
                    result.add(holding.getFundCode());
                }
            }
        }
        return result;
    }

    /**
     * 根据基金完整信息检测板块（含多层兜底）
     * <p>兜底顺序：基金名称关键词 + 子类型映射 → 基金持仓重仓股穿透 → 数据库 tags 字段（过滤类型标签）→ 基金类型兜底</p>
     */
    public List<String> detectSectorsFull(FundInfoEntity fund) {
        if (fund == null) {
            return List.of();
        }

        // 第一层：基金名称关键词 + 子类型映射
        Set<String> sectors = new LinkedHashSet<>(detectSectorsFull(fund.getFundName(), fund.getFundSubType()));

        // 第二层：基金持仓重仓股穿透匹配（最新信号优于历史 tags）
        if (sectors.isEmpty() && fund.getFundCode() != null) {
            sectors.addAll(detectSectorsFromHoldings(fund.getFundCode()));
        }

        // 第三层：数据库 tags 字段（过滤掉"混合型/股票型"等类型标签，只保留真正的板块标签）
        if (sectors.isEmpty() && fund.getTags() != null && !fund.getTags().isBlank()) {
            try {
                List<String> tags = objectMapper.readValue(fund.getTags(), new TypeReference<List<String>>() {});
                tags.stream()
                        .filter(tag -> tag != null && !tag.isBlank())
                        .filter(tag -> !fallbackTypeLabels().contains(tag))
                        .forEach(sectors::add);
            } catch (Exception e) {
                log.debug("解析基金 tags 失败 fundCode={}: {}", fund.getFundCode(), e.getMessage());
            }
        }

        // 第四层：基金类型兜底
        if (sectors.isEmpty() && fund.getFundType() != null) {
            String fallback = fallbackTypeName(fund.getFundType());
            if (fallback != null && !"未分类".equals(fallback)) {
                sectors.add(fallback);
            }
        }

        return new ArrayList<>(sectors);
    }

    /**
     * 通过持仓重仓股名称匹配板块（最新报告期前十大重仓股）
     * <p>先定位最新报告期，再取该报告期内持有比例最高的前 10 只重仓股</p>
     */
    private List<String> detectSectorsFromHoldings(String fundCode) {
        Set<String> sectors = new LinkedHashSet<>();
        try {
            // 1. 定位该基金最新报告期
            List<FundHoldingEntity> latestDates = fundHoldingMapper.selectList(
                    new QueryWrapper<FundHoldingEntity>()
                            .eq("fund_code", fundCode)
                            .orderByDesc("report_date")
                            .last("LIMIT 1")
            );
            if (latestDates.isEmpty()) {
                return new ArrayList<>(sectors);
            }
            LocalDate latestReportDate = latestDates.get(0).getReportDate();

            // 2. 取最新报告期持有比例最高的前 10 条
            List<FundHoldingEntity> holdings = fundHoldingMapper.selectList(
                    new QueryWrapper<FundHoldingEntity>()
                            .eq("fund_code", fundCode)
                            .eq("report_date", latestReportDate)
                            .orderByDesc("holding_ratio")
                            .last("LIMIT 10")
            );
            for (FundHoldingEntity holding : holdings) {
                String stockName = holding.getStockName();
                if (stockName == null || stockName.isBlank()) {
                    continue;
                }
                for (Map.Entry<String, List<String>> entry : stockKeywords().entrySet()) {
                    boolean matched = false;
                    for (String keyword : entry.getValue()) {
                        if (stockName.contains(keyword)) {
                            sectors.add(entry.getKey());
                            matched = true;
                            break;
                        }
                    }
                    // 单个重仓股最多贡献一个板块，累计最多 3 个板块防止噪音
                    if (matched && sectors.size() >= 3) {
                        break;
                    }
                }
                if (sectors.size() >= 3) {
                    break;
                }
            }
        } catch (Exception e) {
            log.debug("持仓板块识别失败 fundCode={}: {}", fundCode, e.getMessage());
        }
        return new ArrayList<>(sectors);
    }

    /**
     * 根据基金名称和子类型检测板块（合并关键词匹配和子类型映射）
     */
    public List<String> detectSectorsFull(String fundName, String fundSubType) {
        Set<String> sectors = new LinkedHashSet<>();

        // 1. 关键词匹配基金名称
        if (fundName != null) {
            for (Map.Entry<String, List<String>> entry : conceptKeywords().entrySet()) {
                for (String keyword : entry.getValue()) {
                    if (fundName.contains(keyword)) {
                        sectors.add(entry.getKey());
                        break;
                    }
                }
            }
        }

        // 2. 子类型映射
        if (fundSubType != null && !fundSubType.isBlank()) {
            List<String> mapped = subTypeToSector().get(fundSubType);
            if (mapped != null) {
                sectors.addAll(mapped);
            }
        }

        return new ArrayList<>(sectors);
    }

    /**
     * 为所有基金打板块标签
     * <p>只写入真正的板块标签，过滤"混合型/股票型"等基金类型标签，避免污染概念板块统计</p>
     */
    public int tagAllFunds() {
        List<FundInfoEntity> funds = fundInfoMapper.selectList(null);
        int updated = 0;

        for (FundInfoEntity fund : funds) {
            List<String> sectors = detectSectorsFull(fund);
            // 过滤基金类型兜底标签，只保留真正的板块标签
            List<String> realSectors = sectors.stream()
                    .filter(s -> !fallbackTypeLabels().contains(s))
                    .toList();

            if (!realSectors.isEmpty()) {
                try {
                    String tagsJson = objectMapper.writeValueAsString(realSectors);
                    fund.setTags(tagsJson);
                    fundInfoMapper.updateById(fund);
                    updated++;
                } catch (Exception e) {
                    log.debug("Failed to tag fund {}: {}", fund.getFundCode(), e.getMessage());
                }
            } else if (fund.getTags() != null && !fund.getTags().isBlank()) {
                // 识别不出真实板块但保留了旧标签时，清空旧的类型标签（如 ["混合型"]）
                try {
                    fund.setTags("[]");
                    fundInfoMapper.updateById(fund);
                } catch (Exception e) {
                    log.debug("Failed to clear tags for fund {}: {}", fund.getFundCode(), e.getMessage());
                }
            }
        }

        log.info("Tagged {} funds with sectors", updated);
        return updated;
    }

    /**
     * Sector info record
     */
    public record SectorInfo(
            String name,
            List<String> keywords
    ) {}

    /**
     * Calculate sector performance from database fund data.
     * @param type "concept" for concept sectors, "industry" for industry sectors
     */
    public List<Map<String, String>> calculateSectorPerformanceFromDb(String type) {
        LocalDate today = LocalDate.now();
        // 非交易日使用上一个交易日的数据
        LocalDate queryDate = tradingDayUtil.isTradingDay(today) ? today : tradingDayUtil.getPreviousTradingDay(today);

        // 1. Get all active stock/mixed funds
        QueryWrapper<FundInfoEntity> fundWrapper = new QueryWrapper<>();
        fundWrapper.eq("status", 1).in("fund_type", 1, 2);
        if ("concept".equals(type)) {
            fundWrapper.isNotNull("tags").ne("tags", "");
        }
        List<FundInfoEntity> funds = fundInfoMapper.selectList(fundWrapper);

        // 2. Get today's daily returns
        List<String> fundCodes = funds.stream().map(FundInfoEntity::getFundCode).toList();
        if (fundCodes.isEmpty()) return List.of();

        QueryWrapper<FundNavEntity> navWrapper = new QueryWrapper<>();
        navWrapper.in("fund_code", fundCodes)
                .eq("nav_date", queryDate)
                .isNotNull("daily_return");
        List<FundNavEntity> navList = fundNavMapper.selectList(navWrapper);

        Map<String, BigDecimal> returnMap = new HashMap<>();
        for (FundNavEntity nav : navList) {
            returnMap.put(nav.getFundCode(), nav.getDailyReturn());
        }

        // 3. Group by sector and calculate average return
        Map<String, List<BigDecimal>> sectorReturns = new LinkedHashMap<>();

        for (FundInfoEntity fund : funds) {
            BigDecimal ret = returnMap.get(fund.getFundCode());
            if (ret == null) continue;

            if ("concept".equals(type)) {
                // Concept sectors: use tags
                if (fund.getTags() == null || fund.getTags().isBlank()) continue;
                try {
                    List<String> tags = objectMapper.readValue(fund.getTags(),
                            new com.fasterxml.jackson.core.type.TypeReference<>() {});
                    for (String tag : tags) {
                        sectorReturns.computeIfAbsent(tag, k -> new ArrayList<>()).add(ret);
                    }
                } catch (Exception ignored) {}
            } else {
                // Industry sectors: match fund name against industry keywords
                String fundName = fund.getFundName();
                if (fundName == null) continue;
                boolean matched = false;
                for (Map.Entry<String, List<String>> entry : industryKeywords().entrySet()) {
                    for (String kw : entry.getValue()) {
                        if (fundName.contains(kw)) {
                            sectorReturns.computeIfAbsent(entry.getKey(), k -> new ArrayList<>()).add(ret);
                            matched = true;
                            break;
                        }
                    }
                    if (matched) break;
                }
            }
        }

        // 4. Build result
        List<Map<String, String>> result = new ArrayList<>();
        for (Map.Entry<String, List<BigDecimal>> entry : sectorReturns.entrySet()) {
            List<BigDecimal> returns = entry.getValue();
            if (returns.isEmpty()) continue;

            BigDecimal sum = returns.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
            BigDecimal avg = sum.divide(BigDecimal.valueOf(returns.size()), 2, RoundingMode.HALF_UP);

            Map<String, String> sector = new LinkedHashMap<>();
            sector.put("code", "DB_" + entry.getKey());
            sector.put("name", entry.getKey());
            sector.put("price", returns.size() + "只");
            sector.put("changePct", avg.toPlainString());
            sector.put("changeAmt", "");
            sector.put("mainNetInflow", "-");
            sector.put("mainInflow", "-");
            sector.put("mainOutflow", "-");
            sector.put("turnoverRate", "-");
            result.add(sector);
        }

        result.sort((a, b) -> {
            BigDecimal va = new BigDecimal(a.get("changePct"));
            BigDecimal vb = new BigDecimal(b.get("changePct"));
            return vb.compareTo(va);
        });

        log.info("Calculated {} {} sector performance from database ({} sectors found)",
                type, "concept".equals(type) ? "concept" : "industry", result.size());
        return result;
    }
}