package com.rohini.clove.queue.api;

import com.rohini.clove.queue.job.Job;
import com.rohini.clove.queue.job.JobStatus;

import java.time.Instant;

public class JobRowResponse {
    private Long id;
    private String jobType;
    private JobStatus status;
    private int attemptsMade;
    private Integer maxAttempts;
    private String workerId;
    private String lastError;
    private Instant createdAt;

    public JobRowResponse(Job job) {
        id = job.getId();
        jobType = job.getJobType();
        status = job.getStatus();
        attemptsMade = job.getAttemptsMade();
        maxAttempts = job.getMaxAttempts();
        workerId = job.getWorkerId();
        lastError = job.getLastError();
        createdAt = job.getCreatedAt();
    }

    public Long getId() { return id; }
    public String getJobType() { return jobType; }
    public JobStatus getStatus() { return status; }
    public int getAttemptsMade() { return attemptsMade; }
    public Integer getMaxAttempts() { return maxAttempts; }
    public String getWorkerId() { return workerId; }
    public String getLastError() { return lastError; }
    public Instant getCreatedAt() { return createdAt; }
}