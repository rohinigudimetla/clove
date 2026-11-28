package com.rohini.clove.queue.worker;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("clove.sweep")
public class SweepProperties {
    private int thresholdSeconds = 30;
    public int getThresholdSeconds() {
        return thresholdSeconds;
    }
    public void setThresholdSeconds(int value) {
        thresholdSeconds = value;
    }
}
