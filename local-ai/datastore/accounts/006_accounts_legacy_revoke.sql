-- 舊聊天憑證撤銷（M4，小福/S1）：管理端「撤銷全部裝置」同時永久停用這個身分的舊
-- X-Contact-Token（規格：撤銷裝置後不可再用已取得的聊天憑證；舊 App 需重新用 Passkey 登入）。
-- 單台裝置撤銷無法分辨舊 token 是哪台（舊 token 是整個 contact 一把），所以只有「全部裝置」才設此旗標。
ALTER TABLE dylan_accounts.people
    ADD COLUMN legacy_revoked_at timestamptz;
