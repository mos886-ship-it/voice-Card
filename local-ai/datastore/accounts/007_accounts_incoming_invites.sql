-- 好友邀請待處理佇列（A8，小福/S1）：指定對象的好友邀請（不取代原本一次性代碼）。
-- 邀請者建立（POST /v1/accounts/invites/incoming {to}）；受邀請者列出（GET .../incoming）
-- 並逐列接受／婉拒；接受時同一交易寫雙向 peers。
CREATE TABLE dylan_accounts.incoming_invites (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    from_person_id uuid NOT NULL REFERENCES dylan_accounts.people(id),
    to_person_id uuid NOT NULL REFERENCES dylan_accounts.people(id),
    status text NOT NULL DEFAULT 'pending' CHECK (status IN ('pending', 'accepted', 'declined', 'cancelled')),
    created_at timestamptz NOT NULL DEFAULT clock_timestamp(),
    resolved_at timestamptz,
    CHECK (from_person_id <> to_person_id)
);
CREATE INDEX incoming_invites_by_target ON dylan_accounts.incoming_invites(to_person_id, status, created_at);
CREATE INDEX incoming_invites_by_from ON dylan_accounts.incoming_invites(from_person_id, status);
