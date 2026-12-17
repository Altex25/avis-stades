ALTER TABLE user_account
    ADD COLUMN role_changed_at TIMESTAMP WITH TIME ZONE;

CREATE TABLE role_change (
    id          UUID                     PRIMARY KEY,
    account_id  UUID                     REFERENCES user_account (id) ON DELETE SET NULL,
    author_id   UUID                     REFERENCES user_account (id) ON DELETE SET NULL,
    old_role    VARCHAR(20)              NOT NULL,
    new_role    VARCHAR(20)              NOT NULL,
    changed_at  TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX role_change_changed_at_idx ON role_change (changed_at DESC);
