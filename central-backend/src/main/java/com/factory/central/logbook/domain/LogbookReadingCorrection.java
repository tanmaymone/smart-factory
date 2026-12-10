package com.factory.central.logbook.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "logbook_reading_correction")
public class LogbookReadingCorrection {

    @Id
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "reading_id", nullable = false)
    private UUID readingId;

    @Column(name = "action", length = 16, nullable = false)
    private String action;

    @Column(name = "request_id", nullable = false)
    private UUID requestId;

    @Column(name = "equipment_id", nullable = false)
    private UUID equipmentId;

    @Column(name = "parameter_id")
    private UUID parameterId;

    @Column(name = "adhoc_name", length = 128)
    private String adhocName;

    @Column(name = "adhoc_unit", length = 64)
    private String adhocUnit;

    @Column(name = "recorded_by", length = 255, nullable = false)
    private String recordedBy;

    @Column(name = "recorded_at", nullable = false)
    private Instant recordedAt;

    @Column(name = "prior_value_text", length = 255, nullable = false)
    private String priorValueText;

    @Column(name = "prior_value_numeric")
    private Double priorValueNumeric;

    @Column(name = "new_value_text", length = 255)
    private String newValueText;

    @Column(name = "new_value_numeric")
    private Double newValueNumeric;

    @Column(name = "evidence_object_key", length = 512)
    private String evidenceObjectKey;

    @Column(name = "corrected_by", length = 255, nullable = false)
    private String correctedBy;

    @Column(name = "corrected_at", nullable = false)
    private Instant correctedAt;

    protected LogbookReadingCorrection() {}
}