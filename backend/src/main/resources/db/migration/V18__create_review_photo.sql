CREATE TABLE review_photo (
    photo_key    UUID         PRIMARY KEY,
    review_id    UUID         NOT NULL REFERENCES review (id) ON DELETE CASCADE,
    position     SMALLINT     NOT NULL
        CONSTRAINT review_photo_position_check CHECK (position BETWEEN 0 AND 2),
    description  VARCHAR(150),
    width        SMALLINT     NOT NULL,
    height       SMALLINT     NOT NULL,
    CONSTRAINT review_photo_size_check CHECK (width > 0 AND height > 0),
    CONSTRAINT review_photo_review_position_key UNIQUE (review_id, position)
);
