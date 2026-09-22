CREATE TABLE nutrition_journal_import (
    id UUID PRIMARY KEY, user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    file_hash CHAR(64) NOT NULL, version BIGINT NOT NULL CHECK(version > 0), active BOOLEAN NOT NULL,
    identified BOOLEAN NOT NULL, row_count INTEGER NOT NULL CHECK(row_count >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(), UNIQUE(user_id,file_hash)
);
CREATE TABLE nutrition_journal_meal (
    id UUID PRIMARY KEY, user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    meal_date DATE NOT NULL, version BIGINT NOT NULL CHECK(version > 0), deleted BOOLEAN NOT NULL DEFAULT FALSE,
    origin VARCHAR(20) NOT NULL CHECK(origin IN ('HEALTHPAL','USER_FILE')),
    import_id UUID REFERENCES nutrition_journal_import(id), external_id VARCHAR(128),
    payload JSONB NOT NULL CHECK(jsonb_typeof(payload) = 'object'),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CHECK((origin='HEALTHPAL' AND import_id IS NULL AND external_id IS NULL) OR (origin='USER_FILE' AND import_id IS NOT NULL))
);
CREATE INDEX nutrition_journal_meal_owner_date ON nutrition_journal_meal(user_id,meal_date);
CREATE INDEX nutrition_journal_meal_import ON nutrition_journal_meal(user_id,import_id);
CREATE UNIQUE INDEX nutrition_journal_external_identity ON nutrition_journal_meal(user_id,external_id) WHERE external_id IS NOT NULL;
CREATE TABLE nutrition_journal_food (
    id UUID PRIMARY KEY, user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    version BIGINT NOT NULL CHECK(version > 0), deleted BOOLEAN NOT NULL DEFAULT FALSE,
    payload JSONB NOT NULL CHECK(jsonb_typeof(payload) = 'object'),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(), updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX nutrition_journal_food_owner ON nutrition_journal_food(user_id,updated_at);
CREATE TABLE nutrition_journal_day (
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE, day_date DATE NOT NULL,
    version BIGINT NOT NULL CHECK(version > 0), complete BOOLEAN NOT NULL DEFAULT FALSE,
    present BOOLEAN NOT NULL, content_hash CHAR(64) NOT NULL, lifecycle_epoch UUID NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(), PRIMARY KEY(user_id,day_date)
);
CREATE TABLE nutrition_journal_command (
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE, command_id UUID NOT NULL,
    fingerprint CHAR(64) NOT NULL, before_state JSONB, receipt JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(), PRIMARY KEY(user_id,command_id)
);
