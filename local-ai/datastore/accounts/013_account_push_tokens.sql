-- A26（小福/S1）：帳號模式來電推播 token（FCM／APNs；token 空＝取消；不存明文 log）。
CREATE TABLE dylan_accounts.push_tokens (
    person_id uuid NOT NULL REFERENCES dylan_accounts.people(id),
    platform text NOT NULL CHECK (platform IN ('fcm', 'apns')),
    token text NOT NULL CHECK (length(token) BETWEEN 1 AND 512),
    env text NOT NULL DEFAULT 'prod' CHECK (env IN ('sandbox', 'prod')),
    call_enabled boolean NOT NULL DEFAULT true,
    video boolean NOT NULL DEFAULT false,
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    updated_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    PRIMARY KEY (person_id, platform, token)
);
CREATE INDEX push_tokens_by_value ON dylan_accounts.push_tokens(platform, token);
