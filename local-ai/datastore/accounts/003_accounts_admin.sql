-- Admin-configurable issuance limits for the S1 local admin channel (M4, 小福/S1).
-- Master spec 交接/DYLAN_ACCOUNT_REGISTRATION.md「主機管理端／設定與紀錄」：
-- 邀請有效期和裝置上限由主機管理者調整。Additive only; defaults = existing constants
-- (7 天邀請、10 台裝置)，001_accounts.sql／002_accounts_age.sql 與 sandbox 測試不變。
ALTER TABLE dylan_accounts.settings
    ADD COLUMN invite_ttl_sec integer NOT NULL DEFAULT 604800
        CHECK (invite_ttl_sec BETWEEN 60 AND 2592000),
    ADD COLUMN device_limit integer NOT NULL DEFAULT 10
        CHECK (device_limit BETWEEN 1 AND 100);

-- 管理操作紀錄：誰（actor，本機使用者）、對誰（target）、結果（result，不含憑證／聊天內容）。
ALTER TABLE dylan_accounts.audit
    ADD COLUMN actor text,
    ADD COLUMN target text,
    ADD COLUMN result jsonb;
