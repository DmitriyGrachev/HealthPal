CREATE TABLE knowledge_personal_entries (
    id UUID PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    entry_key VARCHAR(64) NOT NULL CHECK (entry_key IN ('schedule.work','schedule.training','preference.food',
        'constraint.activity','state.routine','context.other','event.personal')),
    kind VARCHAR(32) NOT NULL CHECK (kind IN ('PREFERENCE','TEMPORARY_STATE','EVENT')),
    aggregate_version BIGINT NOT NULL CHECK (aggregate_version >= 1),
    created_at TIMESTAMPTZ NOT NULL, updated_at TIMESTAMPTZ NOT NULL,
    UNIQUE (user_id, id)
);
CREATE UNIQUE INDEX uq_personal_single_key ON knowledge_personal_entries(user_id, entry_key)
    WHERE entry_key IN ('schedule.work','schedule.training');
CREATE INDEX idx_personal_owner ON knowledge_personal_entries(user_id, updated_at DESC, id);

ALTER TABLE knowledge_claims
    ADD COLUMN personal_entry_id UUID,
    ADD COLUMN personal_segment_id UUID,
    ADD COLUMN personal_from_date DATE,
    ADD COLUMN personal_until_date DATE,
    ADD COLUMN personal_time_zone VARCHAR(64),
    ADD COLUMN personal_until_time_zone VARCHAR(64),
    ADD COLUMN personal_origin VARCHAR(20),
    ADD COLUMN personal_note_id BIGINT,
    ADD CONSTRAINT fk_claim_personal_entry FOREIGN KEY (user_id, personal_entry_id)
        REFERENCES knowledge_personal_entries(user_id, id) ON DELETE CASCADE,
    ADD CONSTRAINT chk_personal_claim_metadata CHECK (
        (personal_entry_id IS NULL AND personal_segment_id IS NULL AND source_type <> 'USER_CONTEXT')
        OR (personal_entry_id IS NOT NULL AND personal_segment_id IS NOT NULL AND source_type = 'USER_CONTEXT'
            AND personal_from_date IS NOT NULL AND personal_time_zone IS NOT NULL AND personal_until_time_zone IS NOT NULL
            AND personal_origin IS NOT NULL AND valid_from IS NOT NULL
            AND ((personal_origin='MANUAL' AND personal_note_id IS NULL)
                OR (personal_origin='LEGACY_NOTE' AND personal_note_id IS NOT NULL))
            AND (valid_until IS NULL OR valid_from < valid_until)
            AND (personal_until_date IS NULL) = (valid_until IS NULL)));
CREATE UNIQUE INDEX uq_personal_segment_head ON knowledge_claims(user_id, personal_segment_id)
    WHERE personal_segment_id IS NOT NULL AND temporal_status = 'ACTIVE';
CREATE UNIQUE INDEX uq_personal_segment_revision ON knowledge_claims(user_id, personal_segment_id, source_version)
    WHERE personal_segment_id IS NOT NULL;
CREATE INDEX idx_personal_claim_entry ON knowledge_claims(user_id, personal_entry_id, id);
CREATE INDEX idx_personal_claim_period ON knowledge_claims(user_id, valid_from, valid_until)
    WHERE personal_entry_id IS NOT NULL AND temporal_status = 'ACTIVE';

CREATE TABLE knowledge_personal_entry_operations (
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    command_id UUID NOT NULL,
    entry_id UUID NOT NULL,
    request_fingerprint CHAR(64) NOT NULL,
    action VARCHAR(16) NOT NULL,
    before_version BIGINT NOT NULL,
    after_version BIGINT NOT NULL,
    before_claims JSONB NOT NULL,
    after_claims JSONB NOT NULL,
    committed_at TIMESTAMPTZ NOT NULL,
    affected_from TIMESTAMPTZ,
    affected_until TIMESTAMPTZ,
    compensates UUID,
    PRIMARY KEY(user_id, command_id),
    FOREIGN KEY(user_id, entry_id) REFERENCES knowledge_personal_entries(user_id, id) ON DELETE CASCADE,
    CHECK(after_version = before_version + 1),
    CHECK(action IN ('CREATE','CHANGE','CORRECT','RETIRE','UNDO')),
    CHECK(jsonb_typeof(before_claims) = 'array' AND jsonb_typeof(after_claims) = 'array')
);
CREATE INDEX idx_personal_operation_entry ON knowledge_personal_entry_operations(user_id, entry_id, after_version DESC);
CREATE TABLE knowledge_personal_deletions (
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    command_id UUID NOT NULL,
    entry_id UUID NOT NULL,
    deleted_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY(user_id, command_id)
);
CREATE INDEX idx_personal_deleted_entry ON knowledge_personal_deletions(user_id, entry_id);
