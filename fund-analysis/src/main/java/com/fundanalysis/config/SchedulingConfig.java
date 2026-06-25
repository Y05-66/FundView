package com.fundanalysis.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/**
 * 定时任务线程池配置
 *
 * <p>Spring 默认使用单线程调度器，多个定时任务会互相阻塞。
 * 配置 8 个线程的线程池，使数据采集、指数刷新、商品行情等任务可以并发执行，
 * 避免阻塞 HTTP 请求处理线程。</p>
 */
@Configuration
public class SchedulingConfig implements SchedulingConfigurer {

    @Override
    public void configureTasks(ScheduledTaskRegistrar taskRegistrar) {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(8);
        scheduler.setThreadNamePrefix("scheduling-");
        scheduler.initialize();
        taskRegistrar.setTaskScheduler(scheduler);
    }
}
