"""Loopback-only coturn policy checks; private peer addresses are STUN attributes only."""

import argparse
import base64
from contextlib import ExitStack
import hashlib
import hmac
import os
from pathlib import Path
import secrets
import socket
import struct
import subprocess
import tempfile
import time

MAGIC = 0x2112A442
REQUESTED_UDP = b"\x11\x00\x00\x00"


def attribute(kind, value):
    return struct.pack("!HH", kind, len(value)) + value + b"\0" * (-len(value) % 4)


def exchange(sock, kind, attrs=(), *, auth=None):
    tid = secrets.token_bytes(12)
    body = b"".join(attribute(k, v) for k, v in attrs)
    if auth is not None:
        user, realm, nonce, password = auth
        body += attribute(6, user) + attribute(0x14, realm) + attribute(0x15, nonce)
        header = struct.pack("!HHI12s", kind, len(body) + 24, MAGIC, tid)
        key = hashlib.md5(user + b":" + realm + b":" + password).digest()
        body += attribute(8, hmac.new(key, header + body, hashlib.sha1).digest())
    sock.send(struct.pack("!HHI12s", kind, len(body), MAGIC, tid) + body)
    packet = sock.recv(2048)
    response, length, magic, response_tid = struct.unpack("!HHI12s", packet[:20])
    if magic != MAGIC or response_tid != tid or len(packet) != 20 + length:
        raise RuntimeError("unexpected TURN response")
    values = {}
    for pos in _attribute_offsets(packet):
        key, count = struct.unpack("!HH", packet[pos:pos + 4])
        values[key] = packet[pos + 4:pos + 4 + count]
    if response == (kind | 0x0100):
        return 200, values
    error = values[9]
    return error[2] * 100 + error[3], values


def _attribute_offsets(packet):
    pos = 20
    while pos < len(packet):
        yield pos
        count = struct.unpack("!H", packet[pos + 2:pos + 4])[0]
        pos += 4 + (count + 3) // 4 * 4


def allocate(sock, secret, identity, expires):
    params = [(0x19, REQUESTED_UDP)]
    status, challenge = exchange(sock, 3, params)
    if status != 401:
        raise RuntimeError(f"expected allocation authentication challenge, got {status}")
    user = f"{expires}:{identity}".encode()
    password = base64.b64encode(hmac.new(secret.encode(), user, hashlib.sha1).digest())
    auth = user, challenge[0x14], challenge[0x15], password
    status, attrs = exchange(sock, 3, params, auth=auth)
    if status == 200 and 0x16 not in attrs:
        raise RuntimeError("allocation omitted relay address")
    return status, auth


def permission(sock, auth, peer):
    xor_ip = struct.unpack("!I", socket.inet_aton(peer))[0] ^ MAGIC
    address = struct.pack("!BBHI", 0, 1, 60000 ^ (MAGIC >> 16), xor_ip)
    return exchange(sock, 8, [(0x12, address)], auth=auth)[0]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--turnserver", default="turnserver")
    args = parser.parse_args()
    os.umask(0o077)
    template = Path(__file__).with_name("turnserver.s1-candidate.conf.example").read_text()
    secret = secrets.token_hex(32)
    config = template.replace("@S1_RELAY_IPV4@", "127.0.0.1").replace("@TURN_REST_SECRET@", secret)
    # Keep the production peer rules, but use loopback-only listeners and small test quotas.
    config = "\n".join(line for line in config.splitlines() if not line.startswith("external-ip=")) + "\n"
    for before, after in (("listening-port=3479", "listening-port=53481"),
                          ("min-port=49160", "min-port=55060"),
                          ("max-port=49200", "max-port=55069"),
                          ("user-quota=12", "user-quota=1"), ("total-quota=60", "total-quota=2")):
        config = config.replace(before, after)

    with tempfile.TemporaryDirectory(prefix="dylan-turn-policy-") as work, ExitStack() as stack:
        root = Path(work)
        config = config.replace("/run/dylan-s1-turn/", str(root) + "/")
        (root / "test.conf").write_text(config)
        for family, ports in ((socket.SOCK_STREAM, [53481]),
                              (socket.SOCK_DGRAM, [53481, *range(55060, 55070)])):
            for port in ports:
                with socket.socket(socket.AF_INET, family) as reserved:
                    reserved.bind(("127.0.0.1", port))
        log = stack.enter_context((root / "coturn.log").open("wb"))
        server = stack.enter_context(subprocess.Popen(
            [args.turnserver, "-c", str(root / "test.conf")], stdout=log, stderr=subprocess.STDOUT
        ))

        def stop():
            if server.poll() is None:
                server.terminate()
            try:
                server.wait(timeout=5)
            except subprocess.TimeoutExpired:
                server.kill()
                server.wait()

        stack.callback(stop)
        for _ in range(50):
            if server.poll() is not None:
                raise RuntimeError("fixture coturn exited before listening")
            try:
                with socket.create_connection(("127.0.0.1", 53481), timeout=.1):
                    break
            except OSError:
                time.sleep(.05)
        else:
            raise RuntimeError("fixture coturn did not start")

        def client():
            sock = stack.enter_context(socket.socket(socket.AF_INET, socket.SOCK_DGRAM))
            sock.settimeout(3)
            sock.connect(("127.0.0.1", 53481))
            return sock

        expires = int(time.time()) + 600
        first = client()
        status, auth = allocate(first, secret, "fixture-a", expires)
        if status != 200:
            raise RuntimeError(f"first allocation failed: {status}")
        for peer in ("10.0.0.1", "100.64.0.1", "127.0.0.1", "169.254.1.2", "172.16.0.1", "192.168.0.1"):
            status = permission(first, auth, peer)
            if status != 403:
                raise RuntimeError(f"expected private peer rejection 403, got {status}")
        if allocate(client(), secret, "fixture-a", expires)[0] != 486:
            raise RuntimeError("expected per-user allocation quota rejection 486")
        if allocate(client(), secret, "fixture-b", expires)[0] != 200:
            raise RuntimeError("second authorized user should be able to allocate")
        if allocate(client(), secret, "fixture-c", expires)[0] != 486:
            raise RuntimeError("expected total allocation quota rejection 486")
        if exchange(first, 4, [(0x0d, b"\0" * 4)], auth=auth)[0] != 200:
            raise RuntimeError("allocation release failed")
        for _ in range(24):
            with client() as retry:
                status, _ = allocate(retry, secret, "fixture-c", expires)
            if status == 200:
                break
            if status != 486:
                raise RuntimeError(f"unexpected allocation recovery status: {status}")
            time.sleep(.25)
        else:
            raise RuntimeError("released capacity did not restore an allocation within six seconds")
        print("Six private/loopback peer permissions rejected (403).")
        print("Per-user and total quota rejected excess allocations (486); release restored capacity.")


if __name__ == "__main__":
    main()
