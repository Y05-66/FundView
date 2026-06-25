package com.fundanalysis.domain.analysis;

/**
 * 指标计算器接口
 * <p>定义通用的指标计算契约，支持泛型返回结果。
 * 实现类需提供指标名称和基于计算上下文的具体计算逻辑</p>
 *
 * @param <T> 计算结果类型
 */
public interface MetricCalculator<T> {

    /**
     * 获取指标名称
     * @return 指标标识名称
     */
    String name();

    /**
     * 执行指标计算
     * @param context 计算上下文，包含基金信息、净值序列、基准数据等
     * @return 计算结果
     */
    T calculate(CalculationContext context);
}
