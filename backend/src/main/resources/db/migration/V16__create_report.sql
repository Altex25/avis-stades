CREATE TABLE report (
    id           UUID                     PRIMARY KEY,
    review_id    UUID                     NOT NULL,
    reporter_id  UUID,
    reason       VARCHAR(20)              NOT NULL
        CONSTRAINT report_reason_check CHECK (reason IN ('FAKE', 'OFFENSIVE', 'OFF_TOPIC', 'PERSONAL_DATA', 'OTHER')),
    details      VARCHAR(1000),
    status       VARCHAR(20)              NOT NULL
        CONSTRAINT report_status_check CHECK (status IN ('PENDING')),
    created_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT report_review_reporter_key UNIQUE (review_id, reporter_id)
);

CREATE INDEX report_pending_idx ON report (created_at, id) WHERE status = 'PENDING';
CREATE INDEX report_reporter_idx ON report (reporter_id);
