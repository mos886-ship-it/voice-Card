-- A25（小福/S1）：可撤銷好友 QR／連結 token、QR 暫停設定、我的常用活動（prefs）、聯絡人電話雜湊（只存雜湊）。
CREATE TABLE dylan_accounts.friend_tokens (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    person_id uuid NOT NULL REFERENCES dylan_accounts.people(id),
    kind text NOT NULL CHECK (kind IN ('qr', 'link')),
    digest bytea NOT NULL UNIQUE CHECK (octet_length(digest) = 32),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    expires_at timestamptz NOT NULL CHECK (expires_at > created_at),
    revoked_at timestamptz
);
CREATE INDEX friend_tokens_by_person ON dylan_accounts.friend_tokens(person_id, kind);
CREATE TABLE dylan_accounts.friend_token_settings (
    person_id uuid PRIMARY KEY REFERENCES dylan_accounts.people(id),
    qr_paused boolean NOT NULL DEFAULT false,
    updated_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE TABLE dylan_accounts.prefs (
    person_id uuid PRIMARY KEY REFERENCES dylan_accounts.people(id),
    favorites jsonb NOT NULL DEFAULT '[]'::jsonb CHECK (jsonb_typeof(favorites) = 'array'),
    updated_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE TABLE dylan_accounts.contact_hashes (
    hash bytea PRIMARY KEY CHECK (octet_length(hash) = 32),
    person_id uuid NOT NULL REFERENCES dylan_accounts.people(id)
);
CREATE INDEX contact_hashes_by_person ON dylan_accounts.contact_hashes(person_id);
