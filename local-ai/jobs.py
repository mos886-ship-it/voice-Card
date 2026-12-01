"""大D的主機：工作佇列（多人共用一台主機時用）。

主機一次只能處理一筆（同一顆 GPU）。以前 App 送出錄音後要一直連著等到報告出來，
很多人同時送時後面的人只能空等，App 也不知道前面還有幾筆。現在改成：

- 送出（POST /v1/jobs）→ 錄音先存到主機硬碟，馬上拿到工作編號、前面還有幾筆、大約要等多久；
- App 之後用 GET /v1/jobs/<id> 查進度，做完拿結果，拿到後 DELETE 刪掉；
- 輪流處理：每台裝置輪一筆（不是先送先做），一個人一次丟 10 筆也不會把別人卡住；
- 工作存在硬碟（jobs/<id>/），主機重開機後沒做完的會接著做；做完的結果留 24 小時沒人拿就刪掉；
- 每台裝置最多排 MAX_PER_DEVICE 筆。

舊的 POST /v1/process（連著等結果）照樣可以用：它也是排進同一個佇列，再等結果。
這個檔案不載入任何模型，可以單獨測試（jobs_test.py）。
"""
import hashlib
import json
import math
import os
import secrets
import shutil
import threading
import time

KEEP_SECONDS = 24 * 3600      # 做完的結果留多久（沒人拿就刪）
MAX_PER_DEVICE = 20           # 每台裝置最多排幾筆
MIN_FREE_BYTES = 1 << 30      # 收檔後至少要留 1 GB 硬碟空間
DONE_STATES = ("done", "error")
MAX_REMOTE_ATTEMPTS = 3  # 初次派工 + 最多兩次重派


class QueueFull(Exception):
    """排太多筆 / 硬碟不夠：訊息直接給使用者看。"""


