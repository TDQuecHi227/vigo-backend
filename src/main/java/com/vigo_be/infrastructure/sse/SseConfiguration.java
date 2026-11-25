package com.vigo_be.infrastructure.sse;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration
@EnableScheduling
@EnableConfigurationProperties(SseSettings.class)
public class SseConfiguration {

    @Bean(name = "tripSseWriter")
    public ThreadPoolTaskExecutor tripSseWriter(SseSettings settings) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(settings.getWriterThreads());
        executor.setMaxPoolSize(settings.getWriterThreads());
        executor.setQueueCapacity(settings.getWriterQueueCapacity());
        executor.setThreadNamePrefix("trip-sse-writer-");
        executor.setAwaitTerminationSeconds(5);
        return executor;
    }

    @Bean(name = "tripSseScheduler")
    public ThreadPoolTaskScheduler tripSseScheduler() {
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(1);
        scheduler.setThreadNamePrefix("trip-sse-heartbeat-");
        scheduler.setRemoveOnCancelPolicy(true);
        return scheduler;
    }
}
