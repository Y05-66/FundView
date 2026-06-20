package com.fundanalysis.application.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.fundanalysis.domain.analysis.PerformanceAttribution;
import com.fundanalysis.infrastructure.persistence.entity.FundInfoEntity;
import com.fundanalysis.infrastructure.persistence.mapper.FundInfoMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 基金绩效归因服务
 * <p>
 * 封装领域层的 {@link PerformanceAttribution} 归因分析器，为上层控制器提供绩效归因能力。
 * 主要职责包括：
 * <ul>
 *   <li>调用 Brinson 归因模型计算资产配置效应、个股选择效应和交互效应</li>
 *   <li>关联基金基本信息，丰富归因结果的上下文数据</li>
 * </ul>
 * </p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AttributionService {

    /** Brinson 归因分析器 */
    private final PerformanceAttribution performanceAttribution;
    /** 基金信息 Mapper */
    private final FundInfoMapper fundInfoMapper;

    /**
     * 获取基金绩效归因分析结果
     * <p>
     * 委托给 {@link PerformanceAttribution} 执行 Brinson 归因计算，
     * 并关联基金基本信息（基金名称、类型等）返回完整的归因分析结果。
     * </p>
     *
     * @param fundCode 基金代码
     * @param period   归因期间：1m（近1月）、3m（近3月）、6m（近6月）、1y（近1年）
     * @return 归因分析结果，包含配置效应、选择效应、交互效应、超额收益和板块贡献明细
     */
    public Map<String, Object> getAttribution(String fundCode, String period) {
        log.info("获取基金绩效归因, fundCode={}, period={}", fundCode, period);

        // 查询基金基本信息
        FundInfoEntity fundInfo = fundInfoMapper.selectOne(
                new QueryWrapper<FundInfoEntity>().eq("fund_code", fundCode));
        if (fundInfo == null) {
            log.warn("基金不存在, fundCode={}", fundCode);
            throw new IllegalArgumentException("基金不存在: " + fundCode);
        }

        // 委托给领域层执行 Brinson 归因计算
        Map<String, Object> attributionResult = performanceAttribution.calculateAttribution(fundCode, period);

        // 关联基金基本信息，丰富返回结果
        Map<String, Object> enrichedResult = new LinkedHashMap<>();
        enrichedResult.put("fundCode", fundCode);
        enrichedResult.put("fundName", fundInfo.getFundName());
        enrichedResult.put("fundType", fundInfo.getFundType());
        enrichedResult.putAll(attributionResult);

        log.info("基金绩效归因完成, fundCode={}, 总超额收益={}%",
                fundCode, attributionResult.get("totalExcessReturn"));
        return enrichedResult;
    }
}
