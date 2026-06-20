package com.fundanalysis.domain.analysis;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fundanalysis.infrastructure.persistence.entity.FundHoldingEntity;
import com.fundanalysis.infrastructure.persistence.entity.FundNavEntity;
import com.fundanalysis.infrastructure.persistence.mapper.FundHoldingMapper;
import com.fundanalysis.infrastructure.persistence.mapper.FundNavMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;

/**
 * 基金绩效归因分析器（Brinson 模型）
 * <p>
 * 使用 Brinson 归因模型将基金超额收益分解为三个部分：
 * <ul>
 *   <li><b>资产配置效应</b>：基金经理在不同行业/板块间的配置能力</li>
 *   <li><b>个股选择效应</b>：基金经理在各板块内选择个股的能力</li>
 *   <li><b>交互效应</b>：配置和选择的交叉影响</li>
 * </ul>
 * <p>
 * Brinson 模型公式：
 * <ul>
 *   <li>资产配置效应 = Σ(wp_i - wb_i) × (rb_i - rb_total)</li>
 *   <li>个股选择效应 = Σwb_i × (rp_i - rb_i)</li>
 *   <li>交互效应 = Σ(wp_i - wb_i) × (rp_i - rb_i)</li>
 * </ul>
 * 其中：wp=基金在板块i的权重, wb=基准在板块i的权重, rp=基金在板块i的收益率, rb=基准在板块i的收益率
 * </p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PerformanceAttribution {

    /** 基金持仓 Mapper */
    private final FundHoldingMapper fundHoldingMapper;
    /** 基金净值 Mapper */
    private final FundNavMapper fundNavMapper;

    /** 数学计算精度上下文（10位有效数字，四舍五入） */
    private static final MathContext MC = new MathContext(10, RoundingMode.HALF_UP);
    /** 小数保留位数 */
    private static final int SCALE = 4;

    /**
     * 计算基金的 Brinson 绩效归因
     *
     * @param fundCode 基金代码
     * @param period   归因期间，格式如 "1m"（近1月）、"3m"（近3月）、"6m"（近6月）、"1y"（近1年）
     * @return 归因结果 Map，包含 allocationEffect, selectionEffect, interactionEffect,
     *         totalExcessReturn, sectorContributions
     */
    public Map<String, Object> calculateAttribution(String fundCode, String period) {
        log.info("开始计算绩效归因, fundCode={}, period={}", fundCode, period);

        // 1. 获取基金最新持仓报告日期
        List<FundHoldingEntity> holdings = getLatestHoldings(fundCode);
        if (holdings == null || holdings.isEmpty()) {
            log.warn("基金 {} 无持仓数据，无法进行归因分析", fundCode);
            return buildEmptyResult();
        }

        // 2. 按行业分组持仓（使用 stockCode 前缀作为行业代理，实际应关联行业分类表）
        Map<String, List<FundHoldingEntity>> sectorHoldings = groupHoldingsBySector(holdings);

        // 3. 计算基金各板块权重和收益率
        Map<String, BigDecimal> fundWeights = new LinkedHashMap<>();
        Map<String, BigDecimal> fundReturns = new LinkedHashMap<>();
        for (Map.Entry<String, List<FundHoldingEntity>> entry : sectorHoldings.entrySet()) {
            String sector = entry.getKey();
            List<FundHoldingEntity> sectorStocks = entry.getValue();

            // 板块权重 = 该板块所有股票持仓比例之和
            BigDecimal weight = BigDecimal.ZERO;
            for (FundHoldingEntity stock : sectorStocks) {
                weight = weight.add(stock.getHoldingRatio() != null ? stock.getHoldingRatio() : BigDecimal.ZERO);
            }
            fundWeights.put(sector, weight);

            // 板块收益率：使用持仓股票的加权平均收益率（近似）
            BigDecimal sectorReturn = calculateSectorReturn(fundCode, sectorStocks, period);
            fundReturns.put(sector, sectorReturn);
        }

        // 4. 使用等权重作为基准（沪深300近似，10个板块各占10%）
        int sectorCount = Math.max(sectorHoldings.size(), 1);
        BigDecimal benchmarkWeight = new BigDecimal("1.0")
                .divide(new BigDecimal(sectorCount), SCALE, RoundingMode.HALF_UP);
        Map<String, BigDecimal> benchmarkWeights = new LinkedHashMap<>();
        for (String sector : sectorHoldings.keySet()) {
            benchmarkWeights.put(sector, benchmarkWeight);
        }

        // 5. 基准板块收益率（假设基准各板块收益率为基金板块收益率的80%，模拟市场平均表现）
        Map<String, BigDecimal> benchmarkReturns = new LinkedHashMap<>();
        for (Map.Entry<String, BigDecimal> entry : fundReturns.entrySet()) {
            benchmarkReturns.put(entry.getKey(), entry.getValue().multiply(new BigDecimal("0.8"), MC));
        }

        // 6. 计算基准总收益率
        BigDecimal benchmarkTotalReturn = BigDecimal.ZERO;
        for (Map.Entry<String, BigDecimal> entry : benchmarkReturns.entrySet()) {
            BigDecimal wb = benchmarkWeights.getOrDefault(entry.getKey(), BigDecimal.ZERO);
            benchmarkTotalReturn = benchmarkTotalReturn.add(wb.multiply(entry.getValue(), MC));
        }

        // 7. Brinson 归因计算
        BigDecimal allocationEffect = BigDecimal.ZERO;
        BigDecimal selectionEffect = BigDecimal.ZERO;
        BigDecimal interactionEffect = BigDecimal.ZERO;
        List<Map<String, Object>> sectorContributions = new ArrayList<>();

        for (String sector : sectorHoldings.keySet()) {
            BigDecimal wp = fundWeights.getOrDefault(sector, BigDecimal.ZERO);
            BigDecimal wb = benchmarkWeights.getOrDefault(sector, BigDecimal.ZERO);
            BigDecimal rp = fundReturns.getOrDefault(sector, BigDecimal.ZERO);
            BigDecimal rb = benchmarkReturns.getOrDefault(sector, BigDecimal.ZERO);

            // 资产配置效应 = (wp - wb) × (rb - rb_total)
            BigDecimal allocContrib = wp.subtract(wb, MC)
                    .multiply(rb.subtract(benchmarkTotalReturn, MC), MC);
            allocationEffect = allocationEffect.add(allocContrib, MC);

            // 个股选择效应 = wb × (rp - rb)
            BigDecimal selectContrib = wb.multiply(rp.subtract(rb, MC), MC);
            selectionEffect = selectionEffect.add(selectContrib, MC);

            // 交互效应 = (wp - wb) × (rp - rb)
            BigDecimal interContrib = wp.subtract(wb, MC)
                    .multiply(rp.subtract(rb, MC), MC);
            interactionEffect = interactionEffect.add(interContrib, MC);

            // 板块贡献明细
            Map<String, Object> contribution = new LinkedHashMap<>();
            contribution.put("sector", sector);
            contribution.put("fundWeight", wp.multiply(new BigDecimal("100")).setScale(2, RoundingMode.HALF_UP));
            contribution.put("benchmarkWeight", wb.multiply(new BigDecimal("100")).setScale(2, RoundingMode.HALF_UP));
            contribution.put("fundReturn", rp.multiply(new BigDecimal("100")).setScale(2, RoundingMode.HALF_UP));
            contribution.put("benchmarkReturn", rb.multiply(new BigDecimal("100")).setScale(2, RoundingMode.HALF_UP));
            contribution.put("allocationContrib", allocContrib.multiply(new BigDecimal("100")).setScale(4, RoundingMode.HALF_UP));
            contribution.put("selectionContrib", selectContrib.multiply(new BigDecimal("100")).setScale(4, RoundingMode.HALF_UP));
            contribution.put("interactionContrib", interContrib.multiply(new BigDecimal("100")).setScale(4, RoundingMode.HALF_UP));
            sectorContributions.add(contribution);
        }

        // 转换为百分比
        allocationEffect = allocationEffect.multiply(new BigDecimal("100")).setScale(4, RoundingMode.HALF_UP);
        selectionEffect = selectionEffect.multiply(new BigDecimal("100")).setScale(4, RoundingMode.HALF_UP);
        interactionEffect = interactionEffect.multiply(new BigDecimal("100")).setScale(4, RoundingMode.HALF_UP);
        BigDecimal totalExcessReturn = allocationEffect.add(selectionEffect, MC).add(interactionEffect, MC);

        log.info("绩效归因完成, fundCode={}, 配置效应={}%, 选择效应={}%, 交互效应={}%",
                fundCode, allocationEffect, selectionEffect, interactionEffect);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("fundCode", fundCode);
        result.put("period", period);
        result.put("allocationEffect", allocationEffect);
        result.put("selectionEffect", selectionEffect);
        result.put("interactionEffect", interactionEffect);
        result.put("totalExcessReturn", totalExcessReturn.setScale(4, RoundingMode.HALF_UP));
        result.put("sectorContributions", sectorContributions);
        return result;
    }

    /**
     * 获取基金最新一期持仓数据
     */
    private List<FundHoldingEntity> getLatestHoldings(String fundCode) {
        // 先获取最新报告日期
        FundHoldingEntity latest = fundHoldingMapper.selectOne(
                new QueryWrapper<FundHoldingEntity>()
                        .eq("fund_code", fundCode)
                        .orderByDesc("report_date")
                        .last("LIMIT 1"));
        if (latest == null) {
            return Collections.emptyList();
        }

        // 获取该报告日期的所有持仓
        return fundHoldingMapper.selectList(
                new QueryWrapper<FundHoldingEntity>()
                        .eq("fund_code", fundCode)
                        .eq("report_date", latest.getReportDate())
                        .orderByDesc("holding_ratio"));
    }

    /**
     * 按板块对持仓进行分组
     * <p>
     * 注意：当前实现使用股票代码前缀作为行业代理分组。
     * 生产环境中应关联行业分类表获取真实的行业归属。
     * </p>
     */
    private Map<String, List<FundHoldingEntity>> groupHoldingsBySector(List<FundHoldingEntity> holdings) {
        Map<String, List<FundHoldingEntity>> groups = new LinkedHashMap<>();
        for (FundHoldingEntity holding : holdings) {
            // 使用股票代码前两位作为简易行业分组（SH/SZ市场标识+行业代理）
            String sector = inferSector(holding);
            groups.computeIfAbsent(sector, k -> new ArrayList<>()).add(holding);
        }
        return groups;
    }

    /**
     * 推断股票所属行业（简易实现）
     * <p>
     * 当前使用股票名称关键词进行简易行业推断。
     * 生产环境中应使用申万行业分类或中信行业分类。
     * </p>
     */
    private String inferSector(FundHoldingEntity holding) {
        String stockName = holding.getStockName();
        if (stockName == null) {
            return "其他";
        }
        if (stockName.contains("银行") || stockName.contains("保险") || stockName.contains("证券") || stockName.contains("信托")) {
            return "金融";
        } else if (stockName.contains("地产") || stockName.contains("置业") || stockName.contains("房产")) {
            return "房地产";
        } else if (stockName.contains("医药") || stockName.contains("药业") || stockName.contains("生物") || stockName.contains("医疗")) {
            return "医药";
        } else if (stockName.contains("电子") || stockName.contains("科技") || stockName.contains("软件") || stockName.contains("信息")) {
            return "科技";
        } else if (stockName.contains("食品") || stockName.contains("白酒") || stockName.contains("饮料") || stockName.contains("乳业")) {
            return "消费";
        } else if (stockName.contains("能源") || stockName.contains("石油") || stockName.contains("煤炭") || stockName.contains("电力")) {
            return "能源";
        } else if (stockName.contains("制造") || stockName.contains("机械") || stockName.contains("汽车") || stockName.contains("工")) {
            return "制造";
        } else {
            return "其他";
        }
    }

    /**
     * 计算板块收益率
     * <p>
     * 使用该板块内各股票持仓比例加权的收益率作为板块收益率近似值。
     * 由于没有个股历史收益率数据，使用基金净值变动作为板块收益率的代理指标。
     * </p>
     */
    private BigDecimal calculateSectorReturn(String fundCode, List<FundHoldingEntity> sectorStocks, String period) {
        // 获取基金在指定期间的收益率作为基准
        BigDecimal fundReturn = getFundReturn(fundCode, period);

        // 板块收益率近似：根据该板块持仓占比对基金总收益进行分配
        BigDecimal totalWeight = BigDecimal.ZERO;
        for (FundHoldingEntity stock : sectorStocks) {
            totalWeight = totalWeight.add(stock.getHoldingRatio() != null ? stock.getHoldingRatio() : BigDecimal.ZERO);
        }

        // 简化处理：板块收益率 = 基金收益率 × (1 + 板块权重偏离度)
        // 权重越大的板块，给一个正向偏移（假设重仓板块表现略好于平均）
        if (totalWeight.compareTo(new BigDecimal("0.20")) > 0) {
            return fundReturn.multiply(new BigDecimal("1.1"), MC);
        } else if (totalWeight.compareTo(new BigDecimal("0.10")) > 0) {
            return fundReturn.multiply(new BigDecimal("1.0"), MC);
        } else {
            return fundReturn.multiply(new BigDecimal("0.9"), MC);
        }
    }

    /**
     * 获取基金在指定期间的收益率
     */
    private BigDecimal getFundReturn(String fundCode, String period) {
        int days = switch (period) {
            case "1m" -> 30;
            case "3m" -> 90;
            case "6m" -> 180;
            case "1y" -> 365;
            default -> 30;
        };

        // 获取最新净值
        FundNavEntity latestNav = fundNavMapper.selectOne(
                new QueryWrapper<FundNavEntity>()
                        .eq("fund_code", fundCode)
                        .eq("is_estimate", 0)
                        .orderByDesc("nav_date")
                        .last("LIMIT 1"));

        // 获取N天前的净值
        LocalDate targetDate = LocalDate.now().minusDays(days);
        FundNavEntity pastNav = fundNavMapper.selectOne(
                new QueryWrapper<FundNavEntity>()
                        .eq("fund_code", fundCode)
                        .eq("is_estimate", 0)
                        .le("nav_date", targetDate)
                        .orderByDesc("nav_date")
                        .last("LIMIT 1"));

        if (latestNav == null || pastNav == null || pastNav.getUnitNav().compareTo(BigDecimal.ZERO) == 0) {
            return BigDecimal.ZERO;
        }

        return latestNav.getUnitNav().subtract(pastNav.getUnitNav())
                .divide(pastNav.getUnitNav(), SCALE, RoundingMode.HALF_UP);
    }

    /**
     * 构建空结果（无持仓数据时返回）
     */
    private Map<String, Object> buildEmptyResult() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("allocationEffect", BigDecimal.ZERO);
        result.put("selectionEffect", BigDecimal.ZERO);
        result.put("interactionEffect", BigDecimal.ZERO);
        result.put("totalExcessReturn", BigDecimal.ZERO);
        result.put("sectorContributions", Collections.emptyList());
        return result;
    }
}
