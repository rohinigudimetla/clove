package com.rohini.clove.queue.worker;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Map;

@Component
public class WorkerStarter implements ApplicationRunner {
    private ThreadPoolTaskScheduler scheduler;
    private LaneProperties laneProperties;
    private JobWorker jobWorker;

    public WorkerStarter(ThreadPoolTaskScheduler workerScheduler, LaneProperties properties, JobWorker worker) {
        scheduler = workerScheduler;
        laneProperties = properties;
        jobWorker = worker;
    }

    @Override
    public void run(ApplicationArguments args) {
        for (Map.Entry<String, Integer> entry : laneProperties.getLanes().entrySet()) {
            for (int i = 1; i <= entry.getValue(); i++) {
                String lane = entry.getKey();
                String workerId = lane + "-" + i;
                scheduler.scheduleWithFixedDelay(() -> jobWorker.pollAndProcess(lane, workerId), Duration.ofSeconds(2));
            }
        }
    }

}
