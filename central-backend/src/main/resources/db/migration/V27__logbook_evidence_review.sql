CREATE TABLE logbook_evidence_review (
    reading_id     UUID         PRIMARY KEY,
    verdict        VARCHAR(16)  NOT NULL,
    issues         VARCHAR(500),
    model_id       VARCHAR(128),
    reviewed_at    TIMESTAMPTZ,
    CONSTRAINT ck_logbook_evidence_review_verdict
        CHECK (verdict IN ('PENDING', 'OK', 'NOT_OK', 'UNAVAILABLE')),
    CONSTRAINT ck_logbook_evidence_review_issues CHECK (
        (verdict IN ('PENDING', 'OK') AND issues IS NULL)
        OR (verdict = 'NOT_OK' AND issues IS NOT NULL AND btrim(issues) <> '')
        OR (verdict = 'UNAVAILABLE' AND issues IS NOT NULL AND btrim(issues) <> '')
    )
);

CREATE INDEX idx_logbook_evidence_review_verdict ON logbook_evidence_review (verdict);