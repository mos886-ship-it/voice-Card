-- Apply once in a transaction. S1 outbox requires max(talk_schema_migrations.version) = 3.
DO $$
BEGIN
    IF (SELECT max(version) FROM public.talk_schema_migrations) IS DISTINCT FROM 3
       OR to_regclass('public.talk_push_outbox') IS NULL THEN
        RAISE EXCEPTION 'Expected S1 talk schema 003';
    END IF;
END $$;

CREATE SCHEMA dylan_accounts;
CREATE TABLE dylan_accounts.settings (
    version integer PRIMARY KEY CHECK (version = 1),
    issuing boolean NOT NULL DEFAULT false
);
INSERT INTO dylan_accounts.settings(version) VALUES (1);

-- Only S1 writes this mapping, after verifying ownership. No name-based backfill.
CREATE TABLE dylan_accounts.people (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    contact_id text NOT NULL UNIQUE REFERENCES public.talk_contact_profiles(id),
    created_at timestamptz NOT NULL DEFAULT now(),
    disabled_at timestamptz
);
CREATE TABLE dylan_accounts.passkeys (
    credential_id bytea PRIMARY KEY CHECK (octet_length(credential_id) > 0),
    person_id uuid NOT NULL REFERENCES dylan_accounts.people,
    public_key bytea NOT NULL CHECK (octet_length(public_key) > 0),
    sign_count bigint NOT NULL DEFAULT 0 CHECK (sign_count >= 0),
    revoked_at timestamptz
);
CREATE TABLE dylan_accounts.devices (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    person_id uuid NOT NULL REFERENCES dylan_accounts.people,
    credential_digest bytea NOT NULL UNIQUE CHECK (octet_length(credential_digest) = 32),
    bound_at timestamptz NOT NULL DEFAULT now(),
    revoked_at timestamptz
);
CREATE INDEX devices_by_person ON dylan_accounts.devices(person_id);
CREATE VIEW dylan_accounts.active_devices AS
    SELECT d.id, d.person_id, p.contact_id, d.credential_digest
    FROM dylan_accounts.devices d JOIN dylan_accounts.people p ON p.id = d.person_id
    WHERE p.disabled_at IS NULL AND d.revoked_at IS NULL;

CREATE TABLE dylan_accounts.tickets (
    digest bytea PRIMARY KEY CHECK (octet_length(digest) = 32),
    purpose text NOT NULL CHECK (purpose IN ('device', 'recovery', 'friend')),
    person_id uuid NOT NULL REFERENCES dylan_accounts.people,
    issued_at timestamptz NOT NULL DEFAULT now(),
    expires_at timestamptz NOT NULL CHECK (expires_at > issued_at),
    consumed_at timestamptz,
    revoked_at timestamptz
);
CREATE INDEX tickets_by_person ON dylan_accounts.tickets(person_id, purpose);
CREATE TABLE dylan_accounts.campaigns (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    label text NOT NULL CHECK (btrim(label) <> ''),
    closed_at timestamptz
);
CREATE TABLE dylan_accounts.audit (
    sequence bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    happened_at timestamptz NOT NULL DEFAULT now(),
    person_id uuid REFERENCES dylan_accounts.people,
    event text NOT NULL CHECK (btrim(event) <> '')
);

-- Lock until transaction end so a pause waits for in-flight issuance.
CREATE FUNCTION dylan_accounts.require_issuance() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM dylan_accounts.settings WHERE issuing FOR SHARE) THEN
        RAISE EXCEPTION 'Account issuance paused' USING ERRCODE = '55000';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER guard_people BEFORE INSERT OR UPDATE OF contact_id ON dylan_accounts.people
    FOR EACH ROW EXECUTE FUNCTION dylan_accounts.require_issuance();
CREATE TRIGGER guard_devices BEFORE INSERT OR UPDATE OF credential_digest, person_id ON dylan_accounts.devices
    FOR EACH ROW EXECUTE FUNCTION dylan_accounts.require_issuance();
CREATE TRIGGER guard_passkeys BEFORE INSERT OR UPDATE OF credential_id, public_key, person_id ON dylan_accounts.passkeys
    FOR EACH ROW EXECUTE FUNCTION dylan_accounts.require_issuance();
CREATE TRIGGER guard_tickets BEFORE INSERT OR UPDATE OF digest, person_id, purpose, expires_at ON dylan_accounts.tickets
    FOR EACH ROW EXECUTE FUNCTION dylan_accounts.require_issuance();
