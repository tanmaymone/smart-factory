package com.factory.central.registry;

public final class RegistryLiveness {

    private RegistryLiveness() {}

    public static boolean isLive(Site site, Line line, TagMapping tag) {
        return site != null
                && line != null
                && tag != null
                && site.getLifecycle() == RegistryLifecycle.ACTIVE
                && line.getLifecycle() == RegistryLifecycle.ACTIVE
                && tag.getLifecycle() == RegistryLifecycle.ACTIVE;
    }

    public static boolean isLineLive(Site site, Line line) {
        return site != null
                && line != null
                && site.getLifecycle() == RegistryLifecycle.ACTIVE
                && line.getLifecycle() == RegistryLifecycle.ACTIVE;
    }
}
