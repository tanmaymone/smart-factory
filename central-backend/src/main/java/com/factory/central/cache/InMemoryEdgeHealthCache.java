package com.factory.central.cache;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public class InMemoryEdgeHealthCache implements EdgeHealthCache {

    private final ConcurrentMap<String, EdgeHealthState> states = new ConcurrentHashMap<>();

    @Override
    public void put(EdgeHealthState state) {
        states.put(state.siteId(), state);
    }

    @Override
    public Optional<EdgeHealthState> get(String siteId) {
        return Optional.ofNullable(states.get(siteId));
    }

    @Override
    public List<EdgeHealthState> findAll() {
        List<EdgeHealthState> all = new ArrayList<>(states.values());
        all.sort((a, b) -> a.siteId().compareTo(b.siteId()));
        return all;
    }
}