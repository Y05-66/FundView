package com.fundanalysis.application.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fundanalysis.application.port.FundDataSourcePort;
import com.fundanalysis.config.FundAnalysisProperties;
import com.fundanalysis.domain.model.FundHolding;
import com.fundanalysis.infrastructure.persistence.entity.FundHoldingEntity;
import com.fundanalysis.infrastructure.persistence.entity.FundInfoEntity;
import com.fundanalysis.infrastructure.persistence.mapper.FundHoldingMapper;
import com.fundanalysis.infrastructure.persistence.mapper.FundInfoMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 基金投资区域分析服务
 * <p>
 * 根据基金最新一期持仓数据，分析持仓股票的市场分布，
 * 判断基金的投资区域（美股、港股、欧洲等）。
 * <p>
 * 判断规则：持仓中某市场股票占比超过 50% 则归为该市场基金。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FundMarketRegionService {

    private final FundInfoMapper fundInfoMapper;
    private final FundHoldingMapper fundHoldingMapper;
    private final List<FundDataSourcePort> dataSources;
    private final FundAnalysisProperties fundAnalysisProperties;

    /** 美股市场标识 */
    private static final String REGION_US = "US";
    /** 港股市场标识 */
    private static final String REGION_HK = "HK";
    /** 欧洲市场标识 */
    private static final String REGION_EU = "EU";
    /** 混合市场标识 */
    private static final String REGION_MIXED = "MIXED";

    /** 美股/欧洲市场代码集合（来自外部配置 fund.analysis.market-region.us-eu-markets） */
    private Set<String> usEuMarkets() {
        return new HashSet<>(fundAnalysisProperties.getMarketRegion().getUsEuMarkets());
    }

    /** 港股市场代码集合（来自外部配置 fund.analysis.market-region.hk-markets） */
    private Set<String> hkMarkets() {
        return new HashSet<>(fundAnalysisProperties.getMarketRegion().getHkMarkets());
    }

    /**
     * 分析基金的投资区域（晨星标准）
     * <p>
     * 查询基金最新一期持仓，统计各市场股票的持仓占比。
     * 采用晨星分类标准：某市场持仓占比 ≥ 70% → 归为该市场基金。
     *
     * @param fundCode 基金代码
     * @return 投资区域标识（US/HK/EU/MIXED），无持仓数据返回 null
     */
    public String analyzeMarketRegion(String fundCode) {
        // 获取该基金最新一期持仓报告日期
        FundHoldingEntity latestHolding = fundHoldingMapper.selectOne(
                new QueryWrapper<FundHoldingEntity>()
                        .eq("fund_code", fundCode)
                        .orderByDesc("report_date")
                        .last("LIMIT 1")
        );

        if (latestHolding == null || latestHolding.getReportDate() == null) {
            return null;
        }

        LocalDate latestReportDate = latestHolding.getReportDate();

        // 获取前10大持仓
        List<FundHoldingEntity> holdings = fundHoldingMapper.selectList(
                new QueryWrapper<FundHoldingEntity>()
                        .eq("fund_code", fundCode)
                        .eq("report_date", latestReportDate)
                        .orderByDesc("holding_ratio")
                        .last("LIMIT 10")
        );

        if (holdings.isEmpty()) {
            return null;
        }

        // 统计前10大持仓中各市场的股票数量
        int usCount = 0;
        int hkCount = 0;
        int euCount = 0;

        for (FundHoldingEntity holding : holdings) {
            String market = holding.getStockMarket();
            if (market != null) {
                if ("US".equals(market)) {
                    usCount++;
                } else if (hkMarkets().contains(market)) {
                    hkCount++;
                } else if (usEuMarkets().contains(market)) {
                    euCount++;
                }
            }
        }

        // 判断逻辑：前10大持仓中，某市场股票数量 >= 5 只，则归类为该市场基金
        if (usCount >= 5) {
            return REGION_US;
        }
        if (euCount >= 5) {
            return REGION_EU;
        }
        if (hkCount >= 5) {
            return REGION_HK;
        }

        // 如果没有明确的市场倾向，检查持仓占比
        BigDecimal usRatio = BigDecimal.ZERO;
        BigDecimal hkRatio = BigDecimal.ZERO;
        BigDecimal euRatio = BigDecimal.ZERO;
        BigDecimal totalRatio = BigDecimal.ZERO;

        for (FundHoldingEntity holding : holdings) {
            BigDecimal ratio = holding.getHoldingRatio();
            if (ratio == null) continue;

            String market = holding.getStockMarket();
            totalRatio = totalRatio.add(ratio);

            if (market != null) {
                if ("US".equals(market)) {
                    usRatio = usRatio.add(ratio);
                } else if (hkMarkets().contains(market)) {
                    hkRatio = hkRatio.add(ratio);
                } else if (usEuMarkets().contains(market)) {
                    euRatio = euRatio.add(ratio);
                }
            }
        }

        if (totalRatio.compareTo(BigDecimal.ZERO) == 0) {
            return null;
        }

        // 晨星标准：某市场持仓占比 ≥ 70% → 归为该市场基金
        // 补充规则：如果所有股票都是同一市场（100%），即使总占比不到 70%（因为有现金等未报告资产），也归为该市场
        BigDecimal threshold = BigDecimal.valueOf(70);
        BigDecimal usPercent = usRatio.multiply(BigDecimal.valueOf(100)).divide(totalRatio, 2, RoundingMode.HALF_UP);
        BigDecimal hkPercent = hkRatio.multiply(BigDecimal.valueOf(100)).divide(totalRatio, 2, RoundingMode.HALF_UP);
        BigDecimal euPercent = euRatio.multiply(BigDecimal.valueOf(100)).divide(totalRatio, 2, RoundingMode.HALF_UP);

        // 规则1：某市场占比 ≥ 70%（晨星标准）
        if (usPercent.compareTo(threshold) >= 0) {
            return REGION_US;
        }
        if (hkPercent.compareTo(threshold) >= 0) {
            return REGION_HK;
        }
        if (euPercent.compareTo(threshold) >= 0) {
            return REGION_EU;
        }

        // 规则2：所有股票都是同一市场（100%），覆盖不完整时也归为该市场
        BigDecimal stockTotal = usRatio.add(hkRatio).add(euRatio);
        if (stockTotal.compareTo(BigDecimal.ZERO) > 0) {
            if (usRatio.compareTo(stockTotal) == 0) return REGION_US;
            if (hkRatio.compareTo(stockTotal) == 0) return REGION_HK;
            if (euRatio.compareTo(stockTotal) == 0) return REGION_EU;
        }

        return REGION_MIXED;
    }

    /**
     * 批量更新所有QDII/海外基金的投资区域
     * <p>
     * 扫描所有 fund_type=7 或名称含海外关键词的基金，
     * 分析其持仓并更新 market_region 字段。
     *
     * @return 更新的基金数量
     */
    public int batchUpdateMarketRegion() {
        // 获取所有QDII/海外基金（包括名称含"美元"的基金）
        QueryWrapper<FundInfoEntity> wrapper = new QueryWrapper<>();
        wrapper.eq("status", 1)
                .and(w -> w
                        .eq("fund_type", 7)
                        .or().like("fund_name", "QDII")
                        .or().like("fund_name", "全球")
                        .or().like("fund_name", "海外")
                        .or().like("fund_name", "纳斯达克")
                        .or().like("fund_name", "标普")
                        .or().like("fund_name", "日经")
                        .or().like("fund_name", "恒生")
                        .or().like("fund_name", "中概")
                        .or().like("fund_name", "美元")
                );
        List<FundInfoEntity> qdiiFunds = fundInfoMapper.selectList(wrapper);

        // 先按名称前缀分组（A/C类共享持仓，名称前缀相同）
        // 例如 "华夏全球科技先锋混合(QDII)A(前端)" 和 "华夏全球科技先锋混合(QDII)C" 共享持仓
        Map<String, List<FundInfoEntity>> fundsByNamePrefix = new HashMap<>();
        for (FundInfoEntity fund : qdiiFunds) {
            String prefix = extractFundNamePrefix(fund.getFundName());
            fundsByNamePrefix.computeIfAbsent(prefix, k -> new ArrayList<>()).add(fund);
        }

        // 缓存：已分析过的基金的 market_region
        Map<String, String> regionCache = new HashMap<>();

        int updated = 0;
        int fetched = 0;
        for (FundInfoEntity fund : qdiiFunds) {
            try {
                String region = analyzeMarketRegion(fund.getFundCode());

                // 如果没有持仓数据，先尝试从数据源抓取
                if (region == null) {
                    boolean hasHoldings = fundHoldingMapper.selectCount(
                            new QueryWrapper<FundHoldingEntity>()
                                    .eq("fund_code", fund.getFundCode())) > 0;
                    if (!hasHoldings) {
                        try {
                            fetchHoldingsFromDataSource(fund.getFundCode());
                            fetched++;
                            region = analyzeMarketRegion(fund.getFundCode());
                        } catch (Exception e) {
                            log.debug("抓取基金 {} 持仓数据失败: {}", fund.getFundCode(), e.getMessage());
                        }
                    }
                }

                // 如果仍然没有持仓数据，尝试从同系列基金推断
                if (region == null) {
                    String prefix = extractFundNamePrefix(fund.getFundName());
                    List<FundInfoEntity> siblings = fundsByNamePrefix.getOrDefault(prefix, List.of());
                    for (FundInfoEntity sibling : siblings) {
                        if (sibling.getFundCode().equals(fund.getFundCode())) continue;
                        // 先查缓存
                        String cachedRegion = regionCache.get(sibling.getFundCode());
                        if (cachedRegion != null) {
                            region = cachedRegion;
                            break;
                        }
                        // 再查数据库字段
                        if (sibling.getMarketRegion() != null) {
                            region = sibling.getMarketRegion();
                            regionCache.put(sibling.getFundCode(), region);
                            break;
                        }
                        // 最后分析兄弟基金的持仓
                        try {
                            String siblingRegion = analyzeMarketRegion(sibling.getFundCode());
                            if (siblingRegion != null) {
                                region = siblingRegion;
                                regionCache.put(sibling.getFundCode(), region);
                                break;
                            }
                        } catch (Exception ignored) {
                        }
                    }
                }

                if (region != null) {
                    regionCache.put(fund.getFundCode(), region);
                    if (!region.equals(fund.getMarketRegion())) {
                        fund.setMarketRegion(region);
                        fundInfoMapper.updateById(fund);
                        updated++;
                    }
                }
            } catch (Exception e) {
                log.warn("分析基金 {} 投资区域失败: {}", fund.getFundCode(), e.getMessage());
            }
        }

        // 第二轮：处理有持仓数据但 market_region 为空的基金（不在QDII关键词列表中）
        // 例如 "华夏移动互联混合人民币" 不含QDII/美元关键词，但持仓全是美股
        QueryWrapper<FundInfoEntity> noRegionWrapper = new QueryWrapper<>();
        noRegionWrapper.eq("status", 1).isNull("market_region");
        List<FundInfoEntity> noRegionFunds = fundInfoMapper.selectList(noRegionWrapper);

        // 筛选出有持仓数据的基金
        Set<String> fundsWithHoldings = new HashSet<>();
        for (FundInfoEntity fund : noRegionFunds) {
            long count = fundHoldingMapper.selectCount(
                    new QueryWrapper<FundHoldingEntity>().eq("fund_code", fund.getFundCode()));
            if (count > 0) {
                fundsWithHoldings.add(fund.getFundCode());
            }
        }

        int secondUpdated = 0;
        for (FundInfoEntity fund : noRegionFunds) {
            if (!fundsWithHoldings.contains(fund.getFundCode())) continue;
            if (qdiiFunds.stream().anyMatch(q -> q.getFundCode().equals(fund.getFundCode()))) continue;
            try {
                String region = analyzeMarketRegion(fund.getFundCode());
                if (region != null) {
                    fund.setMarketRegion(region);
                    fundInfoMapper.updateById(fund);
                    secondUpdated++;
                }
            } catch (Exception e) {
                log.debug("分析基金 {} 投资区域失败: {}", fund.getFundCode(), e.getMessage());
            }
        }

        updated += secondUpdated;
        log.info("批量更新投资区域完成，QDII基金 {} 只，其他基金 {} 只，抓取持仓 {} 只", updated - secondUpdated, secondUpdated, fetched);
        return updated;
    }

    /**
     * 从数据源抓取基金持仓数据并保存到数据库
     */
    private void fetchHoldingsFromDataSource(String fundCode) {
        for (FundDataSourcePort ds : dataSources) {
            if (!ds.isAvailable()) continue;
            try {
                List<FundHolding> holdings = ds.fetchHoldings(fundCode, null);
                if (holdings != null && !holdings.isEmpty()) {
                    for (FundHolding holding : holdings) {
                        FundHoldingEntity entity = new FundHoldingEntity();
                        entity.setFundCode(fundCode);
                        entity.setReportDate(holding.reportDate());
                        entity.setStockCode(holding.stockCode());
                        entity.setStockName(holding.stockName());
                        entity.setStockMarket(holding.stockMarket());
                        entity.setHoldingRatio(holding.holdingRatio());
                        entity.setReportType(holding.reportType());
                        // 使用 INSERT IGNORE 避免重复数据
                        try {
                            fundHoldingMapper.insert(entity);
                        } catch (Exception ignored) {
                            // 唯一键冲突，忽略
                        }
                    }
                    log.debug("抓取基金 {} 持仓数据 {} 条", fundCode, holdings.size());
                    return;
                }
            } catch (Exception e) {
                log.debug("数据源 {} 抓取基金 {} 持仓失败: {}", ds.sourceName(), fundCode, e.getMessage());
            }
        }
    }

    /**
     * 提取基金名称前缀（去掉A/C类标识和后缀）
     * <p>
     * 例如：
     * "华夏全球科技先锋混合(QDII)A(前端)" → "华夏全球科技先锋混合(QDII)"
     * "华夏全球科技先锋混合(QDII)C" → "华夏全球科技先锋混合(QDII)"
     */
    private String extractFundNamePrefix(String fundName) {
        if (fundName == null) return "";
        // 去掉末尾的 A/C 类标识及其后面的括号内容
        // 匹配：A(前端)、A(后端)、A(美元现汇)、A(美元现钞)、C 等
        return fundName.replaceAll("[AC]\\(.*?\\)\\s*$", "")
                       .replaceAll("[AC]\\s*$", "")
                       .trim();
    }

    /**
     * 判断基金是否为美股基金
     * <p>
     * 优先使用 market_region 字段，如果为空则实时分析持仓。
     *
     * @param fundCode 基金代码
     * @return true 如果是美股基金
     */
    public boolean isUSFund(String fundCode) {
        // 优先查缓存字段
        FundInfoEntity fund = fundInfoMapper.selectOne(
                new QueryWrapper<FundInfoEntity>()
                        .eq("fund_code", fundCode)
                        .select("market_region")
                        .last("LIMIT 1")
        );
        if (fund != null && fund.getMarketRegion() != null) {
            return REGION_US.equals(fund.getMarketRegion());
        }

        // fallback：实时分析持仓
        String region = analyzeMarketRegion(fundCode);
        return REGION_US.equals(region);
    }

    /**
     * 构建美股基金子查询SQL（基于持仓判断）
     * <p>
     * 用于 RankingController 等需要 SQL 子查询的场景。
     * 优先使用 market_region 字段，无数据时 fallback 到持仓分析。
     * 判断逻辑：前10大持仓中，美股股票数量 >= 5 只
     *
     * @return SQL 子查询语句
     */
    public String buildUSFundSubQuery() {
        return "SELECT fund_code FROM fund_info WHERE market_region = 'US' "
                + "OR (market_region IS NULL AND fund_code IN ("
                + "SELECT fh.fund_code FROM fund_holding fh "
                + "WHERE fh.report_date = (SELECT MAX(report_date) FROM fund_holding WHERE fund_code = fh.fund_code) "
                + "AND fh.stock_market = 'US' "
                + "GROUP BY fh.fund_code "
                + "HAVING COUNT(*) >= 5))";
    }
}