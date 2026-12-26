CREATE TABLE stadium_photo (
    stadium_id UUID         PRIMARY KEY REFERENCES stadium (id),
    photo_key  UUID         NOT NULL UNIQUE,
    framing    VARCHAR(10)  NOT NULL
        CONSTRAINT stadium_photo_framing_check CHECK (framing IN ('TOP', 'MIDDLE', 'BOTTOM')),
    author     VARCHAR(100) NOT NULL,
    licence    VARCHAR(20)  NOT NULL
        CONSTRAINT stadium_photo_licence_check CHECK (licence IN
            ('ASSOCIATION', 'PERMISSION', 'PUBLIC_DOMAIN', 'CC0', 'CC_BY_2_0', 'CC_BY_3_0', 'CC_BY_4_0',
             'CC_BY_SA_2_0', 'CC_BY_SA_3_0', 'CC_BY_SA_4_0')),
    source     VARCHAR(500),
    CONSTRAINT stadium_photo_source_check CHECK (source IS NOT NULL OR licence IN ('ASSOCIATION', 'PERMISSION'))
);

CREATE TABLE stadium_photo_change (
    id         UUID                     PRIMARY KEY,
    stadium_id UUID                     NOT NULL REFERENCES stadium (id),
    author_id  UUID,
    action     VARCHAR(10)              NOT NULL
        CONSTRAINT stadium_photo_change_action_check CHECK (action IN ('ADDED', 'REPLACED', 'EDITED', 'REMOVED')),
    changed_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX stadium_photo_change_latest_idx ON stadium_photo_change (stadium_id, changed_at DESC);
CREATE INDEX stadium_photo_change_author_idx ON stadium_photo_change (author_id);
