"""In-memory dispatch for interactive ASR requests."""

from dataclasses import dataclass
import hashlib
import re
import secrets
import threading
import time
from typing import Optional


def token_digest(token):
    return hashlib.sha256(token.encode("utf-8")).hexdigest()


def normalize_quick_text(text, to_traditional):
    text = re.sub(r"(?<=[\u4e00-\u9fff])\s+(?=[\u4e00-\u9fff])", "，", text.strip())
    return to_traditional(re.sub(r"(.{1,4}?)\1{3,}", r"\1", text))


@dataclass
class Task:
    audio: bytes
    lang: str
    queued_until: float
    deadline: float
    owner: str = ""
    previous_owner: str = ""
    lease: str = ""
    expires: float = 0
    attempts: int = 0
    outcome: Optional[tuple] = None


class Workers:
    def __init__(self, clock=time.monotonic, capacity=8, lease_seconds=8,
                 queue_seconds=6, request_seconds=22, online_seconds=25):
        self.clock = clock
        self.capacity = capacity
        self.lease_seconds = lease_seconds
        self.queue_seconds = queue_seconds
        self.request_seconds = request_seconds
        self.online_seconds = online_seconds
        self.condition = threading.Condition()
        self.seen = {}
        self.tasks = {}

    def hello(self, worker):
        with self.condition:
            self.seen[worker] = self.clock()
            self.condition.notify_all()

    def _online(self, now):
        return any(now - seen < self.online_seconds for seen in self.seen.values())

    def available(self):
        with self.condition:
            return self._online(self.clock())

    def all_online_workers_busy(self):
        with self.condition:
            now = self.clock()
            self._expire(now)
            online = {worker for worker, seen in self.seen.items() if now - seen < self.online_seconds}
            busy = {task.owner for task in self.tasks.values() if task.outcome is None}
            return bool(online) and online <= busy

    def _expire(self, now):
        changed = False
        has_live_lease = any(task.owner and task.outcome is None and now < task.expires
                             for task in self.tasks.values())
        for task in self.tasks.values():
            if task.outcome is not None:
                continue
            if now >= task.deadline:
                task.outcome = ("fallback", None)
                changed = True
            elif task.owner and now >= task.expires:
                task.previous_owner = task.owner
                # A timed-out lease is stronger evidence than a stale hello.
                self.seen.pop(task.owner, None)
                task.owner = task.lease = ""
                task.queued_until = min(now + self.queue_seconds, task.deadline)
                if task.attempts >= 3 or not self._online(now):
                    task.outcome = ("fallback", None)
                changed = True
            elif not task.owner and now >= task.queued_until:
                task.outcome = ("busy" if has_live_lease and not task.attempts else "fallback", None)
                changed = True
        if changed:
            self.condition.notify_all()

    def recognize(self, audio, lang):
        with self.condition:
            now = self.clock()
            if not self._online(now):
                return "fallback", None
            if len(self.tasks) >= self.capacity:
                return "busy", None
            task_id = secrets.token_hex(16)
            task = Task(audio, lang, now + self.queue_seconds, now + self.request_seconds)
            self.tasks[task_id] = task
            self.condition.notify_all()
            try:
                while True:
                    now = self.clock()
                    self._expire(now)
                    if task.outcome is not None:
                        return task.outcome
                    until = task.expires if task.owner else task.queued_until
                    self.condition.wait(min(until, task.deadline) - now)
            finally:
                del self.tasks[task_id]
                self.condition.notify_all()

    def next(self, worker, wait=20):
        with self.condition:
            now = self.clock()
            self.seen[worker] = now
            deadline = now + wait
            while True:
                now = self.clock()
                self._expire(now)
                self.seen[worker] = now
                if not any(t.owner == worker and t.outcome is None for t in self.tasks.values()):
                    for task_id, task in self.tasks.items():
                        if task.owner or task.outcome is not None or task.previous_owner == worker:
                            continue
                        task.owner = worker
                        task.lease = secrets.token_hex(16)
                        task.expires = min(now + self.lease_seconds, task.deadline)
                        task.attempts += 1
                        self.condition.notify_all()
                        return {"id": task_id, "type": "quick_asr", "lease": task.lease,
                                "params": {"lang": task.lang},
                                "input_url": f"/v1/worker/input/{task_id}"}
                if now >= deadline:
                    return None
                self.condition.wait(deadline - now)

    def _leased(self, worker, task_id, lease):
        self._expire(self.clock())
        task = self.tasks.get(task_id)
        if task and task.outcome is None and task.owner == worker and task.lease == lease:
            return task
        return None

    def input(self, worker, task_id, lease):
        with self.condition:
            task = self._leased(worker, task_id, lease)
            return task.audio if task else None

    def finish(self, worker, task_id, lease, result):
        with self.condition:
            task = self._leased(worker, task_id, lease)
            if task is None:
                return False
            if "error" in result:
                self.seen.pop(worker, None)
                task.outcome = ("fallback", None)
            else:
                task.outcome = ("result", result["text"])
            self.condition.notify_all()
            return True
