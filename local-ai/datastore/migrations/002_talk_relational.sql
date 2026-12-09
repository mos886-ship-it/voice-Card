-- Isolated migration rehearsal. The application still uses the original JSONB tables.
LOCK TABLE talk_contacts, talk_groups IN SHARE MODE;

CREATE TABLE talk_contact_profiles (
    id text PRIMARY KEY,
    profile jsonb NOT NULL
);
CREATE TABLE talk_contact_relationships (
    contact_id text NOT NULL REFERENCES talk_contact_profiles(id),
    kind text NOT NULL CHECK (kind IN ('peers', 'req_in', 'req_out')),
    position integer NOT NULL,
    peer_id text NOT NULL,
    PRIMARY KEY (contact_id, kind, position)
);
CREATE TABLE talk_group_headers (
    id text PRIMARY KEY,
    metadata jsonb NOT NULL
);
CREATE TABLE talk_group_members (
    group_id text NOT NULL REFERENCES talk_group_headers(id),
    kind text NOT NULL CHECK (kind IN ('members', 'invited')),
    position integer NOT NULL,
    contact_id text NOT NULL,
    PRIMARY KEY (group_id, kind, position)
);
CREATE TABLE talk_group_messages (
    group_id text NOT NULL REFERENCES talk_group_headers(id),
    seq bigint NOT NULL,
    position integer NOT NULL,
    body jsonb NOT NULL,
    PRIMARY KEY (group_id, seq),
    UNIQUE (group_id, position)
);
CREATE TABLE talk_group_reads (
    group_id text NOT NULL REFERENCES talk_group_headers(id),
    contact_id text NOT NULL,
    seq bigint NOT NULL,
    PRIMARY KEY (group_id, contact_id)
);
CREATE TABLE talk_group_reactions (
    group_id text NOT NULL,
    seq bigint NOT NULL,
    contact_id text NOT NULL,
    emoji text NOT NULL,
    PRIMARY KEY (group_id, seq, contact_id),
    FOREIGN KEY (group_id, seq) REFERENCES talk_group_messages(group_id, seq)
);

-- Keep empty containers in the headers when the original field was present.
-- This preserves the distinction between missing optional fields and empty values.
INSERT INTO talk_contact_profiles
SELECT id, data - ARRAY['peers', 'req_in', 'req_out'] || COALESCE(
    (SELECT jsonb_object_agg(key, '[]'::jsonb)
     FROM jsonb_each(data) WHERE key IN ('peers', 'req_in', 'req_out')), '{}'::jsonb)
FROM talk_contacts;

INSERT INTO talk_contact_relationships
SELECT id, kind, position, peer_id
FROM talk_contacts CROSS JOIN (VALUES ('peers'), ('req_in'), ('req_out')) AS kinds(kind)
CROSS JOIN LATERAL jsonb_array_elements_text(data->kind) WITH ORDINALITY AS items(peer_id, position);

INSERT INTO talk_group_headers
SELECT id, data - ARRAY['members', 'invited', 'msgs', 'reads', 'reacts'] || COALESCE(
    (SELECT jsonb_object_agg(key, CASE WHEN key IN ('reads', 'reacts')
        THEN '{}'::jsonb ELSE '[]'::jsonb END)
     FROM jsonb_each(data) WHERE key IN ('members', 'invited', 'msgs', 'reads', 'reacts')), '{}'::jsonb)
FROM talk_groups;

INSERT INTO talk_group_members
SELECT id, kind, position, contact_id
FROM talk_groups CROSS JOIN (VALUES ('members'), ('invited')) AS kinds(kind)
CROSS JOIN LATERAL jsonb_array_elements_text(data->kind) WITH ORDINALITY AS items(contact_id, position);

INSERT INTO talk_group_messages
SELECT id, (message->>'seq')::bigint, position, message
FROM talk_groups CROSS JOIN LATERAL jsonb_array_elements(data->'msgs') WITH ORDINALITY AS items(message, position);

INSERT INTO talk_group_reads
SELECT id, contact_id, seq::bigint
FROM talk_groups CROSS JOIN LATERAL jsonb_each_text(data->'reads') AS reads(contact_id, seq);

INSERT INTO talk_group_reactions
SELECT id, seq::bigint, contact_id, emoji
FROM talk_groups CROSS JOIN LATERAL jsonb_each(data->'reacts') AS reactions(seq, entries)
CROSS JOIN LATERAL jsonb_each_text(entries) AS items(contact_id, emoji);

CREATE TABLE talk_schema_migrations (
    version integer PRIMARY KEY,
    applied_at timestamptz NOT NULL DEFAULT now()
);
INSERT INTO talk_schema_migrations (version) VALUES (2);
