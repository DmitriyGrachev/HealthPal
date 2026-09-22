CREATE TABLE nutrition_connector_state (
    user_id BIGINT PRIMARY KEY REFERENCES users(id) ON DELETE CASCADE,
    generation UUID NOT NULL
);
-- User choices and permitted IDs only. No external diary content, totals or content hashes.
CREATE TABLE nutrition_external_selection (
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    day_date DATE NOT NULL,
    version BIGINT NOT NULL CHECK (version > 0),
    connection_epoch UUID NOT NULL,
    selection JSONB NOT NULL CHECK (jsonb_typeof(selection) = 'object'),
    PRIMARY KEY (user_id, day_date)
);
