package com.rohini.clove.queue.api;

import com.rohini.clove.queue.job.Job;
import com.rohini.clove.queue.job.JobService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/jobs")
public class JobController {
    private JobService jobService;

    public JobController(JobService service){
        jobService = service;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public JobResponse submit(@Valid @RequestBody JobRequest request) {
        Job job = jobService.submit(request);
        return new JobResponse(job);
    }

    @GetMapping("/{id}")
    public JobResponse get(@PathVariable Long id) {
        Job job = jobService.findById(id);
        if (job == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No job with id " + id);
        }
        return new JobResponse(job);
    }

}
