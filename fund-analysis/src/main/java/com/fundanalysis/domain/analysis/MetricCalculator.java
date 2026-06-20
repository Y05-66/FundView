package com.fundanalysis.domain.analysis;

/**
 * 指标计算器接口
 * <p>定义通用的指标计算契约，支持泛型返回结果。
 * 实现类需提供指标名称和基于计算上下文的具体计算逻辑</p>
 *
 * @param <T> 计算结果类型
 */
public interface MetricCalculator<T> {

    String name();

    T calculate(CalculationContext context);
}