class Jobs:
    durable = False
    def __init__(self, root, run, log=print):
        """[run](job, 檔案路徑) → {"text", "model"}；失敗丟例外（訊息給使用者看）。"""
        self.root = root
        os.makedirs(root, exist_ok=True)
        try:
            os.chmod(root, 0o700)   # 錄音只有自己讀得到
        except OSError:
            pass
        self.run = run
        self.log = log
        self.cond = threading.Condition()
        self.jobs = {}            # id → 工作（dict，同 job.json）
        self.served = {}          # 裝置 → 最近一次輪到它的序號（輪流用）
        self.counter = 0
        self.stats = {"ratio": 0.5, "overhead": 20.0}   # 預估：處理秒數 ≈ overhead + 錄音秒數 × ratio
        self._load()

    def start(self):
        threading.Thread(target=self._worker, daemon=True, name="jobs").start()
        return self

    # ---------------- 硬碟 ----------------

    def _dir(self, jid):
        return os.path.join(self.root, jid)

    def input_path(self, jid):
        return os.path.join(self._dir(jid), "input")

    def _save(self, j):
        path = os.path.join(self._dir(j["id"]), "job.json")
        tmp = path + ".tmp"
        with open(tmp, "w", encoding="utf-8") as f:
            json.dump(j, f, ensure_ascii=False)
            if self.durable:
                f.flush()
                os.fsync(f.fileno())
        os.replace(tmp, path)

    def _remove(self, j):
        self.jobs.pop(j["id"], None)
        shutil.rmtree(self._dir(j["id"]), ignore_errors=True)

    def _load(self):
        try:
            with open(os.path.join(self.root, "stats.json"), encoding="utf-8") as f:
                self.stats.update(json.load(f))
        except (OSError, ValueError):
            pass
        for name in os.listdir(self.root):
            path = os.path.join(self.root, name, "job.json")
            try:
                with open(path, encoding="utf-8") as f:
                    j = json.load(f)
            except (OSError, ValueError):
                if os.path.isdir(os.path.join(self.root, name)):
                    shutil.rmtree(os.path.join(self.root, name), ignore_errors=True)   # 上傳到一半就斷的
                continue
            if j.get("cancel"):
                shutil.rmtree(os.path.join(self.root, name), ignore_errors=True)
                continue
            if j.get("state") == "running":   # 主機重開時正在做的：重新排隊
                j["state"] = "queued"
                j.pop("started", None)
                j.pop("lease", None)
                self._save(j)
            elif j["state"] in DONE_STATES and not j.get("purged"):
                self._purge_input(j)
            self.jobs[j["id"]] = j
        n = sum(1 for j in self.jobs.values() if j["state"] == "queued")
        if n:
            self.log(f"jobs: {n} queued from before restart")

    # ---------------- 送出 ----------------

    def check_room(self, dev, size):
        """收檔前先檢查（還沒讀上傳的內容）：排太多 / 硬碟不夠 → QueueFull。"""
        with self.cond:
            mine = sum(1 for j in self.jobs.values() if j["dev"] == dev and j["state"] in ("queued", "running"))
        if mine >= MAX_PER_DEVICE:
            raise QueueFull(f"這台裝置已經有 {mine} 筆在大D的主機排隊，等前面的做完再送")
        if shutil.disk_usage(self.root).free < size + MIN_FREE_BYTES:
            raise QueueFull("大D的主機硬碟空間不夠，請主機管理者清出空間")

    def submit(self, dev, params, write):
        """[write](路徑) 把上傳的內容寫進檔案；寫完才排進佇列。回傳工作。"""
        self.check_room(dev, int(params.get("size") or 0))
        jid = time.strftime("%Y%m%d%H%M%S") + "-" + secrets.token_hex(4)
        os.makedirs(self._dir(jid), mode=0o700)
        try:
            write(self.input_path(jid))
        except BaseException:
            shutil.rmtree(self._dir(jid), ignore_errors=True)
            raise
        j = {**params, "id": jid, "dev": dev, "state": "queued", "created": time.time()}
        with self.cond:
            self.jobs[jid] = j
            self._save(j)
            self.cond.notify_all()
        return j

    # ---------------- 排序（輪流） ----------------

    def _order(self, extra=None):
        """排隊中的工作，照實際會被處理的順序。每台裝置輪一筆：最久沒輪到的裝置先；同一台照送出順序。"""
        queued = sorted((j for j in self.jobs.values() if j["state"] == "queued"), key=lambda j: j["created"])
        if extra:
            queued.append(extra)
        per = {}
        for j in queued:
            per.setdefault(j["dev"], []).append(j)
        served = dict(self.served)
        tick = self.counter
        out = []
        while per:
            dev = min(per, key=lambda d: (served.get(d, -1), per[d][0]["created"]))
            out.append(per[dev].pop(0))
            tick += 1
            served[dev] = tick
            if not per[dev]:
                del per[dev]
        return out

    def _estimate(self, j):
        """這筆大約要處理幾秒。文字輸入沒有長度，當 60 秒。"""
        if j.get("text_input"):
            return 60.0
        return self.stats["overhead"] + float(j.get("duration") or 0) * self.stats["ratio"]

    def _running(self):
        return next((j for j in self.jobs.values() if j["state"] == "running"), None)

    def _wait_before(self, order, idx):
        """排在第 idx 個之前要等幾秒（含正在做的那筆還剩多少）。"""
        wait = 0.0
        r = self._running()
        if r:
            wait += max(10.0, self._estimate(r) - (time.time() - r["started"]))
        return wait + sum(self._estimate(j) for j in order[:idx])

    def view(self, j):
        """給 App 看的狀態（不含裝置 id、檔案路徑）。"""
        with self.cond:
            out = {"id": j["id"], "state": j["state"], "created": int(j["created"])}
            if j["state"] == "queued":
                order = self._order()
                idx = next((i for i, x in enumerate(order) if x["id"] == j["id"]), len(order))
                out["ahead"] = idx + (1 if self._running() else 0)
                out["wait_sec"] = int(self._wait_before(order, idx) + self._estimate(j))
            elif j["state"] == "running":
                out["ahead"] = 0
                out["started"] = int(j["started"])
                out["wait_sec"] = int(max(10.0, self._estimate(j) - (time.time() - j["started"])))
            elif j["state"] == "done":
                out["text"], out["model"] = j.get("text", ""), j.get("model", "")
                out["purged"] = bool(j.get("purged"))   # 主機上的錄音已刪除
            else:
                out["error"] = j.get("error", "")
                out["purged"] = bool(j.get("purged"))
            return out

    def preview(self, dev, duration=0.0):
        """現在送一筆的話：前面有幾筆、大約要等多久（health 用，App 送出前可以先告訴使用者）。"""
        with self.cond:
            fake = {"id": "", "dev": dev, "created": time.time(), "duration": duration, "state": "queued"}
            order = self._order(fake)
            idx = next(i for i, x in enumerate(order) if x is fake)
            ahead = idx + (1 if self._running() else 0)
            n = sum(1 for j in self.jobs.values() if j["state"] in ("queued", "running"))
            return {"queue": n, "ahead": ahead, "wait_sec": int(self._wait_before(order, idx))}

    # ---------------- 查詢 / 取消 ----------------

    def get(self, jid, dev, admin=False):
        """只有送出的那台（或管理者）看得到。"""
        with self.cond:
            j = self.jobs.get(jid)
            return j if j and (admin or j["dev"] == dev) else None

    def cancel(self, jid, dev, admin=False):
        """排隊中 → 取消；做完的 → 刪掉結果；正在做 → 做完後直接丟掉。找不到 → False。"""
        with self.cond:
            j = self.jobs.get(jid)
            if not j or not (admin or j["dev"] == dev):
                return False
            if j["state"] == "running":
                cancelled = {**j, "cancel": True}
                self._save(cancelled)
                j.update(cancelled)
                if j.get("lease"):
                    self._remove(j)
            else:
                self._remove(j)
            self.cond.notify_all()
            return True

    def wait(self, jid, timeout):
        """等這筆做完（舊的 /v1/process 用）。做完回傳工作，逾時回 None。"""
        end = time.time() + timeout
        with self.cond:
            while True:
                j = self.jobs.get(jid)
                if j is None:   # 被取消 / 刪掉了
                    return {"id": jid, "state": "error", "error": "這筆工作被取消了", "created": 0}
                if j["state"] in DONE_STATES:
                    return j
                left = end - time.time()
                if left <= 0:
                    return None
                self.cond.wait(min(left, 5))

    # ---------------- 處理 ----------------

    def _purge_input(self, j):
        directory = self._dir(j["id"])
        for name in os.listdir(directory):
            if name != "job.json":
                try:
                    os.remove(os.path.join(directory, name))
                except OSError:
                    pass
        if os.listdir(directory) == ["job.json"]:
            purged = {**j, "purged": True}
            self._save(purged)
            j.update(purged)

    def claim_remote(self, worker, lease_seconds, eligible=None):
        """Claim the next report; callers choose eligible workers and lease duration."""
        self._check_lease_seconds(lease_seconds)
        with self.cond:
            if any((j.get("lease") or {}).get("worker") == worker for j in self.jobs.values()):
                return None
            job = next((job for job in self._order() if self._can_claim(job, worker)
                        and (eligible is None or eligible(job))), None)
            if job is not None:
                return self._claim_remote(job, worker, lease_seconds)

    @staticmethod
    def _check_lease_seconds(seconds):
        if not math.isfinite(seconds) or seconds <= 0:
            raise ValueError("lease_seconds must be finite and positive")

    @staticmethod
    def _can_claim(job, worker):
        tried = job.get("remote_attempts", ())
        return not job.get("local_only") and len(tried) < MAX_REMOTE_ATTEMPTS and worker not in tried

    def _claim_remote(self, job, worker, lease_seconds):
        now = time.monotonic()
        lease = {"worker": worker, "token": secrets.token_urlsafe(24),
                 "deadline": now + lease_seconds, "max_deadline": now + max(300, lease_seconds)}
        self._start_job(job, lease=lease, remote_attempts=[*job.get("remote_attempts", ()), worker])
        return job["id"], lease["token"]

    def _start_job(self, job, **fields):
        running = {**job, **fields, "state": "running", "started": time.time()}
        self._save(running)
        job.update(running)
        self.counter += 1
        self.served[job["dev"]] = self.counter

    def _active_lease(self, jid, worker, token):
        job = self.jobs.get(jid)
        lease = (job or {}).get("lease")
        if (lease and job["state"] == "running" and not job.get("cancel")
                and lease["worker"] == worker and lease["token"] == token
                and lease["deadline"] > time.monotonic()):
            return job
        return None

    def heartbeat_remote(self, jid, worker, token, lease_seconds):
        """Extend an active lease without shortening it or reviving an expired one."""
        self._check_lease_seconds(lease_seconds)
        with self.cond:
            job = self._active_lease(jid, worker, token)
            if job is None:
                return False
            lease = job["lease"]
            deadline = min(lease["max_deadline"], max(lease["deadline"], time.monotonic() + lease_seconds))
            extended = {**lease, "deadline": deadline}
            self._save({**job, "lease": extended})
            job["lease"] = extended
            return True

    def recover_expired(self, eligible_workers, lease_seconds, *, reserve=True):
        """Resolve expired leases atomically. Return (job ID, worker, new lease).

        A result with worker and lease both None is queued for Mac only.
        eligible_workers maps each job ID to available, compatible worker names
        in dispatch order. The caller delivers the new lease to that worker.
        """
        self._check_lease_seconds(lease_seconds)
        recovered = []
        with self.cond:
            now = time.monotonic()
            for job in self.jobs.values():
                lease = job.get("lease")
                if not lease or lease["deadline"] > now:
                    continue
                jid = job["id"]
                worker = next((name for name in eligible_workers.get(jid, ()) if self._can_claim(job, name)), None)
                if worker is None:
                    self._requeue_remote(job, local_only=True)
                    recovered.append((jid, None, None))
                elif not reserve:
                    self._requeue_remote(job)
                    recovered.append((jid, None, None))
                else:
                    _, token = self._claim_remote(job, worker, lease_seconds)
                    recovered.append((jid, worker, token))
        return recovered

    def remote_input(self, jid, worker, token):
        """Open a leased input under the queue lock; the caller closes the file."""
        with self.cond:
            if self._active_lease(jid, worker, token) is not None:
                return open(self.input_path(jid), "rb")
        return None

    def finish_remote(self, jid, worker, token, *, text, model):
        with self.cond:
            job = self._active_lease(jid, worker, token)
            if job is None:
                return False
            self._finish(job, {"state": "done", "text": text, "model": model, "route": "worker"}, measure_local=False)
            return True

    def release_remote(self, jid, worker, token, *, local_only=False):
        """Return an active failed attempt to the queue without changing the ID."""
        with self.cond:
            job = self._active_lease(jid, worker, token)
            if job is None:
                return False
            self._requeue_remote(job, local_only=local_only)
            return True

    def _requeue_remote(self, job, *, local_only=False):
        queued = {**job, "state": "queued"}
        if local_only:
            queued["local_only"] = True
        queued.pop("lease")
        queued.pop("started")
        queued["remote_ready"] = time.time()
        self._save(queued)
        job.clear()
        job.update(queued)
        self.cond.notify_all()

    def _finish(self, job, update, *, measure_local):
        if job.get("cancel"):
            self._remove(job)
            self.cond.notify_all()
            return
        finished = {**job, **update, "finished": time.time(), "purged": False}
        finished.pop("lease", None)
        # Publish the result before removing the only copy of its input.
        self._save(finished)
        job.clear()
        job.update(finished)
        try:
            self._purge_input(job)
        finally:
            self.cond.notify_all()
        elapsed = job["finished"] - job.get("started", job["finished"])
        duration = float(job.get("duration") or 0)
        if measure_local and job["state"] == "done" and not job.get("text_input") and duration >= 30:
            ratio = max(0.05, min(5.0, (elapsed - self.stats["overhead"]) / duration))
            self.stats["ratio"] = round(0.7 * self.stats["ratio"] + 0.3 * ratio, 4)
            try:
                with open(os.path.join(self.root, "stats.json"), "w", encoding="utf-8") as f:
                    json.dump(self.stats, f)
            except OSError:
                pass
        self.log(f"job {job['id']} {job['state']} in {elapsed:.1f}s")

    def _cleanup(self):
        now = time.time()
        for j in list(self.jobs.values()):
            if j["state"] in DONE_STATES and now - j.get("finished", now) > KEEP_SECONDS:
                self._remove(j)

    def run_next(self, block=True, defer_remote=None):
        """處理下一筆（worker 執行緒用；測試可以直接呼叫）。沒有排隊的 → False。"""
        with self.cond:
            self._cleanup()
            order = self._order()
            if not order:
                if block:
                    self.cond.wait(60)
                return False
            j = next((job for job in order if defer_remote is None or not defer_remote(job)), None)
            if j is None:
                if block:
                    self.cond.wait(.5)
                return False
            self._start_job(j)
        try:
            res = self.run(j, self.input_path(j["id"]))
            upd = {"state": "done", "text": res["text"], "model": res["model"], "route": res.get("route", "local")}
        except Exception as e:  # noqa: BLE001
            upd = {"state": "error", "error": str(e) or e.__class__.__name__}
        with self.cond:
            self._finish(j, upd, measure_local=True)
        return True

    def _worker(self):
        while True:
            try:
                self.run_next(defer_remote=getattr(self, "defer_remote", None))
            except Exception as e:  # noqa: BLE001   佇列本身出錯也不能讓執行緒停掉
                self.log(f"jobs worker error: {e}")
                time.sleep(5)


