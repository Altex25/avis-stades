CREATE TABLE pseudo_reservation (
    pseudo_key  VARCHAR(30)              PRIMARY KEY,
    expires_at  TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX user_account_unverified_idx ON user_account (created_at) WHERE status = 'UNVERIFIED';
