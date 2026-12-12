"""All identities and records here are synthetic; no filesystem DB or network access."""
import concurrent.futures
import unittest
from account_sandbox import AccountSandbox, Rejected


class AccountContractTest(unittest.TestCase):
    def setUp(self):
        self.now = 1000
        self.s = AccountSandbox(lambda: self.now)
        self.addCleanup(self.s.close)
        self.a, self.b = self.s.fixture_person(), self.s.fixture_person()

    def test_multi_device_same_person_single_revoke_keeps_other_device(self):
        state = "synthetic-app-state"
        code = self.s.issue(self.a, "device", state)
        second = self.s.exchange_device(code, state)
        self.assertEqual(self.s.identity(self.a), self.s.identity(second))
        self.s.revoke(self.a, second)
        with self.assertRaises(Rejected): self.s.identity(second)
        self.s.identity(self.a)
        with self.assertRaises(Rejected): self.s.revoke(self.a, self.b)

    def test_code_state_expiry_purpose_and_concurrent_one_time_exchange(self):
        state = "synthetic-app-state"
        code = self.s.issue(self.a, "device", state)
        with self.assertRaises(Rejected): self.s.exchange_device(code, "wrong-state")
        with self.assertRaises(Rejected): self.s.accept_friend(self.b, code, True)
        def exchange(_):
            try: return self.s.exchange_device(code, state)
            except Rejected: return None
        with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
            self.assertEqual(1, sum(result is not None for result in pool.map(exchange, range(2))))
        expired = self.s.issue(self.a, "device", state, ttl=1)
        self.now += 1
        with self.assertRaises(Rejected): self.s.exchange_device(expired, state)

    def test_friend_requires_confirmation_and_no_host_pairing_fields(self):
        code = self.s.issue(self.a, "friend")
        with self.assertRaises(Rejected): self.s.accept_friend(self.b, code)
        self.assertEqual(0, self.s.db.execute("SELECT count(*) FROM friends").fetchone()[0])
        self.s.accept_friend(self.b, code, True)
        self.assertEqual(1, self.s.db.execute("SELECT count(*) FROM friends").fetchone()[0])
        with self.assertRaises(Rejected): self.s.accept_friend(self.b, code, True)
        self.assertEqual([], self.s.db.execute("SELECT name FROM sqlite_master WHERE name LIKE '%host%'").fetchall())

    def test_claim_preserves_contact_and_history_and_rejects_public_id_only(self):
        self.s.fixture_legacy("legacy-fixture", "synthetic-proof", "synthetic-history")
        with self.assertRaises(Rejected): self.s.claim_legacy(self.a, "legacy-fixture", "")
        self.s.claim_legacy(self.a, "legacy-fixture", "synthetic-proof")
        self.assertEqual("legacy-fixture", self.s.identity(self.a)[1])
        with self.assertRaises(Rejected): self.s.claim_legacy(self.b, "legacy-fixture", "synthetic-proof")
        self.assertEqual("synthetic-history", self.s.db.execute("SELECT text FROM history").fetchone()[0])

    def test_recovery_and_deactivation_invalidate_old_devices_without_deleting_history(self):
        recovery = self.s.issue(self.a, "recovery")
        new = self.s.recover(recovery)
        with self.assertRaises(Rejected): self.s.identity(self.a)
        with self.assertRaises(Rejected): self.s.recover(recovery)
        outstanding = self.s.issue(new, "device", "synthetic-app-state")
        self.s.deactivate(new)
        with self.assertRaises(Rejected): self.s.exchange_device(outstanding, "synthetic-app-state")
        with self.assertRaises(Rejected): self.s.identity(new)
        self.assertEqual(2, self.s.db.execute("SELECT count(*) FROM people").fetchone()[0])

    def test_raw_secrets_not_stored_and_ticket_limit(self):
        code = self.s.issue(self.a, "friend")
        dump = "\n".join(self.s.db.iterdump())
        self.assertNotIn(code, dump); self.assertNotIn(self.a, dump)
        for _ in range(4): self.s.issue(self.a, "friend")
        with self.assertRaises(Rejected): self.s.issue(self.a, "friend")


if __name__ == "__main__":
    unittest.main()
