-- A14 改版（依 Dylan 指示用 /mnt/hdd）：媒體原檔／縮圖改放檔案系統，DB dm_media 只留中繼資料。
-- 009 已部署的是 bytea 版（data／thumb）。若已有資料列，必須先把 bytes 搬到 /mnt/hdd 再升級 → 這裡拒絕自動轉換。
DO $$
DECLARE n bigint;
BEGIN
    SELECT count(*) INTO n FROM dylan_accounts.dm_media;
    IF n > 0 THEN
        RAISE EXCEPTION 'dm_media has % rows; migrate bytes to /mnt/hdd before applying 010', n;
    END IF;
END $$;

ALTER TABLE dylan_accounts.dm_media DROP COLUMN data, DROP COLUMN thumb;
ALTER TABLE dylan_accounts.dm_media ADD COLUMN thumb_bytes integer
    CHECK (thumb_bytes IS NULL OR (thumb_bytes > 0 AND thumb_bytes <= 524288));
