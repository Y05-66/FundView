package com.fundanalysis.application.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fundanalysis.infrastructure.persistence.entity.FundInfoEntity;
import com.fundanalysis.infrastructure.persistence.mapper.FundInfoMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class FundClassificationService {

    private final FundInfoMapper fundInfoMapper;
    private final FundMarketRegionService fundMarketRegionService;

    /**
     * Fund type classification map
     */
    private static final Map<Integer, FundCategory> FUND_TYPE_MAP = Map.of(
            1, new FundCategory(1, "股票型", "主要投资于股票市场", "高风险"),
            2, new FundCategory(2, "混合型", "股票和债券混合投资", "中高风险"),
            3, new FundCategory(3, "债券型", "主要投资于债券市场", "中低风险"),
            4, new FundCategory(4, "货币型", "投资于货币市场工具", "低风险"),
            5, new FundCategory(5, "另类投资", "商品、REITs等另类资产", "中高风险"),
            6, new FundCategory(6, "FOF", "基金中的基金", "中风险"),
            7, new FundCategory(7, "QDII", "投资海外市场", "中高风险")
    );

    /**
     * Sub-type classification based on keywords
     */
    private static final Map<String, String> SUB_TYPE_KEYWORDS = Map.ofEntries(
            // Stock sub-types
            Map.entry("指数", "指数型"),
            Map.entry("ETF", "ETF"),
            Map.entry("增强", "增强指数型"),
            Map.entry("量化", "量化型"),
            Map.entry("价值", "价值型"),
            Map.entry("成长", "成长型"),
            Map.entry("红利", "红利型"),
            Map.entry("蓝筹", "蓝筹型"),
            // Mixed sub-types
            Map.entry("偏股", "偏股混合型"),
            Map.entry("偏债", "偏债混合型"),
            Map.entry("灵活", "灵活配置型"),
            Map.entry("平衡", "平衡混合型"),
            // Bond sub-types
            Map.entry("纯债", "纯债型"),
            Map.entry("信用", "信用债型"),
            Map.entry("可转债", "可转债型"),
            Map.entry("短债", "短债型"),
            Map.entry("中短", "中短债型"),
            // Theme keywords
            Map.entry("科技", "科技主题"),
            Map.entry("医药", "医药主题"),
            Map.entry("消费", "消费主题"),
            Map.entry("新能源", "新能源主题"),
            Map.entry("半导体", "半导体主题"),
            Map.entry("芯片", "芯片主题"),
            Map.entry("军工", "军工主题"),
            Map.entry("金融", "金融主题"),
            Map.entry("地产", "地产主题"),
            Map.entry("农业", "农业主题"),
            Map.entry("白酒", "白酒主题"),
            Map.entry("汽车", "汽车主题"),
            Map.entry("光伏", "光伏主题"),
            Map.entry("碳中和", "碳中和主题"),
            Map.entry("ESG", "ESG主题"),
            Map.entry("数字经济", "数字经济主题"),
            Map.entry("人工智能", "人工智能主题"),
            Map.entry("游戏", "游戏主题"),
            Map.entry("传媒", "传媒主题"),
            Map.entry("环保", "环保主题"),
            Map.entry("低碳", "低碳主题")
    );

    /**
     * Get all fund categories
     */
    public List<FundCategory> getAllCategories() {
        return new ArrayList<>(FUND_TYPE_MAP.values());
    }

    /**
     * Get fund category by type code
     */
    public FundCategory getCategory(int typeCode) {
        return FUND_TYPE_MAP.getOrDefault(typeCode,
                new FundCategory(0, "其他", "未分类基金", "未知"));
    }

    /**
     * Get funds grouped by type
     */
    public Map<String, List<FundInfoEntity>> getFundsGroupedByType() {
        List<FundInfoEntity> allFunds = fundInfoMapper.selectList(
                new QueryWrapper<FundInfoEntity>().eq("status", 1));

        return allFunds.stream()
                .collect(Collectors.groupingBy(f -> {
                    FundCategory cat = FUND_TYPE_MAP.getOrDefault(f.getFundType(),
                            new FundCategory(0, "其他", "", ""));
                    return cat.name();
                }));
    }

    /**
     * Get fund count by type
     */
    public Map<String, Long> getFundCountByType() {
        List<FundInfoEntity> allFunds = fundInfoMapper.selectList(null);
        Map<String, Long> result = allFunds.stream()
                .collect(Collectors.groupingBy(
                        f -> FUND_TYPE_MAP.getOrDefault(f.getFundType(),
                                new FundCategory(0, "其他", "", "")).name(),
                        Collectors.counting()));

        // Count US stock funds — 优先使用 market_region 字段
        long usStockCount = allFunds.stream()
                .filter(f -> "US".equals(f.getMarketRegion()))
                .count();
        if (usStockCount == 0) {
            // fallback：名称关键词
            usStockCount = allFunds.stream()
                    .filter(f -> {
                        String name = f.getFundName();
                        return name != null && (name.contains("美股") || name.contains("美国") ||
                                name.contains("纳斯达克") || name.contains("标普"));
                    })
                    .count();
        }
        result.put("美股基金", usStockCount);

        return result;
    }

    /**
     * Detect sub-type based on fund name
     */
    public String detectSubType(String fundName) {
        if (fundName == null) return null;

        for (Map.Entry<String, String> entry : SUB_TYPE_KEYWORDS.entrySet()) {
            if (fundName.contains(entry.getKey())) {
                return entry.getValue();
            }
        }
        return null;
    }

    /**
     * Classify and tag all funds
     */
    public int classifyAllFunds() {
        List<FundInfoEntity> funds = fundInfoMapper.selectList(null);
        int updated = 0;

        for (FundInfoEntity fund : funds) {
            String subType = detectSubType(fund.getFundName());
            if (subType != null && !subType.equals(fund.getFundSubType())) {
                fund.setFundSubType(subType);
                fundInfoMapper.updateById(fund);
                updated++;
            }
        }

        log.info("Classified {} funds with sub-types", updated);
        return updated;
    }

    /**
     * Get theme funds
     */
    public Map<String, List<FundInfoEntity>> getThemeFunds() {
        List<FundInfoEntity> allFunds = fundInfoMapper.selectList(
                new QueryWrapper<FundInfoEntity>().eq("status", 1));

        Map<String, List<FundInfoEntity>> themeMap = new HashMap<>();

        for (FundInfoEntity fund : allFunds) {
            String name = fund.getFundName();
            for (Map.Entry<String, String> entry : SUB_TYPE_KEYWORDS.entrySet()) {
                if (name.contains(entry.getKey())) {
                    themeMap.computeIfAbsent(entry.getValue(), k -> new ArrayList<>()).add(fund);
                    break;
                }
            }
        }

        return themeMap;
    }

    /**
     * Fund category record
     */
    public record FundCategory(
            int code,
            String name,
            String description,
            String riskLevel
    ) {}
}
