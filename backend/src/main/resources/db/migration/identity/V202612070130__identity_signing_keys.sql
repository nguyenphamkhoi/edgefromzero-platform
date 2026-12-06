-- Signing keys of the access tokens (IDN-17, ADR 0005). The private key stays in a PEM file; only the public JWK is stored.

CREATE TABLE identity.signing_keys (
    kid              VARCHAR(64)  NOT NULL,
    status           VARCHAR(16)  NOT NULL,
    public_jwk       JSONB        NOT NULL,
    private_key_file VARCHAR(255) NOT NULL,
    activated_at     TIMESTAMPTZ  NOT NULL,
    retire_after     TIMESTAMPTZ,
    CONSTRAINT signing_keys_pk PRIMARY KEY (kid),
    CONSTRAINT signing_keys_status_chk CHECK (status IN ('ACTIVE', 'RETIRING', 'RETIRED'))
);

CREATE UNIQUE INDEX signing_keys_one_active_uq ON identity.signing_keys (status) WHERE status = 'ACTIVE';
