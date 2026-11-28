package com.rohini.clove.queue.worker;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.HashMap;
import java.util.Map;

@ConfigurationProperties("clove")
public class LaneProperties {
    private Map<String, Integer> lanes = new HashMap<>();

    public Map<String, Integer> getLanes() {
        return lanes;
    }
}
