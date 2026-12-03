package com.rohini.clove.queue.api;

import java.util.List;

public class JobListResponse {
    private long pending;
    private long processing;
    private long completed;
    private long failed;
    private List<JobRowResponse> jobs;

    public JobListResponse(long pending, long processing, long completed, long failed, List<JobRowResponse> jobs) {
        this.pending = pending;
        this.processing = processing;
        this.completed = completed;
        this.failed = failed;
        this.jobs = jobs;
    }

    public long getPending() { return pending; }
    public long getProcessing() { return processing; }
    public long getCompleted() { return completed; }
    public long getFailed() { return failed; }
    public List<JobRowResponse> getJobs() { return jobs; }
}