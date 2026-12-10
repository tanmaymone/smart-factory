package com.factory.central.logbook.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "logbook_reading")
public class LogbookReading {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "site_id", length = 64, nullable = false)
    private String siteId;

    @Column(name = "line_id", length = 64, nullable = false)
    private String lineId;

    @Column(name = "equipment_id", nullable = false)
    private UUID equipmentId;

    @Column(name = "parameter_id")
    private UUID parameterId;

    @Column(name = "adhoc_name", length = 128)
    private String adhocName;

    @Column(name = "adhoc_unit", length = 64)
    private String adhocUnit;

    @Column(name = "value_text", length = 255, nullable = false)
    private String valueText;

    @Column(name = "value_numeric")
    private Double valueNumeric;

    @Column(name = "recorded_by", length = 255, nullable = false)
    private String recordedBy;

    @Column(name = "recorded_at", nullable = false)
    private Instant recordedAt;

    @Column(name = "client_captured_at")
    private Instant clientCapturedAt;

    @Column(name = "evidence_object_key", length = 512)
    private String evidenceObjectKey;

    @Column(name = "updated_by", length = 255)
    private String updatedBy;

    @Column(name = "idempotency_key", length = 128, nullable = false)
    private String idempotencyKey;

    protected LogbookReading() {}

    public LogbookReading(
            UUID id,
            String siteId,
            String lineId,
            UUID equipmentId,
            UUID parameterId,
            String adhocName,
            String adhocUnit,
            String valueText,
            Double valueNumeric,
            String recordedBy,
            Instant recordedAt,
            Instant clientCapturedAt,
            String evidenceObjectKey,
            String idempotencyKey) {
        this.id = id;
        this.siteId = siteId;
        this.lineId = lineId;
        this.equipmentId = equipmentId;
        this.parameterId = parameterId;
        this.adhocName = adhocName;
        this.adhocUnit = adhocUnit;
        this.valueText = valueText;
        this.valueNumeric = valueNumeric;
        this.recordedBy = recordedBy;
        this.recordedAt = recordedAt;
        this.clientCapturedAt = clientCapturedAt;
        this.evidenceObjectKey = evidenceObjectKey;
        this.idempotencyKey = idempotencyKey;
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

    public UUID getEquipmentId() {
        return equipmentId;
    }

    public UUID getParameterId() {
        return parameterId;
    }

    public String getAdhocName() {
        return adhocName;
    }

    public String getAdhocUnit() {
        return adhocUnit;
    }

    public String getValueText() {
        return valueText;
    }

    public Double getValueNumeric() {
        return valueNumeric;
    }

    public String getRecordedBy() {
        return recordedBy;
    }

    public Instant getRecordedAt() {
        return recordedAt;
    }

    public Instant getClientCapturedAt() {
        return clientCapturedAt;
    }

    public String getEvidenceObjectKey() {
        return evidenceObjectKey;
    }

    public String getUpdatedBy() {
        return updatedBy;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }
}