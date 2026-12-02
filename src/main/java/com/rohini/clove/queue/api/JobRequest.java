package com.rohini.clove.queue.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import tools.jackson.databind.JsonNode;

public class JobRequest {
    @NotBlank
    private String jobType;

    @NotNull
    private JsonNode payload;

    private String lane;
    private Integer priority;
    private Integer maxAttempts;

    public String getJobType() {
        return jobType;
    }

    public JsonNode getPayload() {
        return payload;
    }

    public String getLane() {
        return lane;
    }

    public Integer getPriority() {
        return priority;
    }

    public Integer getMaxAttempts() {
        return maxAttempts;
    }
}
