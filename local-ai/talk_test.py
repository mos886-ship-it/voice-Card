"""遠距對話中繼（talk.py）的測試：python talk_test.py"""
import json
import os
from pathlib import Path
import threading
import time
import unittest

import talk


_test_schemas = {}


def make_rooms(*args, contacts_path=None, **kwargs):
    dsn = os.environ.get("DYLAN_TALK_TEST_PG")
    if not dsn or contacts_path is None:
        return talk.Rooms(*args, contacts_path=contacts_path, **kwargs)

    import uuid

    import psycopg
    from psycopg import sql

    from talk_store import PgStore, RelationalPgStore, SCHEMA

    relational = os.environ.get("DYLAN_TALK_PG_RELATIONAL") == "1"

    if contacts_path not in _test_schemas:
        schema = "talk_test_" + uuid.uuid4().hex
        with psycopg.connect(dsn) as conn:
            conn.execute(sql.SQL("CREATE SCHEMA {}").format(sql.Identifier(schema)))
            if relational:
                conn.execute(sql.SQL("SET LOCAL search_path TO {}").format(sql.Identifier(schema)))
                conn.execute(SCHEMA)
                migration = Path(__file__).with_name("datastore") / "migrations" / "002_talk_relational.sql"
                conn.execute(migration.read_text(encoding="utf-8"))
        _test_schemas[contacts_path] = schema

        def drop_schema():
            with psycopg.connect(dsn) as conn:
                conn.execute(sql.SQL("DROP SCHEMA {} CASCADE").format(sql.Identifier(schema)))

        unittest.addModuleCleanup(drop_schema)

    def connect(connection_string):
        conn = psycopg.connect(connection_string, autocommit=True)
        conn.execute(sql.SQL("SET search_path TO {}").format(
            sql.Identifier(_test_schemas[contacts_path])))
        unittest.addModuleCleanup(conn.close)
        return conn

    backend = RelationalPgStore if relational else PgStore
    return talk.Rooms(*args, contacts_path=contacts_path, store=backend(dsn, connect), **kwargs)


class Clock:
    def __init__(self):
        self.t = 1000.0

    def __call__(self):
        return self.t


class TalkTest(unittest.TestCase):
    def setUp(self):
        self.clock = Clock()
        self.r = make_rooms(clock=self.clock)

    def test_create_join_and_exchange(self):
        a = self.r.create("dev1", "大D", "cmn-Hant-TW")
        self.assertEqual(len(a["code"]), 8)
        b = self.r.join(a["room"], a["code"].lower(), "Yuki", "ja-JP")
        self.assertEqual(len(b["members"]), 2)
        self.r.post(a["room"], a["token"], "l1", "你好", "cmn-Hant-TW", False)
        self.r.post(a["room"], a["token"], "l1", "你好嗎", "cmn-Hant-TW", True)
        got = self.r.poll(a["room"], b["token"], 0, 0)
        texts = [m["text"] for m in got["msgs"] if "text" in m]
        self.assertEqual(texts, ["你好嗎"])            # 暫時句被最後的 final 取代
        self.assertTrue(any(m.get("sys") == "join" for m in got["msgs"]))
        self.assertEqual(got["me"], b["member"])

    def test_wrong_code_and_lockout(self):
        a = self.r.create("dev1", "A", "en-US")
        for _ in range(talk.MAX_JOIN_FAILS):
            with self.assertRaises(talk.TalkError):
                self.r.join(a["room"], "WRONG123", "x", "en")
        with self.assertRaises(talk.TalkError):
            self.r.join(a["room"], a["code"], "x", "en")   # 猜錯太多次，邀請碼作廢

    def test_outsider_cannot_read(self):
        a = self.r.create("dev1", "A", "en-US")
        with self.assertRaises(talk.TalkError) as e:
            self.r.poll(a["room"], "nope", 0, 0)
        self.assertEqual(e.exception.code, 401)

    def test_rate_limit_and_length(self):
        a = self.r.create("dev1", "A", "en-US")
        for i in range(talk.RATE_PER_SEC):
            self.r.post(a["room"], a["token"], f"l{i}", "x" * 5000, "en", True)
        with self.assertRaises(talk.TalkError) as e:
            self.r.post(a["room"], a["token"], "lx", "y", "en", True)
        self.assertEqual(e.exception.code, 429)
        got = self.r.poll(a["room"], a["token"], 0, 0)
        self.assertTrue(all(len(m.get("text", "")) <= talk.MAX_TEXT for m in got["msgs"]))

    def test_owner_leaving_ends_room_and_idle_expiry(self):
        a = self.r.create("dev1", "A", "en-US")
        b = self.r.join(a["room"], a["code"], "B", "ko-KR")
        self.assertTrue(self.r.leave(a["room"], a["token"])["ended"])
        self.assertTrue(self.r.poll(a["room"], b["token"], 0, 0)["ended"])
        c = self.r.create("dev1", "C", "en-US")
        self.clock.t += talk.IDLE_SECONDS + 1
        self.r.create("dev1", "D", "en-US")   # 觸發清理
        with self.assertRaises(talk.TalkError):
            self.r.poll(c["room"], c["token"], 0, 0)

    def test_long_poll_wakes_up(self):
        r = make_rooms()   # 真的時間
        a = r.create("dev1", "A", "en-US")
        b = r.join(a["room"], a["code"], "B", "ja-JP")
        seq = r.poll(a["room"], b["token"], 0, 0)["seq"]
        out = {}
        t = threading.Thread(target=lambda: out.update(r.poll(a["room"], b["token"], seq, 5)))
        t.start()
        time.sleep(0.2)
        r.post(a["room"], a["token"], "l1", "hello", "en-US", True)
        t.join(3)
        self.assertEqual([m["text"] for m in out["msgs"]], ["hello"])




