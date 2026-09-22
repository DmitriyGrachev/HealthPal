CREATE TABLE journal_template (
    id UUID PRIMARY KEY, user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    version BIGINT NOT NULL CHECK(version>0), payload JSONB NOT NULL CHECK(jsonb_typeof(payload)='object'),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX journal_template_owner ON journal_template(user_id,updated_at);
CREATE TABLE journal_favorite_food (
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE, food_id UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(), PRIMARY KEY(user_id,food_id)
);
CREATE TABLE journal_shortcut_command (
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE, command_id UUID NOT NULL,
    fingerprint CHAR(64) NOT NULL, receipt JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(), PRIMARY KEY(user_id,command_id)
);
