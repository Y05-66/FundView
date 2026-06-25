package com.fundanalysis;

import jakarta.annotation.PostConstruct;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.util.TimeZone;

/**
 * 基金分析系统启动类
 * 
 * <p>
 * 整个应用的入口点，负责引导 Spring Boot 应用的启动流程。
 * 该类同时启用了定时任务功能（{@code @EnableScheduling}），用于数据自动采集等定时调度任务。
 * </p>
 * <p>
 * 主要职责：
 * <ul>
 *   <li>启动 Spring Boot 应用上下文，自动扫描并装配所有组件</li>
 *   <li>设置 JVM 默认时区为亚洲/上海（东八区），确保日期时间相关的业务逻辑使用中国标准时间</li>
 *   <li>启用定时任务调度，支撑数据采集等后台任务</li>
 * </ul>
 * </p>
 */
@SpringBootApplication


@EnableScheduling
public class FundAnalysisBootApplication {

    /**
     * 应用初始化时将 JVM 默认时区设置为亚洲/上海（UTC+8）
     *
     * <p>
     * 这一步非常重要，因为基金数据涉及大量日期时间处理，包括：
     * 交易日判断、净值日期解析、定时任务调度等，统一使用中国时区避免时间计算错误。
     * 通过 {@code @PostConstruct} 注解确保在 Bean 初始化完成后立即执行。
     * </p>
     */
    @PostConstruct
    public void setDefaultTimezone() {
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Shanghai"));
    }

    /**
     * 应用主入口方法
     * <p>
     * 通过 {@link SpringApplication#run} 启动整个 Spring Boot 应用，
     * 该方法会完成自动配置、Bean 注册、内嵌服务器启动等所有初始化工作。
     * </p>
     *
     * @param args 命令行参数，可通过 --key=value 的形式覆盖 application.yml 中的配置
     */
    public static void main(String[] args) {
        SpringApplication.run(FundAnalysisBootApplication.class, args);
    }
}
