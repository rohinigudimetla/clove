package com.rohini.clove.queue.api;

import com.rohini.clove.queue.job.Job;
import com.rohini.clove.queue.job.JobStatus;

public class JobResponse {
    private Long id;
    private JobStatus status;
    private int progress;
    private int attemptsMade;
    private Integer maxAttempts;
    private String lastError;

    public JobResponse(Job job) {
        this.id = job.getId();
        this.status = job.getStatus();
        this.progress = job.getProgress();
        this.attemptsMade = job.getAttemptsMade();
        this.maxAttempts = job.getMaxAttempts();
        this.lastError = job.getLastError();
    }

    public Long getId() {
        return id;
    }

    public JobStatus getStatus() {
        return status;
    }

    public int getProgress() {
        return progress;
    }

    public int getAttemptsMade() {
        return attemptsMade;
    }

    public Integer getMaxAttempts() {
        return maxAttempts;
    }

    public String getLastError() {
        return lastError;
    }
}