class ContactsTest(unittest.TestCase):
    def setUp(self):
        import tempfile, os
        self.clock = Clock()
        self.path = os.path.join(tempfile.mkdtemp(), "c.json")
        self.r = make_rooms(clock=self.clock, contacts_path=self.path)

    def test_account_credentials_resolve_contact_and_friendship_reload(self):
        # 帳號服務建的聯絡人沒有 hash（profile 可以是 {}）；用裝置憑證透過 account_lookup 認身分。
        # 好友 'peers' 由帳號服務另寫（這裡模擬 store 寫入）→ reload_contacts() 後才能開聊天室。
        creds = {"acct-token-A": "accA", "acct-token-B": "accB"}

        def lookup(token):
            return creds.get(token)

        self.r.store.save_contacts({"accA": {"peers": []}, "accB": {"peers": []}})
        r = make_rooms(clock=self.clock, contacts_path=self.path, account_lookup=lookup)
        self.assertEqual(set(r.contacts), {"accA", "accB"})   # 沒有 hash 也要載得起來
        self.assertEqual(r.contact_id("acct-token-A"), "accA")
        self.assertEqual(r.contact_id("not-a-token"), None)
        with self.assertRaises(talk.TalkError) as e:
            r.open_dm("acct-token-A", "accB")                  # 還不是好友
        self.assertEqual(e.exception.code, 403)

        self.r.store.save_contacts({"accA": {"peers": ["accB"]}, "accB": {"peers": ["accA"]}})
        r.reload_contacts()                                    # 帳號服務接受好友邀請之後
        dm = r.open_dm("acct-token-A", "accB")
        self.assertTrue(dm["dm"])
        self.assertEqual({m["id"] for m in dm["members"]}, {"accA", "accB"})
        r.group_post("acct-token-A", dm["id"], {"kind": "text", "text": "A→B"})
        r.group_post("acct-token-B", dm["id"], {"kind": "text", "text": "B→A"})
        texts = [m["text"] for m in r.group_poll("acct-token-B", dm["id"], 0, 0)["msgs"] if m["kind"] == "text"]
        self.assertEqual(texts, ["A→B", "B→A"])

    def test_contact_active_block_disables_chat_credential(self):
        # 帳號停用後 contact_active 回 False：舊聊天憑證（by_hash）與帳號憑證都立即 401。
        self.r.store.save_contacts({"accA": {"peers": []}})
        r = make_rooms(clock=self.clock, contacts_path=self.path,
                       account_lookup=lambda tok: "accA" if tok == "acct-token-A" else None,
                       contact_active=lambda cid: cid != "accA")
        self.assertIsNone(r.contact_id("acct-token-A"))
        self.assertFalse(r.has_contact("acct-token-A"))

    def test_legacy_active_revokes_old_token_keeps_account_token(self):
        import hashlib
        legacy_token = "legacy-tok-1"
        acct_token = "acct-tok-1"
        h = hashlib.sha256(legacy_token.encode()).hexdigest()
        self.r.store.save_contacts({"accA": {"peers": [], "hash": h}})
        r = make_rooms(clock=self.clock, contacts_path=self.path,
                       account_lookup=lambda tok: "accA" if tok == acct_token else None,
                       legacy_active=lambda cid: False)
        self.assertIsNone(r.contact_id(legacy_token))          # 舊 token 被撤銷
        self.assertEqual(r.contact_id(acct_token), "accA")     # 新裝置憑證仍有效

    def test_admin_stats_are_aggregate_and_ignore_expired_messages(self):
        a = self.r.create("a", "A", "zh")
        b = self.r.join(a["room"], a["code"], "B", "zh")
        self.r.presence(a["contact"]["token"], [])
        self.r.presence(b["contact"]["token"], [])
        self.r.groups = {
            "test-group": {"msgs": [
                {"at": self.clock(), "kind": "text", "text": "private fixture"},
                {"at": self.clock() - talk.GROUP_KEEP - 1, "kind": "text"},
                {"at": self.clock(), "kind": "join"},
            ]},
            "test-dm": {"dm": True, "msgs": [{"at": self.clock(), "kind": "text"}]},
        }
        self.r._save_groups()
        stats = self.r.admin_stats()
        self.assertEqual(set(stats), {"online", "friendships", "groups", "group_messages", "group_file_bytes"})
        self.assertEqual((stats["online"], stats["friendships"], stats["groups"], stats["group_messages"]),
                         (2, 1, 1, 1))
        self.assertGreater(stats["group_file_bytes"], 0)

    def test_contacts_presence_call_audio(self):
        a = self.r.create("dev1", "大D", "cmn-Hant-TW")
        ca = a["contact"]
        self.assertIn("token", ca)
        b = self.r.join(a["room"], a["code"], "Yuki", "ja-JP")
        cb = b["contact"]
        # 互相成為通話過的對象；在線上
        p = self.r.presence(ca["token"], [cb["id"], "stranger"])
        self.assertEqual(list(p["peers"]), [cb["id"]])
        self.assertTrue(p["peers"][cb["id"]]["online"])
        # 原聲片段
        aid = self.r.put_audio(a["room"], a["token"], b"\x00" * 1000)["audio"]
        self.r.post(a["room"], a["token"], "l1", "你好", "cmn-Hant-TW", True, audio=aid)
        msg = [m for m in self.r.poll(a["room"], b["token"], 0, 0)["msgs"] if m.get("text")][0]
        self.assertEqual(msg["audio"], aid)
        self.assertEqual(len(self.r.get_audio(a["room"], b["token"], aid)[0]), 1000)
        with self.assertRaises(talk.TalkError):
            self.r.put_audio(a["room"], a["token"], b"x" * (talk.MAX_AUDIO + 1))
        # 下次：Yuki 直接打給大D，帶著同一個身分
        self.clock.t += 60
        call = self.r.call(cb["token"], ca["id"], "Yuki", "ja-JP")
        rings = self.r.presence(ca["token"], [cb["id"]])["calls"]
        self.assertEqual(rings[0]["room"], call["room"])
        self.assertTrue(rings[0]["live"])
        j = self.r.join(call["room"], rings[0]["code"], "大D", "cmn-Hant-TW", contact=ca["token"])
        self.assertEqual(j["contact"]["id"], ca["id"])
        self.assertNotIn("token", j["contact"])        # 同一個人，不換 token
        self.assertEqual(self.r.presence(ca["token"], [])["calls"], [])   # 接了就不再顯示
        # 不能打給陌生人；打太快
        with self.assertRaises(talk.TalkError) as e:
            self.r.call(ca["token"], "stranger", "大D", "zh")
        self.assertEqual(e.exception.code, 403)
        with self.assertRaises(talk.TalkError) as e:
            self.r.call(cb["token"], ca["id"], "Yuki", "ja-JP")
        self.assertEqual(e.exception.code, 429)
        # 存檔：重開主機還認得（只有名字、語言、雜湊、對象）
        r2 = make_rooms(clock=self.clock, contacts_path=self.path)
        self.assertEqual(r2.presence(cb["token"], [ca["id"]])["me"], cb["id"])
        saved = json.dumps(r2.store.load_contacts(), ensure_ascii=False)
        self.assertNotIn(cb["token"], saved)
        self.assertNotIn("你好", saved)

    def test_missed_call_and_offline(self):
        a = self.r.create("dev1", "A", "en-US")
        b = self.r.join(a["room"], a["code"], "B", "ko-KR")
        self.r.leave(a["room"], a["token"])
        self.clock.t += talk.ONLINE_SECONDS + 5
        p = self.r.presence(b["contact"]["token"], [a["contact"]["id"]])
        self.assertFalse(p["peers"][a["contact"]["id"]]["online"])
        self.r.call(b["contact"]["token"], a["contact"]["id"], "B", "ko-KR")
        self.clock.t += talk.RING_SECONDS + 5
        calls = self.r.presence(a["contact"]["token"], [])["calls"]
        self.assertFalse(calls[0]["live"])        # 未接
        self.r.dismiss(a["contact"]["token"], calls[0]["room"])
        self.assertEqual(self.r.presence(a["contact"]["token"], [])["calls"], [])

    def test_call_outcomes_declined_hangup_cancel(self):
        (a, at, _), (b, bt, _) = self._friends("A", "B")
        # 拒接：撥的人的通話結束、知道是拒接
        c1 = self.r.call(at, b, "A", "zh-TW")
        self.r.dismiss(bt, c1["room"], decline=True)
        got = self.r.poll(c1["room"], c1["token"], 0, 0)
        self.assertTrue(got["ended"]); self.assertEqual(got["reason"], "declined")
        # 接了以後對方掛斷：一對一整通結束（撥的人不會自己留在裡面）
        self.clock.t += talk.CALL_GAP + 1
        c2 = self.r.call(at, b, "A", "zh-TW")
        ring = self.r.presence(bt, [])["calls"][-1]
        j = self.r.join(c2["room"], ring["code"], "B", "en-US", contact=bt)
        self.r.leave(c2["room"], j["token"])
        got = self.r.poll(c2["room"], c2["token"], 0, 0)
        self.assertTrue(got["ended"]); self.assertEqual(got["reason"], "hangup")
        # 撥的人取消：來電不再響
        self.clock.t += talk.CALL_GAP + 1
        c3 = self.r.call(at, b, "A", "zh-TW")
        self.assertTrue(self.r.presence(bt, [])["calls"][-1]["live"])
        self.r.leave(c3["room"], c3["token"])
        self.assertFalse([c for c in self.r.presence(bt, [])["calls"] if c["room"] == c3["room"]][0]["live"])
        # 群組的拒接不會結束通話（別人還可以接）
        self.assertEqual(talk.RING_SECONDS, 60)

    def test_presence_hidden_shows_offline_but_still_rings(self):
        a = self.r.create("dev1", "大D", "cmn-Hant-TW")
        ca = a["contact"]
        cb = self.r.join(a["room"], a["code"], "Yuki", "ja-JP")["contact"]
        self.r.presence(cb["token"], [ca["id"]])
        self.assertTrue(self.r.presence(ca["token"], [cb["id"]])["peers"][cb["id"]]["online"])
        # Yuki 選了不顯示：大D 看到不在線上、沒有最後上線時間
        self.r.presence(cb["token"], [ca["id"]], hidden=True)
        st = self.r.presence(ca["token"], [cb["id"]])["peers"][cb["id"]]
        self.assertFalse(st["online"])
        self.assertIsNone(st["seen"])
        # 沒帶 hidden 的回報不會把設定改掉；來電照樣收得到
        self.r.presence(cb["token"], [ca["id"]])
        self.assertFalse(self.r.presence(ca["token"], [cb["id"]])["peers"][cb["id"]]["online"])
        call = self.r.call(ca["token"], cb["id"], "大D", "cmn-Hant-TW")
        self.assertEqual(self.r.presence(cb["token"], [])["calls"][0]["room"], call["room"])
        # 改回顯示
        self.r.presence(cb["token"], [ca["id"]], hidden=False)
        self.assertTrue(self.r.presence(ca["token"], [cb["id"]])["peers"][cb["id"]]["online"])

    def test_presence_waits_and_wakes_on_ring(self):
        (a, at, _), (b, bt, _) = self._friends("A", "B")
        out = {}
        def waiter():
            t0 = time.time()
            out["p"] = self.r.presence(bt, [], wait=5, live=[])
            out["dt"] = time.time() - t0
        th = threading.Thread(target=waiter); th.start()
        time.sleep(0.3)
        c = self.r.call(at, b, "A", "zh-TW")                 # 一撥就叫醒
        th.join(3)
        self.assertFalse(th.is_alive())
        self.assertLess(out["dt"], 2)
        self.assertEqual([x["room"] for x in out["p"]["calls"] if x["live"]], [c["room"]])
        # 知道正在響、沒變：等；撥的人取消 → 馬上回（不再響）
        def waiter2():
            out["p2"] = self.r.presence(bt, [], wait=5, live=[c["room"]])
        th = threading.Thread(target=waiter2); th.start()
        time.sleep(0.3)
        self.assertTrue(th.is_alive())
        self.r.leave(c["room"], c["token"])
        th.join(3)
        self.assertFalse(th.is_alive())
        self.assertFalse(any(x["live"] for x in out["p2"]["calls"]))
        # 舊 App（沒帶 wait／live）馬上回
        self.assertIn("calls", self.r.presence(bt, []))

    def test_paired_device_keeps_identity(self):
        a = self.r.create("dev1", "A", "en-US")
        again = self.r.create("dev1", "A", "en-US")          # 沒帶 token（例如重裝 App）
        self.assertEqual(again["contact"]["id"], a["contact"]["id"])
        self.assertIn("token", again["contact"])              # 換新 token
        with self.assertRaises(talk.TalkError):
            self.r.presence(a["contact"]["token"], [])         # 舊 token 失效


    def test_register_and_friends_by_id(self):
        with self.assertRaises(talk.TalkError):             # 沒配對、沒身分 → 不能註冊
            self.r.register(None, "陌生人", "en")
        a = self.r.register(None, "大D", "cmn-Hant-TW", dev="dev1")
        b = self.r.register(None, "Yuki", "ja-JP", dev="dev2")
        at, bt = a["contact"]["token"], b["contact"]["token"]
        self.assertRegex(a["uid"], r"^[A-Z2-9]{4}-[A-Z2-9]{4}$")
        self.assertEqual(a["uid"], self.r.register(at, "大D", "zh")["uid"])   # 同一個人同一個 ID
        with self.assertRaises(talk.TalkError):
            self.r.add_friend(at, a["uid"])                 # 自己
        self.clock.t += 5
        with self.assertRaises(talk.TalkError) as e:
            self.r.add_friend(at, "ZZZZ-ZZZZ")
        self.assertEqual(e.exception.code, 404)
        self.clock.t += 5
        res = self.r.add_friend(at, b["uid"].lower().replace("-", " "))   # 小寫、空白也可以
        self.assertEqual(res["status"], "pending")
        with self.assertRaises(talk.TalkError):             # 還沒接受 → 不能打
            self.r.call(at, b["contact"]["id"], "大D", "zh")
        pb = self.r.presence(bt, [])
        self.assertEqual([q["name"] for q in pb["requests"]], ["大D"])
        pa = self.r.presence(at, [b["contact"]["id"]])
        self.assertTrue(pa["peers"][b["contact"]["id"]]["pending"])
        self.r.answer_friend(bt, a["contact"]["id"], True)
        self.assertEqual(self.r.presence(bt, [])["requests"], [])
        pa = self.r.presence(at, [b["contact"]["id"]])
        self.assertTrue(pa["peers"][b["contact"]["id"]]["online"])
        self.r.call(at, b["contact"]["id"], "大D", "zh")    # 好友可以打
        self.r.unfriend(bt, a["contact"]["id"])
        self.clock.t += 20
        with self.assertRaises(talk.TalkError):
            self.r.call(at, b["contact"]["id"], "大D", "zh")

    def test_mutual_add_and_decline(self):
        a = self.r.register(None, "A", "en", dev="d1"); b = self.r.register(None, "B", "ja", dev="d2")
        c = self.r.register(None, "C", "ko", dev="d3")
        at, bt, ct = (x["contact"]["token"] for x in (a, b, c))
        self.r.add_friend(at, b["uid"])
        self.assertEqual(self.r.add_friend(bt, a["uid"])["status"], "friends")   # 互加 → 直接好友
        self.r.add_friend(ct, a["uid"])
        self.r.answer_friend(at, c["contact"]["id"], False)
        self.assertEqual(self.r.presence(at, [])["requests"], [])
        with self.assertRaises(talk.TalkError):
            self.r.call(ct, a["contact"]["id"], "C", "ko")

    def test_uid_survives_restart(self):
        import os, tempfile
        d = tempfile.mkdtemp()
        p = os.path.join(d, "c.json")
        r1 = make_rooms(clock=self.clock, contacts_path=p)
        a = r1.register(None, "A", "en", dev="d1")
        r2 = make_rooms(clock=self.clock, contacts_path=p)
        self.assertEqual(a["uid"], r2.register(a["contact"]["token"], "A", "en")["uid"])

    def test_avatar_only_for_friends(self):
        a = self.r.register(None, "A", "en", dev="d1"); b = self.r.register(None, "B", "ja", dev="d2")
        c = self.r.register(None, "C", "ko", dev="d3")
        at, bt, ct = (x["contact"]["token"] for x in (a, b, c))
        jpg = b"\xff\xd8" + b"x" * 100
        with self.assertRaises(talk.TalkError):
            self.r.set_avatar(at, b"PNG data")                  # 不是 JPEG
        with self.assertRaises(talk.TalkError):
            self.r.set_avatar(at, b"\xff\xd8" + b"x" * talk.MAX_AVATAR)
        v = self.r.set_avatar(at, jpg)["av"]
        self.assertGreater(v, 0)
        self.assertEqual(jpg, self.r.get_avatar(at, a["contact"]["id"]))   # 自己
        with self.assertRaises(talk.TalkError):
            self.r.get_avatar(ct, a["contact"]["id"])           # 陌生人拿不到
        self.r.add_friend(bt, a["uid"])                          # B 加 A（還沒接受）：A 看得到 B 的、B 看得到 A 的
        self.assertEqual(jpg, self.r.get_avatar(bt, a["contact"]["id"]))
        self.assertEqual(v, self.r.presence(bt, [a["contact"]["id"]])["peers"][a["contact"]["id"]]["av"])   # 等待中也帶版本
        self.r.answer_friend(at, b["contact"]["id"], True)
        self.assertEqual(v, self.r.presence(bt, [a["contact"]["id"]])["peers"][a["contact"]["id"]]["av"])
        self.assertEqual(0, self.r.set_avatar(at, b"")["av"])    # 刪掉
        with self.assertRaises(talk.TalkError):
            self.r.get_avatar(bt, a["contact"]["id"])

    def test_p2p_signaling_only_to_recipient(self):
        a = self.r.create("dev1", "A", "en", p2p=True)
        b = self.r.join(a["room"], a["code"], "B", "ja", p2p=True)
        c = self.r.join(a["room"], a["code"], "C", "ko")
        self.assertEqual([True, True, False], [m["p2p"] for m in c["members"]])
        self.r.sig(a["room"], a["token"], b["member"], {"type": "offer", "sdp": "v=0"})
        got_b = [m for m in self.r.poll(a["room"], b["token"], 0, 0)["msgs"] if "sig" in m]
        got_c = [m for m in self.r.poll(a["room"], c["token"], 0, 0)["msgs"] if "sig" in m]
        self.assertEqual(1, len(got_b)); self.assertEqual(a["member"], got_b[0]["from"])
        self.assertEqual([], got_c)                              # 別人看不到
        with self.assertRaises(talk.TalkError):
            self.r.sig(a["room"], a["token"], "nobody", "x")
        with self.assertRaises(talk.TalkError):
            self.r.sig(a["room"], a["token"], b["member"], "x" * (talk.MAX_SIG + 1))

    def test_profile_friends_only(self):
        a = self.r.register(None, "A", "en", dev="d1"); b = self.r.register(None, "B", "ja", dev="d2")
        c = self.r.register(None, "C", "ko", dev="d3")
        at, bt, ct = (x["contact"]["token"] for x in (a, b, c))
        aid = a["contact"]["id"]
        pv = self.r.set_profile(at, {"bio": "x" * 500, "place": "台北", "work": "工程師", "langs": ["en", "ja"] + ["fr"] * 20,
                                     "tz": "Asia/Taipei", "secret": "no"})["pv"]
        me = self.r.get_profile(at, aid)
        self.assertEqual(talk.PROFILE_FIELDS["bio"], len(me["profile"]["bio"]))     # 截到上限
        self.assertNotIn("secret", me["profile"])
        self.assertEqual(talk.MAX_PROFILE_LANGS, len(me["profile"]["langs"]))
        with self.assertRaises(talk.TalkError):
            self.r.get_profile(ct, aid)                       # 陌生人看不到
        self.r.add_friend(bt, a["uid"]); self.r.answer_friend(at, b["contact"]["id"], True)
        self.assertEqual("台北", self.r.get_profile(bt, aid)["profile"]["place"])
        self.assertEqual(pv, self.r.presence(bt, [aid])["peers"][aid]["pv"])

    def test_account_profile_viewer_not_loaded_uses_identity_friends(self):
        # 哈哈回報：全新帳號 viewer 還沒進 contacts／peers 舊 → GET /v1/accounts/profile/<好友> 曾 404。
        # account_get_profile 要用 identity["friends"]（DB peers 現查）判斷好友。
        peer = self.r.register(None, "Peer", "zh-TW", dev="dap1")["contact"]["id"]
        other = self.r.register(None, "Other", "zh-TW", dev="dap2")["contact"]["id"]
        identity = {"contact": "freshviewer", "friends": [peer]}
        prof = self.r.account_get_profile(identity, peer)
        self.assertEqual(prof["id"], peer)
        self.assertEqual(prof["name"], "Peer")
        self.assertEqual(prof["langs"], [])
        self.assertIsNone(prof["avatar_url"])
        with self.assertRaises(talk.TalkError) as e:
            self.r.account_get_profile(identity, other)
        self.assertEqual(e.exception.code, 404)
        # 自己（viewer 不在 contacts）也能讀，並建檔
        mine = self.r.account_get_profile(identity)
        self.assertEqual(mine["id"], "freshviewer")
        self.assertIn("freshviewer", self.r.contacts)

    def _friends(self, *names):
        """建幾個人，第一個跟其他人都是好友。回 [(id, token)…]。"""
        out = []
        for i, n in enumerate(names):
            self._dev = getattr(self, "_dev", 0) + 1
            r = self.r.register(None, n, ["zh-TW", "ja-JP", "en-US", "ko-KR", "es-ES", "fr-FR", "de-DE"][i % 7], dev="g%d" % self._dev)
            out.append((r["contact"]["id"], r["contact"]["token"], r["uid"]))
        for cid, tok, uid in out[1:]:
            self.clock.t += 3
            self.r.add_friend(out[0][1], uid)
            self.r.answer_friend(tok, out[0][0], True)
        return out

    def test_chat_turn_credentials_are_optional_and_member_scoped(self):
        import base64
        import hashlib
        import hmac
        (a, at, _), (b, _, _), (_, ct, _) = self._friends("A", "B", "C")
        gid = self.r.open_dm(at, b)["id"]
        relay_url = "turns:relay.example.com:443?transport=tcp"
        secret = "isolated-test-secret"
        self.assertNotIn("relay", self.r.group_direct_poll(at, gid))
        self.assertNotIn("relay", self.r.group_direct_poll(at, gid, "stun:relay.example.com:3478", secret))
        self.assertNotIn("relay", self.r.group_direct_poll(at, gid, "turn:relay.example.com:3479;x", secret))
        plain = self.r.group_direct_poll(at, gid, "turn:relay.example.com:3479", secret)["relay"]
        self.assertEqual(plain["url"], "turn:relay.example.com:3479")
        with self.assertRaises(talk.TalkError):
            self.r.group_direct_poll(ct, gid, relay_url, secret)
        config = self.r.group_direct_poll(at, gid, relay_url, secret)["relay"]
        timestamp, identity = config["username"].split(":")
        self.assertEqual(identity, a)
        self.assertGreater(int(timestamp), int(self.clock()))
        digest = hmac.new(secret.encode(), config["username"].encode(), hashlib.sha1).digest()
        self.assertEqual(config["password"], base64.b64encode(digest).decode())
        self.assertEqual(config["url"], relay_url)

    def test_chat_direct_mailbox_authorizes_only_current_members_and_expires(self):
        (a, at, _), (b, bt, _), (c, ct, _) = self._friends("A", "B", "C")
        dm = self.r.open_dm(at, b)["id"]
        packet = {"to": b, "sid": "a" * 32, "signal": {"type": "offer", "sdp": "v=0\r\n", "photo": "private"}}
        self.r.group_direct_signal(at, dm, packet)
        with self.assertRaises(talk.TalkError):
            self.r.group_direct_poll(ct, dm)
        with self.assertRaises(talk.TalkError):
            self.r.group_direct_signal(at, dm, {**packet, "to": c})
        signals = self.r.group_direct_poll(bt, dm)["signals"]
        self.assertEqual(len(signals), 1)
        self.assertEqual(signals[0]["from"], a)
        self.assertEqual(signals[0]["signal"], {"type": "offer", "sdp": "v=0\r\n"})
        self.assertEqual(self.r.group_direct_poll(bt, dm)["signals"], [])
        self.r.group_direct_signal(at, dm, packet)
        self.clock.t += 31
        self.assertEqual(self.r.group_direct_poll(bt, dm)["signals"], [])

    def test_live_location_leases_limit_concurrent_sharers_and_release(self):
        contacts = self._friends("A", "B", "C", "D", "E", "F")
        owner = contacts[0][1]
        gid = self.r.create_group(owner, "Shared", [entry[0] for entry in contacts[1:]])["id"]
        for _, token, _ in contacts[1:]:
            self.r.group_answer(token, gid, True)
        for _, token, _ in contacts:
            self.assertTrue(self.r.group_location_slot(token, gid, True)["active"])
        fifth = contacts[4][1]
        self.assertTrue(self.r.group_location_slot(fifth, gid, True)["active"])
        self.assertEqual(len(self.r.location_slots[gid]), 6)
        self.r.group_location_slot(owner, gid, False)
        self.assertEqual(len(self.r.location_slots[gid]), 5)
        self.assertTrue(self.r.group_location_slot(fifth, gid, True)["active"])
        self.clock.t += 26
        self.assertTrue(self.r.group_location_slot(owner, gid, True)["active"])

    def test_invite_code_pairs_once_and_befriends_inviter(self):
        import pairing
        cfg = {"token": "main-fixture-token", "devices": [{"id": "own", "name": "mine", "hash": "x", "created": 1, "admin": True}]}
        pair = pairing.Pairing(cfg, lambda: None, lambda *_: None)
        (a, at, _), = self._friends("Inviter")
        code, exp = pair.new_invite(a)
        self.assertNotIn(code, str(cfg["invites"]))            # 只存雜湊
        token, dev = pair.pair("10.0.0.9", code=code, name="Friend phone")
        self.assertEqual(pair.invited_by(dev), a)
        with self.assertRaises(PermissionError):                # 一次性
            pair.pair("10.0.0.9", code=code)
        friend = self.r.register(None, "Friend", "en-US", dev=dev, invited_by=pair.invited_by(dev))
        fid = friend["contact"]["id"]
        self.assertIn(a, self.r.contacts[fid]["peers"])
        self.assertIn(fid, self.r.contacts[a]["peers"])
        # 同一台再註冊不會重複加；不是邀請來的不會自動加
        self.r.register(friend["contact"]["token"], "Friend", "en-US", invited_by=a)
        other = self.r.register(None, "Stranger", "en-US", dev="plain-dev")
        self.assertNotIn(a, self.r.contacts[other["contact"]["id"]]["peers"])
        # 過期的邀請碼不能用；每人最多 10 個有效邀請碼
        old, _ = pair.new_invite(a)
        for h in cfg["invites"]:
            cfg["invites"][h]["exp"] = 0
        with self.assertRaises(PermissionError):
            pair.pair("10.0.0.10", code=old)
        for _ in range(12):
            pair.new_invite(a)
        self.assertEqual(sum(1 for v in cfg["invites"].values() if v["from"] == a), pairing.INVITE_MAX_PER_SENDER)

    def test_relational_read_update_preserves_message_and_member_rows(self):
        from talk_store import RelationalPgStore

        store = self.r.store
        if not isinstance(store, RelationalPgStore):
            self.skipTest("Relational PostgreSQL mode only")

        from psycopg import DataError

        group = {"id": "fixture", "members": ["reader", "other"],
                 "msgs": [{"seq": 1, "kind": "text", "text": "測試"},
                          {"seq": 2, "kind": "text", "text": "再測"}]}
        groups = {"fixture": group}
        store.save_groups(groups)

        def unchanged_rows():
            return store.conn.execute(
                "SELECT 'message', position, xmin::text FROM talk_group_messages "
                "UNION ALL SELECT 'member', position, xmin::text FROM talk_group_members "
                "ORDER BY 1, 2"
            ).fetchall()

        original_rows = unchanged_rows()
        group["reads"] = {"reader": 1, "other": 1}
        store.save_groups(groups)
        group["reads"] = {"reader": 2}
        store.save_groups(groups)
        self.assertEqual(unchanged_rows(), original_rows)
        restarted = make_rooms(clock=self.clock, contacts_path=self.path)
        self.assertEqual(restarted.groups, groups)

        group["reads"]["reader"] = "invalid bigint"
        with self.assertRaises(DataError):
            store.save_groups(groups)
        self.assertEqual(store.load_groups(), restarted.groups)
        group["reads"]["reader"] = 1
        store.save_groups(groups)
        self.assertEqual(store.load_groups(), groups)
        self.assertEqual(unchanged_rows(), original_rows)

    def test_chat_replies_voice_reactions_and_reads(self):
        (a, at, _), (b, bt, _) = self._friends("A", "B")
        gid = self.r.open_dm(at, b)["id"]
        first = self.r.group_post(at, gid, {"kind": "text", "text": "hi"})["seq"]
        self.clock.t += 2
        reply = self.r.group_post(bt, gid, {"kind": "text", "text": "yo", "re": first})["seq"]
        self.clock.t += 2
        ghost = self.r.group_post(bt, gid, {"kind": "text", "text": "x", "re": 999})["seq"]
        self.clock.t += 2
        voice = self.r.group_post(bt, gid, {"kind": "voice", "text": "聽寫", "dur": 4.6, "lang": "zh-TW"})["seq"]
        msgs = {m["seq"]: m for m in self.r.group_poll(at, gid, 0, 0)["msgs"]}
        self.assertEqual(msgs[reply]["re"], first)
        self.assertNotIn("re", msgs[ghost])
        self.assertEqual((msgs[voice]["kind"], msgs[voice]["dur"]), ("voice", 4))
        with self.assertRaises(talk.TalkError):
            self.r.group_post(bt, gid, {"kind": "voice", "text": " "})
        # 表情回應：不增加序號（不算未讀），一人一個，可以換、可以取消
        seq_before = self.r.group_poll(at, gid, 0, 0)["seq"]
        self.r.group_react(bt, gid, {"seq": first, "emoji": "👍"})
        self.r.group_react(at, gid, {"seq": first, "emoji": "❤️"})
        self.clock.t += 2
        self.r.group_react(bt, gid, {"seq": first, "emoji": "😂"})
        g = self.r.group_poll(at, gid, voice, 0)
        self.assertEqual(g["seq"], seq_before)
        self.assertEqual(g["reacts"][str(first)], {b: "😂", a: "❤️"})
        self.r.group_react(at, gid, {"seq": first, "emoji": ""})
        self.assertEqual(self.r.group_poll(at, gid, voice, 0)["reacts"][str(first)], {b: "😂"})
        with self.assertRaises(talk.TalkError):
            self.r.group_react(at, gid, {"seq": first, "emoji": "💩"})
        with self.assertRaises(talk.TalkError):
            self.r.group_react(at, gid, {"seq": 999, "emoji": "👍"})
        # 已讀：只往前、不超過最新
        self.r.group_read(bt, gid, {"seq": reply})
        self.r.group_read(bt, gid, {"seq": 1})
        self.assertEqual(self.r.group_poll(at, gid, voice, 0)["reads"][b], reply)
        self.r.group_read(bt, gid, {"seq": 10_000})
        self.assertEqual(self.r.group_poll(at, gid, voice, 0)["reads"][b], seq_before)

    def test_three_member_receipts_reactions_and_recalled_quote(self):
        (a, at, _), (b, bt, _), (c, ct, _) = self._friends("A", "B", "C")
        gid = self.r.create_group(at, "QA", [b, c])["id"]
        self.r.group_answer(bt, gid, True)
        self.r.group_answer(ct, gid, True)
        seq = self.r.group_post(at, gid, {"text": "original"})["seq"]
        self.r.group_read(bt, gid, {"seq": seq})
        self.r.group_read(ct, gid, {"seq": seq})
        self.r.group_react(bt, gid, {"seq": seq, "emoji": "👍"})
        self.r.group_react(ct, gid, {"seq": seq, "emoji": "❤️"})
        snapshot = self.r.group_poll(at, gid, 0, 0)
        self.assertEqual([m for m in (b, c) if snapshot["reads"][m] == seq], [b, c])
        self.assertEqual(snapshot["reacts"][str(seq)], {b: "👍", c: "❤️"})
        reply = self.r.group_post(bt, gid, {"text": "reply", "re": seq})["seq"]
        self.r.group_recall(at, gid, {"seq": seq})
        msgs = {m["seq"]: m for m in self.r.group_poll(ct, gid, 0, 0)["msgs"]}
        self.assertEqual(msgs[reply]["re"], seq)
        self.assertEqual(msgs[seq]["kind"], "recalled")
        self.assertNotIn("text", msgs[seq])

    def test_group_poll_wakes_on_reaction(self):
        import threading
        (a, at, _), (b, bt, _) = self._friends("A", "B")
        gid = self.r.open_dm(at, b)["id"]
        first = self.r.group_post(at, gid, {"kind": "text", "text": "hi"})["seq"]
        out = {}
        real = self.r   # 假時鐘不會走：只有表情回應的通知能叫醒
        t = threading.Thread(target=lambda: out.update(real.group_poll(at, gid, first, 5)))
        t.start()
        import time as _t
        _t.sleep(0.2)
        real.group_react(bt, gid, {"seq": first, "emoji": "👍"})
        t.join(3)
        self.assertFalse(t.is_alive())
        self.assertEqual(out["reacts"][str(first)], {b: "👍"})

    def test_chat_push_only_targets_capable_other_members_without_content(self):
        (a, at, _), (b, bt, _), (c, ct, _) = self._friends("A", "B", "C")
        self.r.set_push(at, "fcm", "sender", chat=True)
        self.r.set_push(bt, "fcm", "receiver", chat=True)
        self.r.set_push(ct, "fcm", "old-android")
        self.r.set_push(bt, "apns", "ios-voip", chat=True)
        self.r.set_push(bt, "apns-chat", "ios-chat", chat=True)
        deliveries = []
        self.r.on_chat = deliveries.extend
        group = self.r.create_group(at, "Family", [b, c])
        self.r.group_answer(bt, group["id"], True)
        self.r.group_answer(ct, group["id"], True)
        dm = self.r.open_dm(at, b)
        self.assertTrue(all(payload["t"] == "group_invite" for _, payload in deliveries))
        deliveries.clear()  # Invitation delivery is distinct from the chat-message cases below.
        for conversation in (group, dm):
            for message in ({"text": "private contents"}, {"kind": "sticker", "sticker": "e:hi"}):
                sent = self.r.group_post(at, conversation["id"], message)
                self.assertEqual({target["t"] for target, _ in deliveries}, {"receiver", "ios-chat"})
                for _, payload in deliveries:
                    self.assertEqual(payload, {"t": "chat", "me": b, "gid": conversation["id"], "seq": sent["seq"]})
                deliveries.clear()
        # 視訊邀請：放進對話，推播多帶 k=video（手機顯示「邀請你視訊」），沒有其他內容
        sent = self.r.group_post(at, dm["id"], {"kind": "video"})
        self.assertEqual({target["t"] for target, _ in deliveries}, {"receiver", "ios-chat"})
        for _, payload in deliveries:
            self.assertEqual(payload, {"t": "chat", "me": b, "gid": dm["id"], "seq": sent["seq"], "k": "video",
                                       "at": self.r.group_poll(bt, dm["id"], sent["seq"] - 1, 0)["msgs"][-1]["at"]})
        self.assertEqual(self.r.group_poll(bt, dm["id"], sent["seq"] - 1, 0)["msgs"][-1]["kind"], "video")

    def test_video_end_marks_latest_invite_once_without_push(self):
        (a, at, _), (b, bt, _) = self._friends("A", "B")
        self.r.set_push(bt, "fcm", "receiver", chat=True)
        deliveries = []
        self.r.on_chat = deliveries.extend
        dm = self.r.open_dm(at, b)
        self.assertEqual(self.r.group_post(at, dm["id"], {"kind": "videoend", "state": "ended"}), {"seq": None})
        with self.assertRaises(talk.TalkError):
            self.r.group_post(at, dm["id"], {"kind": "videoend", "state": "weird"})
        invite = self.r.group_post(at, dm["id"], {"kind": "video"})
        deliveries.clear()
        end = self.r.group_post(bt, dm["id"], {"kind": "videoend", "state": "cancelled"})
        self.assertEqual(deliveries, [])
        msgs = self.r.group_poll(at, dm["id"], invite["seq"] - 1, 0)["msgs"]
        self.assertEqual(msgs[0]["state"], "cancelled")
        self.assertEqual((msgs[1]["kind"], msgs[1]["re"], msgs[1]["state"]), ("videoend", invite["seq"], "cancelled"))
        # 第二個結束（對方也送）不再改、不再多一則
        self.assertEqual(self.r.group_post(at, dm["id"], {"kind": "videoend", "state": "ended"}), {"seq": None})
        self.assertEqual(self.r.group_poll(at, dm["id"], end["seq"], 0)["msgs"], [])

    def test_video_invite_rings_ios_via_voip_only_when_app_supports_it(self):
        (a, at, _), (b, bt, _) = self._friends("A", "B")
        self.r.set_push(bt, "fcm", "android", chat=True)
        self.r.set_push(bt, "apns", "ios-voip", video=True)
        self.r.set_push(bt, "apns-chat", "ios-chat", chat=True, video=True)
        deliveries = []
        self.r.on_chat = deliveries.extend
        dm = self.r.open_dm(at, b)
        sent = self.r.group_post(at, dm["id"], {"kind": "video"})
        by = {target["t"]: payload for target, payload in deliveries}
        at_ = self.r.group_poll(bt, dm["id"], sent["seq"] - 1, 0)["msgs"][-1]["at"]
        self.assertEqual(set(by), {"android", "ios-voip"})   # iOS 一般通知不送（VoIP 那通會響）
        self.assertEqual(by["ios-voip"], {"t": "video", "me": b, "gid": dm["id"], "seq": sent["seq"], "at": at_,
                                          "from": a, "name": "A", "gname": None})
        self.assertEqual(by["android"]["k"], "video")
        # 一般文字訊息照舊走聊天推播
        deliveries.clear()
        self.r.group_post(at, dm["id"], {"text": "hi"})
        self.assertEqual({target["t"] for target, _ in deliveries}, {"android", "ios-chat"})
        # 舊版 iOS（沒說 video）：視訊邀請照舊是一般通知，不送 VoIP（舊 App 會報一通馬上掛掉的來電）
        self.r.set_push(bt, "apns", "ios-voip")
        self.r.set_push(bt, "apns-chat", "ios-chat", chat=True)
        deliveries.clear()
        self.r.group_post(at, dm["id"], {"kind": "video"})
        self.assertEqual({target["t"] for target, _ in deliveries}, {"android", "ios-chat"})

    def test_outbox_retry_and_recall_sync_without_content(self):
        (a, at, _), (b, bt, _), (_, ct, _) = self._friends("A", "B", "C")
        gid = self.r.open_dm(at, b)["id"]
        message = {"text": "fixture original", "client": "a" * 32}
        sent = self.r.group_post(at, gid, message)
        seq = sent["seq"]
        self.assertEqual(self.r.group_post(at, gid, message), sent)
        with self.assertRaises(talk.TalkError):
            self.r.group_recall(bt, gid, {"seq": seq})
        with self.assertRaises(talk.TalkError):
            self.r.group_recall(ct, gid, {"photo": "b" * 32})
        self.r.group_recall(at, gid, {"seq": seq})
        self.r.group_recall(at, gid, {"seq": seq})
        self.assertEqual(self.r.group_post(at, gid, message), sent)
        unseen = self.r.group_poll(bt, gid, seq, 0)["msgs"]
        self.assertEqual([(m["kind"], m["who"], m["from"]) for m in unseen], [("recall", f"msg:{seq}", a)])
        history = self.r.group_poll(bt, gid, 0, 0)["msgs"]
        recalled = next(m for m in history if m["seq"] == seq)
        self.assertEqual(recalled["kind"], "recalled")
        self.assertNotIn("text", recalled)
        photo = "b" * 32
        self.r.group_recall(at, gid, {"photo": photo})
        self.r.group_recall(at, gid, {"photo": photo})
        events = self.r.group_poll(bt, gid, unseen[-1]["seq"], 0)["msgs"]
        self.assertEqual([(m["who"], m["from"]) for m in events], [(f"photo:{photo}", a)])
        self.assertNotIn("text", events[0])

    def test_photo_wake_is_member_scoped_and_deduplicated(self):
        (a, at, _), (b, bt, _), (c, ct, _) = self._friends("A", "B", "C")
        self.r.set_push(bt, "apns-chat", "ios-chat", chat=True, photo=True)
        self.r.set_push(bt, "apns", "ios-voip", photo=True)
        self.r.set_push(bt, "fcm", "android", photo=True)
        deliveries = []
        self.r.on_chat = deliveries.extend
        gid = self.r.open_dm(at, b)["id"]
        body = {"to": b, "photo": "f" * 32}
        with self.assertRaises(talk.TalkError):
            self.r.group_photo_wake(ct, gid, body)
        self.assertEqual(self.r.group_photo_wake(at, gid, body), {"queued": True})
        self.assertEqual(self.r.group_photo_wake(at, gid, body), {"queued": True})
        by_token = {target["t"]: payload for target, payload in deliveries}
        self.assertEqual(len(deliveries), 2)
        self.assertEqual(set(by_token), {"ios-chat", "android"})
        self.assertEqual(by_token["ios-chat"], {**by_token["android"], "from": a})

    def test_photo_preview_and_manual_request_are_scoped(self):
        import base64
        (a, at, _), (b, bt, _), (_, ct, _) = self._friends("A", "B", "C")
        group = self.r.open_dm(at, b)["id"]
        self.r.set_push(at, "fcm", "sender", photo=True)
        self.r.set_push(bt, "fcm", "receiver", photo=True)
        pushes = []
        self.r.on_chat = pushes.extend
        photo = "c" * 32
        preview = base64.b64encode(b"\xff\xd8fixture\xff\xd9").decode()
        self.r.group_photo_wake(at, group, {"to": b, "photo": photo, "preview": preview})
        self.assertEqual(pushes[-1][1]["preview"], preview)
        self.assertNotIn("preview", self.r.groups[group]["photo_offers"][-1])
        payload = {"from": a, "photo": photo}
        self.assertNotIn("photo_status", self.r.group_direct_poll(at, group))
        with self.assertRaises(talk.TalkError):
            self.r.group_photo_status(ct, group, {**payload, "status": "preview"})
        self.r.group_photo_status(bt, group, {**payload, "status": "preview"})
        self.assertNotIn("photo_status", self.r.group_direct_poll(bt, group))
        rows = self.r.group_direct_poll(at, group)["photo_status"]
        self.assertEqual(rows, [{"to": b, "photo": photo, "preview": True, "decision": ""}])
        self.r.group_photo_status(bt, group, {**payload, "status": "paused"})
        self.assertEqual(self.r.group_direct_poll(at, group)["photo_status"][0]["decision"], "paused")
        self.r.group_photo_status(bt, group, {**payload, "status": "requested"})
        with self.assertRaises(talk.TalkError):
            self.r.group_photo_request(ct, group, {"from": a, "photo": photo})
        self.assertTrue(self.r.group_photo_request(bt, group, {"from": a, "photo": photo})["queued"])
        self.assertEqual(pushes[-1][1], {"t": "photo_request", "me": a, "gid": group, "photo": photo})
        self.r.group_photo_status(bt, group, {**payload, "status": "declined"})
        self.r.group_photo_status(bt, group, {**payload, "status": "requested"})
        self.assertEqual(self.r.group_direct_poll(at, group)["photo_status"][0]["decision"], "declined")
        with self.assertRaises(talk.TalkError):
            self.r.group_photo_request(bt, group, payload)
        self.r.group_recall(at, group, {"photo": photo})
        with self.assertRaises(talk.TalkError):
            self.r.group_photo_request(bt, group, {"from": a, "photo": photo})

    def test_photo_wake_only_addresses_the_recipient_once_and_contains_no_photo(self):
        (a, at, _), (b, bt, _), (c, ct, _) = self._friends("A", "B", "C")
        group = self.r.open_dm(at, b)["id"]
        self.r.set_push(bt, "fcm", "background-photo", photo=True)
        self.r.set_push(bt, "fcm", "older", chat=True)
        photo = "a" * 32
        deliveries = []
        self.r.on_chat = deliveries.extend
        body = {"to": b, "photo": photo, "data": "never queued"}
        self.assertTrue(self.r.group_photo_wake(at, group, body)["queued"])
        self.assertTrue(self.r.group_photo_wake(at, group, body)["queued"])
        self.assertEqual(len(deliveries), 1)
        target, payload = deliveries[0]
        self.assertEqual(target["t"], "background-photo")
        self.assertEqual(payload, {"t": "photo_wake", "me": b, "gid": group, "photo": photo})
        with self.assertRaises(talk.TalkError):
            self.r.group_photo_wake(at, group, {**body, "to": c})

    def test_group_create_post_poll(self):
        (a, at, _), (b, bt, _), (c, ct, _) = self._friends("A", "B", "C")
        g = self.r.create_group(at, "家人", [b, c])
        self.assertEqual([m["id"] for m in g["members"]], [a])               # 其他人要接受邀請
        self.assertEqual({m["id"] for m in g["invited"]}, {b, c})
        with self.assertRaises(talk.TalkError):
            self.r.group_poll(bt, g["id"], 0, 0)                               # 還沒接受看不到
        self.assertEqual([x["id"] for x in self.r.presence(bt, [])["group_invites"]], [g["id"]])
        self.r.group_answer(bt, g["id"], True); self.r.group_answer(ct, g["id"], True)
        self.r.group_post(at, g["id"], {"kind": "text", "text": "晚安"})
        self.r.group_post(bt, g["id"], {"kind": "sticker", "sticker": "e:👍"})
        self.r.group_post(ct, g["id"], {"kind": "location", "lat": 25.0330, "lon": 121.5654, "acc": 12.7, "place": "台北101"})
        got = self.r.group_poll(ct, g["id"], 0, 0)
        kinds = [m["kind"] for m in got["msgs"] if m["kind"] not in ("invite", "join")]
        self.assertEqual(kinds, ["created", "text", "sticker", "location"])
        self.assertEqual([m for m in got["msgs"] if m["kind"] == "text"][0]["lang"], "zh-TW")         # 帶說話者的語言（收的人翻譯用）
        self.assertEqual(got["msgs"][-1]["acc"], 12)
        self.assertEqual(self.r.presence(bt, [])["groups"][g["id"]]["seq"], got["seq"])
        with self.assertRaises(talk.TalkError):
            self.r.group_post(at, g["id"], {"kind": "photo"})     # 不收照片
        with self.assertRaises(talk.TalkError):
            self.r.group_post(at, g["id"], {"kind": "location", "lat": 99, "lon": 0})

    def test_admin_activity_tracks_group_viewers_and_expires(self):
        (_, at, _), (b, bt, _) = self._friends("A", "B")
        group = self.r.create_group(at, "家人", [b])
        self.r.group_answer(bt, group["id"], True)
        self.r.group_post(at, group["id"], {"kind": "text", "text": "private fixture"})
        self.r.group_poll(bt, group["id"], 0, 0)
        call = self.r.group_call(at, group["id"])
        joined = self.r.join(call["room"], call["code"], "B", "zh", contact=bt)
        activity = self.r.admin_activity()
        self.assertEqual(activity["calls"], [
            {"id": call["room"], "group_name": "家人", "participants": ["A", "B"]},
        ])
        self.assertEqual(activity["group_chats"], [
            {"id": group["id"], "name": "家人", "direct": False, "participants": ["B"]},
        ])
        self.assertEqual({u["name"] for u in activity["online_users"]}, {"A", "B"})
        self.clock.t += talk.GROUP_ACTIVITY_SECONDS + 1
        self.assertEqual(self.r.admin_activity()["group_chats"], [])
        self.assertEqual(len(self.r.admin_activity()["calls"]), 1)
        self.clock.t += talk.ONLINE_SECONDS
        self.assertEqual(self.r.admin_activity(), {"calls": [], "group_chats": [], "online_users": []})
        self.assertTrue(all(not person["online"] for person in self.r.admin_activity(people=True)))
        self.r.poll(call["room"], joined["token"], 0, 0)
        self.assertEqual(self.r.admin_activity()["calls"][0]["participants"], ["B"])

    def test_admin_end_call_leaves_group_messages_and_membership(self):
        (_, at, _), (b, bt, _) = self._friends("A", "B")
        group = self.r.create_group(at, "家人", [b])
        self.r.group_answer(bt, group["id"], True)
        self.r.group_post(at, group["id"], {"kind": "text", "text": "keep this"})
        call = self.r.group_call(at, group["id"])
        joined = self.r.join(call["room"], call["code"], "B", "zh", contact=bt)
        self.assertEqual(self.r.admin_end_call(call["room"]), {"ended": True})
        self.assertEqual(self.r.admin_activity()["calls"], [])
        self.assertTrue(self.r.poll(call["room"], joined["token"], 0, 0)["ended"])
        with self.assertRaises(talk.TalkError) as closed:
            self.r.admin_end_call(call["room"])
        self.assertEqual(closed.exception.code, 404)
        messages = self.r.group_poll(bt, group["id"], 0, 0)["msgs"]
        self.assertIn("keep this", [message.get("text") for message in messages])

    def test_group_only_friends_and_members(self):
        (a, at, _), (b, bt, _), (c, ct, _) = self._friends("A", "B", "C")
        with self.assertRaises(talk.TalkError):
            self.r.create_group(bt, "x", [c])                     # B 跟 C 不是好友
        g = self.r.create_group(at, "g", [b])
        self.r.group_answer(bt, g["id"], True)
        with self.assertRaises(talk.TalkError) as e:
            self.r.group_poll(ct, g["id"], 0, 0)                  # 不是成員看不到
        self.assertEqual(e.exception.code, 404)
        self.r.group_add(at, g["id"], [c])
        self.r.group_answer(ct, g["id"], True)
        self.assertEqual(len(self.r.group_poll(ct, g["id"], 0, 0)["members"]), 3)
        self.r.group_leave(bt, g["id"])
        with self.assertRaises(talk.TalkError):
            self.r.group_post(bt, g["id"], {"kind": "text", "text": "hi"})
        many = self._friends("Z", "1", "2", "3", "4", "5", "6")
        with self.assertRaises(talk.TalkError):
            self.r.create_group(many[0][1], "大", [m[0] for m in many[1:]])   # 超過 6 人

    def test_group_keep_7_days_and_call_rings_all(self):
        (a, at, _), (b, bt, _), (c, ct, _) = self._friends("A", "B", "C")
        g = self.r.create_group(at, "工作", [b, c])
        self.r.group_answer(bt, g["id"], True); self.r.group_answer(ct, g["id"], True)
        self.r.group_post(at, g["id"], {"kind": "text", "text": "舊的"})
        self.clock.t += talk.GROUP_KEEP + 10
        self.r.group_post(at, g["id"], {"kind": "text", "text": "新的"})
        texts = [m.get("text") for m in self.r.group_poll(bt, g["id"], 0, 0)["msgs"]]
        self.assertEqual(texts, ["新的"])
        call = self.r.group_call(bt, g["id"], "B", "ja-JP")
        for tok in (at, ct):
            ring = self.r.presence(tok, [])["calls"][-1]
            self.assertTrue(ring["live"])
            self.assertEqual((ring["group"], ring["gname"]), (g["id"], "工作"))
        self.assertNotIn(call["room"], [x["room"] for x in self.r.presence(bt, [])["calls"]])   # 自己不響
        j = self.r.join(call["room"], call["code"], "A", "zh-TW", contact=at)
        self.assertEqual(len(j["members"]), 2)
        self.assertEqual(self.r.group_poll(ct, g["id"], 0, 0)["msgs"][-1]["kind"], "call")

    def test_group_survives_restart(self):
        import os, tempfile
        p = os.path.join(tempfile.mkdtemp(), "c.json")
        self.r = make_rooms(clock=self.clock, contacts_path=p)
        (a, at, _), (b, bt, _) = self._friends("A", "B")
        g = self.r.create_group(at, "g", [b])
        self.r.group_answer(bt, g["id"], True)
        self.r.group_post(at, g["id"], {"kind": "text", "text": "留著"})
        r2 = make_rooms(clock=self.clock, contacts_path=p)
        self.assertEqual(r2.group_poll(bt, g["id"], 0, 0)["msgs"][-1]["text"], "留著")

    def test_group_decline_and_invited_not_rung(self):
        (a, at, _), (b, bt, _), (c, ct, _) = self._friends("A", "B", "C")
        g = self.r.create_group(at, "g", [b, c])
        self.r.group_answer(bt, g["id"], True)
        self.r.group_answer(ct, g["id"], False)
        self.assertEqual(self.r.presence(ct, [])["group_invites"], [])
        with self.assertRaises(talk.TalkError):
            self.r.group_answer(ct, g["id"], True)              # 拒絕過就沒有邀請了
        self.r.group_add(at, g["id"], [c])                      # 可以再邀
        self.r.group_call(at, g["id"], "A", "zh")
        self.assertEqual(len(self.r.presence(bt, [])["calls"]), 1)
        self.assertEqual(self.r.presence(ct, [])["calls"], [])  # 還沒接受的不響
        kinds = [m["kind"] for m in self.r.group_poll(at, g["id"], 0, 0)["msgs"]]
        self.assertIn("decline", kinds)

    def test_group_owner_removes_member_or_invite(self):
        (a, at, _), (b, bt, _), (c, ct, _) = self._friends("A", "B", "C")
        g = self.r.create_group(at, "g", [b, c])
        self.r.group_answer(bt, g["id"], True)
        with self.assertRaises(talk.TalkError):
            self.r.group_remove(bt, g["id"], a)                 # 不是建立者不能移除
        with self.assertRaises(talk.TalkError):
            self.r.group_remove(at, g["id"], a)                 # 自己要用退出
        g2 = self.r.group_remove(at, g["id"], c)                # 收回邀請
        self.assertEqual(g2["invited"], [])
        self.assertEqual(self.r.presence(ct, [])["group_invites"], [])
        g3 = self.r.group_remove(at, g["id"], b)                # 移出成員
        self.assertEqual([m["id"] for m in g3["members"]], [a])
        with self.assertRaises(talk.TalkError):
            self.r.group_poll(bt, g["id"], 0, 0)                # 被移出就看不到
        self.assertNotIn(g["id"], self.r.presence(bt, [])["groups"])
        msgs = self.r.group_poll(at, g["id"], 0, 0)["msgs"]
        self.assertEqual([m.get("who") for m in msgs if m["kind"] == "remove"], [c, b])

    def test_group_text_carries_its_language(self):
        (a, at, _), (b, bt, _) = self._friends("A", "B")
        d = self.r.open_dm(at, b)
        self.r.group_post(at, d["id"], {"kind": "text", "text": "hola", "lang": "es"})
        self.r.group_post(at, d["id"], {"kind": "text", "text": "hi", "lang": "bad lang!"})
        self.r.group_post(at, d["id"], {"kind": "text", "text": "嗨"})
        msgs = self.r.group_poll(bt, d["id"], 0, 0)["msgs"]
        mine = self.r.contacts[a].get("lang", "")
        self.assertEqual([m["lang"] for m in msgs[-3:]], ["es", mine, mine])   # 不合格式、沒給 → 設定的說話語言

    def test_push_on_ring_unless_app_in_front(self):
        import threading
        (a, at, _), (b, bt, _), (c, ct, _) = self._friends("A", "B", "C")
        sent, done = [], threading.Event()
        self.r.on_ring = lambda jobs: (sent.extend(jobs), done.set())
        self.r.set_push(bt, "apns", "ab" * 32, "sandbox")
        self.r.set_push(bt, "fcm", "fcm-b", None)
        # 同一個 token 換人登記 → 只屬於新的人
        self.r.set_push(ct, "fcm", "fcm-b", None)
        self.assertEqual([t["p"] for t in self.r.contacts[b]["push"]], ["apns"])
        with self.assertRaises(talk.TalkError):
            self.r.set_push(bt, "sms", "x")
        # B 不在前面 → 打給 B 會推播（帶來電的資料，不帶通話內容）
        call = self.r.call(at, b, "A", "zh-TW")
        self.assertTrue(done.wait(2))
        target, payload = sent[0]
        self.assertEqual((target["p"], target["env"]), ("apns", "sandbox"))
        self.assertEqual((payload["t"], payload["me"], payload["room"], payload["from"]), ("ring", b, call["room"], a))
        self.assertEqual(payload["code"], self.r.presence(bt, [])["calls"][0]["code"])
        # B 的 App 在前面長輪詢 → 不推播（直接從長輪詢收到）
        sent.clear(); done.clear()
        self.r.leave(call["room"], call["token"])
        self.r.presence(bt, [], fg=True)
        self.clock.t += talk.CALL_GAP + 1
        self.r.call(at, b, "A", "zh-TW")
        self.assertFalse(done.wait(0.3))
        # B 說到背景了 → 又會推播；群組通話也會
        self.r.presence(bt, [], fg=False)
        g = self.r.create_group(at, "家", [b])
        self.r.group_answer(bt, g["id"], True)
        self.clock.t += talk.CALL_GAP + 1
        self.r.group_call(at, g["id"], "A", "zh-TW")
        self.assertTrue(done.wait(2))
        self.assertEqual(sent[0][1]["gname"], "家")
        # 推播服務說 token 失效 → 刪掉；token 空 = 取消；存檔重開還在
        self.r.drop_push("ab" * 32)
        self.assertEqual(self.r.contacts[b]["push"], [])
        self.r.set_push(ct, "fcm", "", None)
        self.assertEqual(self.r.contacts[c]["push"], [])
        self.r.set_push(bt, "fcm", "fcm-b2", "prod")
        r2 = make_rooms(clock=self.clock, contacts_path=self.path)
        self.assertEqual(r2.contacts[b]["push"][0]["t"], "fcm-b2")

    def test_photo_relay_is_member_scoped_and_deleted_after_ack(self):
        import base64
        (a, at, _), (b, bt, _), (c, ct, _) = self._friends("A", "B", "C")
        gid = self.r.open_dm(at, b)["id"]
        pk = base64.b64encode(b"" + b"k" * 64).decode()
        with self.assertRaises(talk.TalkError):
            self.r.set_device_key(bt, base64.b64encode(b"short").decode())
        self.r.set_device_key(bt, pk)
        self.assertEqual(self.r.group_keys(at, gid), {"keys": {b: pk}})
        photo = "d" * 32
        sealed = talk.RELAY_MAGIC + b"x" * 200
        pushes = []
        self.r.on_chat = pushes.extend
        self.r.set_push(bt, "fcm", "b-phone", photo=True)
        with self.assertRaises(talk.TalkError):
            self.r.group_relay_put(at, gid, b, photo, b"not sealed" * 20)     # 不是 DP1 密文
        with self.assertRaises(talk.TalkError):
            self.r.group_relay_put(ct, gid, b, photo, sealed)                 # 不是成員
        self.r.group_relay_put(at, gid, b, photo, sealed)
        self.assertEqual(pushes[-1][1], {"t": "photo_relay", "me": b, "gid": gid, "photo": photo, "from": a})
        poll = self.r.group_direct_poll(bt, gid)
        self.assertEqual(poll["relay_photos"], [{"from": a, "photo": photo, "size": len(sealed)}])
        self.assertNotIn("relay_photos", self.r.group_direct_poll(at, gid))   # 發件人看不到別人的
        with self.assertRaises(talk.TalkError):
            self.r.group_relay_get(at, gid, a, photo)                          # 只有收件人取得到
        self.assertEqual(self.r.group_relay_get(bt, gid, a, photo), sealed)
        self.r.group_relay_ack(bt, gid, {"from": a, "photo": photo})
        with self.assertRaises(talk.TalkError):
            self.r.group_relay_get(bt, gid, a, photo)                          # 取走後刪掉
        self.assertEqual(self.r.group_direct_poll(at, gid)["relay_acks"], [{"to": b, "photo": photo}])
        self.assertNotIn("relay_acks", self.r.group_direct_poll(at, gid))     # 只回一次
        # 48 小時沒人取就刪
        self.r.group_relay_put(at, gid, b, "e" * 32, sealed)
        self.clock.t += talk.RELAY_KEEP + 1
        self.assertNotIn("relay_photos", self.r.group_direct_poll(bt, gid))
        # 存檔模式：檔案權限、重開主機還在
        self.r.group_relay_put(at, gid, b, "f" * 32, sealed)
        r2 = make_rooms(clock=self.clock, contacts_path=self.path)
        self.assertEqual(r2.group_relay_get(bt, gid, a, "f" * 32), sealed)

    def test_dm_is_fixed_per_pair(self):
        (a, at, _), (b, bt, _), (c, ct, _) = self._friends("A", "B", "C")
        d1 = self.r.open_dm(at, b)
        self.assertTrue(d1["dm"])
        self.assertEqual({m["id"] for m in d1["members"]}, {a, b})   # 一對一不用邀請
        self.assertEqual(self.r.open_dm(bt, a)["id"], d1["id"])        # 兩邊打開是同一間
        self.r.group_post(bt, d1["id"], {"kind": "sticker", "sticker": "e:👋"})
        self.assertEqual(self.r.group_poll(at, d1["id"], 0, 0)["msgs"][-1]["sticker"], "e:👋")
        with self.assertRaises(talk.TalkError):
            self.r.open_dm(bt, c)                                       # B、C 不是好友
        with self.assertRaises(talk.TalkError):
            self.r.group_add(at, d1["id"], [c])                         # 一對一不能加人
        self.assertTrue(self.r.presence(at, [])["groups"][d1["id"]]["dm"])

    def test_group_invite_push_targets_pending_invitees_and_no_duplicates(self):
        (_, at, _), (b, bt, _), (c, ct, _) = self._friends("A", "B", "C")
        deliveries = []
        self.r.on_chat = deliveries.extend
        self.r.set_push(bt, "fcm", "synthetic-b", chat=True)
        self.r.set_push(ct, "fcm", "synthetic-c", chat=True)
        group = self.r.create_group(at, "simulation", [b])
        self.assertEqual(len(deliveries), 1)
        payload = deliveries[0][1]
        self.assertEqual(payload["t"], "group_invite")
        self.assertEqual(payload["me"], b)
        self.assertEqual(payload["gid"], group["id"])
        self.assertNotIn("name", payload)
        self.r.group_add(at, group["id"], [b])
        self.assertEqual(len(deliveries), 1)
        self.r.group_add(at, group["id"], [c])
        self.assertEqual(len(deliveries), 2)
        self.assertEqual(deliveries[-1][1]["me"], c)
        self.assertGreater(deliveries[-1][1]["seq"], payload["seq"])

if __name__ == "__main__":
    unittest.main()
