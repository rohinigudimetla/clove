package com.rohini.clove.queue.worker;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

@Configuration
@EnableConfigurationProperties({LaneProperties.class, SweepProperties.class})
public class ThreadPoolConfig {
    private LaneProperties laneProperties;
    public ThreadPoolConfig(LaneProperties properties){
        laneProperties = properties;
    }
    @Bean
    public ThreadPoolTaskScheduler workerScheduler() {
        int total = 0;
        for (Integer count : laneProperties.getLanes().values()) {
            total = total + count;
        }
        ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(total+1);
        return scheduler;
    }
}