"""In-memory dispatch for interactive ASR requests."""

from collections import OrderedDict
from dataclasses import dataclass, field
from contextlib import contextmanager
import hashlib
import re
import secrets
import threading
import time
from typing import Optional

MAX_WORKER_SLOTS = 32
DEFAULT_ASR_MODEL_TAG = "breeze-ct2-int8"
ASR_MODEL_TAGS = frozenset((DEFAULT_ASR_MODEL_TAG, "qwen3-asr-1.7b"))
MAX_ASR_SLOTS = 4
ORDER = {"quick_asr": 0, "chat": 1, "report": 2}


class ExactTranslationCache:
    """A bounded process-local TTL cache. Keys contain no plaintext request."""

    def __init__(self, capacity=256, ttl=600, clock=time.monotonic):
        self.entries = OrderedDict()
        self.capacity = capacity
        self.ttl = ttl
        self.clock = clock
        self.lock = threading.Lock()
        self.counts = dict(hit=0, miss=0, evicted=0, expired=0)

    def get(self, key):
        with self.lock:
            entry = self.entries.pop(key, None)
            if entry is None or entry[0] <= self.clock():
                self.counts["miss"] += 1
                self.counts["expired"] += int(entry is not None)
                return None
            self.counts["hit"] += 1
            self.entries[key] = entry
            return entry[1]

    def prune(self):
        with self.lock:
            now = self.clock()
            expired = [key for key, entry in self.entries.items() if entry[0] <= now]
            for key in expired:
                del self.entries[key]
            self.counts["expired"] += len(expired)

    def status(self):
        with self.lock:
            return {**self.counts, "entries": len(self.entries),
                    "eligible": self.counts["hit"] + self.counts["miss"]}

    def put(self, key, value):
        if len(value[1].encode("utf-8")) > 8192:
            return
        with self.lock:
            self.entries[key] = (self.clock() + self.ttl, value)
            self.entries.move_to_end(key)
            if len(self.entries) > self.capacity:
                self.entries.popitem(last=False)
                self.counts["evicted"] += 1


class DispatchUnavailable(Exception):
    def __init__(self, status, message, reason=None):
        super().__init__(message)
        self.status = status
        self.reason = reason

def token_digest(token):
    return hashlib.sha256(token.encode("utf-8")).hexdigest()


def normalize_quick_text(text, to_traditional):
    text = re.sub(r"(?<=[\u4e00-\u9fff])\s+(?=[\u4e00-\u9fff])", "，", text.strip())
    return to_traditional(re.sub(r"(.{1,4}?)\1{3,}", r"\1", text))


class PriorityGate:
    def __init__(self):
        self.condition = threading.Condition()
        self.waiting = []
        self.active = False

    @contextmanager
    def slot(self, priority=1, timeout=None, limit=None):
        ticket = (priority, object())
        acquired = False
        with self.condition:
            if limit is None or sum(item[0] == priority for item in self.waiting) < limit:
                self.waiting.append(ticket)
                self.condition.notify_all()
                acquired = self.condition.wait_for(
                    lambda: not self.active and min(self.waiting, key=lambda item: item[0]) is ticket,
                    timeout=timeout,
                )
                self.waiting.remove(ticket)
                if acquired:
                    self.active = True
                else:
                    self.condition.notify_all()
        try:
            yield acquired
        finally:
            if acquired:
                with self.condition:
                    self.active = False
                    self.condition.notify_all()


