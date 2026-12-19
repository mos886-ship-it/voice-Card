"""A26 account_calls 單元測試：狀態機（ringing→active→ended/declined/cancelled/missed）、訊號 TTL／上限／廣播。"""
import unittest
import account_calls as ac


class FakeClock:
    def __init__(self):
        self.now = 1000.0

    def __call__(self):
        return self.now


class AccountCallsTest(unittest.TestCase):
    def setUp(self):
        self.clock = FakeClock()
        self.calls = ac.AccountCalls(clock=self.clock)

    def _dm(self):
        return self.calls.create("A", "阿明", "dm", to="B", to_name="阿花", video=False)

    def test_dm_answer_hangup_and_missed(self):
        c = self._dm()
        self.assertEqual(c["state"], "ringing")
        self.assertEqual(c["expires_at"] - c["created_at"], 60000)
        self.assertEqual([m["state"] for m in c["members"]], ["joined", "ringing"])
        self.assertEqual(len(self.calls.presence("B", 0, [])["calls"]), 1)
        self.clock.now += 61
        got = self.calls.get("B", c["id"])
        self.assertEqual(got["state"], "missed")
        with self.assertRaises(ac.CallError) as e:
            self.calls.action("B", c["id"], "answer")
        self.assertEqual(e.exception.code, 409)

    def test_dm_decline_and_cancel(self):
        c = self._dm()
        with self.assertRaises(ac.CallError) as e:
            self.calls.action("A", c["id"], "decline")
        self.assertEqual(e.exception.code, 409)
        d = self.calls.action("B", c["id"], "decline")
        self.assertEqual(d["state"], "declined")
        c2 = self._dm()
        with self.assertRaises(ac.CallError) as e:
            self.calls.action("B", c2["id"], "cancel")
        self.assertEqual(e.exception.code, 403)
        out = self.calls.action("A", c2["id"], "cancel")
        self.assertEqual(out["state"], "cancelled")
        self.assertEqual([m["state"] for m in out["members"]], ["joined", "left"])

    def test_group_flow_and_end_when_last_leaves(self):
        g = self.calls.create("A", "阿明", "group", gid="g1",
                              members=[{"contact": "A", "name": "阿明"},
                                       {"contact": "B", "name": "阿花"},
                                       {"contact": "C", "name": "阿弟"}], video=False)
        gid = g["id"]
        self.assertEqual(g["kind"], "group")
        b = self.calls.action("B", gid, "answer")
        self.assertEqual(b["state"], "active")
        c = self.calls.action("C", gid, "decline")
        self.assertEqual(c["state"], "active")
        b2 = self.calls.action("B", gid, "hangup")
        self.assertEqual(b2["state"], "active")
        a2 = self.calls.action("A", gid, "hangup")
        self.assertEqual(a2["state"], "ended")
        # 全拒接 → ended
        g2 = self.calls.create("A", "阿明", "group", gid="g1",
                               members=[{"contact": "A"}, {"contact": "B"}, {"contact": "C"}])
        self.calls.action("B", g2["id"], "decline")
        out = self.calls.action("C", g2["id"], "decline")
        self.assertEqual(out["state"], "ended")
        # 群組第二人接聽：call 已 active，其他 ringing 成員仍可 answer
        g3 = self.calls.create("A", "阿明", "group", gid="g3",
                               members=[{"contact": "A"}, {"contact": "B"}, {"contact": "C"}])
        self.calls.action("B", g3["id"], "answer")
        out3 = self.calls.action("C", g3["id"], "answer")
        self.assertEqual(out3["state"], "active")
        self.assertEqual({m["contact"]: m["state"] for m in out3["members"]},
                         {"A": "joined", "B": "joined", "C": "joined"})

    def test_signals_ttl_cap_and_broadcast(self):
        c = self._dm()
        res = self.calls.signal("A", c["id"], "B", {"type": "offer", "sdp": "v=0"})
        self.assertTrue(res["ok"])
        self.assertEqual(len(self.calls.signals("B", c["id"], 0, 0)["signals"]), 1)
        self.assertEqual(self.calls.signals("A", c["id"], 0, 0)["signals"], [])
        # 廣播只限群組
        with self.assertRaises(ac.CallError) as e:
            self.calls.signal("A", c["id"], "*", {"type": "caption", "text": "hi"})
        self.assertEqual(e.exception.code, 400)
        # 自己 / 非成員 / 壞格式
        with self.assertRaises(ac.CallError):
            self.calls.signal("A", c["id"], "A", {"type": "bye"})
        with self.assertRaises(ac.CallError):
            self.calls.signal("A", c["id"], "Z", {"type": "bye"})
        with self.assertRaises(ac.CallError):
            self.calls.signal("A", c["id"], "B", {"type": "caption", "text": "x" * 501})
        # A27 ptt 訊號（start/stop；壞 state 400）
        pr = self.calls.signal("A", c["id"], "B", {"type": "ptt", "state": "start"})
        self.assertTrue(pr["ok"])
        with self.assertRaises(ac.CallError) as e:
            self.calls.signal("A", c["id"], "B", {"type": "ptt", "state": "hold"})
        self.assertEqual(e.exception.code, 400)
        # A28 reaction 訊號（6 個 id 白名單）
        rr = self.calls.signal("A", c["id"], "B", {"type": "reaction", "id": "heart"})
        self.assertTrue(rr["ok"])
        with self.assertRaises(ac.CallError) as e:
            self.calls.signal("A", c["id"], "B", {"type": "reaction", "id": "bogus"})
        self.assertEqual(e.exception.code, 400)
        with self.assertRaises(ac.CallError) as e:
            self.calls.signal("A", c["id"], "B", {"type": "reaction"})
        self.assertEqual(e.exception.code, 400)
        # A29 board 訊號（show／image／mark／clear／end 驗證）
        br = self.calls.signal("A", c["id"], "B", {"type": "board", "op": "show", "board": "bd1",
                                                    "page": "p1", "i": 0, "n": 2})
        self.assertTrue(br["ok"])
        br2 = self.calls.signal("A", c["id"], "B", {"type": "board", "op": "image", "board": "bd1",
                                                     "page": "p1", "i": 0, "n": 2, "d": "QUJD" * 10})
        self.assertTrue(br2["ok"])
        br3 = self.calls.signal("A", c["id"], "B", {"type": "board", "op": "mark", "board": "bd1",
                                                     "page": "p1", "x": 0.1, "y": 0.2, "u": 0.3, "v": 0.4})
        self.assertTrue(br3["ok"])
        self.assertTrue(self.calls.signal("A", c["id"], "B", {"type": "board", "op": "clear", "board": "bd1"})["ok"])
        self.assertTrue(self.calls.signal("A", c["id"], "B", {"type": "board", "op": "end", "board": "bd1"})["ok"])
        for bad in ({"type": "board", "op": "nope", "board": "bd1"},
                    {"type": "board", "op": "show", "board": ""},
                    {"type": "board", "op": "image", "board": "bd1", "d": "x" * 70000},
                    {"type": "board", "op": "image", "board": "bd1", "i": 2, "n": 2, "d": "QUJD"},
                    {"type": "board", "op": "mark", "board": "bd1", "x": "bad"},
                    {"type": "board", "op": "show", "board": "bd1", "i": "x"}):
            with self.assertRaises(ac.CallError) as e:
                self.calls.signal("A", c["id"], "B", bad)
            self.assertEqual(e.exception.code, 400)
        # 上限 256（丟最舊）
        for i in range(260):
            self.calls.signal("A", c["id"], "B", {"type": "candidate", "c": f"c{i}"})
        q = self.calls.signals("B", c["id"], 0, 0)["signals"]
        self.assertEqual(len(q), 256)
        self.assertEqual(q[-1]["signal"]["c"], "c259")
        # TTL 60 秒
        self.clock.now += 61
        self.assertEqual(self.calls.signals("B", c["id"], 0, 0)["signals"], [])
        # 群組 caption 廣播只給其他 joined
        c2 = self.calls.create("A", "阿明", "group", gid="g2",
                               members=[{"contact": "A"}, {"contact": "B"}, {"contact": "C"}])
        self.calls.action("B", c2["id"], "answer")
        self.calls.signal("A", c2["id"], "*", {"type": "caption", "text": "你好", "lang": "zh"})
        sb = self.calls.signals("B", c2["id"], 0, 0)["signals"]
        sc = self.calls.signals("C", c2["id"], 0, 0)["signals"]
        sa = self.calls.signals("A", c2["id"], 0, 0)["signals"]
        self.assertEqual(len(sb), 1)
        self.assertEqual(len(sc), 1)
        self.assertEqual(sa, [])


if __name__ == "__main__":
    unittest.main()
