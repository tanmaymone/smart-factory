package com.factory.central.cache;

import java.util.List;
import java.util.Optional;

public interface EdgeHealthCache {

    void put(EdgeHealthState state);

    Optional<EdgeHealthState> get(String siteId);

    List<EdgeHealthState> findAll();
}