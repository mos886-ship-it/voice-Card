-- A30／A31：封鎖名單（blocks）＋通話紀錄（call_log）
-- 只新增表，不改既有資料；A30 通話紀錄每位成員一列（群組只讓本人看到自己的列）。
CREATE TABLE dylan_accounts.blocks (
    blocker_id uuid NOT NULL REFERENCES dylan_accounts.people(id) ON DELETE CASCADE,
    blocked_id uuid NOT NULL REFERENCES dylan_accounts.people(id) ON DELETE CASCADE,
    created_at timestamptz NOT NULL DEFAULT now(),
    PRIMARY KEY (blocker_id, blocked_id),
    CHECK (blocker_id <> blocked_id)
);
CREATE INDEX blocks_by_blocked ON dylan_accounts.blocks(blocked_id);

CREATE TABLE dylan_accounts.call_log (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    call_id text NOT NULL,
    member_contact text NOT NULL,
    peer_contact text,
    gid text,
    initiator text,
    name text NOT NULL DEFAULT '',
    kind text NOT NULL CHECK (kind IN ('voice', 'video')),
    ptt boolean NOT NULL DEFAULT false,
    dir text NOT NULL CHECK (dir IN ('missed', 'in', 'out', 'out_missed', 'declined')),
    at bigint NOT NULL CHECK (at > 0),
    dur_sec integer NOT NULL DEFAULT 0 CHECK (dur_sec >= 0),
    ring_sec integer NOT NULL DEFAULT 0 CHECK (ring_sec >= 0),
    participants integer NOT NULL DEFAULT 0 CHECK (participants >= 0),
    translated boolean NOT NULL DEFAULT false,
    returned boolean NOT NULL DEFAULT false,
    reminded boolean NOT NULL DEFAULT false,
    created_at timestamptz NOT NULL DEFAULT now(),
    UNIQUE (call_id, member_contact)
);
CREATE INDEX call_log_by_member ON dylan_accounts.call_log(member_contact, at DESC);
CREATE INDEX call_log_by_peer ON dylan_accounts.call_log(member_contact, peer_contact, returned);
