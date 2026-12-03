package com.factory.central.registry;

import org.springframework.lang.Nullable;

public interface RegistryLivenessListener {

    /**
     * {@code lineId} is {@code null} for site-wide demotion (all lines in {@code siteId}).
     */
    void onScopeDemoted(String siteId, @Nullable String lineId);

    void onTagDemoted(String siteId, String lineId, String tagCode);
}