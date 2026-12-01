from concurrent.futures import ThreadPoolExecutor
import unittest

from workers import ExactTranslationCache, PriorityGate, Workers


class ExactTranslationCacheTest(unittest.TestCase):
    def test_capacity_and_expiration(self):
        now = 0
        cache = ExactTranslationCache(capacity=2, ttl=10, clock=lambda: now)
        value = ("test-model", "test result", 1, 1)
        cache.put("first", value)
        cache.put("second", value)
        self.assertEqual(cache.get("first"), value)
        cache.put("third", value)
        self.assertIsNone(cache.get("second"))
        now = 10
        cache.prune()
        self.assertIsNone(cache.get("first"))
        self.assertEqual(cache.status(), {"entries": 0, "eligible": 3, "hit": 1, "miss": 2,
                                         "evicted": 1, "expired": 2})


class PriorityGateTest(unittest.TestCase):
    def test_waiting_interactive_job_runs_before_waiting_report(self):
        gate = PriorityGate()
        order = []

        def use(label, priority):
            with gate.slot(priority=priority) as admitted:
                if admitted:
                    order.append(label)

        with ThreadPoolExecutor() as pool:
            with gate.slot() as admitted:
                self.assertTrue(admitted)
                background = pool.submit(use, "report", 1)
                with gate.condition:
                    self.assertTrue(gate.condition.wait_for(lambda: len(gate.waiting) == 1, timeout=1))
                interactive = pool.submit(use, "chat", 0)
                with gate.condition:
                    self.assertTrue(gate.condition.wait_for(lambda: len(gate.waiting) == 2, timeout=1))
                with gate.slot(priority=0, limit=1) as full:
                    self.assertFalse(full)
            interactive.result(timeout=2)
            background.result(timeout=2)
        self.assertEqual(order, ["chat", "report"])


