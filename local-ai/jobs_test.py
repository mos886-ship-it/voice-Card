"""jobs.py 的測試（不用模型，哪台電腦都能跑）：python jobs_test.py"""
import json
import os
import tempfile
import threading
import time
import unittest
from unittest.mock import patch

import jobs as J


def write_bytes(data):
    def w(path):
        with open(path, "wb") as f:
            f.write(data)
    return w


class JobsTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.ran = []

        def run(j, path):
            with open(path, "rb") as f:
                body = f.read()
            with open(path + ".wav", "wb") as f:   # 跟 server.to_wav 一樣在旁邊產生轉檔
                f.write(body)
            if body == b"boom":
                raise RuntimeError("壞掉了")
            self.ran.append((j["dev"], body.decode()))
            return {"text": "TITLE: " + body.decode(), "model": "local-test|x"}
        self.run = run
        self.q = J.Jobs(self.tmp.name, run, log=lambda *_: None)

    def tearDown(self):
        self.tmp.cleanup()

    def add(self, dev, name, duration=60):
        return self.q.submit(dev, {"size": len(name), "kind": "meeting", "duration": duration}, write_bytes(name.encode()))

    def test_remote_expiry_reassigns_same_id_and_rejects_old_result(self):
        job = self.add("A", "report")
        with patch.object(J.time, "monotonic", return_value=10):
            jid, old = self.q.claim_remote("first", 5)
        self.assertEqual(jid, job["id"])
        with patch.object(J.time, "monotonic", return_value=15):
            self.assertIsNone(self.q.remote_input(jid, "first", old))
            self.assertFalse(self.q.finish_remote(jid, "first", old, text="stale", model="remote"))
            self.assertFalse(self.q.release_remote(jid, "first", old))
            self.assertEqual(self.q.recover_expired({jid: ["second"]}, 5, reserve=False), [(jid, None, None)])
            new_id, new = self.q.claim_remote("second", 5)
            self.assertEqual(new_id, jid)
            self.assertFalse(self.q.release_remote(jid, "first", old))
            self.assertIsNone(self.q.remote_input(jid, "first", new))
            with self.q.remote_input(jid, "second", new) as input_file:
                self.assertEqual(input_file.read(), b"report")
            self.assertTrue(self.q.finish_remote(jid, "second", new, text="fresh", model="remote"))
            self.assertFalse(self.q.finish_remote(jid, "second", new, text="duplicate", model="remote"))
        self.assertEqual(self.q.view(job)["text"], "fresh")
        self.assertEqual(self.q.stats["ratio"], 0.5)

    def test_heartbeat_extends_only_active_lease(self):
        job = self.add("A", "heartbeat")
        with patch.object(J.time, "monotonic", return_value=10):
            jid, token = self.q.claim_remote("worker", 5)
        self.assertEqual(jid, job["id"])
        with patch.object(J.time, "monotonic", return_value=14):
            self.assertFalse(self.q.heartbeat_remote(jid, "other", token, 10))
            self.assertTrue(self.q.heartbeat_remote(jid, "worker", token, 10))
            self.assertTrue(self.q.heartbeat_remote(jid, "worker", token, 1))
        with patch.object(J.time, "monotonic", return_value=15):
            self.assertEqual(self.q.recover_expired({}, 5), [])
        with patch.object(J.time, "monotonic", return_value=24):
            self.assertFalse(self.q.heartbeat_remote(jid, "worker", token, 10))
            self.assertEqual(self.q.recover_expired({}, 5), [(jid, None, None)])
            self.assertIsNone(self.q.claim_remote("other", 5))
        self.assertTrue(self.q.run_next(block=False))
        self.assertEqual(self.q.view(job)["text"], "TITLE: heartbeat")

    def test_expiry_reassigns_until_budget_then_local_text(self):
        job = self.q.submit("A", {"text_input": True}, write_bytes(b"meeting notes"))
        jid = job["id"]
        with patch.object(J.time, "monotonic", return_value=10):
            _, first = self.q.claim_remote("first", 5)
        prior = "first", first
        for now, worker in [(15, "second"), (20, "third")]:
            with patch.object(J.time, "monotonic", return_value=now):
                [(reissued, assignee, token)] = self.q.recover_expired({jid: [prior[0], worker]}, 5)
                self.assertEqual((reissued, assignee), (jid, worker))
                self.assertFalse(self.q.finish_remote(jid, *prior, text="stale", model="remote"))
                self.assertFalse(self.q.run_next(block=False))
                with self.q.remote_input(jid, assignee, token) as source:
                    self.assertEqual(source.read(), b"meeting notes")
                prior = assignee, token
        with patch.object(J.time, "monotonic", return_value=25):
            self.assertEqual(self.q.recover_expired({jid: ["fourth"]}, 5), [(jid, None, None)])
            self.assertIsNone(self.q.claim_remote("fourth", 5))
        recovered = J.Jobs(self.tmp.name, self.run, log=lambda *_: None)
        self.assertIsNone(recovered.claim_remote("fourth", 5))
        self.assertTrue(recovered.run_next(block=False))
        result = recovered.view(recovered.get(jid, "A"))
        self.assertEqual((result["id"], result["text"], result["purged"]), (jid, "TITLE: meeting notes", True))

    def test_remote_cancel_wins_over_result(self):
        job = self.add("A", "cancel")
        jid, lease = self.q.claim_remote("worker", 5)
        self.assertTrue(self.q.cancel(jid, "A"))
        self.assertFalse(self.q.finish_remote(jid, "worker", lease, text="late", model="remote"))
        self.assertIsNone(self.q.get(job["id"], "A"))
        self.assertFalse(os.path.exists(self.q.input_path(jid)))

    def test_restart_invalidates_remote_lease(self):
        self.add("A", "retry")
        jid, lease = self.q.claim_remote("worker", 30)
        recovered = J.Jobs(self.tmp.name, self.run)
        self.assertFalse(recovered.finish_remote(jid, "worker", lease, text="stale", model="remote"))
        self.assertTrue(recovered.run_next(block=False))
        self.assertEqual(recovered.view(recovered.get(jid, "A"))["text"], "TITLE: retry")

    def test_restart_completes_purge_after_result_commit(self):
        job = self.add("A", "report")
        jid, lease = self.q.claim_remote("worker", 5)
        with patch.object(self.q, "_purge_input", side_effect=RuntimeError("stopped")):
            with self.assertRaisesRegex(RuntimeError, "stopped"):
                self.q.finish_remote(jid, "worker", lease, text="kept", model="remote")
        with open(os.path.join(self.tmp.name, jid, "job.json"), encoding="utf-8") as saved:
            data = json.load(saved)
        self.assertEqual((data["state"], data["text"], data["purged"]), ("done", "kept", False))
        self.assertTrue(os.path.isfile(self.q.input_path(jid)))
        recovered = J.Jobs(self.tmp.name, self.run)
        view = recovered.view(recovered.get(job["id"], "A"))
        self.assertEqual((view["state"], view["text"], view["purged"]), ("done", "kept", True))
        self.assertFalse(os.path.exists(self.q.input_path(jid)))

    def test_round_robin(self):
        """A 一次丟 3 筆、B 之後丟 1 筆：B 不用等 A 全部做完。"""
        for n in ("a1", "a2", "a3"):
            self.add("A", n)
        b = self.add("B", "b1")
        self.assertEqual(self.q.view(b)["ahead"], 1)          # 前面只有 a1
        while self.q.run_next(block=False):
            pass
        self.assertEqual([x[1] for x in self.ran], ["a1", "b1", "a2", "a3"])

    def test_served_device_waits_for_new_one(self):
        """A 剛做完一筆，A 再送跟 C 第一次送同時排：C 先。"""
        self.add("A", "a1")
        self.q.run_next(block=False)
        self.add("A", "a2")
        c = self.add("C", "c1")
        self.assertEqual(self.q.view(c)["ahead"], 0)
        self.q.run_next(block=False)
        self.assertEqual(self.ran[-1][1], "c1")

    def test_result_and_delete(self):
        j = self.add("A", "hello")
        self.assertEqual(self.q.view(j)["state"], "queued")
        self.q.run_next(block=False)
        v = self.q.view(self.q.get(j["id"], "A"))
        self.assertEqual((v["state"], v["text"], v["model"], v["purged"]), ("done", "TITLE: hello", "local-test|x", True))
        self.assertEqual(os.listdir(os.path.join(self.tmp.name, j["id"])), ["job.json"])   # 錄音、轉檔做完就刪
        self.assertIsNone(self.q.get(j["id"], "B"))                    # 別台看不到
        self.assertIsNotNone(self.q.get(j["id"], "B", admin=True))
        self.assertFalse(self.q.cancel(j["id"], "B"))
        self.assertTrue(self.q.cancel(j["id"], "A"))
        self.assertIsNone(self.q.get(j["id"], "A"))
        self.assertFalse(os.path.exists(os.path.join(self.tmp.name, j["id"])))

    def test_error(self):
        j = self.add("A", "boom")
        self.q.run_next(block=False)
        v = self.q.view(j)
        self.assertEqual(v["state"], "error")
        self.assertIn("壞掉了", v["error"])

    def test_cancel_queued(self):
        j = self.add("A", "x")
        self.assertTrue(self.q.cancel(j["id"], "A"))
        self.assertFalse(self.q.run_next(block=False))
        self.assertEqual(self.ran, [])

    def test_restart_resumes(self):
        """主機重開：排隊中的、做到一半的都接著做；做完的結果還在。"""
        done = self.add("A", "d")
        self.q.run_next(block=False)
        q1 = self.add("A", "q1")
        mid = self.add("B", "mid")
        mid["state"], mid["started"] = "running", time.time()   # 模擬做到一半就關機
        self.q._save(mid)
        q2 = J.Jobs(self.tmp.name, self.run, log=lambda *_: None)
        self.assertEqual(q2.jobs[done["id"]]["state"], "done")
        self.assertEqual(q2.jobs[mid["id"]]["state"], "queued")
        self.assertEqual(q2.jobs[q1["id"]]["state"], "queued")
        while q2.run_next(block=False):
            pass
        self.assertEqual(sorted(x[1] for x in self.ran), ["d", "mid", "q1"])

    def test_limit_per_device(self):
        for i in range(J.MAX_PER_DEVICE):
            self.add("A", f"n{i}")
        with self.assertRaises(J.QueueFull):
            self.add("A", "too many")
        self.add("B", "ok")   # 別台不受影響

    def test_failed_upload_leaves_nothing(self):
        def bad(path):
            raise ConnectionError("上傳中斷")
        with self.assertRaises(ConnectionError):
            self.q.submit("A", {"size": 1}, bad)
        self.assertEqual(os.listdir(self.tmp.name), [])

    def test_preview_and_wait_estimate(self):
        """health 的預估：前面幾筆、要等多久（照錄音長度）。"""
        self.assertEqual(self.q.preview("A")["ahead"], 0)
        self.add("A", "long", duration=600)
        p = self.q.preview("B")
        self.assertEqual((p["queue"], p["ahead"]), (1, 1))
        self.assertGreaterEqual(p["wait_sec"], 600 * self.q.stats["ratio"])

    def test_wait_returns_when_done(self):
        """舊的 /v1/process：等到做完。"""
        j = self.add("A", "w")
        t = threading.Thread(target=lambda: (time.sleep(0.2), self.q.run_next(block=False)))
        t.start()
        got = self.q.wait(j["id"], 5)
        t.join()
        self.assertEqual(got["state"], "done")
        self.q.cancel(j["id"], "A")
        self.assertEqual(self.q.wait(j["id"], 1)["state"], "error")   # 已刪：不會卡住


class ASRTicketTest(unittest.TestCase):
    def test_restart_requeues_running_ticket_and_preserves_cancelled_key(self):
        from jobs import ASRJobs

        with tempfile.TemporaryDirectory() as root:
            tickets = ASRJobs(root, None, lambda: False, log=lambda _: None)
            created, _ = tickets.submit_audio("a", "nan", b"wav", "retry")
            active = tickets.get(created["id"], "a")
            tickets._start_job(active)
            reopened = ASRJobs(root, None, lambda: False, log=lambda _: None)
            repeated, fresh = reopened.submit_audio("a", "nan", b"wav", "retry")
            self.assertFalse(fresh)
            self.assertEqual((repeated["id"], repeated["state"]), (created["id"], "queued"))
            self.assertTrue(reopened.cancel_ticket(created["id"], "a"))
            recovered = ASRJobs(root, None, lambda: False, log=lambda _: None)
            job = recovered.view(recovered.get(created["id"], "a"))
            self.assertEqual(job["state"], "cancelled")
            self.assertTrue(job["purged"])
            self.assertIsNone(recovered.get(created["id"], "b"))


if __name__ == "__main__":
    unittest.main()
