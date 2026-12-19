"""Read account migration readiness using the existing S1 service environment."""

import os

import psycopg


def main():
    dsn = os.environ.get("DYLAN_TALK_PG")
    if not dsn or os.environ.get("DYLAN_TALK_PG_RELATIONAL") != "1":
        raise SystemExit("Expected the existing relational PostgreSQL service environment.")
    try:
        with psycopg.connect(dsn, connect_timeout=3) as conn:
            conn.execute("SET TRANSACTION READ ONLY")
            schema, migrations, profiles, outbox, accounts, can_create = conn.execute("""
                SELECT current_schema(),
                       to_regclass('talk_schema_migrations') IS NOT NULL,
                       to_regclass('talk_contact_profiles') IS NOT NULL,
                       to_regclass('talk_push_outbox') IS NOT NULL,
                       to_regnamespace('dylan_accounts') IS NOT NULL,
                       has_database_privilege(current_database(), 'CREATE')
            """).fetchone()
            version = None
            if migrations:
                version = conn.execute("SELECT max(version) FROM talk_schema_migrations").fetchone()[0]
            if version != 3 or not profiles or not outbox:
                raise SystemExit("S1 account migrations require the relational chat schema (search_path) at version 3.")
            print(f"Verified: chat schema {schema} at 003, contact profiles and push outbox.")
            if not accounts:
                print("Account migrations pending. Application role can create schema:", "yes" if can_create else "no")
                return
            settings, people = conn.execute("""
                SELECT to_regclass('dylan_accounts.settings') IS NOT NULL,
                       to_regclass('dylan_accounts.people') IS NOT NULL
            """).fetchone()
            if not settings or not people:
                raise SystemExit("Account schema is incomplete. Review before applying any migration.")
            age_columns = {tuple(row) for row in conn.execute("""
                SELECT table_name, column_name
                FROM information_schema.columns
                WHERE table_schema = 'dylan_accounts' AND
                      column_name IN ('min_age', 'age_band', 'age_confirmed_at')
            """)}
            issuing = conn.execute("SELECT issuing FROM dylan_accounts.settings WHERE version = 1").fetchone()
            if issuing is None:
                raise SystemExit("Account settings row is missing.")
            print("Account issuing:", "enabled" if issuing[0] else "paused")
            required = {("settings", "min_age"), ("people", "age_band"), ("people", "age_confirmed_at")}
            if age_columns and not required <= age_columns:
                raise SystemExit("Account age migration is partially present or not readable by this role.")
            print("Account age migration:", "present" if required <= age_columns else "pending")
            admin_columns = {tuple(row) for row in conn.execute("""
                SELECT table_name, column_name
                FROM information_schema.columns
                WHERE table_schema = 'dylan_accounts' AND
                      column_name IN ('invite_ttl_sec', 'device_limit', 'actor', 'target', 'result')
            """)}
            required_admin = {("settings", "invite_ttl_sec"), ("settings", "device_limit"), ("audit", "actor")}
            if admin_columns and not required_admin <= admin_columns:
                raise SystemExit("Account admin migration is partially present or not readable by this role.")
            print("Account admin migration:", "present" if required_admin <= admin_columns else "pending")
            campaign_columns = {tuple(row) for row in conn.execute("""
                SELECT table_name, column_name
                FROM information_schema.columns
                WHERE table_schema = 'dylan_accounts' AND
                      table_name IN ('campaigns', 'people') AND
                      column_name IN ('campaign_id', 'created_at')
            """)}
            required_campaign = {("people", "campaign_id"), ("campaigns", "created_at")}
            if campaign_columns and not required_campaign <= campaign_columns:
                raise SystemExit("Account campaign migration is partially present or not readable by this role.")
            print("Account campaign migration:", "present" if required_campaign <= campaign_columns else "pending")
            ops_columns = {tuple(row) for row in conn.execute("""
                SELECT table_name, column_name
                FROM information_schema.columns
                WHERE table_schema = 'dylan_accounts' AND
                      table_name IN ('settings', 'devices', 'people') AND
                      column_name IN ('audit_retention_days', 'platform', 'name', 'last_used_at',
                                      'legacy_revoked_at')
            """)}
            required_ops = {("settings", "audit_retention_days"), ("devices", "platform"),
                            ("devices", "name"), ("devices", "last_used_at"),
                            ("people", "legacy_revoked_at")}
            if ops_columns and not required_ops <= ops_columns:
                raise SystemExit("Account device/audit migration is partially present or not readable by this role.")
            print("Account device/audit migration:", "present" if required_ops <= ops_columns else "pending")
            incoming_cols = {tuple(row) for row in conn.execute("""
                SELECT table_name, column_name
                FROM information_schema.columns
                WHERE table_schema = 'dylan_accounts' AND table_name = 'incoming_invites' AND
                      column_name IN ('from_person_id', 'to_person_id', 'status', 'created_at')
            """)}
            required_incoming = {("incoming_invites", c) for c in
                                 ("from_person_id", "to_person_id", "status", "created_at")}
            if incoming_cols and not required_incoming <= incoming_cols:
                raise SystemExit("Account incoming invite migration is partially present or not readable by this role.")
            print("Account incoming invite migration:", "present" if required_incoming <= incoming_cols else "pending")
            sticker_cols = {tuple(row) for row in conn.execute("""
                SELECT table_name, column_name
                FROM information_schema.columns
                WHERE table_schema = 'dylan_accounts' AND
                      ((table_name = 'sticker_packs' AND column_name IN ('owner_person_id','shared','deleted_at')) OR
                       (table_name = 'sticker_files' AND column_name IN ('pack_id','sticker_id','png')))
            """)}
            required_sticker = {("sticker_packs", c) for c in ("owner_person_id", "shared", "deleted_at")} | \
                               {("sticker_files", c) for c in ("pack_id", "sticker_id", "png")}
            if sticker_cols and not required_sticker <= sticker_cols:
                raise SystemExit("Account sticker migration is partially present or not readable by this role.")
            print("Account sticker migration:", "present" if required_sticker <= sticker_cols else "pending")
            dm_cols = {row[0] for row in conn.execute("""
                SELECT column_name FROM information_schema.columns
                WHERE table_schema = 'dylan_accounts' AND table_name = 'dm_media'
            """)}
            if not dm_cols:
                print("Account dm media migration: pending")
            elif {"owner_person_id", "kind", "mime", "bytes", "thumb_bytes"} <= dm_cols and \
                    "data" not in dm_cols and "thumb" not in dm_cols:
                print("Account dm media migration: present")
                print("Account dm group media migration:",
                      "present" if "group_gid" in dm_cols else "pending")
            elif {"owner_person_id", "kind", "mime", "bytes", "data", "thumb"} <= dm_cols:
                print("Account dm media migration: pending (legacy bytea → 010)")
            else:
                raise SystemExit("Account dm media migration is partially present or not readable by this role.")
            a25_cols = {(row[0], row[1]) for row in conn.execute("""
                SELECT table_name, column_name FROM information_schema.columns
                WHERE table_schema = 'dylan_accounts' AND
                      ((table_name = 'friend_tokens' AND column_name IN ('kind','digest','expires_at','revoked_at')) OR
                       (table_name = 'friend_token_settings' AND column_name = 'qr_paused') OR
                       (table_name = 'prefs' AND column_name IN ('favorites','updated_at')) OR
                       (table_name = 'contact_hashes' AND column_name IN ('hash','person_id')))
            """)}
            required_a25 = {("friend_tokens", x) for x in ("kind", "digest", "expires_at", "revoked_at")} | \
                           {("friend_token_settings", "qr_paused"),
                            ("prefs", "favorites"), ("prefs", "updated_at"),
                            ("contact_hashes", "hash"), ("contact_hashes", "person_id")}
            if a25_cols and not required_a25 <= a25_cols:
                raise SystemExit("Account A25 migration is partially present or not readable by this role.")
            print("Account A25 migration:", "present" if required_a25 <= a25_cols else "pending")
            push_cols = {(row[0], row[1]) for row in conn.execute("""
                SELECT table_name, column_name FROM information_schema.columns
                WHERE table_schema = 'dylan_accounts' AND table_name = 'push_tokens'
            """)}
            required_push = {("push_tokens", x) for x in ("platform", "token", "env", "call_enabled", "video")}
            if push_cols and not required_push <= push_cols:
                raise SystemExit("Account A26 push migration is partially present or not readable by this role.")
            print("Account A26 push migration:", "present" if required_push <= push_cols else "pending")
            sound_cols = {(row[0], row[1]) for row in conn.execute("""
                SELECT table_name, column_name FROM information_schema.columns
                WHERE table_schema = 'dylan_accounts' AND table_name = 'sound_prefs'
            """)}
            required_sound = {("sound_prefs", x) for x in ("sounds", "updated_at")}
            if sound_cols and not required_sound <= sound_cols:
                raise SystemExit("Account A27 sound migration is partially present or not readable by this role.")
            print("Account A27 sound migration:", "present" if required_sound <= sound_cols else "pending")
            a30_cols = {(row[0], row[1]) for row in conn.execute("""
                SELECT table_name, column_name FROM information_schema.columns
                WHERE table_schema = 'dylan_accounts'
                  AND ((table_name = 'blocks' AND column_name IN ('blocker_id','blocked_id','created_at'))
                    OR (table_name = 'call_log' AND column_name IN ('call_id','member_contact','dir','kind','at','returned','reminded','participants','translated')))
            """)}
            required_a30 = {("blocks", x) for x in ("blocker_id", "blocked_id", "created_at")} | \
                           {("call_log", x) for x in ("call_id", "member_contact", "dir", "kind", "at",
                                                       "returned", "reminded", "participants", "translated")}
            if a30_cols and not required_a30 <= a30_cols:
                raise SystemExit("Account A30/A31 migration is partially present or not readable by this role.")
            print("Account A30/A31 migration:", "present" if required_a30 <= a30_cols else "pending")
            has_versions = conn.execute(
                "SELECT to_regclass('dylan_accounts.schema_migrations') IS NOT NULL").fetchone()[0]
            if has_versions:
                latest = conn.execute(
                    "SELECT max(version) FROM dylan_accounts.schema_migrations").fetchone()[0]
                print("Account migration record:", latest if latest is not None else "empty")
    except psycopg.Error:
        raise SystemExit("Could not read account migration readiness using the S1 service role.") from None


if __name__ == "__main__":
    main()
