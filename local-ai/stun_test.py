"""STUN 服務的測試：python stun_test.py（會在本機開一個 UDP 連接埠）"""
import os
import socket
import struct
import unittest

import stun


def request():
    tid = os.urandom(12)
    return struct.pack("!HHI", stun.BINDING_REQUEST, 0, stun.MAGIC) + tid, tid


def parse_xor(resp):
    mtype, mlen, magic = struct.unpack("!HHI", resp[:8])
    i = 20
    while i < 20 + mlen:
        kind, ln = struct.unpack("!HH", resp[i:i + 4])
        val = resp[i + 4:i + 4 + ln]
        if kind == stun.ATTR_XOR_MAPPED:
            _, fam, xport, xip = struct.unpack("!BBHI", val)
            return socket.inet_ntoa(struct.pack("!I", xip ^ stun.MAGIC)), xport ^ (stun.MAGIC >> 16)
        i += 4 + ln + (4 - ln % 4) % 4
    return None


class StunTest(unittest.TestCase):
    def test_response_has_xor_mapped_address(self):
        req, tid = request()
        resp = stun.response(req, ("203.0.113.7", 54321))
        self.assertEqual(stun.BINDING_SUCCESS, struct.unpack("!H", resp[:2])[0])
        self.assertEqual(tid, resp[8:20])
        self.assertEqual(("203.0.113.7", 54321), parse_xor(resp))

    def test_ignores_garbage(self):
        self.assertIsNone(stun.response(b"hello", ("1.2.3.4", 1)))
        self.assertIsNone(stun.response(b"\0" * 20, ("1.2.3.4", 1)))   # magic 不對

    def test_rate_limit(self):
        s = stun.StunServer(clock=lambda: 100.0)
        req, _ = request()
        ok = sum(1 for _ in range(30) if s.handle(req, ("9.9.9.9", 1)))
        self.assertEqual(stun.RATE_PER_SEC, ok)

    def test_real_udp(self):
        s = stun.StunServer(port=0, host="127.0.0.1")
        s.port = 0
        self.assertTrue(s.start())
        port = s.sock.getsockname()[1]
        c = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        c.settimeout(2)
        req, _ = request()
        c.sendto(req, ("127.0.0.1", port))
        resp, _ = c.recvfrom(2048)
        self.assertEqual(("127.0.0.1", c.getsockname()[1]), parse_xor(resp))
        c.close()
        s.stop()


if __name__ == "__main__":
    unittest.main()
