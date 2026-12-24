CREATE EXTENSION IF NOT EXISTS unaccent;

CREATE FUNCTION search_text(value TEXT) RETURNS TEXT
    LANGUAGE sql STABLE PARALLEL SAFE
    RETURN trim(regexp_replace(lower(unaccent(value)), '[^a-z0-9]+', ' ', 'g'));

CREATE TABLE country (
    code VARCHAR(6)  PRIMARY KEY,
    name VARCHAR(60) NOT NULL UNIQUE
);

INSERT INTO country (code, name) VALUES
    ('FR', 'France'),
    ('MC', 'Monaco'),
    ('ES', 'Espagne'),
    ('DE', 'Allemagne'),
    ('GB-ENG', 'Angleterre'),
    ('IT', 'Italie');

ALTER TABLE stadium
    ALTER COLUMN id SET DEFAULT gen_random_uuid(),
    ALTER COLUMN country TYPE VARCHAR(6),
    DROP COLUMN resident_club,
    ADD COLUMN slug VARCHAR(140) NOT NULL UNIQUE CHECK (slug ~ '^[a-z0-9]+(-[a-z0-9]+)*$'),
    ADD COLUMN other_names VARCHAR(250),
    ADD FOREIGN KEY (country) REFERENCES country (code);

CREATE TABLE club (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name        VARCHAR(120) NOT NULL,
    short_names VARCHAR(60),
    stadium_id  UUID         NOT NULL REFERENCES stadium (id)
);

CREATE INDEX club_stadium_id_idx ON club (stadium_id);
