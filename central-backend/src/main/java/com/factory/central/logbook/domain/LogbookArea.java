package com.factory.central.logbook.domain;

import java.time.Instant;
import java.util.UUID;

public class LogbookArea {

    private UUID id;

    private String siteId;

    private String lineId;

    private String name;

    private Instant createdAt;

    private Instant updatedAt;

    protected LogbookArea() {}

    public LogbookArea(UUID id, String siteId, String lineId, String name, Instant now) {
        this.id = id;
        this.siteId = siteId;
        this.lineId = lineId;
        this.name = name;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public static LogbookArea loaded(
            UUID id, String siteId, String lineId, String name, Instant createdAt, Instant updatedAt) {
        LogbookArea area = new LogbookArea();
        area.id = id;
        area.siteId = siteId;
        area.lineId = lineId;
        area.name = name;
        area.createdAt = createdAt;
        area.updatedAt = updatedAt;
        return area;
    }

    public void touch(Instant now) {
        this.updatedAt = now;
    }

    public void rename(String name, Instant now) {
        this.name = name;
        this.updatedAt = now;
    }

    public UUID getId() {
        return id;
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

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
