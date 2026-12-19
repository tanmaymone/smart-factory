package com.factory.central.registry;

public class Line {

    private String siteId;

    private String lineId;

    private String name;

    private RegistryLifecycle lifecycle;

    protected Line() {
    }

    public Line(String siteId, String lineId, String name) {
        this(siteId, lineId, name, RegistryLifecycle.ACTIVE);
    }

    public Line(String siteId, String lineId, String name, RegistryLifecycle lifecycle) {
        this.siteId = siteId;
        this.lineId = lineId;
        this.name = name;
        this.lifecycle = lifecycle == null ? RegistryLifecycle.ACTIVE : lifecycle;
    }

    public void apply(String name, RegistryLifecycle lifecycle) {
        this.name = name;
        if (lifecycle != null) {
            this.lifecycle = lifecycle;
        }
    }

    public String getSiteId() {
        return siteId;
    }

    public String getLineId() {
        return lineId;
    }

    public String getName() {
        return name;
    }

    public RegistryLifecycle getLifecycle() {
        return lifecycle;
    }
}
