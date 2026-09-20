CREATE TABLE workout_journal_entry (
    id UUID PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    entry_date DATE NOT NULL,
    version BIGINT NOT NULL CHECK (version > 0),
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    payload JSONB NOT NULL CHECK (jsonb_typeof(payload) = 'object'),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_workout_journal_owner_date ON workout_journal_entry(user_id, entry_date);

CREATE TABLE workout_journal_selection (
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    entry_key VARCHAR(96) NOT NULL,
    version BIGINT NOT NULL CHECK (version > 0),
    counted BOOLEAN NOT NULL,
    duplicate_of VARCHAR(96),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, entry_key),
    CHECK (duplicate_of IS NULL OR (NOT counted AND duplicate_of <> entry_key))
);

CREATE TABLE workout_journal_operation (
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    command_id UUID NOT NULL,
    fingerprint CHAR(64) NOT NULL,
    target_key VARCHAR(96) NOT NULL,
    before_state JSONB,
    receipt JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (user_id, command_id)
);
