ALTER TABLE user_account
    ADD COLUMN role VARCHAR(20) NOT NULL DEFAULT 'MEMBER'
        CONSTRAINT user_account_role_check CHECK (role IN ('MEMBER', 'MODERATOR', 'ADMIN'));

CREATE TABLE one_time_code (
    id          UUID                     PRIMARY KEY,
    account_id  UUID                     NOT NULL REFERENCES user_account (id) ON DELETE CASCADE,
    code_hmac   CHAR(64)                 NOT NULL,
    created_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    expires_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    used_at     TIMESTAMP WITH TIME ZONE,
    attempts    INTEGER                  NOT NULL DEFAULT 0
);

CREATE INDEX one_time_code_account_idx ON one_time_code (account_id, created_at);
