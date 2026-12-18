-- 帳號一對一 DM 照片／影片（A14，小福/S1）：上傳原檔＋可選縮圖；每位帳號總用量上限由應用層控（500MB）。
CREATE TABLE dylan_accounts.dm_media (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    owner_person_id uuid NOT NULL REFERENCES dylan_accounts.people(id),
    kind text NOT NULL CHECK (kind IN ('photo', 'video')),
    mime text NOT NULL CHECK (char_length(mime) <= 64),
    name text NOT NULL DEFAULT '' CHECK (char_length(name) <= 120),
    bytes integer NOT NULL CHECK (bytes > 0),
    width integer CHECK (width IS NULL OR width > 0),
    height integer CHECK (height IS NULL OR height > 0),
    dur numeric CHECK (dur IS NULL OR dur >= 0),
    data bytea NOT NULL CHECK (octet_length(data) > 0),
    thumb bytea CHECK (thumb IS NULL OR octet_length(thumb) <= 524288),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX dm_media_by_owner ON dylan_accounts.dm_media(owner_person_id, created_at);
