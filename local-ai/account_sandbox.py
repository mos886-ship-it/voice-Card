"""In-memory redesign contract simulator. Never imported by server.py or used for authentication.

Passkey, platform secure storage, PostgreSQL migration and public endpoints are intentionally
absent. Fixtures provide authenticated sessions; these must never be exposed as real signup.
"""
import hashlib
import secrets
import sqlite3
import threading
import time


class Rejected(ValueError):
    pass


def digest(value):
    return hashlib.sha256(value.encode()).hexdigest()


class AccountSandbox:
    def __init__(self, clock=time.time):
        self.clock = clock
        self.lock = threading.RLock()
        self.db = sqlite3.connect(":memory:", check_same_thread=False)
        self.db.row_factory = sqlite3.Row
        self.db.executescript("""
            CREATE TABLE people(id TEXT PRIMARY KEY, contact TEXT UNIQUE, active INTEGER DEFAULT 1);
            CREATE TABLE devices(hash TEXT PRIMARY KEY, person TEXT, active INTEGER DEFAULT 1);
            CREATE TABLE tickets(hash TEXT PRIMARY KEY, purpose TEXT, person TEXT, state TEXT,
                expires REAL, used INTEGER DEFAULT 0);
            CREATE TABLE friends(a TEXT, b TEXT, UNIQUE(a,b));
            CREATE TABLE legacy(contact TEXT PRIMARY KEY, proof TEXT, owner TEXT);
            CREATE TABLE history(contact TEXT, text TEXT);
        """)

    def close(self):
        self.db.close()

    def _person(self, session):
        row = self.db.execute("SELECT p.* FROM people p JOIN devices d ON p.id=d.person "
                              "WHERE d.hash=? AND d.active=1 AND p.active=1", (digest(session),)).fetchone()
        if row is None:
            raise Rejected("session_revoked")
        return row

    def _device(self, person):
        session = secrets.token_urlsafe(32)
        self.db.execute("INSERT INTO devices(hash,person) VALUES(?,?)", (digest(session), person))
        return session

    def fixture_person(self):
        """Fixture only; this is NOT a real registration or login endpoint."""
        with self.lock, self.db:
            person, contact = secrets.token_hex(12), secrets.token_hex(8)
            self.db.execute("INSERT INTO people(id,contact) VALUES(?,?)", (person, contact))
            return self._device(person)

    def identity(self, session):
        with self.lock:
            row = self._person(session)
            return row["id"], row["contact"]

    def issue(self, session, purpose, state="", ttl=60):
        if purpose not in ("device", "friend", "recovery") or not 0 < ttl <= 86400:
            raise Rejected("bad_ticket")
        if purpose == "device" and len(state) < 16:
            raise Rejected("state_required")
        with self.lock, self.db:
            person = self._person(session)["id"]
            count = self.db.execute("SELECT count(*) FROM tickets WHERE person=? AND used=0 AND expires>?",
                                    (person, self.clock())).fetchone()[0]
            if count >= 5:
                raise Rejected("ticket_limit")
            code = secrets.token_urlsafe(24)
            self.db.execute("INSERT INTO tickets(hash,purpose,person,state,expires) VALUES(?,?,?,?,?)",
                            (digest(code), purpose, person, digest(state), self.clock() + ttl))
            return code

    def _ticket(self, code, purpose, state=""):
        row = self.db.execute("SELECT t.* FROM tickets t JOIN people p ON p.id=t.person "
                              "WHERE t.hash=? AND t.purpose=? AND t.used=0 AND t.expires>? AND p.active=1",
                              (digest(code), purpose, self.clock())).fetchone()
        if row is None or row["state"] != digest(state):
            raise Rejected("ticket_invalid")
        return row

    def exchange_device(self, code, state):
        with self.lock, self.db:
            ticket = self._ticket(code, "device", state)
            self.db.execute("UPDATE tickets SET used=1 WHERE hash=?", (ticket["hash"],))
            return self._device(ticket["person"])

    def recover(self, code):
        with self.lock, self.db:
            ticket = self._ticket(code, "recovery")
            self.db.execute("UPDATE tickets SET used=1 WHERE hash=?", (ticket["hash"],))
            self.db.execute("UPDATE devices SET active=0 WHERE person=?", (ticket["person"],))
            return self._device(ticket["person"])

    def revoke(self, actor, device):
        with self.lock, self.db:
            person = self._person(actor)["id"]
            result = self.db.execute("UPDATE devices SET active=0 WHERE hash=? AND person=?", (digest(device), person))
            if result.rowcount != 1:
                raise Rejected("not_your_device")

    def deactivate(self, session):
        with self.lock, self.db:
            person = self._person(session)["id"]
            self.db.execute("UPDATE people SET active=0 WHERE id=?", (person,))
            self.db.execute("UPDATE devices SET active=0 WHERE person=?", (person,))

    def accept_friend(self, session, code, confirmed=False):
        if not confirmed:
            raise Rejected("confirmation_required")
        with self.lock, self.db:
            person = self._person(session)["id"]
            ticket = self._ticket(code, "friend")
            if ticket["person"] == person:
                raise Rejected("self_invitation")
            pair = sorted((person, ticket["person"]))
            self.db.execute("INSERT OR IGNORE INTO friends VALUES(?,?)", pair)
            self.db.execute("UPDATE tickets SET used=1 WHERE hash=?", (ticket["hash"],))

    def fixture_legacy(self, contact, proof, history):
        with self.lock, self.db:
            self.db.execute("INSERT INTO legacy(contact,proof) VALUES(?,?)", (contact, digest(proof)))
            self.db.execute("INSERT INTO history VALUES(?,?)", (contact, history))

    def claim_legacy(self, session, contact, proof):
        with self.lock, self.db:
            person = self._person(session)["id"]
            row = self.db.execute("SELECT * FROM legacy WHERE contact=? AND proof=?", (contact, digest(proof))).fetchone()
            if row is None or row["owner"] not in (None, person):
                raise Rejected("legacy_proof_required")
            # Stable contact ID is reassigned only after proof; history rows are never copied/deleted.
            self.db.execute("UPDATE people SET contact=? WHERE id=?", (contact, person))
            self.db.execute("UPDATE legacy SET owner=? WHERE contact=?", (person, contact))
