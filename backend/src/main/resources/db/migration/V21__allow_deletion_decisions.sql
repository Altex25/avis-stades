ALTER TABLE moderation_decision
    DROP CONSTRAINT moderation_decision_outcome_check,
    ADD CONSTRAINT moderation_decision_outcome_check CHECK (outcome IN ('KEPT', 'HIDDEN', 'RESTORED', 'DELETED')),
    DROP CONSTRAINT moderation_decision_hidden_ground_check,
    ADD CONSTRAINT moderation_decision_ground_required_check
        CHECK ((outcome IN ('HIDDEN', 'DELETED')) = (ground IS NOT NULL));
