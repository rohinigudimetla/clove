package com.rohini.clove.queue.job;

import com.rohini.clove.queue.api.JobRequest;
import com.rohini.clove.queue.storage.FileStorage;
import com.rohini.clove.queue.worker.LaneProperties;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.services.s3.presigner.model.PresignedGetObjectRequest;
import tools.jackson.databind.json.JsonMapper;

@Component
public class JobService {
    private JobRepository jobRepository;
    private LaneProperties laneProperties;
    private FileStorage fileStorage;
    private JsonMapper jsonMapper = new JsonMapper();

    public JobService(JobRepository repository, LaneProperties laneProps, FileStorage storage){
        jobRepository = repository;
        laneProperties = laneProps;
        fileStorage = storage;
    }

    public Job submit(JobRequest request){
        String lane = request.getLane();
        if (lane == null) {
            lane = "medium";
        }
        if (!laneProperties.getLanes().containsKey(lane)) {
            throw new IllegalArgumentException("No pool serves the lane: " + lane);
        }

        Integer priority = request.getPriority();
        if (priority == null) {
            priority = 5;
        }

        Integer maxAttempts = request.getMaxAttempts();
        if (maxAttempts == null) {
            maxAttempts = 5;
        }

        String payload = jsonMapper.writeValueAsString(request.getPayload());

        Job job = new Job();
        job.jobType = request.getJobType();
        job.lane = lane;
        job.payload = payload;
        job.priority = priority;
        job.maxAttempts = maxAttempts;
        job.status = JobStatus.PENDING;

        return jobRepository.save(job);
    }

    public Job findById(Long id) {
        return jobRepository.findById(id).orElse(null);
    }

    public boolean cancel(Long id) {
        return jobRepository.cancel(id) == 1;
    }

    public boolean retry(Long id) {
        return jobRepository.resetForRetry(id) == 1;
    }

    public PresignedGetObjectRequest downloadUrl(Job job) {
        return fileStorage.presignDownload(job.getResultKey());
    }
}