class WorkersTest(unittest.TestCase):
    def setUp(self):
        self.now = 0
        self.workers = Workers(clock=lambda: self.now, capacity=1, request_seconds=60)
        self.workers.hello("first")
        self.pool = ThreadPoolExecutor()
        self.addCleanup(self.pool.shutdown)
        self.addCleanup(self.advance, 100)

    def advance(self, seconds):
        with self.workers.condition:
            self.now += seconds
            self.workers.condition.notify_all()

    def submit(self, count=1):
        task = self.pool.submit(self.workers.recognize, b"audio", "nan")
        with self.workers.condition:
            self.assertTrue(self.workers.condition.wait_for(lambda: len(self.workers.tasks) == count, timeout=1))
        return task

    def test_queue_capacity_and_wait_deadline(self):
        pending = self.submit()
        self.assertEqual(self.workers.recognize(b"other", "nan"), ("busy", None))
        self.advance(6)
        self.assertEqual(pending.result(timeout=1), ("fallback", None))
        self.assertEqual(self.workers.tasks, {})

    def test_busy_worker_queue_wait_returns_backpressure(self):
        self.workers.capacity = 2
        first = self.submit()
        lease = self.workers.next("first", wait=0)
        queued = self.submit(count=2)
        self.advance(6)
        self.assertEqual(queued.result(timeout=1), ("busy", None))
        self.workers.finish("first", lease["id"], lease["lease"], {"text": "done"})
        self.assertEqual(first.result(timeout=1), ("result", "done"))

    def test_asr_timing_records_first_claim_and_queue_expiry(self):
        self.workers.capacity = 2
        timing, expired = {}, {}
        first = self.pool.submit(self.workers.recognize, b"audio", "nan", telemetry=timing)
        with self.workers.condition:
            self.assertTrue(self.workers.condition.wait_for(lambda: len(self.workers.tasks) == 1, timeout=1))
        self.advance(1)
        lease = self.workers.next("first", wait=0)
        self.assertIs(lease["asr_timing"], True)
        self.assertEqual(timing, {"queue_ms": 1000})

        queued = self.pool.submit(self.workers.recognize, b"audio", "nan", telemetry=expired)
        with self.workers.condition:
            self.assertTrue(self.workers.condition.wait_for(lambda: len(self.workers.tasks) == 2, timeout=1))
        self.advance(6)
        self.assertEqual(queued.result(timeout=1), ("busy", None))
        self.assertEqual(expired, {"queue_ms": 6000, "reason": "queue_expired"})
        stages = {"fetch_ms": 5, "gate_ms": 0, "preprocess_ms": 2, "model_ms": 120, "postprocess_ms": 1}
        self.assertTrue(self.workers.finish("first", lease["id"], lease["lease"],
                                           {"text": "done", "timing": {**stages, "ignored": 3}}))
        self.assertEqual(first.result(timeout=1), ("result", "done"))
        self.assertEqual(timing, {"queue_ms": 1000, **stages})

    def test_expired_lease_reassigned_and_rejected(self):
        pending = self.submit()
        first = self.workers.next("first", wait=0)
        self.assertIsNone(self.workers.next("first", wait=0))
        self.assertTrue(self.workers.all_online_workers_busy())
        self.workers.hello("second")
        self.advance(8)
        self.assertIsNone(self.workers.next("first", wait=0))
        second = self.workers.next("second", wait=0)
        self.assertEqual(first["id"], second["id"])
        self.assertNotEqual(first["lease"], second["lease"])
        self.assertIsNone(self.workers.input("first", first["id"], first["lease"]))
        self.assertFalse(self.workers.finish("first", first["id"], first["lease"], {"text": "stale"}))
        self.assertEqual(self.workers.input("second", second["id"], second["lease"]), b"audio")
        self.assertTrue(self.workers.finish("second", second["id"], second["lease"], {"text": "new"}))
        self.assertEqual(pending.result(timeout=1), ("result", "new"))

    def test_max_two_retries_then_fallback(self):
        self.workers.hello("second")
        self.workers.hello("third")
        pending = self.submit()
        for worker in ("first", "second", "third"):
            leased = self.workers.next(worker, wait=0)
            self.assertIsNotNone(leased)
            self.advance(8)
        self.assertIsNone(self.workers.next("first", wait=0))
        self.assertEqual(pending.result(timeout=1), ("fallback", None))

    def test_sole_worker_timeout_falls_back_at_lease_deadline(self):
        pending = self.submit()
        task = self.workers.next("first", wait=0)
        self.assertIsNotNone(task)
        self.advance(8)
        self.assertEqual(pending.result(timeout=1), ("fallback", None))
        self.assertFalse(self.workers.available())
        self.assertFalse(self.workers.finish("first", task["id"], task["lease"], {"text": "late"}))

    def test_worker_slots_limit_concurrent_assignments(self):
        self.workers.capacity = 3
        pending = [self.submit(count=i) for i in (1, 2, 3)]
        assigned = [self.workers.next("first", wait=0, slots=2, asr_slots=2) for _ in range(2)]
        self.assertTrue(all(assigned))
        self.assertIsNone(self.workers.next("first", wait=0, slots=2, asr_slots=2))
        other = self.workers.next("second", wait=0)
        self.assertNotIn(other["id"], [task["id"] for task in assigned])
        for task, owner in zip([*assigned, other], ("first", "first", "second")):
            self.assertTrue(self.workers.finish(owner, task["id"], task["lease"], {"text": "done"}))
        self.assertEqual([task.result(timeout=1) for task in pending], [("result", "done")] * 3)

    def test_asr_quota_leaves_slots_for_chat(self):
        self.workers.capacity = 4
        caps = ("quick_asr", "chat")
        self.workers.hello("first", caps, slots=3, asr_slots=2)
        audio = [self.submit(count=i) for i in (1, 2, 3)]
        chat = self.pool.submit(lambda: list(self.workers.chat({}, strict=True)))
        with self.workers.condition:
            self.assertTrue(self.workers.condition.wait_for(lambda: len(self.workers.tasks) == 4, timeout=1))

        def claim():
            return self.workers.next("first", wait=0, caps=caps, slots=3, asr_slots=2)

        first, second, translation = claim(), claim(), claim()
        self.assertEqual([task["type"] for task in (first, second, translation)],
                         ["quick_asr", "quick_asr", "chat"])
        self.assertEqual(self.workers.status()[0]["asr_active"], 2)
        self.assertIsNone(claim())
        self.assertTrue(self.workers.finish("first", first["id"], first["lease"], {"text": "done"}))
        third = claim()
        self.assertEqual(third["type"], "quick_asr")
        for task in (second, third):
            self.assertTrue(self.workers.finish("first", task["id"], task["lease"], {"text": "done"}))
        done = {"event": "done", "seq": 0}
        self.assertEqual(self.workers.chat_event("first", translation["id"], translation["lease"], done), 200)
        self.assertEqual(chat.result(timeout=1), [done])
        self.assertEqual([task.result(timeout=1) for task in audio], [("result", "done")] * 3)

    def test_report_reserves_a_slot_and_queued_asr_gets_priority(self):
        self.assertTrue(self.workers.reserve_background("first"))
        pending = self.submit()
        self.assertIsNone(self.workers.next("first", wait=0))
        self.workers.release_background("first")
        self.assertFalse(self.workers.reserve_background("first"))
        claimed = self.workers.next("first", wait=0)
        self.assertIsNotNone(claimed)
        self.assertTrue(self.workers.finish("first", claimed["id"], claimed["lease"], {"text": "done"}))
        self.assertEqual(pending.result(timeout=1), ("result", "done"))

    def test_chat_lost_lease_reissues_before_output_to_other_worker(self):
        caps = ("chat",)
        self.workers.hello("first", caps)
        pending = self.pool.submit(lambda: list(self.workers.chat({"messages": []}, strict=True)))
        with self.workers.condition:
            self.assertTrue(self.workers.condition.wait_for(lambda: self.workers.tasks, timeout=1))
        first = self.workers.next("first", wait=0, caps=caps)
        self.advance(5)
        self.workers.hello("second", caps)
        second = self.workers.next("second", wait=0, caps=caps)
        self.assertEqual(first["id"], second["id"])
        self.assertNotEqual(first["lease"], second["lease"])
        event = {"event": "delta", "seq": 0, "text": "ready", "model": "model"}
        self.assertEqual(self.workers.chat_event("first", first["id"], first["lease"], event), 404)
        self.assertEqual(self.workers.chat_event("second", second["id"], second["lease"], event), 200)
        done = {"event": "done", "seq": 1}
        self.assertEqual(self.workers.chat_event("second", second["id"], second["lease"], done), 200)
        self.assertEqual(pending.result(timeout=1), [event, done])

    def test_offline_worker_falls_back_immediately(self):
        self.advance(25)
        self.assertFalse(self.workers.available())
        self.assertEqual(self.workers.recognize(b"audio", "nan"), ("fallback", None))


if __name__ == "__main__":
    unittest.main()
