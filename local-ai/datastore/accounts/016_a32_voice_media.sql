-- A32：登山語音廣播沿用 A19 群組媒體；dm_media kind 增加 voice（音檔 ≤10MB，不上縮圖）
ALTER TABLE dylan_accounts.dm_media DROP CONSTRAINT IF EXISTS dm_media_kind_check;
ALTER TABLE dylan_accounts.dm_media ADD CONSTRAINT dm_media_kind_check
    CHECK (kind IN ('photo', 'video', 'voice'));
