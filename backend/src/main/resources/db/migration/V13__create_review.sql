CREATE TABLE review (
    id            UUID                     PRIMARY KEY,
    stadium_id    UUID                     NOT NULL REFERENCES stadium (id),
    author_id     UUID                     NOT NULL,
    visited_on    DATE                     NOT NULL,
    published_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    status        VARCHAR(20)              NOT NULL
        CONSTRAINT review_status_check CHECK (status IN ('PUBLISHED', 'HIDDEN')),
    comment       VARCHAR(2000),
    demo          BOOLEAN                  NOT NULL DEFAULT FALSE,
    CONSTRAINT review_author_stadium_visit_key UNIQUE (author_id, stadium_id, visited_on)
);

CREATE INDEX review_published_idx ON review (stadium_id, published_at DESC, id DESC) WHERE status = 'PUBLISHED';

CREATE TABLE review_rating (
    review_id  UUID        NOT NULL REFERENCES review (id) ON DELETE CASCADE,
    criterion  VARCHAR(30) NOT NULL
        CONSTRAINT review_rating_criterion_check CHECK (criterion IN
            ('ATMOSPHERE', 'CATERING', 'ACCESS', 'COMFORT', 'VALUE_FOR_MONEY', 'REDUCED_MOBILITY')),
    value      SMALLINT    NOT NULL
        CONSTRAINT review_rating_value_check CHECK (value BETWEEN 1 AND 5),
    PRIMARY KEY (review_id, criterion)
);

CREATE TABLE review_cost (
    review_id  UUID          NOT NULL REFERENCES review (id) ON DELETE CASCADE,
    type       VARCHAR(20)   NOT NULL
        CONSTRAINT review_cost_type_check CHECK (type IN ('TRANSPORT', 'TICKET', 'LODGING', 'FOOD', 'OTHER')),
    amount     NUMERIC(8, 2) NOT NULL
        CONSTRAINT review_cost_amount_check CHECK (amount >= 0),
    PRIMARY KEY (review_id, type)
);
