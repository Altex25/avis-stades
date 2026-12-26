CREATE TABLE stadium_statistics (
    stadium_id    UUID    PRIMARY KEY REFERENCES stadium (id),
    review_count  INTEGER NOT NULL,
    rating        NUMERIC,
    cost_count    INTEGER NOT NULL,
    total_cost    NUMERIC
);

CREATE TABLE stadium_criterion_average (
    stadium_id    UUID        NOT NULL REFERENCES stadium_statistics (stadium_id) ON DELETE CASCADE,
    criterion     VARCHAR(30) NOT NULL,
    average       NUMERIC     NOT NULL,
    rating_count  INTEGER     NOT NULL,
    PRIMARY KEY (stadium_id, criterion)
);

CREATE TABLE stadium_cost_average (
    stadium_id  UUID        NOT NULL REFERENCES stadium_statistics (stadium_id) ON DELETE CASCADE,
    type        VARCHAR(20) NOT NULL,
    average     NUMERIC     NOT NULL,
    PRIMARY KEY (stadium_id, type)
);
