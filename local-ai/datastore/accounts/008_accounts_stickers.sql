-- 帳號制貼圖包（A12，小福/S1）：同帳號多裝置同步、預設私有；可發布給好友讀取。
-- 單張 PNG 512×512 ≤2MB（應用層驗證），整包 ≤40MB；pack 軟刪除（聊天舊訊息仍可顯示「已刪除」）。
CREATE TABLE dylan_accounts.sticker_packs (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    owner_person_id uuid NOT NULL REFERENCES dylan_accounts.people(id),
    title text NOT NULL CHECK (btrim(title) <> '' AND char_length(title) <= 40),
    shared boolean NOT NULL DEFAULT false,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now(),
    deleted_at timestamptz
);
CREATE INDEX sticker_packs_by_owner ON dylan_accounts.sticker_packs(owner_person_id)
    WHERE deleted_at IS NULL;
CREATE TABLE dylan_accounts.sticker_files (
    pack_id uuid NOT NULL REFERENCES dylan_accounts.sticker_packs(id) ON DELETE CASCADE,
    sticker_id text NOT NULL CHECK (sticker_id ~ '^[A-Za-z0-9_-]{1,40}$'),
    position integer NOT NULL,
    label text NOT NULL DEFAULT '' CHECK (char_length(label) <= 40),
    png bytea NOT NULL CHECK (octet_length(png) BETWEEN 1 AND 2097152),
    PRIMARY KEY (pack_id, sticker_id)
);
CREATE INDEX sticker_files_by_pack ON dylan_accounts.sticker_files(pack_id, position);
