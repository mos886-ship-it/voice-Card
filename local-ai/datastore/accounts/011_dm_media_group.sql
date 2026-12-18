-- A19：群組媒體（照片／影片）沿用 dm_media（檔案仍放 /mnt/hdd/dylan-s1/media）；group_gid 有值＝群組媒體。
ALTER TABLE dylan_accounts.dm_media ADD COLUMN group_gid text
    CHECK (group_gid IS NULL OR char_length(group_gid) <= 64);
CREATE INDEX dm_media_by_group ON dylan_accounts.dm_media(group_gid) WHERE group_gid IS NOT NULL;
