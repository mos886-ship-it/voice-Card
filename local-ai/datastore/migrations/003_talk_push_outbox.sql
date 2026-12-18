CREATE TABLE talk_push_outbox (
    sequence bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    id uuid NOT NULL UNIQUE,
    group_id text NOT NULL,
    message_seq bigint NOT NULL,
    contact_id text NOT NULL,
    target_key text NOT NULL,
    payload jsonb NOT NULL,
    expires_at timestamptz NOT NULL,
    published_at timestamptz,
    completed_at timestamptz,
    UNIQUE (group_id, message_seq, contact_id, target_key)
);

CREATE INDEX talk_push_outbox_pending ON talk_push_outbox (sequence) WHERE published_at IS NULL;
CREATE INDEX talk_push_outbox_unfinished ON talk_push_outbox (sequence) WHERE completed_at IS NULL;
INSERT INTO talk_schema_migrations (version) VALUES (3);
