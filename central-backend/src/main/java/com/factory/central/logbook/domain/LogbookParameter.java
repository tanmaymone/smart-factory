package com.factory.central.logbook.domain;

import java.time.Instant;
import java.util.UUID;

public class LogbookParameter {

    private UUID id;

    private UUID equipmentId;

    private String name;

    private String unit;

    private Double minValue;

    private Double maxValue;

    private boolean active = true;

    private UUID linkedTagId;

    private Double discrepancyDelta;

    private Instant createdAt;

    private Instant updatedAt;

    protected LogbookParameter() {}

    public LogbookParameter(UUID id, UUID equipmentId, String name, String unit, Double minValue, Double maxValue, Instant now) {
        this.id = id;
        this.equipmentId = equipmentId;
        this.name = name;
        this.unit = unit;
        this.minValue = minValue;
        this.maxValue = maxValue;
        this.createdAt = now;
        this.updatedAt = now;
    }

    public static LogbookParameter loaded(
            UUID id,
            UUID equipmentId,
            String name,
            String unit,
            Double minValue,
            Double maxValue,
            boolean active,
            UUID linkedTagId,
            Double discrepancyDelta,
            Instant createdAt,
            Instant updatedAt) {
        LogbookParameter parameter = new LogbookParameter(id, equipmentId, name, unit, minValue, maxValue, createdAt);
        parameter.active = active;
        parameter.linkedTagId = linkedTagId;
        parameter.discrepancyDelta = discrepancyDelta;
        parameter.updatedAt = updatedAt;
        return parameter;
    }

    public void touch(Instant now) {
        this.updatedAt = now;
    }

    public UUID getId() {
        return id;
    }

    public UUID getEquipmentId() {
        return equipmentId;
    }

    public String getName() {
        return name;
    }

    public String getUnit() {
        return unit;
    }

    public void setUnit(String unit) {
        this.unit = unit;
    }

    public Double getMinValue() {
        return minValue;
    }

    public void setMinValue(Double minValue) {
        this.minValue = minValue;
    }

    public Double getMaxValue() {
        return maxValue;
    }

    public void setMaxValue(Double maxValue) {
        this.maxValue = maxValue;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public UUID getLinkedTagId() {
        return linkedTagId;
    }

    public void setLinkedTagId(UUID linkedTagId) {
        this.linkedTagId = linkedTagId;
    }

    public Double getDiscrepancyDelta() {
        return discrepancyDelta;
    }

    public void setDiscrepancyDelta(Double discrepancyDelta) {
        this.discrepancyDelta = discrepancyDelta;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
