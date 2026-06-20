package com.fundanalysis.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 基金分析系统配置属性
 * <p>绑定以 {@code fund.analysis} 为前缀的外部配置项，包括无风险利率和数据源配置等参数</p>
 */
@Data
@Component
@ConfigurationProperties(prefix = "fund.analysis")
public class FundAnalysisProperties {

    private double riskFreeRate = 0.025;
    private DataSourceConfig dataSource = new DataSourceConfig();

    @Data
    public static class DataSourceConfig {
        private String primary = "tiantian";
        private String fallback = "eastmoney";
    }
}
