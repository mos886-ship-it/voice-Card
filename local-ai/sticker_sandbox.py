"""In-memory sticker publication/authorization simulator, not a production attachment API.

Image decoding is verified by Android tests; this simulator checks references, hashes,
atomic publication, ownership and message-scoped access. It has no HTTP or disk access.
"""
import hashlib
import secrets
from account_sandbox import Rejected


class StickerSandbox:
    def __init__(self, accounts):
        self.accounts = accounts
        self.packs = {}
        self.rooms = {}
        self.messages = {}

    def begin(self, session, pack, version, descriptors):
        person = self.accounts.identity(session)[0]
        if not (1 <= len(descriptors) <= 32 and isinstance(version, int) and version > 0):
            raise Rejected("manifest")
        if any(not isinstance(k, str) or not k or len(k) > 40 for k in descriptors):
            raise Rejected("asset_id")
        prior = self.packs.get((pack, version))
        if prior:
            if prior["owner"] == person and prior["descriptors"] == descriptors:
                return  # Idempotent retry, including after publication.
            raise Rejected("immutable_version")
        if any(v["owner"] != person for (pid, _), v in self.packs.items() if pid == pack):
            raise Rejected("not_owner")
        self.packs[(pack, version)] = {"owner": person, "descriptors": descriptors.copy(), "assets": {}, "state": "uploading"}

    def put(self, session, pack, version, asset, content):
        row = self.packs[(pack, version)]
        if row["owner"] != self.accounts.identity(session)[0] or row["state"] != "uploading":
            raise Rejected("not_writable")
        expected = row["descriptors"].get(asset)
        if expected is None or not 0 < len(content) <= 2 * 1024 * 1024 or hashlib.sha256(content).hexdigest() != expected:
            raise Rejected("asset_mismatch")
        row["assets"][asset] = bytes(content)

    def publish(self, session, pack, version):
        row = self.packs[(pack, version)]
        if row["owner"] != self.accounts.identity(session)[0]:
            raise Rejected("not_owner")
        if row["state"] == "active":
            return
        if row["state"] != "uploading" or row["assets"].keys() != row["descriptors"].keys():
            raise Rejected("incomplete")
        row["state"] = "active"

    def disable(self, session, pack, version):
        row = self.packs[(pack, version)]
        if row["owner"] != self.accounts.identity(session)[0]:
            raise Rejected("not_owner")
        row["state"] = "disabled"

    def fixture_room(self, room, sessions):
        self.rooms[room] = {self.accounts.identity(s)[0] for s in sessions}

    def send(self, session, room, pack, version, asset):
        person = self.accounts.identity(session)[0]
        row = self.packs[(pack, version)]
        if row["state"] != "active" or row["owner"] != person or person not in self.rooms[room] or asset not in row["assets"]:
            raise Rejected("cannot_send")
        mid = secrets.token_hex(12)
        self.messages[mid] = {"sender": person, "members": self.rooms[room].copy(), "ref": (pack, version, asset), "recalled": False}
        return mid

    def download_for_message(self, session, message):
        person = self.accounts.identity(session)[0]
        row = self.messages[message]
        if row["recalled"] or person not in row["members"]:
            raise Rejected("message_not_authorized")
        pack, version, asset = row["ref"]
        return self.packs[(pack, version)]["assets"][asset]

    def recall(self, session, message):
        row = self.messages[message]
        if row["sender"] != self.accounts.identity(session)[0]:
            raise Rejected("not_sender")
        row["recalled"] = True
