-- 帳號一對一 DM 照片／影片（A14，小福/S1）：中繼資料放 DB、原檔／縮圖放 /mnt/hdd/dylan-s1/media（DYLAN_MEDIA_DIR）。
-- 每位帳號總用量上限由應用層控（500MB）；檔案路徑＝<media_dir>/<owner_person_id>/<media_id>[.thumb]。
CREATE TABLE dylan_accounts.dm_media (
    id uuid PRIMARY KEY,
    owner_person_id uuid NOT NULL REFERENCES dylan_accounts.people(id),
    kind text NOT NULL CHECK (kind IN ('photo', 'video')),
    mime text NOT NULL CHECK (char_length(mime) <= 64),
    name text NOT NULL DEFAULT '' CHECK (char_length(name) <= 120),
    bytes integer NOT NULL CHECK (bytes > 0),
    width integer CHECK (width IS NULL OR width > 0),
    height integer CHECK (height IS NULL OR height > 0),
    dur numeric CHECK (dur IS NULL OR dur >= 0),
    thumb_bytes integer CHECK (thumb_bytes IS NULL OR (thumb_bytes > 0 AND thumb_bytes <= 524288)),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
CREATE INDEX dm_media_by_owner ON dylan_accounts.dm_media(owner_person_id, created_at);
