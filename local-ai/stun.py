"""大D的主機的 STUN 服務（UDP，預設 3478）：遠距對話的兩支手機問「我在外面看起來的位址是什麼」，用來點對點直連。

只做 RFC 5389 的 Binding 請求 → 回 XOR-MAPPED-ADDRESS（跟 MAPPED-ADDRESS），不轉送任何資料（不是 TURN）。
沒有帳號密碼：STUN 只告訴對方它自己的公開位址，不會洩漏別的東西；每個來源每秒最多 20 個請求。
家裡的路由器要把 UDP 3478 轉到這台 Mac，外面的手機才問得到。
"""
import socket
import struct
import threading
import time

MAGIC = 0x2112A442
BINDING_REQUEST = 0x0001
BINDING_SUCCESS = 0x0101
ATTR_MAPPED = 0x0001
ATTR_XOR_MAPPED = 0x0020
ATTR_SOFTWARE = 0x8022
RATE_PER_SEC = 20


def _attr(kind, value):
    pad = (4 - len(value) % 4) % 4
    return struct.pack("!HH", kind, len(value)) + value + b"\0" * pad


def response(packet, addr):
    """收到的封包是 Binding 請求 → 回應封包；不是就回 None。"""
    if len(packet) < 20:
        return None
    mtype, mlen, magic = struct.unpack("!HHI", packet[:8])
    if mtype != BINDING_REQUEST or magic != MAGIC or mlen + 20 > len(packet) or mtype & 0xC000:
        return None
    tid = packet[8:20]
    ip, port = addr[0], addr[1]
    try:
        raw = socket.inet_aton(ip)
    except OSError:
        return None   # 只回 IPv4
    xport = port ^ (MAGIC >> 16)
    xip = struct.unpack("!I", raw)[0] ^ MAGIC
    body = (_attr(ATTR_XOR_MAPPED, struct.pack("!BBHI", 0, 1, xport, xip)) +
            _attr(ATTR_MAPPED, struct.pack("!BBH", 0, 1, port) + raw) +
            _attr(ATTR_SOFTWARE, b"dylan-host"))
    return struct.pack("!HHI", BINDING_SUCCESS, len(body), MAGIC) + tid + body


class StunServer:
    def __init__(self, port=3478, host="0.0.0.0", clock=time.time):
        self.port = port
        self.host = host
        self.clock = clock
        self.sock = None
        self.hits = {}

    def _allowed(self, ip):
        now = int(self.clock())
        n = self.hits.get(ip)
        if not n or n[0] != now:
            self.hits[ip] = [now, 1]
            if len(self.hits) > 5000:
                self.hits = {k: v for k, v in self.hits.items() if v[0] == now}
            return True
        n[1] += 1
        return n[1] <= RATE_PER_SEC

    def handle(self, packet, addr):
        if not self._allowed(addr[0]):
            return None
        return response(packet, addr)

    def serve(self):
        while True:
            try:
                data, addr = self.sock.recvfrom(2048)
            except OSError:
                return
            out = self.handle(data, addr)
            if out:
                try:
                    self.sock.sendto(out, addr)
                except OSError:
                    pass

    def start(self):
        """在背景執行緒開始；開不了（連接埠被佔用）就回 False。"""
        try:
            self.sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
            self.sock.bind((self.host, self.port))
        except OSError:
            self.sock = None
            return False
        threading.Thread(target=self.serve, daemon=True, name="stun").start()
        return True

    def stop(self):
        if self.sock:
            self.sock.close()
            self.sock = None
