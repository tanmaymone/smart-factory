package com.factory.central.cache;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.data.redis.core.StringRedisTemplate;

public class RedisEdgeHealthCache implements EdgeHealthCache {

    private static final String KEY_PREFIX = "edge:status:";
    private static final String INDEX_KEY = "edge:status:index";

    private final StringRedisTemplate redis;
    private final ObjectMapper objectMapper;

    public RedisEdgeHealthCache(StringRedisTemplate redis, ObjectMapper objectMapper) {
        this.redis = redis;
        this.objectMapper = objectMapper;
    }

    @Override
    public void put(EdgeHealthState state) {
        String key = KEY_PREFIX + state.siteId();
        try {
            redis.opsForValue().set(key, objectMapper.writeValueAsString(state));
            redis.opsForSet().add(INDEX_KEY, key);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize edge health state", ex);
        }
    }

    @Override
    public Optional<EdgeHealthState> get(String siteId) {
        return Optional.ofNullable(read(redis.opsForValue().get(KEY_PREFIX + siteId)));
    }

    @Override
    public List<EdgeHealthState> findAll() {
        Set<String> keys = redis.opsForSet().members(INDEX_KEY);
        if (keys == null || keys.isEmpty()) {
            return List.of();
        }
        List<EdgeHealthState> all = new ArrayList<>();
        for (String key : keys) {
            EdgeHealthState state = read(redis.opsForValue().get(key));
            if (state != null) {
                all.add(state);
            }
        }
        all.sort((a, b) -> a.siteId().compareTo(b.siteId()));
        return all;
    }

    private EdgeHealthState read(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(json, EdgeHealthState.class);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to deserialize edge health state", ex);
        }
    }
}