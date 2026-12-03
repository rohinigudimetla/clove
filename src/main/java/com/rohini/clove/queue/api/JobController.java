package com.rohini.clove.queue.api;

import com.rohini.clove.queue.job.Job;
import com.rohini.clove.queue.job.JobService;
import jakarta.validation.Valid;
import org.springframework.boot.availability.ApplicationAvailability;
import org.springframework.boot.availability.ReadinessState;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/jobs")
public class JobController {
    private JobService jobService;
    private ApplicationAvailability availability;

    public JobController(JobService service, ApplicationAvailability applicationAvailability) {
        jobService = service;
        availability = applicationAvailability;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.ACCEPTED)
    public JobResponse submit(@Valid @RequestBody JobRequest request) {
        if (availability.getReadinessState() != ReadinessState.ACCEPTING_TRAFFIC) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Workers are still starting");
        }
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

    @PostMapping("/{id}/cancel")
    public JobResponse cancel(@PathVariable Long id) {
        if (!jobService.cancel(id)) {
            if (jobService.findById(id) == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No job with id " + id);
            }
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only a PENDING job can be cancelled");
        }
        return new JobResponse(jobService.findById(id));
    }

    @PostMapping("/{id}/retry")
    public JobResponse retry(@PathVariable Long id) {
        if (!jobService.retry(id)) {
            if (jobService.findById(id) == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No job with id " + id);
            }
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only a FAILED job can be retried");
        }
        return new JobResponse(jobService.findById(id));
    }
}