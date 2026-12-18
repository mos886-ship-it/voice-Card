-- 招募（campaigns）歸因欄位（M4，小福/S1）。
-- 母規格「主機管理端」：招募連結可重複分享、只帶招募所需資料；管理端看去識別加入統計。
-- 註冊時可選擇帶 campaign（招募 UUID）；只存人員→招募的關聯，不存來源 IP／裝置指紋。
ALTER TABLE dylan_accounts.campaigns
    ADD COLUMN created_at timestamptz NOT NULL DEFAULT now();

ALTER TABLE dylan_accounts.people
    ADD COLUMN campaign_id uuid REFERENCES dylan_accounts.campaigns(id) ON DELETE SET NULL;

CREATE INDEX people_by_campaign ON dylan_accounts.people(campaign_id);
