import hashlib
import unittest
from account_sandbox import AccountSandbox, Rejected
from sticker_sandbox import StickerSandbox


class StickerContractTest(unittest.TestCase):
    def setUp(self):
        self.a = AccountSandbox()
        self.addCleanup(self.a.close)
        self.owner, self.friend, self.outsider = [self.a.fixture_person() for _ in range(3)]
        self.s = StickerSandbox(self.a)
        self.s.fixture_room("synthetic-room", [self.owner, self.friend])
        self.content = b"synthetic asset reference; image decode covered by Android test"
        self.manifest = {"thanks": hashlib.sha256(self.content).hexdigest()}

    def publish(self):
        self.s.begin(self.owner, "pack", 1, self.manifest)
        self.s.put(self.owner, "pack", 1, "thanks", self.content)
        self.s.publish(self.owner, "pack", 1)

    def test_atomic_publish_retry_and_no_chat_use_of_drafts(self):
        self.s.begin(self.owner, "pack", 1, self.manifest)
        with self.assertRaises(Rejected): self.s.publish(self.owner, "pack", 1)
        with self.assertRaises(Rejected): self.s.send(self.owner, "synthetic-room", "pack", 1, "thanks")
        with self.assertRaises(Rejected): self.s.put(self.owner, "pack", 1, "thanks", b"bad-hash")
        self.assertEqual({}, self.s.packs[("pack", 1)]["assets"])
        self.publish()
        self.s.begin(self.owner, "pack", 1, self.manifest)
        self.assertEqual("active", self.s.packs[("pack", 1)]["state"])

    def test_owner_and_immutable_version_are_enforced(self):
        self.publish()
        with self.assertRaises(Rejected): self.s.begin(self.friend, "pack", 2, self.manifest)
        with self.assertRaises(Rejected): self.s.put(self.owner, "pack", 1, "thanks", b"replacement")
        with self.assertRaises(Rejected): self.s.disable(self.friend, "pack", 1)

    def test_receive_one_is_not_pack_access_and_recall_preserves_other_message(self):
        self.publish()
        one = self.s.send(self.owner, "synthetic-room", "pack", 1, "thanks")
        two = self.s.send(self.owner, "synthetic-room", "pack", 1, "thanks")
        self.assertEqual(self.content, self.s.download_for_message(self.friend, one))
        with self.assertRaises(Rejected): self.s.download_for_message(self.outsider, one)
        with self.assertRaises(Rejected): self.s.recall(self.friend, one)
        self.s.recall(self.owner, one)
        with self.assertRaises(Rejected): self.s.download_for_message(self.friend, one)
        self.assertEqual(self.content, self.s.download_for_message(self.friend, two))

    def test_disable_and_device_revoke_stop_new_access_but_keep_history(self):
        self.publish()
        message = self.s.send(self.owner, "synthetic-room", "pack", 1, "thanks")
        self.s.disable(self.owner, "pack", 1)
        with self.assertRaises(Rejected): self.s.send(self.owner, "synthetic-room", "pack", 1, "thanks")
        self.assertEqual(self.content, self.s.download_for_message(self.friend, message))
        self.a.revoke(self.friend, self.friend)
        with self.assertRaises(Rejected): self.s.download_for_message(self.friend, message)
        self.assertIn(message, self.s.messages)


if __name__ == "__main__":
    unittest.main()
