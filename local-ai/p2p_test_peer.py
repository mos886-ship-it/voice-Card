"""直連測試用的「另一支手機」Ana（在電腦上跑）：經主機打給 App，再用 WebRTC 資料通道直接傳話。

需要 aiortc（另外裝在測試用的 Python 環境，不是主機要的套件）：
    py -3.11 -m venv rtcenv && rtcenv/Scripts/python -m pip install --only-binary=:all: aiortc
用法：rtcenv/Scripts/python p2p_test_peer.py <主機位址> <主存取碼> <要打給的聯絡人 id>
App 接聽後印出「DATA CHANNEL OPEN」、送一句過去；App 用測試版的 intent（debug_talk_say、debug_talk_clip）送回來會印「DIRECT FROM PHONE」。
"""
import asyncio
import json
import sys
import time
import urllib.request

from aiortc import RTCPeerConnection, RTCSessionDescription, RTCConfiguration, RTCIceServer
from aiortc.sdp import candidate_from_sdp

BASE, MAIN, TO = sys.argv[1], sys.argv[2], sys.argv[3]


def http(method, path, body=None, headers=None):
    req = urllib.request.Request(BASE + path, method=method, data=json.dumps(body).encode() if body is not None else None,
                                 headers={"Content-Type": "application/json", **(headers or {})})
    try:
        with urllib.request.urlopen(req, timeout=40) as r:
            return json.loads(r.read() or b"{}")
    except urllib.error.HTTPError as e:
        return {"error": e.read().decode(), "code": e.code}


def log(*a):
    print(time.strftime("%H:%M:%S"), *a, flush=True)


async def main():
    reg = http("POST", "/v1/talk/register", {"name": "Ana", "lang": "es-ES"}, {"Authorization": "Bearer " + MAIN})
    ct = reg["contact"]["token"]
    call = http("POST", "/v1/talk/call", {"to": TO, "name": "Ana", "lang": "es-ES", "p2p": True}, {"X-Contact-Token": ct})
    room, tok, me = call["room"], call["token"], call["member"]
    log("calling, room", room, "stun_port", call.get("stun_port"))
    H = {"X-Talk-Token": tok}
    pc = RTCPeerConnection(RTCConfiguration(iceServers=[RTCIceServer(urls=f"stun:127.0.0.1:{call.get('stun_port', 3478)}")]))
    got = []
    opened = asyncio.Event()
    peer = None
    after = 0

    ch = pc.createDataChannel("talk", ordered=True)

    @ch.on("open")
    def _open():
        log("DATA CHANNEL OPEN")
        opened.set()

    @ch.on("message")
    def _msg(m):
        j = json.loads(m)
        if j.get("t") == "line":
            log("DIRECT FROM PHONE:", j.get("final"), j.get("text"))
            got.append(j)
        elif j.get("t") == "clip":
            log("direct clip chunk", j.get("i"), "/", j.get("n"))

    @pc.on("connectionstatechange")
    async def _st():
        log("pc state", pc.connectionState)

    loop = asyncio.get_event_loop()
    deadline = time.time() + 240
    sent_offer = False
    while time.time() < deadline:
        res = await loop.run_in_executor(None, lambda: http("GET", f"/v1/talk/{room}?after={after}&wait=5", None, H))
        if "error" in res:
            log("poll error", res); break
        after = res.get("seq", after)
        others = [m for m in res.get("members", []) if m["id"] != me]
        if others and not sent_offer:
            peer = others[0]["id"]
            log("joined:", others[0]["name"], "p2p", others[0].get("p2p"))
            await pc.setLocalDescription(await pc.createOffer())
            http("POST", f"/v1/talk/{room}/sig", {"to": peer, "data": json.dumps({"type": "offer", "sdp": pc.localDescription.sdp})}, H)
            sent_offer = True
            log("offer sent")
        for m in res.get("msgs", []):
            if "sig" in m:
                s = json.loads(m["sig"])
                if s["type"] == "answer":
                    await pc.setRemoteDescription(RTCSessionDescription(s["sdp"], "answer"))
                    log("answer set")
                elif s["type"] == "cand" and s.get("c"):
                    c = candidate_from_sdp(s["c"].split(":", 1)[1] if s["c"].startswith("candidate:") else s["c"])
                    c.sdpMid = s.get("mid"); c.sdpMLineIndex = s.get("idx")
                    await pc.addIceCandidate(c)
            elif "text" in m and m.get("from") != me:
                log("VIA HOST FROM PHONE:", m.get("final"), m.get("text"))
        if opened.is_set() and not getattr(main, "said", False):
            main.said = True
            ch.send(json.dumps({"t": "line", "line": "a1", "text": "Hola, ¿cómo estás?", "lang": "es-ES", "final": True}))
            log("sent a line directly")
        if res.get("ended"):
            log("ended"); break
    log("summary: open", opened.is_set(), "direct lines received", len(got))
    await pc.close()


asyncio.run(main())
