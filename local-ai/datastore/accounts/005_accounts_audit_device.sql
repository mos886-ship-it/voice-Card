-- 管理端加值（M4，小福/S1）：操作紀錄保留期限、裝置資訊欄位。
-- 母規格「主機管理端／裝置」：檢視平台、裝置名稱、綁定時間、最後使用時間及狀態。
ALTER TABLE dylan_accounts.settings
    ADD COLUMN audit_retention_days integer NOT NULL DEFAULT 365
        CHECK (audit_retention_days BETWEEN 1 AND 3650);

ALTER TABLE dylan_accounts.devices
    ADD COLUMN platform text CHECK (platform IS NULL OR char_length(platform) <= 32),
    ADD COLUMN name text CHECK (name IS NULL OR char_length(name) <= 64),
    ADD COLUMN last_used_at timestamptz;
