-- Neraca schema, version 1.
-- The database enforces the ledger's invariants on its own, so a bug in the application
-- cannot silently break them: no negative balances, no duplicate idempotency keys,
-- no editing or deleting history.

CREATE TABLE accounts (
    id         TEXT          PRIMARY KEY CHECK (id <> ''),
    currency   CHAR(3)       NOT NULL CHECK (currency ~ '^[A-Z]{3}$'),
    balance    NUMERIC(19,2) NOT NULL CHECK (balance >= 0),
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now()
);

CREATE TABLE transfers (
    id              UUID          PRIMARY KEY,
    idempotency_key VARCHAR(255)  NOT NULL CHECK (btrim(idempotency_key) <> ''),
    from_account_id TEXT          NOT NULL REFERENCES accounts (id),
    to_account_id   TEXT          NOT NULL REFERENCES accounts (id),
    amount          NUMERIC(19,2) NOT NULL CHECK (amount > 0),
    currency        CHAR(3)       NOT NULL CHECK (currency ~ '^[A-Z]{3}$'),
    created_at      TIMESTAMPTZ   NOT NULL,
    -- The idempotency guard: a replayed key can never create a second transfer,
    -- even when two requests race on different application instances.
    CONSTRAINT transfers_idempotency_key_uq UNIQUE (idempotency_key),
    CONSTRAINT transfers_distinct_accounts CHECK (from_account_id <> to_account_id)
);

CREATE TABLE ledger_entries (
    -- seq gives a stable per-account order (several entries can share a timestamp).
    seq           BIGINT        GENERATED ALWAYS AS IDENTITY UNIQUE,
    id            UUID          PRIMARY KEY,
    transfer_id   UUID          NOT NULL REFERENCES transfers (id),
    account_id    TEXT          NOT NULL REFERENCES accounts (id),
    type          TEXT          NOT NULL CHECK (type IN ('DEBIT', 'CREDIT')),
    amount        NUMERIC(19,2) NOT NULL CHECK (amount > 0),
    balance_after NUMERIC(19,2) NOT NULL CHECK (balance_after >= 0),
    currency      CHAR(3)       NOT NULL CHECK (currency ~ '^[A-Z]{3}$'),
    created_at    TIMESTAMPTZ   NOT NULL,
    -- Double entry: exactly one DEBIT and one CREDIT per transfer.
    CONSTRAINT ledger_entries_one_per_side UNIQUE (transfer_id, type)
);

CREATE INDEX ledger_entries_account_seq_idx ON ledger_entries (account_id, seq);

-- Append-only: history can be added to, never rewritten.
CREATE FUNCTION forbid_mutation() RETURNS trigger
    LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION '% on % is not allowed: table is append-only', TG_OP, TG_TABLE_NAME
        USING ERRCODE = 'integrity_constraint_violation';
END;
$$;

CREATE TRIGGER ledger_entries_append_only
    BEFORE UPDATE OR DELETE ON ledger_entries
    FOR EACH ROW EXECUTE FUNCTION forbid_mutation();

CREATE TRIGGER transfers_append_only
    BEFORE UPDATE OR DELETE ON transfers
    FOR EACH ROW EXECUTE FUNCTION forbid_mutation();
