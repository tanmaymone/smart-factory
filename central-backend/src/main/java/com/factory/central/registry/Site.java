package com.factory.central.registry;

public class Site {

    private String id;

    private String name;

    private String timezone;

    private SiteStatus status;

    private RegistryLifecycle lifecycle;

    private String siteLabel = EntityDisplayLabel.DEFAULT_SITE;

    private String lineLabel = EntityDisplayLabel.DEFAULT_LINE;

    protected Site() {
    }

    public Site(String id, String name, String timezone, SiteStatus status) {
        this(id, name, timezone, status, RegistryLifecycle.ACTIVE);
    }

    public Site(String id, String name, String timezone, SiteStatus status, RegistryLifecycle lifecycle) {
        this(id, name, timezone, status, lifecycle, null, null);
    }

    public Site(
            String id,
            String name,
            String timezone,
            SiteStatus status,
            RegistryLifecycle lifecycle,
            String siteLabel,
            String lineLabel) {
        this.id = id;
        this.name = name;
        this.timezone = timezone;
        this.status = status;
        this.lifecycle = lifecycle == null ? RegistryLifecycle.ACTIVE : lifecycle;
        this.siteLabel = EntityDisplayLabel.normalizeSite(siteLabel);
        this.lineLabel = EntityDisplayLabel.normalizeLine(lineLabel);
    }

    public void apply(String name, String timezone, RegistryLifecycle lifecycle, String siteLabel, String lineLabel) {
        this.name = name;
        this.timezone = timezone;
        if (lifecycle != null) {
            this.lifecycle = lifecycle;
        }
        if (siteLabel != null) {
            this.siteLabel = siteLabel;
        }
        if (lineLabel != null) {
            this.lineLabel = lineLabel;
        }
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getTimezone() {
        return timezone;
    }

    public SiteStatus getStatus() {
        return status;
    }

    public RegistryLifecycle getLifecycle() {
        return lifecycle;
    }

    public String getSiteLabel() {
        return siteLabel;
    }

    public String getLineLabel() {
        return lineLabel;
    }
}
