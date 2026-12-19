-- A27（小福/S1）：鈴聲與提醒音設定跨裝置同步（一帳號一列 jsonb；音檔不上傳，只同步 id／名字）。
CREATE TABLE dylan_accounts.sound_prefs (
    person_id uuid PRIMARY KEY REFERENCES dylan_accounts.people(id),
    sounds jsonb NOT NULL CHECK (jsonb_typeof(sounds) = 'object'),
    updated_at timestamptz NOT NULL DEFAULT clock_timestamp()
);
