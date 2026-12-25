CREATE TABLE moderation_decision (
    id            UUID                     PRIMARY KEY,
    review_id     UUID                     NOT NULL,
    stadium_id    UUID                     NOT NULL REFERENCES stadium (id),
    moderator_id  UUID,
    outcome       VARCHAR(20)              NOT NULL
        CONSTRAINT moderation_decision_outcome_check CHECK (outcome IN ('KEPT', 'HIDDEN', 'RESTORED')),
    ground        VARCHAR(20)
        CONSTRAINT moderation_decision_ground_check CHECK (ground IN
            ('FAKE', 'OFFENSIVE', 'OFF_TOPIC', 'PERSONAL_DATA', 'OTHER')),
    statement     VARCHAR(1000),
    erased        BOOLEAN                  NOT NULL DEFAULT FALSE,
    decided_at    TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT moderation_decision_hidden_ground_check CHECK ((outcome = 'HIDDEN') = (ground IS NOT NULL)),
    CONSTRAINT moderation_decision_statement_check CHECK (erased OR outcome = 'KEPT' OR statement IS NOT NULL),
    CONSTRAINT moderation_decision_erased_check CHECK (NOT erased OR statement IS NULL)
);

CREATE INDEX moderation_decision_latest_idx ON moderation_decision (decided_at DESC, id DESC);
CREATE INDEX moderation_decision_review_idx ON moderation_decision (review_id);

ALTER TABLE report
    ADD COLUMN decision_id UUID REFERENCES moderation_decision (id),
    DROP CONSTRAINT report_status_check,
    ADD CONSTRAINT report_status_check CHECK (status IN ('PENDING', 'HANDLED')),
    ADD CONSTRAINT report_decision_check CHECK ((status = 'HANDLED') = (decision_id IS NOT NULL));

CREATE INDEX report_decision_idx ON report (decision_id);
