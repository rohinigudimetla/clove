package com.rohini.clove.queue.api;

import java.time.Instant;

public class DownloadResponse {
    private String url;
    private Instant expiresAt;

    public DownloadResponse(String url, Instant expiresAt) {
        this.url = url;
        this.expiresAt = expiresAt;
    }

    public String getUrl() {
        return url;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }
}