class IdempotencyConflict(Exception):
    """A device reused an idempotency key for a different request."""


class ASRJobs(Jobs):
    """Persistent short ASR tickets backed by the normal quick ASR dispatcher."""

    durable = True
    MAX_ACTIVE = 256
    MAX_STORED = 2048
    MAX_AGE = 15 * 60

    def __init__(self, root, run, ready, log=print):
        self.ready = ready
        self.inflight = {}
        super().__init__(root, run, log)

    def start(self):
        for i in range(4):
            threading.Thread(target=self._worker, daemon=True, name=f"asr-jobs-{i}").start()
        return self

    def submit_audio(self, dev, lang, audio, key):
        key_hash = hashlib.sha256(key.encode("ascii")).hexdigest() if key else None
        digest = hashlib.sha256(lang.encode("ascii") + b":" + audio).hexdigest()
        with self.cond:
            self._cleanup()
            if key_hash is not None:
                existing = next((j for j in self.jobs.values() if j["dev"] == dev
                                 and j.get("key_hash") == key_hash), None)
                if existing is not None:
                    if existing["digest"] != digest:
                        raise IdempotencyConflict
                    return self.view(existing), False
            active = sum(j["state"] in ("queued", "running") for j in self.jobs.values())
            if active >= self.MAX_ACTIVE or len(self.jobs) >= self.MAX_STORED:
                raise QueueFull("辨識佇列已滿，請稍後再試")
            self.check_room(dev, len(audio))
            jid = time.strftime("%Y%m%d%H%M%S") + "-" + secrets.token_hex(12)
            os.mkdir(self._dir(jid), 0o700)
            job = {"id": jid, "dev": dev, "lang": lang, "state": "queued", "created": time.time(),
                   "key_hash": key_hash, "digest": digest}
            try:
                with open(self.input_path(jid), "wb") as stream:
                    stream.write(audio)
                    stream.flush()
                    os.fsync(stream.fileno())
                self._save(job)
            except BaseException:
                self._remove(job)
                raise
            self.jobs[jid] = job
            self.cond.notify_all()
            return self.view(job), True

    def view(self, job):
        with self.cond:
            out = {"id": job["id"], "state": job["state"], "created": int(job["created"])}
            if job["state"] == "queued":
                out["ahead"] = next((i for i, other in enumerate(self._order()) if other is job), 0)
            elif job["state"] == "done":
                out.update(text=job["text"], model=job["model"])
            elif job["state"] == "error":
                out["error"] = job["error"]
            if job["state"] in (*DONE_STATES, "cancelled"):
                out["purged"] = bool(job.get("purged"))
            return out

    def cancel_ticket(self, jid, dev):
        with self.cond:
            job = self.get(jid, dev)
            if job is None:
                return False
            if job["state"] != "cancelled":
                cancelled = {k: v for k, v in job.items() if k not in ("text", "model", "error")}
                cancelled.update(state="cancelled", finished=time.time(), purged=False)
                self._save(cancelled)
                job.clear()
                job.update(cancelled)
            if jid in self.inflight:
                self.inflight[jid].set()
            if not job["purged"]:
                self._purge_input(job)
            self.cond.notify_all()
            return True

    def _cleanup(self):
        super()._cleanup()
        now = time.time()
        for job in list(self.jobs.values()):
            if job["state"] == "cancelled":
                if now - job["finished"] > KEEP_SECONDS:
                    self._remove(job)
                elif not job.get("purged"):
                    self._purge_input(job)
            elif job["state"] == "queued" and now - job["created"] >= self.MAX_AGE:
                self._finish(job, {"state": "error", "error": "辨識工作等候逾時"}, measure_local=False)

    def _worker(self):
        while True:
            try:
                self._dispatch_ticket()
            except Exception as exc:
                self.log(f"asr jobs: dispatch failed ({type(exc).__name__})")
                time.sleep(2)

    def _dispatch_ticket(self):
        with self.cond:
            self._cleanup()
            job = next((j for j in self._order() if j.get("retry_at", 0) <= time.time()), None)
            if job is None or not self.ready():
                self.cond.wait(.5)
                return
            self._start_job(job)
            cancelled = self.inflight[job["id"]] = threading.Event()
        try:
            try:
                result = self.run(job, self.input_path(job["id"]), cancelled)
            except FileNotFoundError:
                result = {"state": "error", "error": "辨識音檔不存在"}
            with self.cond:
                if job["state"] == "cancelled":
                    return
                if result is None:
                    queued = {**job, "state": "queued", "retry_at": time.time() + 1}
                    queued.pop("started", None)
                    self._save(queued)
                    job.update(queued)
                    job.pop("started", None)
                else:
                    self._finish(job, result, measure_local=False)
        finally:
            with self.cond:
                self.inflight.pop(job["id"], None)
                if job["state"] == "running":
                    job.update(state="queued", retry_at=time.time() + 1)
                    job.pop("started", None)
                self.cond.notify_all()
