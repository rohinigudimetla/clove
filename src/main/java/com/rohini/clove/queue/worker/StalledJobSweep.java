package com.rohini.clove.queue.worker;

import com.rohini.clove.queue.job.JobRepository;
import org.springframework.stereotype.Component;

@Component
public class StalledJobSweep {
    private JobRepository jobRepository;
    private SweepProperties sweepProperties;
    public StalledJobSweep(JobRepository repository, SweepProperties properties) {
        jobRepository = repository;
        sweepProperties = properties;
    }
    public void sweep(String copyId) {
        jobRepository.heartbeat("%-" + copyId);
        jobRepository.releaseStalled(sweepProperties.getThresholdSeconds());
    }

}
