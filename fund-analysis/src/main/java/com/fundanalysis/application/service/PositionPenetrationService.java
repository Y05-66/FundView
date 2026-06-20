package com.fundanalysis.application.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fundanalysis.infrastructure.persistence.entity.FundHoldingEntity;
import com.fundanalysis.infrastructure.persistence.entity.FundInfoEntity;
import com.fundanalysis.infrastructure.persistence.entity.UserWatchlistEntity;
import com.fundanalysis.infrastructure.persistence.mapper.FundHoldingMapper;
import com.fundanalysis.infrastructure.persistence.mapper.FundInfoMapper;
import com.fundanalysis.infrastructure.persistence.mapper.UserWatchlistMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 持仓穿透分析服务
 * <p>
 * 提供基金和组合层面的持仓穿透分析功能，帮助用户了解基金的真实持仓分布。
 * 主要职责包括：
 * <ul>
 *   <li>单只基金的持仓穿透（按行业分组展示）</li>
 *   <li>用户组合的持仓穿透（跨基金持仓聚合）</li>
 *   <li>全市场最热门持仓股票排行</li>
 * </ul>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PositionPenetrationService {

    /** 基金持仓 Mapper */
    private final FundHoldingMapper fundHoldingMapper;
    /** 基金信息 Mapper */
    private final FundInfoMapper fundInfoMapper;
    /** 用户自选基金 Mapper */
    private final UserWatchlistMapper watchlistMapper;

    /**
     * 获取单只基金的持仓穿透分析
     * <p>
     * 获取基金最新报告期的所有持仓，按行业分组统计。
     *
     * @param fundCode 基金代码
     * @return 持仓穿透数据，包含持仓列表和行业分组统计
     */
    public Map<String, Object> getFundHoldingsPenetration(String fundCode) {
        Map<String, Object> result = new HashMap<>();

        // 获取基金信息
        FundInfoEntity fund = fundInfoMapper.selectOne(
                new QueryWrapper<FundInfoEntity>()
                        .eq("fund_code", fundCode)
                        .select("fund_code", "fund_name", "fund_type"));
        if (fund == null) {
            result.put("error", "基金不存在");
            return result;
        }

        result.put("fundCode", fundCode);
        result.put("fundName", fund.getFundName());

        // 获取最新报告期的持仓数据
        FundHoldingEntity latestHolding = fundHoldingMapper.selectOne(
                new QueryWrapper<FundHoldingEntity>()
                        .eq("fund_code", fundCode)
                        .orderByDesc("report_date")
                        .last("LIMIT 1"));

        if (latestHolding == null) {
            result.put("holdings", new ArrayList<>());
            result.put("sectorSummary", new HashMap<>());
            result.put("reportDate", null);
            return result;
        }

        LocalDate reportDate = latestHolding.getReportDate();
        result.put("reportDate", reportDate);

        // 获取该报告期的所有持仓
        List<FundHoldingEntity> holdings = fundHoldingMapper.selectList(
                new QueryWrapper<FundHoldingEntity>()
                        .eq("fund_code", fundCode)
                        .eq("report_date", reportDate)
                        .orderByDesc("holding_ratio"));

        // 构建持仓列表
        List<Map<String, Object>> holdingList = holdings.stream()
                .map(h -> {
                    Map<String, Object> item = new HashMap<>();
                    item.put("stockCode", h.getStockCode());
                    item.put("stockName", h.getStockName());
                    item.put("stockMarket", h.getStockMarket());
                    item.put("holdingRatio", h.getHoldingRatio());
                    return item;
                })
                .toList();

        // 按行业（市场板块）分组统计
        Map<String, BigDecimal> sectorMap = new LinkedHashMap<>();
        for (FundHoldingEntity h : holdings) {
            String sector = h.getStockMarket() != null ? h.getStockMarket() : "其他";
            sectorMap.merge(sector, h.getHoldingRatio() != null ? h.getHoldingRatio() : BigDecimal.ZERO, BigDecimal::add);
        }

        // 按占比降序排列行业
        List<Map<String, Object>> sectorSummary = sectorMap.entrySet().stream()
                .sorted((a, b) -> b.getValue().compareTo(a.getValue()))
                .map(entry -> {
                    Map<String, Object> item = new HashMap<>();
                    item.put("sector", entry.getKey());
                    item.put("totalRatio", entry.getValue().setScale(2, RoundingMode.HALF_UP));
                    return item;
                })
                .toList();

        // 计算总持仓占比
        BigDecimal totalRatio = holdings.stream()
                .map(FundHoldingEntity::getHoldingRatio)
                .filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        result.put("holdings", holdingList);
        result.put("sectorSummary", sectorSummary);
        result.put("totalHoldingRatio", totalRatio.setScale(2, RoundingMode.HALF_UP));
        result.put("holdingCount", holdings.size());

        log.info("基金持仓穿透分析完成: 基金={}, 持仓数={}, 报告期={}", fundCode, holdings.size(), reportDate);
        return result;
    }

    /**
     * 获取用户组合的持仓穿透分析
     * <p>
     * 聚合用户所有自选基金的持仓，分析跨基金的持仓重叠情况。
     *
     * @param userId 用户ID
     * @return 组合穿透数据，包含聚合持仓列表和重叠分析
     */
    public Map<String, Object> getPortfolioPenetration(Long userId) {
        Map<String, Object> result = new HashMap<>();

        // 获取用户自选基金
        List<UserWatchlistEntity> watchlist = watchlistMapper.selectList(
                new QueryWrapper<UserWatchlistEntity>()
                        .eq("user_id", userId));

        if (watchlist.isEmpty()) {
            result.put("holdings", new ArrayList<>());
            result.put("overlapCount", 0);
            result.put("totalStockCount", 0);
            return result;
        }

        List<String> fundCodes = watchlist.stream()
                .map(UserWatchlistEntity::getFundCode)
                .distinct()
                .toList();

        // 获取最新报告期
        FundHoldingEntity latestHolding = fundHoldingMapper.selectOne(
                new QueryWrapper<FundHoldingEntity>()
                        .in("fund_code", fundCodes)
                        .orderByDesc("report_date")
                        .last("LIMIT 1"));

        if (latestHolding == null) {
            result.put("holdings", new ArrayList<>());
            result.put("overlapCount", 0);
            result.put("totalStockCount", 0);
            return result;
        }

        LocalDate reportDate = latestHolding.getReportDate();
        result.put("reportDate", reportDate);
        result.put("fundCount", fundCodes.size());

        // 查询所有自选基金在最新报告期的持仓
        List<FundHoldingEntity> allHoldings = fundHoldingMapper.selectList(
                new QueryWrapper<FundHoldingEntity>()
                        .in("fund_code", fundCodes)
                        .eq("report_date", reportDate));

        // 按股票聚合
        Map<String, List<FundHoldingEntity>> stockGroupMap = allHoldings.stream()
                .collect(Collectors.groupingBy(FundHoldingEntity::getStockCode));

        // 构建聚合持仓列表
        List<Map<String, Object>> aggregatedHoldings = new ArrayList<>();
        int overlapCount = 0;

        for (Map.Entry<String, List<FundHoldingEntity>> entry : stockGroupMap.entrySet()) {
            List<FundHoldingEntity> stockHoldings = entry.getValue();
            long distinctFundCount = stockHoldings.stream()
                    .map(FundHoldingEntity::getFundCode)
                    .distinct()
                    .count();

            BigDecimal totalRatio = stockHoldings.stream()
                    .map(FundHoldingEntity::getHoldingRatio)
                    .filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            Map<String, Object> item = new HashMap<>();
            item.put("stockCode", entry.getKey());
            item.put("stockName", stockHoldings.get(0).getStockName());
            item.put("stockMarket", stockHoldings.get(0).getStockMarket());
            item.put("totalHoldingRatio", totalRatio.setScale(2, RoundingMode.HALF_UP));
            item.put("heldByCount", distinctFundCount);
            item.put("fundCodes", stockHoldings.stream()
                    .map(FundHoldingEntity::getFundCode)
                    .distinct()
                    .toList());
            item.put("isOverlap", distinctFundCount >= 2);
            aggregatedHoldings.add(item);

            if (distinctFundCount >= 2) {
                overlapCount++;
            }
        }

        // 按持有基金数降序、总占比降序排列
        aggregatedHoldings.sort((a, b) -> {
            int cmp = Long.compare((long) b.get("heldByCount"), (long) a.get("heldByCount"));
            if (cmp != 0) return cmp;
            return ((BigDecimal) b.get("totalHoldingRatio"))
                    .compareTo((BigDecimal) a.get("totalHoldingRatio"));
        });

        result.put("holdings", aggregatedHoldings);
        result.put("overlapCount", overlapCount);
        result.put("totalStockCount", stockGroupMap.size());

        log.info("组合持仓穿透分析完成: 用户={}, 自选基金数={}, 持股数={}, 重叠持股数={}",
                userId, fundCodes.size(), stockGroupMap.size(), overlapCount);
        return result;
    }

    /**
     * 获取全市场最热门持仓股票排行
     * <p>
     * 统计最新报告期被最多基金持有的股票，按持有基金数降序排列。
     *
     * @param limit 返回数量限制
     * @return 热门持仓股票列表
     */
    public List<Map<String, Object>> getTopHoldings(int limit) {
        // 获取最新报告期
        FundHoldingEntity latestHolding = fundHoldingMapper.selectOne(
                new QueryWrapper<FundHoldingEntity>()
                        .orderByDesc("report_date")
                        .last("LIMIT 1"));

        if (latestHolding == null) {
            return new ArrayList<>();
        }

        LocalDate latestReportDate = latestHolding.getReportDate();

        // 查询最新报告期的所有持仓，按股票分组统计
        List<FundHoldingEntity> allHoldings = fundHoldingMapper.selectList(
                new QueryWrapper<FundHoldingEntity>()
                        .eq("report_date", latestReportDate));

        if (allHoldings.isEmpty()) {
            return new ArrayList<>();
        }

        // 按股票代码分组
        Map<String, List<FundHoldingEntity>> stockGroupMap = allHoldings.stream()
                .collect(Collectors.groupingBy(FundHoldingEntity::getStockCode));

        // 构建排行列表
        List<Map<String, Object>> topHoldings = new ArrayList<>();
        for (Map.Entry<String, List<FundHoldingEntity>> entry : stockGroupMap.entrySet()) {
            List<FundHoldingEntity> stockHoldings = entry.getValue();
            long distinctFundCount = stockHoldings.stream()
                    .map(FundHoldingEntity::getFundCode)
                    .distinct()
                    .count();

            BigDecimal totalRatio = stockHoldings.stream()
                    .map(FundHoldingEntity::getHoldingRatio)
                    .filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            Map<String, Object> item = new HashMap<>();
            item.put("stockCode", entry.getKey());
            item.put("stockName", stockHoldings.get(0).getStockName());
            item.put("stockMarket", stockHoldings.get(0).getStockMarket());
            item.put("heldCount", distinctFundCount);
            item.put("totalRatio", totalRatio.setScale(2, RoundingMode.HALF_UP));
            topHoldings.add(item);
        }

        // 按持有基金数降序排列
        topHoldings.sort((a, b) -> Long.compare((long) b.get("heldCount"), (long) a.get("heldCount")));

        // 截取指定数量
        if (topHoldings.size() > limit) {
            topHoldings = topHoldings.subList(0, limit);
        }

        log.info("全市场热门持仓排行: 报告期={}, 返回数量={}", latestReportDate, topHoldings.size());
        return topHoldings;
    }
}
