package com.fundanalysis.application.service;

import com.fundanalysis.api.dto.*;
import com.fundanalysis.config.FundAnalysisProperties;
import com.fundanalysis.domain.analysis.AnalysisEngine;
import com.fundanalysis.domain.analysis.CalculationContext;
import com.fundanalysis.domain.analysis.PerformanceReport;
import com.fundanalysis.domain.health.HealthScoreCalculator;
import com.fundanalysis.domain.health.HealthScoreResult;
import com.fundanalysis.domain.model.FundInfo;
import com.fundanalysis.domain.model.FundNav;
import com.fundanalysis.infrastructure.persistence.converter.FundEntityConverter;
import com.fundanalysis.infrastructure.persistence.entity.HealthScoreEntity;
import com.fundanalysis.infrastructure.persistence.mapper.HealthScoreMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 基金分析服务
 * <p>
 * 封装基金分析引擎和健康评分计算器，为上层控制器提供基金分析能力。
 * 主要职责包括：
 * <ul>
 *   <li>基金绩效分析：收益率、年化收益率、最大回撤等指标</li>
 *   <li>基金风险分析：波动率、夏普比率、贝塔系数等风险指标</li>
 *   <li>基金健康评分：综合收益、风险、经理、持仓、规模、费率等维度的评分</li>
 *   <li>基金对比分析：多只基金的绩效、风险和健康评分对比</li>
 * </ul>
 * <p>
 * 所有分析方法的底层计算由 {@link AnalysisEngine} 和 {@link HealthScoreCalculator} 完成，
 * 本服务负责数据准备、结果转换和持久化。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AnalysisService {

    /** 基金数据服务（用于获取基金信息和净值数据） */
    private final FundDataService fundDataService;
    /** 分析引擎（核心计算逻辑） */
    private final AnalysisEngine analysisEngine;
    /** 健康评分计算器 */
    private final HealthScoreCalculator healthScoreCalculator;
    /** 健康评分 Mapper（用于持久化评分结果） */
    private final HealthScoreMapper healthScoreMapper;
    /** 系统配置属性（包含无风险利率等参数） */
    private final FundAnalysisProperties properties;
    /** 领域对象与持久化实体之间的转换器 */
    private final FundEntityConverter converter;

    /**
     * 获取NAV数据
     */
    private List<FundNav> getNavList(String fundCode) {
        return fundDataService.getNavList(fundCode, null);
    }

    /**
     * 获取基金绩效分析报告
     * <p>
     * 分析指标包括：累计收益率、年化收益率、近1月/3月/6月/1年收益率、
     * 最大回撤及回撤区间等。
     *
     * @param fundCode 基金代码
     * @return 绩效分析DTO
     */
    public PerformanceDto getPerformance(String fundCode) {
        FundInfo fundInfo = fundDataService.getFundDomainByCode(fundCode);
        List<FundNav> navSeries = getNavList(fundCode);

        CalculationContext context = CalculationContext.builder()
                .fundInfo(fundInfo)
                .navSeries(navSeries)
                .riskFreeRate(properties.getRiskFreeRate())
                .build();

        PerformanceReport report = analysisEngine.analyze(context);
        return report.toPerformanceDto();
    }

    /**
     * 获取基金风险指标分析
     * <p>
     * 分析指标包括：年化波动率、夏普比率、索提诺比率、最大回撤等。
     * 夏普比率计算使用的无风险利率从系统配置中读取。
     *
     * @param fundCode 基金代码
     * @return 风险指标DTO
     */
    public RiskMetricsDto getRiskMetrics(String fundCode) {
        FundInfo fundInfo = fundDataService.getFundDomainByCode(fundCode);
        List<FundNav> navSeries = getNavList(fundCode);

        CalculationContext context = CalculationContext.builder()
                .fundInfo(fundInfo)
                .navSeries(navSeries)
                .riskFreeRate(properties.getRiskFreeRate())
                .build();

        PerformanceReport report = analysisEngine.analyze(context);
        return report.toRiskMetricsDto();
    }

    /**
     * 获取基金健康评分
     * <p>
     * 从六个维度对基金进行综合评估：
     * <ul>
     *   <li>收益得分：基于历史收益表现</li>
     *   <li>风险得分：基于波动率和回撤</li>
     *   <li>经理得分：基于基金经理的经验和业绩</li>
     *   <li>持仓得分：基于持仓集中度和质量</li>
     *   <li>规模得分：基于基金规模大小</li>
     *   <li>费率得分：基于管理费率水平</li>
     * </ul>
     * 计算完成后将评分结果持久化到数据库。
     *
     * @param fundCode 基金代码
     * @return 健康评分DTO（含总分、各维度分数和评级）
     */
    public HealthScoreDto getHealthScore(String fundCode) {
        FundInfo fundInfo = fundDataService.getFundDomainByCode(fundCode);
        List<FundNav> navSeries = getNavList(fundCode);

        CalculationContext context = CalculationContext.builder()
                .fundInfo(fundInfo)
                .navSeries(navSeries)
                .riskFreeRate(properties.getRiskFreeRate())
                .build();

        HealthScoreResult result = healthScoreCalculator.calculate(context);

        // Save to database
        saveHealthScore(fundCode, result);

        return HealthScoreDto.builder()
                .fundCode(fundCode)
                .scoreDate(LocalDate.now())
                .totalScore(result.totalScore())
                .returnScore(result.returnScore())
                .riskScore(result.riskScore())
                .managerScore(result.managerScore())
                .holdingScore(result.holdingScore())
                .scaleScore(result.scaleScore())
                .feeScore(result.feeScore())
                .grade(result.grade())
                .build();
    }

    /**
     * 保存健康评分到数据库（内部方法）
     * <p>
     * 按基金代码+评分日期进行upsert操作：
     * - 当日已有评分记录则更新
     * - 否则新增一条记录
     * 保存失败不影响主流程，仅记录警告日志。
     *
     * @param fundCode 基金代码
     * @param result   健康评分计算结果
     */
    private void saveHealthScore(String fundCode, HealthScoreResult result) {
        try {
            LocalDate today = LocalDate.now();
            HealthScoreEntity existing = healthScoreMapper.selectOne(
                    new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<HealthScoreEntity>()
                            .eq("fund_code", fundCode)
                            .eq("score_date", today));
            if (existing != null) {
                existing.setTotalScore(result.totalScore());
                existing.setReturnScore(result.returnScore());
                existing.setRiskScore(result.riskScore());
                existing.setManagerScore(result.managerScore());
                existing.setHoldingScore(result.holdingScore());
                existing.setScaleScore(result.scaleScore());
                existing.setFeeScore(result.feeScore());
                existing.setGrade(result.grade());
                healthScoreMapper.updateById(existing);
            } else {
                HealthScoreEntity entity = new HealthScoreEntity();
                entity.setFundCode(fundCode);
                entity.setScoreDate(today);
                entity.setTotalScore(result.totalScore());
                entity.setReturnScore(result.returnScore());
                entity.setRiskScore(result.riskScore());
                entity.setManagerScore(result.managerScore());
                entity.setHoldingScore(result.holdingScore());
                entity.setScaleScore(result.scaleScore());
                entity.setFeeScore(result.feeScore());
                entity.setGrade(result.grade());
                healthScoreMapper.insert(entity);
            }
        } catch (Exception e) {
            log.error("Failed to save health score for {}: {}", fundCode, e.getMessage(), e);
        }
    }
}
