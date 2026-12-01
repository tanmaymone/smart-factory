package com.factory.central.logbook.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "logbook_parameter")
public class LogbookParameter {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "equipment_id", nullable = false)
    private UUID equipmentId;

    @Column(name = "name", length = 128, nullable = false)
    private String name;

    @Column(name = "unit", length = 64)
    private String unit;

    @Column(name = "min_value")
    private Double minValue;

    @Column(name = "max_value")
    private Double maxValue;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Column(name = "linked_tag_id")
    private UUID linkedTagId;

    @Column(name = "discrepancy_delta")
    private Double discrepancyDelta;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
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
}