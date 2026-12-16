package com.factory.central.logbook.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "logbook_area")
public class LogbookArea {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "site_id", length = 64, nullable = false)
    private String siteId;

    @Column(name = "line_id", length = 64, nullable = false)
    private String lineId;

    @Column(name = "name", length = 128, nullable = false)
    private String name;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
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
}