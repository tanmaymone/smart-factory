package com.factory.central.logbook.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "logbook_equipment")
public class LogbookEquipment {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "site_id", length = 64, nullable = false)
    private String siteId;

    @Column(name = "line_id", length = 64, nullable = false)
    private String lineId;

    @Column(name = "area_id")
    private UUID areaId;

    @Column(name = "business_id", length = 128, nullable = false)
    private String businessId;

    @Column(name = "qr_token", nullable = false)
    private UUID qrToken;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected LogbookEquipment() {}

    public LogbookEquipment(
            UUID id,
            String siteId,
            String lineId,
            UUID areaId,
            String businessId,
            UUID qrToken,
            Instant now) {
        this.id = id;
        this.siteId = siteId;
        this.lineId = lineId;
        this.areaId = areaId;
        this.businessId = businessId;
        this.qrToken = qrToken;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public void touch(Instant now) {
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

    public UUID getAreaId() {
        return areaId;
    }

    public void setAreaId(UUID areaId) {
        this.areaId = areaId;
    }

    public String getBusinessId() {
        return businessId;
    }

    public UUID getQrToken() {
        return qrToken;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}