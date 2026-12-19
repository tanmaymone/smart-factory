package com.factory.central.logbook.domain;

import java.time.Instant;
import java.util.UUID;

public class LogbookReading {

    private UUID id;

    private String siteId;

    private String lineId;

    private UUID equipmentId;

    private UUID parameterId;

    private String adhocName;

    private String adhocUnit;

    private String valueText;

    private Double valueNumeric;

    private String recordedBy;

    private Instant recordedAt;

    private Instant clientCapturedAt;

    private String evidenceObjectKey;

    private String updatedBy;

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

    public static LogbookReading loaded(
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
            String updatedBy,
            String idempotencyKey) {
        LogbookReading reading = new LogbookReading(
                id,
                siteId,
                lineId,
                equipmentId,
                parameterId,
                adhocName,
                adhocUnit,
                valueText,
                valueNumeric,
                recordedBy,
                recordedAt,
                clientCapturedAt,
                evidenceObjectKey,
                idempotencyKey);
        reading.updatedBy = updatedBy;
        return reading;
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
