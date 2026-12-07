CREATE TABLE user_account (
    id                  UUID                     PRIMARY KEY,
    pseudo              VARCHAR(30)              NOT NULL,
    email               VARCHAR(254)             NOT NULL,
    password_hash       VARCHAR(255)             NOT NULL,
    status              VARCHAR(20)              NOT NULL,
    terms_version       VARCHAR(40)              NOT NULL,
    terms_accepted_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at          TIMESTAMP WITH TIME ZONE NOT NULL,
    verified_at         TIMESTAMP WITH TIME ZONE
);

CREATE UNIQUE INDEX user_account_pseudo_key ON user_account (lower(pseudo));
CREATE UNIQUE INDEX user_account_email_key ON user_account (lower(email));

CREATE TABLE email_verification_token (
    token_hash  CHAR(64)                 PRIMARY KEY,
    account_id  UUID                     NOT NULL REFERENCES user_account (id) ON DELETE CASCADE,
    expires_at  TIMESTAMP WITH TIME ZONE NOT NULL,
    used_at     TIMESTAMP WITH TIME ZONE
);

CREATE INDEX email_verification_token_account_idx ON email_verification_token (account_id);
