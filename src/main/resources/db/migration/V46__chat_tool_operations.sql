ALTER TABLE ai_chat_turn DROP CONSTRAINT ai_chat_turn_status_check;
ALTER TABLE ai_chat_turn ADD CONSTRAINT ai_chat_turn_status_check CHECK(status IN ('QUEUED','RUNNING','WAITING_INPUT','COMPLETED','FAILED','CANCELLED'));
ALTER TABLE ai_chat_turn ADD COLUMN continuation_version INTEGER NOT NULL DEFAULT 0 CHECK(continuation_version BETWEEN 0 AND 3);
ALTER TABLE ai_chat_turn ADD COLUMN command_text TEXT;
ALTER TABLE ai_chat_turn ADD COLUMN pending_prompt VARCHAR(1000);
DROP INDEX uq_chat_active_turn;
CREATE UNIQUE INDEX uq_chat_active_turn ON ai_chat_turn(user_id,conversation_id) WHERE status IN ('QUEUED','RUNNING','WAITING_INPUT');

CREATE TABLE ai_chat_tool_operation (
    id UUID PRIMARY KEY, user_id BIGINT NOT NULL, conversation_id UUID NOT NULL, turn_id UUID NOT NULL,
    continuation_version INTEGER NOT NULL CHECK(continuation_version BETWEEN 0 AND 3), ordinal INTEGER NOT NULL CHECK(ordinal>=0),
    tool_name VARCHAR(64) NOT NULL, status VARCHAR(20) NOT NULL CHECK(status IN ('PROPOSED','WAITING_INPUT','APPROVED','APPLIED','FAILED','CANCELLED','UNDONE','REDACTED')),
    normalized_args JSONB, outcome JSONB, target_entry_id UUID, target_goal_id BIGINT, undo_of UUID,
    error_code VARCHAR(64), created_at TIMESTAMPTZ NOT NULL, committed_at TIMESTAMPTZ,
    FOREIGN KEY(user_id,conversation_id,turn_id) REFERENCES ai_chat_turn(user_id,conversation_id,id) ON DELETE CASCADE,
    UNIQUE(user_id,id), UNIQUE(user_id,turn_id,continuation_version,ordinal),
    CHECK(error_code IS NULL OR error_code ~ '^[A-Z][A-Z0-9_]{0,63}$')
);
CREATE INDEX idx_chat_tool_target ON ai_chat_tool_operation(user_id,target_entry_id);
CREATE TABLE ai_chat_continuation (
    user_id BIGINT NOT NULL, turn_id UUID NOT NULL, client_request_id UUID NOT NULL, request_fingerprint VARCHAR(64) NOT NULL,
    before_revision INTEGER NOT NULL, after_revision INTEGER NOT NULL, kind VARCHAR(12) NOT NULL CHECK(kind IN ('CONFIRM','CLARIFY')),
    user_text TEXT, created_at TIMESTAMPTZ NOT NULL,
    FOREIGN KEY(user_id,turn_id) REFERENCES ai_chat_turn(user_id,id) ON DELETE CASCADE,
    PRIMARY KEY(user_id,turn_id,client_request_id), UNIQUE(user_id,turn_id,after_revision)
);
