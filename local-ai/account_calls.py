"""A26：S1 帳號模式語音／視訊通話（一對一＋群組 2–4 人）的 in-memory 狀態機與 WebRTC signaling。

不持久化（通話與訊號都是短效；重啟即清空）。全部由 server.py 用 X-Account-Token 認出帳號後呼叫；
一對一只收好友（server 驗）、群組只收成員（server 用 TALK.group_call_info 驗）。
狀態：ringing → active → ended／declined／cancelled；ringing 60 秒無人接 → missed（存取時 lazy 判定）。
signaling：每人每通話最多 256 筆、TTL 60 秒、滿了丟最舊；`to:"*"` 僅群組，送給其他 joined 成員（以 caption 為主）。
"""
import copy
import secrets
import string
import threading
import time

RING_SECONDS = 60
SIGNAL_TTL = 60
MAX_SIGNALS = 256
PRESENCE_WAIT = 20
SIGNAL_MAX_BYTES = 65536
CAPTION_MAX = 500
ENDED_KEEP_SECONDS = 900


class CallError(Exception):
    def __init__(self, code, message):
        super().__init__(message)
        self.code = code


def _rid(n=14):
    chars = string.ascii_letters + string.digits
    return "".join(secrets.choice(chars) for _ in range(n))


class AccountCalls:
    def __init__(self, clock=time.time):
        self.clock = clock
        self.cond = threading.Condition()
        self.calls = {}
        self._signal_q = {}       # (call_id, recipient|"*") -> [{from,seq,signal,at}]
        self.seq = 0

    # ---------- 內部 ----------
    def _sweep(self):
        now = self.clock()
        for call in list(self.calls.values()):
            if call.get("state") == "ringing" and now >= call["_started"] + RING_SECONDS:
                call["state"] = "missed"
                for m in call["members"]:
                    if m.get("state") == "ringing":
                        m["state"] = "missed"
                self._finalize_logs(call)
                self._notify()
            elif call.get("state") not in ("ringing", "active") and now - call.get("_ended", now) > ENDED_KEEP_SECONDS:
                self.calls.pop(call["id"], None)
        for key in list(self._signal_q):
            q = self._signal_q.get(key)
            if not q:
                self._signal_q.pop(key, None)
                continue
            live = [m for m in q if now - m["_at"] < SIGNAL_TTL]
            if live:
                self._signal_q[key] = live[-MAX_SIGNALS:]
            else:
                self._signal_q.pop(key, None)

    def _notify(self):
        self.cond.notify_all()

    def _member(self, call, contact):
        for m in call["members"]:
            if m.get("contact") == contact:
                return m
        return None

    def _call_for(self, cid, contact):
        call = self.calls.get(str(cid))
        if call is None:
            raise CallError(404, "找不到這通電話")
        if self._member(call, contact) is None:
            raise CallError(403, "你不在這通電話裡")
        return call

    @staticmethod
    def _view(call):
        out = {k: copy.deepcopy(call[k]) for k in
               ("id", "room", "kind", "to", "gid", "from", "from_name", "video",
                "state", "members", "created_at", "expires_at") if k in call}
        if call.get("kind") == "dm" and call.get("to"):
            out["to"] = call["to"]
        return out

    # ---------- 建立／查詢 ----------
    def create(self, caller, caller_name, kind="dm", to=None, to_name="", gid=None, members=None, video=False,
               group_name=""):
        with self.cond:
            self._sweep()
            now = self.clock()
            ms = int(now * 1000)
            cid = "c" + _rid(15)
            if kind == "dm":
                mem = [{"contact": caller, "name": caller_name or "", "state": "joined"},
                       {"contact": to, "name": to_name or "", "state": "ringing"}]
                call = {"id": cid, "room": "acct-" + _rid(16), "kind": "dm", "to": to,
                        "to_name": to_name or "",
                        "from": caller, "from_name": caller_name or "", "video": bool(video),
                        "state": "ringing", "members": mem,
                        "created_at": ms, "expires_at": ms + RING_SECONDS * 1000,
                        "_started": now, "_ended": now, "_answered_at": None,
                        "_joined": [caller], "_ptt": [], "_translated": False, "_log_rows": {}}
            else:
                mem = []
                for m in members or []:
                    c = m.get("contact") if isinstance(m, dict) else str(m)
                    nm = (m.get("name") if isinstance(m, dict) else "") or ""
                    mem.append({"contact": c, "name": nm, "state": "joined" if c == caller else "ringing"})
                call = {"id": cid, "room": "acct-" + _rid(16), "kind": "group", "gid": gid,
                        "group_name": group_name or "",
                        "from": caller, "from_name": caller_name or "", "video": bool(video),
                        "state": "ringing", "members": mem,
                        "created_at": ms, "expires_at": ms + RING_SECONDS * 1000,
                        "_started": now, "_ended": now, "_answered_at": None,
                        "_joined": [caller], "_ptt": [], "_translated": False, "_log_rows": {}}
            self.calls[cid] = call
            self._notify()
            return self._view(call)

    def get(self, contact, cid):
        with self.cond:
            self._sweep()
            return self._view(self._call_for(cid, contact))

    def presence(self, contact, wait=0, live=None):
        try:
            wait = float(wait if wait is not None else 0)
        except (TypeError, ValueError):
            wait = 0
        wait = max(0.0, min(wait, PRESENCE_WAIT))
        live_ids = [str(x) for x in (live or [])[:50]] if isinstance(live, list) else []
        with self.cond:
            self._sweep()
            deadline = self.clock() + wait

            def ringing_to_me():
                out = []
                for call in self.calls.values():
                    if call.get("state") != "ringing":
                        continue
                    m = self._member(call, contact)
                    if m is not None and m.get("state") == "ringing":
                        out.append(self._view(call))
                return out

            def live_calls():
                out = []
                for cid in live_ids:
                    call = self.calls.get(cid)
                    if call is not None and self._member(call, contact) is not None:
                        out.append(self._view(call))
                return out

            def snapshot():
                snap = []
                for cid in live_ids:
                    call = self.calls.get(cid)
                    if call is None:
                        snap.append((cid, None))
                    else:
                        snap.append((cid, call.get("state"),
                                     tuple((m.get("contact"), m.get("state")) for m in call["members"])))
                return snap

            ring = ringing_to_me()
            if ring or wait <= 0 or self.clock() >= deadline:
                if ring:
                    return {"calls": ring}
                return {"calls": live_calls()}
            snap0 = snapshot()
            while True:
                left = deadline - self.clock()
                if left <= 0:
                    break
                self.cond.wait(timeout=min(left, 1.0))
                self._sweep()
                ring = ringing_to_me()
                if ring or snapshot() != snap0:
                    break
            ring = ringing_to_me()
            live_out = live_calls()
            seen = {c["id"] for c in ring}
            return {"calls": ring + [c for c in live_out if c["id"] not in seen]}

    # ---------- 應答／掛斷 ----------
    def action(self, contact, cid, action):
        with self.cond:
            self._sweep()
            call = self._call_for(cid, contact)
            m = self._member(call, contact)
            now = self.clock()
            if action == "answer":
                # A26 修正：群組通話已有第一人接聽（state active）後，其他 ringing 成員仍可接聽。
                if call.get("state") not in ("ringing", "active"):
                    raise CallError(409, "這通電話已結束")
                if m.get("state") != "ringing":
                    raise CallError(409, "不能接聽這通電話")
                m["state"] = "joined"
                call["state"] = "active"
                if call.get("_answered_at") is None:
                    call["_answered_at"] = now
                if contact not in call.setdefault("_joined", []):
                    call["_joined"].append(contact)
            elif action == "decline":
                if m.get("state") != "ringing":
                    raise CallError(409, "不能拒接這通電話")
                m["state"] = "declined"
                if call.get("kind") == "dm":
                    call["state"] = "declined"
                    call["_ended"] = now
                else:
                    if not any(x.get("state") == "ringing" for x in call["members"]):
                        joined = [x for x in call["members"] if x.get("state") == "joined"]
                        call["state"] = "active" if len(joined) > 1 else "ended"
                        if call["state"] == "ended":
                            call["_ended"] = now
            elif action == "hangup":
                if m.get("state") in ("left", "declined"):
                    raise CallError(409, "你已經離開這通電話")
                m["state"] = "left"
                call["_ended"] = now
                if call.get("kind") == "dm":
                    call["state"] = "ended"
                else:
                    others = [x for x in call["members"]
                              if x.get("contact") != contact and x.get("state") in ("joined", "ringing")]
                    if not others:
                        call["state"] = "ended"
                        call["_ended"] = now
                    elif not any(x.get("state") == "ringing" for x in call["members"]):
                        call["state"] = "active"
            elif action == "cancel":
                if contact != call.get("from"):
                    raise CallError(403, "只有撥打者可以取消")
                if call.get("state") != "ringing":
                    raise CallError(409, "這通電話已經不是響鈴中")
                call["state"] = "cancelled"
                call["_ended"] = now
                for x in call["members"]:
                    if x.get("state") == "ringing":
                        x["state"] = "left"
            else:
                raise CallError(404, "not found")
            self._finalize_logs(call)
            self._notify()
            return self._view(call)

    # ---------- Signaling ----------
    def signal(self, contact, cid, to, signal):
        with self.cond:
            self._sweep()
            call = self._call_for(cid, contact)
            if call.get("state") not in ("ringing", "active"):
                raise CallError(409, "這通電話已結束")
            if not isinstance(to, str) or not to:
                raise CallError(400, "格式不對")
            if not isinstance(signal, dict):
                raise CallError(400, "格式不對")
            stype = signal.get("type")
            if stype not in ("offer", "answer", "candidate", "caption", "bye", "ptt", "reaction", "board"):
                raise CallError(400, "訊號格式不對")
            if stype == "ptt":
                if signal.get("state") not in ("start", "stop"):
                    raise CallError(400, "訊號格式不對")
            if stype == "reaction":
                # A28：視訊快捷反應（只有 id；6 種片語／emoji）
                if signal.get("id") not in ("heart", "laugh", "party", "got_it", "again", "slower"):
                    raise CallError(400, "訊號格式不對")
            if stype == "board":
                # A29：視訊畫布（一起看照片、圈選）；image 分片 4000 字、單筆上限 64KB
                op = signal.get("op")
                if op not in ("show", "image", "mark", "clear", "end"):
                    raise CallError(400, "訊號格式不對")
                board = signal.get("board")
                if not isinstance(board, str) or not (1 <= len(board) <= 100):
                    raise CallError(400, "訊號格式不對")
                if "page" in signal and signal.get("page") is not None:
                    if not isinstance(signal.get("page"), str) or len(signal.get("page")) > 300:
                        raise CallError(400, "訊號格式不對")
                for k in ("i", "n"):
                    if k in signal and signal.get(k) is not None and type(signal.get(k)) is not int:
                        raise CallError(400, "訊號格式不對")
                if op == "image":
                    d = signal.get("d")
                    if not isinstance(d, str) or not d or len(d) > SIGNAL_MAX_BYTES:
                        raise CallError(400, "訊號格式不對")
                    i = signal.get("i")
                    n = signal.get("n")
                    if (i is not None and not (0 <= i <= 10000)) or (n is not None and not (1 <= n <= 10000)):
                        raise CallError(400, "訊號格式不對")
                    if i is not None and n is not None and i >= n:
                        raise CallError(400, "訊號格式不對")
                if op == "mark":
                    for k in ("x", "y", "u", "v"):
                        if k in signal and signal.get(k) is not None:
                            v = signal.get(k)
                            if isinstance(v, bool) or not isinstance(v, (int, float)) or v != v or v in (float("inf"), float("-inf")):
                                raise CallError(400, "訊號格式不對")
            if stype in ("offer", "answer"):
                sdp = signal.get("sdp")
                if not isinstance(sdp, str) or not sdp or len(sdp.encode("utf-8")) > SIGNAL_MAX_BYTES:
                    raise CallError(400, "訊號格式不對")
            if stype == "candidate":
                cand = signal.get("c")
                if isinstance(cand, str) and len(cand.encode("utf-8")) > SIGNAL_MAX_BYTES:
                    raise CallError(400, "訊號格式不對")
                if not isinstance(cand, str) or not cand:
                    raise CallError(400, "訊號格式不對")
            if stype == "caption":
                text = signal.get("text")
                if not isinstance(text, str) or not text.strip() or len(text) > CAPTION_MAX:
                    raise CallError(400, "字幕格式不對")
                if signal.get("lang") is not None and (not isinstance(signal.get("lang"), str)
                                                       or len(signal.get("lang")) > 20):
                    raise CallError(400, "字幕格式不對")
            if to == "*":
                if call.get("kind") != "group":
                    raise CallError(400, "只有群組通話可以廣播")
            elif self._member(call, to) is None:
                raise CallError(400, "不是這通電話的成員")
            elif to == contact:
                raise CallError(400, "不能傳給自己")
            self.seq += 1
            seq = self.seq
            now = self.clock()
            msg = {"from": contact, "seq": seq, "signal": copy.deepcopy(signal),
                   "at": int(now * 1000), "_at": now}
            if stype == "ptt" and signal.get("state") == "start":
                if contact not in call.setdefault("_ptt", []):
                    call["_ptt"].append(contact)
            if stype == "caption":
                call["_translated"] = True
            if to == "*":
                key = (call["id"], "*")
                q = [m for m in self._signal_q.get(key, []) if now - m["_at"] < SIGNAL_TTL]
                q.append(msg)
                self._signal_q[key] = q[-MAX_SIGNALS:]
            else:
                key = (call["id"], to)
                q = [m for m in self._signal_q.get(key, []) if now - m["_at"] < SIGNAL_TTL]
                q.append(msg)
                self._signal_q[key] = q[-MAX_SIGNALS:]
            self._notify()
            return {"ok": True, "seq": seq}

    # ---------- A30：通話紀錄快照（server 寫進 call_log；idempotent） ----------
    def _rows_for(self, call, now):
        """算一通電話每位成員的通話紀錄（只算已定案：整通結束，或該成員已離開／拒接）。"""
        state = call.get("state")
        terminal = state in ("ended", "missed", "declined", "cancelled")
        kind = "video" if call.get("video") else "voice"
        started = call.get("_started", now)
        answered_at = call.get("_answered_at")
        ended = call.get("_ended") if terminal else now
        if answered_at:
            answered_at = min(answered_at, ended) if terminal else answered_at
        dur = max(0, int(ended - answered_at)) if answered_at else 0
        if answered_at:
            ring = max(0, int(answered_at - started))
        elif terminal:
            ring = max(0, int(min(ended, started + RING_SECONDS) - started))
        else:
            ring = 0
        joined = set(call.get("_joined") or [call.get("from")])
        if call.get("kind") == "group":
            participants = max(1, len(joined))
        else:
            participants = 2 if len(call.get("members") or []) >= 2 else len(call.get("members") or [])
        rows = []
        for m in call.get("members") or []:
            contact = m.get("contact")
            if not contact:
                continue
            # A30：狀態已定案（整通結束／成員離開或拒接），或已接聽進行中（answered→active 就要有一列）
            finalized = (terminal or m.get("state") in ("left", "declined")
                         or (answered_at is not None and m.get("state") == "joined"))
            if not finalized:
                continue
            if call.get("kind") == "dm":
                caller = call.get("from")
                if contact == caller:
                    peer = call.get("to")
                    nm = call.get("to_name") or ""
                    direction = "out" if (answered_at or contact in joined and state == "ended") else "out_missed"
                    if answered_at:
                        direction = "out"
                else:
                    peer = caller
                    nm = call.get("from_name") or ""
                    if m.get("state") == "declined":
                        direction = "declined"
                    elif answered_at:
                        direction = "in"
                    else:
                        direction = "missed"
            else:
                peer = None
                nm = call.get("group_name") or ""
                if contact == call.get("from"):
                    direction = "out"
                elif contact in joined:
                    direction = "in"
                elif m.get("state") == "declined":
                    direction = "declined"
                else:
                    direction = "missed"
            rows.append({"call_id": call["id"], "member_contact": contact, "peer": peer,
                         "gid": call.get("gid"), "from": call.get("from"), "name": nm,
                         "kind": kind, "ptt": contact in (call.get("_ptt") or []),
                         "dir": direction, "at": int(call.get("created_at") or 0),
                         "dur_sec": dur, "ring_sec": ring, "participants": participants,
                         "translated": bool(call.get("_translated"))})
        return rows

    def _finalize_logs(self, call):
        """把目前定案的列快取在 call 上（仍在通話中的成員之後會再更新）。"""
        try:
            now = self.clock()
            for r in self._rows_for(call, now):
                call.setdefault("_log_rows", {})[r["member_contact"]] = r
        except Exception:
            pass

    def log_rows(self):
        """回傳所有通話已定案的成員紀錄列（server 每次動作後呼叫 sync_call_log）。"""
        with self.cond:
            now = self.clock()
            self._sweep()
            out = []
            for call in self.calls.values():
                self._finalize_logs(call)
                for r in (call.get("_log_rows") or {}).values():
                    out.append(copy.deepcopy(r))
            return out

    def signals(self, contact, cid, after=0, wait=0):
        try:
            after = int(after or 0)
        except (TypeError, ValueError):
            after = 0
        try:
            wait = float(wait if wait is not None else 0)
        except (TypeError, ValueError):
            wait = 0
        wait = max(0.0, min(wait, PRESENCE_WAIT))
        with self.cond:
            self._sweep()
            call = self._call_for(cid, contact)
            deadline = self.clock() + wait

            def collect():
                self._sweep()
                items = []
                items.extend(self._signal_q.get((call["id"], contact), []))
                for m in self._signal_q.get((call["id"], "*"), []):
                    if m.get("from") != contact:
                        items.append(m)
                items = [m for m in items if m["seq"] > after]
                items.sort(key=lambda m: m["seq"])
                return [{"from": m["from"], "seq": m["seq"], "signal": copy.deepcopy(m["signal"]),
                         "at": m["at"]} for m in items]

            res = collect()
            if res or wait <= 0 or self.clock() >= deadline:
                return {"signals": res}
            while True:
                left = deadline - self.clock()
                if left <= 0:
                    break
                self.cond.wait(timeout=left)
                res = collect()
                if res:
                    return {"signals": res}
            return {"signals": collect()}
