CREATE TABLE local_installation (
    id SMALLINT PRIMARY KEY CHECK (id = 1),
    installation_id UUID NOT NULL UNIQUE DEFAULT gen_random_uuid(),
    owner_user_id BIGINT REFERENCES users(id) ON DELETE SET NULL,
    initialized_at TIMESTAMPTZ,
    settings_version BIGINT NOT NULL DEFAULT 0 CHECK (settings_version >= 0),
    ai_processing_mode VARCHAR(16) NOT NULL DEFAULT 'DISABLED' CHECK (ai_processing_mode = 'DISABLED'),
    CHECK (initialized_at IS NOT NULL OR owner_user_id IS NULL)
);

INSERT INTO local_installation(id) VALUES (1);
