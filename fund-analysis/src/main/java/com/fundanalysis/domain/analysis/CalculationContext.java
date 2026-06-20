package com.fundanalysis.domain.analysis;

import com.fundanalysis.domain.model.FundInfo;
import com.fundanalysis.domain.model.FundNav;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

/**
 * 计算上下文
 * <p>封装基金绩效分析所需的全部输入数据，包括基金基本信息、净值序列、
 * 基准净值序列、同类基金净值序列、无风险利率及基金总规模等</p>
 */
@Data
@Builder
public class CalculationContext {

    private FundInfo fundInfo;
    private List<FundNav> navSeries;
    private List<FundNav> benchmarkNavSeries;
    private List<FundNav> peerNavSeries;
    private double riskFreeRate;
    private BigDecimal totalScale;
}