@dataclass
class Task:
    audio: bytes
    lang: str
    queued_until: float
    deadline: float
    owner: str = ""
    lease: str = ""
    expires: float = 0
    attempts: int = 0
    outcome: Optional[tuple] = None
    params: dict = field(default_factory=dict)
    kind: str = "quick_asr"
    events: list = field(default_factory=list)
    result_model: str = DEFAULT_ASR_MODEL_TAG
    first_deadline: float = 0
    first_attempt_deadline: float = 0
    tried_workers: set = field(default_factory=set)
    telemetry: Optional[dict] = None
    accepted_at: float = 0
    cancel_event: Optional[threading.Event] = None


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
        self.caps = {}
        self.slots = {}
        self.asr_slots = {}
        self.background = set()
        self.tasks = {}

    def hello(self, worker, caps=("quick_asr",), slots=1, asr_slots=1):
        with self.condition:
            self.seen[worker] = self.clock()
            self.caps[worker] = caps
            self.slots[worker] = slots
            self.asr_slots[worker] = asr_slots
            self.condition.notify_all()

    def _online(self, now, kind="quick_asr"):
        return any(now - seen < self.online_seconds and kind in self.caps.get(worker, ())
                   for worker, seen in self.seen.items())

    def online_names(self, kind):
        with self.condition:
            now = self.clock()
            return tuple(name for name, seen in self.seen.items()
                         if now - seen < self.online_seconds and kind in self.caps.get(name, ()))

    def touch(self, worker):
        with self.condition:
            if worker in self.caps:
                self.seen[worker] = self.clock()

    def status(self):
        with self.condition:
            now = self.clock()
            self._expire(now)
            return [{"name": worker, "online": now - self.seen.get(worker, -float("inf")) < self.online_seconds,
                     "busy": bool(self._active(worker)), "active": self._active(worker),
                     "slots": self.slots.get(worker, 1), "asr_slots": self.asr_slots.get(worker, 1),
                     "asr_active": self._active_asr(worker), "caps": list(caps)}
                    for worker, caps in sorted(self.caps.items())]

    def _active_asr(self, worker):
        return sum(task.owner == worker and task.outcome is None and task.kind == "quick_asr"
                   for task in self.tasks.values())

    def _active(self, worker):
        return (worker in self.background) + sum(task.owner == worker and task.outcome is None
                                                 for task in self.tasks.values())

    def reserve_background(self, worker):
        with self.condition:
            self._expire(self.clock())
            if worker in self.background or self._active(worker) >= self.slots.get(worker, 1):
                return False
            if any(not task.owner and task.outcome is None and task.kind in self.caps.get(worker, ())
                   and worker not in task.tried_workers for task in self.tasks.values()):
                return False
            self.background.add(worker)
            return True

    def release_background(self, worker):
        with self.condition:
            self.background.discard(worker)
            self.condition.notify_all()

    def _alternative(self, task, now):
        excluded = task.tried_workers | {task.owner}
        return any(name not in excluded and now - seen < self.online_seconds
                   and task.kind in self.caps.get(name, ()) and self._active(name) < self.slots.get(name, 1)
                   for name, seen in self.seen.items())

    def _retry_chat(self, task, now):
        if (task.events or task.attempts >= 3 or now >= task.first_deadline
                or not self._alternative(task, now)):
            return False
        task.owner = task.lease = ""
        task.queued_until = min(now + self.queue_seconds, task.first_deadline)
        return True

    def available(self):
        return bool(self.online_names("quick_asr"))

    def all_online_workers_busy(self):
        with self.condition:
            now = self.clock()
            self._expire(now)
            online = {worker for worker, seen in self.seen.items()
                      if now - seen < self.online_seconds and "quick_asr" in self.caps.get(worker, ())}
            return bool(online) and all(self._active(worker) >= self.slots.get(worker, 1)
                                        or self._active_asr(worker) >= self.asr_slots.get(worker, 1)
                                        for worker in online)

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
            elif (task.kind != "quick_asr" and task.owner and not task.events
                  and now >= task.first_attempt_deadline and self._retry_chat(task, now)):
                changed = True
            elif task.kind != "quick_asr" and ((not task.events and now >= task.first_deadline)
                                                or (task.owner and now >= task.expires)):
                if not self._retry_chat(task, now):
                    task.outcome = ("fallback", None)
                changed = True
            elif task.owner and now >= task.expires:
                # A timed-out lease is stronger evidence than a stale hello.
                self.seen.pop(task.owner, None)
                task.owner = task.lease = ""
                task.queued_until = min(now + self.queue_seconds, task.deadline)
                if task.attempts >= 3 or not self._online(now):
                    task.outcome = ("fallback", None)
                changed = True
            elif not task.owner and now >= task.queued_until:
                task.outcome = ("busy" if has_live_lease and not task.attempts
                                and task.kind == "quick_asr" else "fallback", None)
                if task.telemetry is not None and not task.attempts:
                    task.telemetry.update(reason="queue_expired", queue_ms=int((now - task.accepted_at) * 1000))
                changed = True
        if changed:
            self.condition.notify_all()

    def recognize(self, audio, lang, *, telemetry=None, cancelled=None, metadata=None):
        with self.condition:
            now = self.clock()
            if not self._online(now):
                return "fallback", None
            if len(self.tasks) >= self.capacity:
                if telemetry is not None:
                    telemetry["reason"] = "admission_full"
                return "busy", None
            task_id = secrets.token_hex(16)
            task = Task(audio, lang, now + self.queue_seconds, now + self.request_seconds,
                        telemetry=telemetry, accepted_at=now, cancel_event=cancelled)
            self.tasks[task_id] = task
            self.condition.notify_all()
            try:
                while True:
                    now = self.clock()
                    self._expire(now)
                    if cancelled is not None and cancelled.is_set():
                        return "cancelled", None
                    if task.outcome is not None:
                        if metadata is not None and task.outcome[0] == "result":
                            metadata["model"] = task.result_model
                        return task.outcome
                    until = task.expires if task.owner else task.queued_until
                    remaining = min(until, task.deadline) - now
                    self.condition.wait(min(remaining, .1) if cancelled is not None else remaining)
            finally:
                del self.tasks[task_id]
                self.condition.notify_all()

    def next(self, worker, wait=20, caps=("quick_asr",), slots=1, asr_slots=1):
        with self.condition:
            now = self.clock()
            self.seen[worker] = now
            self.caps[worker] = caps
            self.slots[worker] = slots
            self.asr_slots[worker] = asr_slots
            deadline = now + wait
            while True:
                now = self.clock()
                self._expire(now)
                self.seen[worker] = now
                if self._active(worker) < self.slots[worker]:
                    eligible = self.caps[worker]
                    if "quick_asr" in eligible and self._active_asr(worker) >= self.asr_slots[worker]:
                        eligible = tuple(kind for kind in eligible if kind != "quick_asr")
                    for task_id, task in sorted(self.tasks.items(), key=lambda entry: ORDER[entry[1].kind]):
                        if (task.owner or task.outcome is not None or worker in task.tried_workers
                                or task.kind not in eligible or (task.cancel_event is not None and task.cancel_event.is_set())):
                            continue
                        task.owner = worker
                        task.tried_workers.add(worker)
                        task.lease = secrets.token_hex(16)
                        lease_time = self.lease_seconds if task.kind == "quick_asr" else 20
                        task.first_attempt_deadline = min(now + 4, task.first_deadline)
                        task.expires = min(now + lease_time, task.deadline)
                        task.attempts += 1
                        self.condition.notify_all()
                        offer = {"id": task_id, "type": task.kind, "lease": task.lease}
                        if task.kind != "quick_asr":
                            if task.kind == "report":
                                offer["type"] = "report_llm"
                            offer["params"] = task.params
                            if task.kind == "chat":
                                offer["first_remaining_ms"] = int((task.first_deadline - now) * 1000)
                                offer["remaining_ms"] = int((task.deadline - now) * 1000)
                        else:
                            offer.update(params={"lang": task.lang}, input_url=f"/v1/worker/input/{task_id}",
                                         asr_remaining_ms=int((task.expires - now) * 1000))
                            if task.telemetry is not None:
                                if task.attempts == 1:
                                    task.telemetry["queue_ms"] = int((now - task.accepted_at) * 1000)
                                offer["asr_timing"] = True
                        return offer
                if now >= deadline:
                    return None
                self.condition.wait(deadline - now)

    def _leased(self, worker, task_id, lease):
        self._expire(self.clock())
        task = self.tasks.get(task_id)
        if (task and task.outcome is None and task.owner == worker and task.lease == lease
                and (task.cancel_event is None or not task.cancel_event.is_set())):
            return task
        return None

    def input(self, worker, task_id, lease):
        with self.condition:
            task = self._leased(worker, task_id, lease)
            return task.audio if task and task.kind == "quick_asr" else None

    def finish(self, worker, task_id, lease, result):
        with self.condition:
            task = self._leased(worker, task_id, lease)
            if task is None or task.kind != "quick_asr":
                return False
            if "error" in result:
                self.seen.pop(worker, None)
                task.outcome = ("failed" if task.cancel_event is not None else "fallback", None)
            else:
                if task.telemetry is not None and isinstance(result.get("timing"), dict):
                    keys = ("fetch_ms", "gate_ms", "preprocess_ms", "model_ms", "postprocess_ms")
                    values = result["timing"]
                    if all(type(values.get(key)) is int and 0 <= values[key] <= 22_000 for key in keys):
                        task.telemetry.update({key: values[key] for key in keys})
                model = result.get("model")
                task.result_model = model if isinstance(model, str) and model in ASR_MODEL_TAGS else DEFAULT_ASR_MODEL_TAG
                task.outcome = ("result", result["text"])
            self.condition.notify_all()
            return True

    def chat(self, params, *, kind="chat", strict=False):
        """Yield ordered events. Closing the iterator revokes the job."""
        task_id = secrets.token_hex(16)
        with self.condition:
            now = self.clock()
            if not self._online(now, kind):
                if strict:
                    raise DispatchUnavailable(503, "Windows 工作機離線或未開啟翻譯")
                return
            if len(self.tasks) >= self.capacity:
                if strict:
                    raise DispatchUnavailable(429, "Windows 工作機忙碌，請稍後再試", "admission_full")
                return
            seconds, first = (120, 18) if kind == "report" else (90, 8)
            task = Task(b"", "", now + 4, now + seconds, params=params, kind=kind, first_deadline=now + first)
            self.tasks[task_id] = task
            self.condition.notify_all()
        index = 0
        try:
            while True:
                with self.condition:
                    while index >= len(task.events):
                        now = self.clock()
                        self._expire(now)
                        if task.outcome is not None:
                            if strict:
                                if not self._online(now, kind):
                                    raise DispatchUnavailable(503, "Windows 工作機離線")
                                if not task.attempts:
                                    raise DispatchUnavailable(429, "Windows 工作機排隊逾時，請稍後再試", "queue_expired")
                                raise DispatchUnavailable(504, "Windows 工作機處理逾時", "worker_timeout")
                            return
                        until = min(task.deadline, task.expires if task.owner else task.queued_until)
                        if not task.events:
                            until = min(until, task.first_deadline)
                            if task.owner and now < task.first_attempt_deadline:
                                until = min(until, task.first_attempt_deadline)
                        self.condition.wait(until - now)
                    event = task.events[index]
                    index += 1
                yield event
                if event["event"] != "delta":
                    return
        finally:
            with self.condition:
                del self.tasks[task_id]
                self.condition.notify_all()

    def chat_event(self, worker, task_id, lease, event):
        with self.condition:
            self._expire(self.clock())
            task = self.tasks.get(task_id)
            if not task or task.kind == "quick_asr" or task.owner != worker or task.lease != lease:
                return 404
            seq = event["seq"]
            if seq < len(task.events):
                return 200 if task.events[seq] == event else 409
            if task.outcome is not None:
                return 404
            if seq != len(task.events) or seq >= 4096:
                return 409
            if event["event"] == "error" and self._retry_chat(task, self.clock()):
                self.condition.notify_all()
                return 200
            task.events.append(event)
            self.seen[worker] = self.clock()
            if event["event"] == "delta":
                task.expires = min(self.clock() + 20, task.deadline)
            else:
                task.outcome = ("complete", None)
            self.condition.notify_all()
            return 200
