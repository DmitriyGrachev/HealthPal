CREATE UNIQUE INDEX uq_durable_jobs_owned_id ON durable_jobs(user_id,id);
CREATE TABLE ai_conversation (
    id UUID PRIMARY KEY, user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    lifecycle_epoch UUID NOT NULL, title VARCHAR(240) NOT NULL DEFAULT 'Новый разговор',
    archived_at TIMESTAMPTZ, created_at TIMESTAMPTZ NOT NULL, updated_at TIMESTAMPTZ NOT NULL,
    UNIQUE(user_id,id)
);
CREATE TABLE ai_chat_turn (
    id UUID PRIMARY KEY, user_id BIGINT NOT NULL, conversation_id UUID NOT NULL,
    ordinal BIGINT NOT NULL CHECK(ordinal>0), client_request_id UUID NOT NULL, request_fingerprint VARCHAR(64) NOT NULL,
    status VARCHAR(16) NOT NULL CHECK(status IN ('QUEUED','RUNNING','COMPLETED','FAILED','CANCELLED')),
    job_id BIGINT, execution_generation BIGINT NOT NULL DEFAULT 0 CHECK(execution_generation>=0),
    scope VARCHAR(8) NOT NULL CHECK(scope IN ('NOW','PERIOD')), from_date DATE, to_date DATE,
    time_zone VARCHAR(64) NOT NULL, context_manifest JSONB, history_turn_ids UUID[] NOT NULL DEFAULT '{}',
    history_omitted BOOLEAN NOT NULL DEFAULT FALSE,
    error_code VARCHAR(64), created_at TIMESTAMPTZ NOT NULL, started_at TIMESTAMPTZ, finished_at TIMESTAMPTZ, redacted_at TIMESTAMPTZ,
    FOREIGN KEY(user_id,conversation_id) REFERENCES ai_conversation(user_id,id) ON DELETE CASCADE,
    FOREIGN KEY(user_id,job_id) REFERENCES durable_jobs(user_id,id) DEFERRABLE INITIALLY DEFERRED,
    UNIQUE(user_id,id), UNIQUE(user_id,conversation_id,id),
    UNIQUE(user_id,conversation_id,client_request_id), UNIQUE(user_id,conversation_id,ordinal),
    CHECK((scope='NOW' AND from_date IS NULL AND to_date IS NULL) OR
          (scope='PERIOD' AND from_date IS NOT NULL AND to_date IS NOT NULL AND to_date>=from_date AND to_date-from_date<=365)),
    CHECK(error_code IS NULL OR error_code ~ '^[A-Z][A-Z0-9_]{0,63}$')
);
CREATE TABLE ai_chat_message (
    id UUID PRIMARY KEY, user_id BIGINT NOT NULL, conversation_id UUID NOT NULL, turn_id UUID NOT NULL,
    role VARCHAR(16) NOT NULL CHECK(role IN ('USER','ASSISTANT')), content TEXT, answer_json JSONB, created_at TIMESTAMPTZ NOT NULL,
    FOREIGN KEY(user_id,conversation_id,turn_id) REFERENCES ai_chat_turn(user_id,conversation_id,id) ON DELETE CASCADE,
    UNIQUE(user_id,turn_id,role)
);
CREATE UNIQUE INDEX uq_chat_active_turn ON ai_chat_turn(user_id,conversation_id) WHERE status IN ('QUEUED','RUNNING');
CREATE INDEX idx_chat_conversation_page ON ai_conversation(user_id,created_at DESC,id DESC);
CREATE INDEX idx_chat_turn_job ON ai_chat_turn(job_id);
CREATE INDEX idx_chat_turn_manifest ON ai_chat_turn USING gin(context_manifest);
