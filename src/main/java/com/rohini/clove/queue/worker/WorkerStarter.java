package com.rohini.clove.queue.worker;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;

@Component
public class WorkerStarter implements ApplicationRunner {
    private ThreadPoolTaskScheduler scheduler;
    private LaneProperties laneProperties;
    private JobWorker jobWorker;
    private StalledJobSweep stalledJobSweep;
    private SweepProperties sweepProperties;

    public WorkerStarter(ThreadPoolTaskScheduler workerScheduler, LaneProperties properties, JobWorker worker, StalledJobSweep jobSweep, SweepProperties sweepSettings) {
        scheduler = workerScheduler;
        laneProperties = properties;
        jobWorker = worker;
        stalledJobSweep = jobSweep;
        sweepProperties = sweepSettings;
    }

    @Override
    public void run(ApplicationArguments args) {
        UUID id = UUID.randomUUID();
        String full = id.toString();
        String copyId = full.substring(0, 8);
        for (Map.Entry<String, Integer> entry : laneProperties.getLanes().entrySet()) {
            for (int i = 1; i <= entry.getValue(); i++) {
                String lane = entry.getKey();
                String workerId = lane + "-" + i+ "-" + copyId;
                scheduler.scheduleWithFixedDelay(() -> jobWorker.pollAndProcess(lane, workerId), Duration.ofSeconds(2));
            }
        }
        int sweepSeconds = sweepProperties.getThresholdSeconds() / 3;
        scheduler.scheduleWithFixedDelay(() -> stalledJobSweep.sweep(copyId), Duration.ofSeconds(sweepSeconds));
    }

}
