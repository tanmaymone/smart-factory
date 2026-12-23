package com.factory.central.logbook.domain;

import java.time.Instant;
import java.util.UUID;

public class LogbookEquipment {

    private UUID id;

    private String siteId;

    private String lineId;

    private String businessId;

    private UUID qrToken;

    private boolean active = true;

    private Instant createdAt;

    private Instant updatedAt;

    protected LogbookEquipment() {}

    public LogbookEquipment(UUID id, String siteId, String lineId, String businessId, UUID qrToken, Instant now) {
        this.id = id;
        this.siteId = siteId;
        this.lineId = lineId;
        this.businessId = businessId;
        this.qrToken = qrToken;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public static LogbookEquipment loaded(
            UUID id,
            String siteId,
            String lineId,
            String businessId,
            UUID qrToken,
            boolean active,
            Instant createdAt,
            Instant updatedAt) {
        LogbookEquipment equipment = new LogbookEquipment(id, siteId, lineId, businessId, qrToken, createdAt);
        equipment.active = active;
        equipment.updatedAt = updatedAt;
        return equipment;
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