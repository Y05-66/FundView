package com.fundanalysis.application.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fundanalysis.config.FundAnalysisProperties;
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
    private final FundAnalysisProperties fundAnalysisProperties;

    /**
     * 基金类型分类映射（来自外部配置 fund.analysis.fund-classify.fund-types，代码不写死）
     */
    private Map<Integer, FundCategory> fundTypeMap() {
        return fundAnalysisProperties.getFundClassify().getFundTypes().entrySet().stream()
                .collect(Collectors.toMap(
                        Map.Entry::getKey,
                        e -> new FundCategory(
                                e.getValue().getCode(),
                                e.getValue().getName(),
                                e.getValue().getDescription(),
                                e.getValue().getRiskLevel()
                        ),
                        (a, b) -> a,
                        LinkedHashMap::new
                ));
    }

    /**
     * 子类型关键词映射（来自外部配置 fund.analysis.fund-classify.sub-type-keywords）
     */
    private Map<String, String> subTypeKeywords() {
        return fundAnalysisProperties.getFundClassify().getSubTypeKeywords();
    }

    /**
     * 美股基金兜底名称关键词（市场区域字段缺失时的降级识别，来自外部配置）
     */
    private List<String> usStockNameKeywords() {
        return fundAnalysisProperties.getFundClassify().getUsStockNameKeywords();
    }

    /**
     * Get all fund categories
     */
    public List<FundCategory> getAllCategories() {
        return new ArrayList<>(fundTypeMap().values());
    }

    /**
     * Get fund category by type code
     */
    public FundCategory getCategory(int typeCode) {
        return fundTypeMap().getOrDefault(typeCode,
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
                    FundCategory cat = fundTypeMap().getOrDefault(f.getFundType(),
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
                        f -> fundTypeMap().getOrDefault(f.getFundType(),
                                new FundCategory(0, "其他", "", "")).name(),
                        Collectors.counting()));

        // Count US stock funds — 优先使用 market_region 字段
        long usStockCount = allFunds.stream()
                .filter(f -> "US".equals(f.getMarketRegion()))
                .count();
        if (usStockCount == 0 && !usStockNameKeywords().isEmpty()) {
            // fallback：名称关键词
            List<String> keywords = usStockNameKeywords();
            usStockCount = allFunds.stream()
                    .filter(f -> {
                        String name = f.getFundName();
                        return name != null && keywords.stream().anyMatch(name::contains);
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

        for (Map.Entry<String, String> entry : subTypeKeywords().entrySet()) {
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
            for (Map.Entry<String, String> entry : subTypeKeywords().entrySet()) {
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