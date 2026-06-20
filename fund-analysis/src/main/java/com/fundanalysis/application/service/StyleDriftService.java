package com.fundanalysis.application.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fundanalysis.api.dto.StyleDriftDto;
import com.fundanalysis.infrastructure.persistence.entity.FundHoldingEntity;
import com.fundanalysis.infrastructure.persistence.entity.StyleDriftEntity;
import com.fundanalysis.infrastructure.persistence.mapper.FundHoldingMapper;
import com.fundanalysis.infrastructure.persistence.mapper.FundNavMapper;
import com.fundanalysis.infrastructure.persistence.mapper.StyleDriftMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 风格漂移检测服务
 * <p>
 * 通过对比基金不同时期的持仓分布，检测基金投资风格是否发生显著变化。
 * 使用余弦相似度算法计算持仓分布的相似性，漂移指数 = 1 - 余弦相似度。
 * </p>
 * <p>
 * 主要职责包括：
 * <ul>
 *   <li>查询基金风格漂移历史记录</li>
 *   <li>基于最新两期持仓报告检测风格漂移</li>
 *   <li>判断基金投资风格（大盘/中盘/小盘 × 价值/混合/成长）</li>
 * </ul>
 * </p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StyleDriftService {

    /** 风格漂移 Mapper */
    private final StyleDriftMapper styleDriftMapper;
    /** 基金持仓 Mapper */
    private final FundHoldingMapper fundHoldingMapper;
    /** 基金净值 Mapper */
    private final FundNavMapper fundNavMapper;

    /**
     * 获取基金风格漂移历史记录
     *
     * @param fundCode 基金代码
     * @param limit    返回记录数上限
     * @return 风格漂移记录列表，按检测日期降序排列
     */
    public List<StyleDriftDto> getStyleDriftHistory(String fundCode, int limit) {
        List<StyleDriftEntity> entities = styleDriftMapper.selectByFundCode(fundCode, limit);
        return entities.stream()
                .map(this::toDto)
                .collect(Collectors.toList());
    }

    /**
     * 检测基金风格漂移
     * <p>
     * 获取最新两期持仓报告，计算持仓行业分布的余弦相似度，
     * 漂移指数 = 1 - 相似度（值越大表示漂移越严重）。
     * 同时根据持仓特征判断基金的投资风格变化。
     * </p>
     *
     * @param fundCode 基金代码
     * @return 风格漂移检测结果
     */
    @Transactional
    public StyleDriftDto detectStyleDrift(String fundCode) {
        log.info("开始检测基金 {} 的风格漂移", fundCode);

        // 1. 查询该基金所有持仓的报告日期，取最近两个
        List<LocalDate> reportDates = getDistinctReportDates(fundCode);
        if (reportDates.size() < 2) {
            log.warn("基金 {} 持仓数据不足，无法进行风格漂移检测", fundCode);
            throw new com.fundanalysis.api.web.BusinessException("持仓数据不足，至少需要两期持仓报告");
        }

        LocalDate latestDate = reportDates.get(0);
        LocalDate previousDate = reportDates.get(1);
        log.info("基金 {} 风格漂移检测：对比 {} 与 {} 的持仓分布", fundCode, previousDate, latestDate);

        // 2. 获取两期持仓数据，按股票代码汇总持仓比例
        Map<String, BigDecimal> latestDistribution = getHoldingDistribution(fundCode, latestDate);
        Map<String, BigDecimal> previousDistribution = getHoldingDistribution(fundCode, previousDate);

        // 3. 计算余弦相似度
        double similarity = cosineSimilarity(previousDistribution, latestDistribution);

        // 4. 漂移指数 = 1 - 相似度，限制在 [0, 1] 范围内
        double driftValue = Math.max(0.0, Math.min(1.0, 1.0 - similarity));
        BigDecimal driftIndex = BigDecimal.valueOf(driftValue).setScale(4, RoundingMode.HALF_UP);

        // 5. 判断风格变化
        String styleBefore = determineStyle(previousDistribution);
        String styleAfter = determineStyle(latestDistribution);
        String driftDirection = determineDriftDirection(styleBefore, styleAfter);

        // 6. 生成分析文本
        String analysisText = buildAnalysisText(fundCode, previousDate, latestDate,
                driftIndex, styleBefore, styleAfter);

        // 7. 保存到数据库（upsert）
        StyleDriftEntity entity = saveStyleDrift(fundCode, LocalDate.now(), driftIndex,
                styleBefore, styleAfter, driftDirection, analysisText);

        log.info("基金 {} 风格漂移检测完成：漂移指数={}, {} → {}", fundCode, driftIndex, styleBefore, styleAfter);
        return toDto(entity);
    }

    /**
     * 获取基金持仓的 distinct 报告日期，按日期降序排列
     */
    private List<LocalDate> getDistinctReportDates(String fundCode) {
        List<FundHoldingEntity> holdings = fundHoldingMapper.selectList(
                new QueryWrapper<FundHoldingEntity>()
                        .eq("fund_code", fundCode)
                        .select("DISTINCT report_date")
                        .orderByDesc("report_date"));

        return holdings.stream()
                .map(FundHoldingEntity::getReportDate)
                .distinct()
                .sorted(Comparator.reverseOrder())
                .collect(Collectors.toList());
    }

    /**
     * 获取指定报告日期的持仓分布（股票代码 → 持仓比例）
     */
    private Map<String, BigDecimal> getHoldingDistribution(String fundCode, LocalDate reportDate) {
        List<FundHoldingEntity> holdings = fundHoldingMapper.selectList(
                new QueryWrapper<FundHoldingEntity>()
                        .eq("fund_code", fundCode)
                        .eq("report_date", reportDate));

        Map<String, BigDecimal> distribution = new HashMap<>();
        for (FundHoldingEntity holding : holdings) {
            distribution.merge(holding.getStockCode(), holding.getHoldingRatio(), BigDecimal::add);
        }
        return distribution;
    }

    /**
     * 计算两个持仓分布之间的余弦相似度
     * <p>
     * 将两个分布视为向量，计算 cos(θ) = (A·B) / (|A| × |B|)
     * </p>
     *
     * @param distA 分布A（基准期）
     * @param distB 分布B（对比期）
     * @return 余弦相似度 [0, 1]
     */
    private double cosineSimilarity(Map<String, BigDecimal> distA, Map<String, BigDecimal> distB) {
        // 取两个分布的并集作为维度
        Set<String> allKeys = new HashSet<>();
        allKeys.addAll(distA.keySet());
        allKeys.addAll(distB.keySet());

        if (allKeys.isEmpty()) {
            return 1.0;
        }

        double dotProduct = 0.0;
        double normA = 0.0;
        double normB = 0.0;

        for (String key : allKeys) {
            double a = distA.getOrDefault(key, BigDecimal.ZERO).doubleValue();
            double b = distB.getOrDefault(key, BigDecimal.ZERO).doubleValue();
            dotProduct += a * b;
            normA += a * a;
            normB += b * b;
        }

        if (normA == 0.0 || normB == 0.0) {
            return 0.0;
        }

        return dotProduct / (Math.sqrt(normA) * Math.sqrt(normB));
    }

    /**
     * 根据持仓分布特征判断基金的投资风格
     * <p>
     * 简化判断逻辑：基于持仓集中度和分布特征推断风格标签。
     * 实际应用中可结合市值数据进行更精确的分类。
     * </p>
     *
     * @param distribution 持仓分布（股票代码 → 持仓比例）
     * @return 风格标签，如"大盘价值"、"中盘混合"等
     */
    private String determineStyle(Map<String, BigDecimal> distribution) {
        if (distribution.isEmpty()) {
            return "未知";
        }

        // 计算持仓集中度（前10大重仓占比）
        List<BigDecimal> ratios = distribution.values().stream()
                .sorted(Comparator.reverseOrder())
                .collect(Collectors.toList());

        int topN = Math.min(10, ratios.size());
        BigDecimal topRatio = BigDecimal.ZERO;
        for (int i = 0; i < topN; i++) {
            topRatio = topRatio.add(ratios.get(i));
        }

        // 基于集中度和持仓数量判断风格
        int holdingCount = distribution.size();
        double concentration = topRatio.doubleValue();

        String sizeStyle;
        if (holdingCount <= 30 && concentration > 0.6) {
            sizeStyle = "大盘";
        } else if (holdingCount <= 60) {
            sizeStyle = "中盘";
        } else {
            sizeStyle = "小盘";
        }

        String valueStyle;
        if (concentration > 0.7) {
            valueStyle = "价值";
        } else if (concentration > 0.4) {
            valueStyle = "混合";
        } else {
            valueStyle = "成长";
        }

        return sizeStyle + valueStyle;
    }

    /**
     * 确定漂移方向描述
     */
    private String determineDriftDirection(String styleBefore, String styleAfter) {
        if (styleBefore.equals(styleAfter)) {
            return "风格稳定";
        }

        // 解析风格标签
        String sizeBefore = styleBefore.length() >= 2 ? styleBefore.substring(0, 2) : styleBefore;
        String valueBefore = styleBefore.length() >= 4 ? styleBefore.substring(2) : "";
        String sizeAfter = styleAfter.length() >= 2 ? styleAfter.substring(0, 2) : styleAfter;
        String valueAfter = styleAfter.length() >= 4 ? styleAfter.substring(2) : "";

        StringBuilder direction = new StringBuilder();
        if (!sizeBefore.equals(sizeAfter)) {
            direction.append(sizeBefore).append("→").append(sizeAfter);
        }
        if (!valueBefore.equals(valueAfter)) {
            if (direction.length() > 0) {
                direction.append("，");
            }
            direction.append(valueBefore).append("→").append(valueAfter);
        }

        return direction.length() > 0 ? direction.toString() : "风格变化";
    }

    /**
     * 生成风格漂移分析文本
     */
    private String buildAnalysisText(String fundCode, LocalDate previousDate, LocalDate latestDate,
                                     BigDecimal driftIndex, String styleBefore, String styleAfter) {
        StringBuilder text = new StringBuilder();
        text.append("基金").append(fundCode).append("风格漂移分析：");
        text.append("对比").append(previousDate).append("与").append(latestDate).append("的持仓数据，");

        double driftValue = driftIndex.doubleValue();
        if (driftValue < 0.1) {
            text.append("持仓结构基本稳定，漂移指数为").append(driftIndex).append("，风格维持").append(styleBefore);
        } else if (driftValue < 0.3) {
            text.append("持仓有一定调整，漂移指数为").append(driftIndex).append("，风格从").append(styleBefore).append("微调至").append(styleAfter);
        } else {
            text.append("持仓变化显著，漂移指数为").append(driftIndex).append("，风格从").append(styleBefore).append("转变为").append(styleAfter);
        }

        return text.toString();
    }

    /**
     * 保存风格漂移检测结果（upsert 模式）
     */
    private StyleDriftEntity saveStyleDrift(String fundCode, LocalDate detectDate, BigDecimal driftIndex,
                                            String styleBefore, String styleAfter, String driftDirection,
                                            String analysisText) {
        StyleDriftEntity existing = styleDriftMapper.selectOne(
                new QueryWrapper<StyleDriftEntity>()
                        .eq("fund_code", fundCode)
                        .eq("detect_date", detectDate));

        if (existing != null) {
            existing.setDriftIndex(driftIndex);
            existing.setStyleBefore(styleBefore);
            existing.setStyleAfter(styleAfter);
            existing.setDriftDirection(driftDirection);
            existing.setAnalysisText(analysisText);
            styleDriftMapper.updateById(existing);
            return existing;
        } else {
            StyleDriftEntity entity = new StyleDriftEntity();
            entity.setFundCode(fundCode);
            entity.setDetectDate(detectDate);
            entity.setDriftIndex(driftIndex);
            entity.setStyleBefore(styleBefore);
            entity.setStyleAfter(styleAfter);
            entity.setDriftDirection(driftDirection);
            entity.setAnalysisText(analysisText);
            styleDriftMapper.insert(entity);
            return entity;
        }
    }

    /**
     * 实体转 DTO
     */
    private StyleDriftDto toDto(StyleDriftEntity entity) {
        return StyleDriftDto.builder()
                .fundCode(entity.getFundCode())
                .detectDate(entity.getDetectDate())
                .driftIndex(entity.getDriftIndex())
                .styleBefore(entity.getStyleBefore())
                .styleAfter(entity.getStyleAfter())
                .driftDirection(entity.getDriftDirection())
                .analysisText(entity.getAnalysisText())
                .build();
    }
}
