"""Validate S1 coturn allocations and bidirectional media with app-generated credentials."""

import argparse
import json
import os
from pathlib import Path
import re
import secrets
import socket
import subprocess
import sys
import tempfile
import threading
import time

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent))
from talk import Rooms
from turn_peer_counters import summarize


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--turnserver", default="turnserver")
    parser.add_argument("--client", default="turnutils_uclient")
    args = parser.parse_args()
    os.umask(0o077)

    host, turn_port = "127.0.0.1", 53480
    relay_ports = range(55040, 55056)
    for sock_type, ports in ((socket.SOCK_STREAM, [turn_port]),
                             (socket.SOCK_DGRAM, [turn_port, *relay_ports])):
        for port in ports:
            with socket.socket(socket.AF_INET, sock_type) as check:
                check.bind((host, port))

    secret = secrets.token_hex(32)
    rooms = Rooms()
    alice = rooms.register("", "Fixture A", "en", dev="a")["contact"]
    bob = rooms.register("", "Fixture B", "en", dev="b", invited_by=alice["id"])["contact"]
    group = rooms.open_dm(alice["token"], bob["id"])
    relay = rooms.group_direct_poll(alice["token"], group["id"], f"turn:{host}:{turn_port}", secret)["relay"]

    with tempfile.TemporaryDirectory(prefix="dylan-turn-fixture-") as directory, \
         socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as peer:
        work = Path(directory)
        conf = work / "turnserver.conf"
        conf.write_text(
            (HERE / "turnserver.s1-fixture.conf").read_text(encoding="utf-8")
            + f"verbose\nstatic-auth-secret={secret}\nuserdb={work / 'turndb'}\npidfile={work / 'turn.pid'}\n",
            encoding="utf-8",
        )
        peer.bind((host, 0))
        peer.settimeout(.2)
        peer_port = peer.getsockname()[1]
        stopped = threading.Event()
        received = []

        def echo():
            while not stopped.is_set():
                try:
                    payload, address = peer.recvfrom(4096)
                except TimeoutError:
                    continue
                if address[0] == host and address[1] in relay_ports:
                    received.append(address[1])
                    peer.sendto(payload, address)

        worker = threading.Thread(target=echo)
        worker.start()
        try:
            with (work / "turn.log").open("w+") as log, subprocess.Popen(
                [args.turnserver, "-c", str(conf)], stdout=log, stderr=subprocess.STDOUT
            ) as server:
                try:
                    for _ in range(50):
                        if server.poll() is not None:
                            raise RuntimeError("coturn failed to start")
                        try:
                            with socket.create_connection((host, turn_port), timeout=.1):
                                break
                        except OSError:
                            time.sleep(.05)
                    else:
                        raise RuntimeError("coturn did not open its loopback listener")
                    for label, flags in (("UDP", []), ("TCP", ["-t"])):
                        before = len(received)
                        try:
                            run = subprocess.run(
                                [args.client, *flags, "-c", "-n", "8", "-z", "25",
                                 "-p", str(turn_port), "-e", host, "-r", str(peer_port),
                                 "-u", relay["username"], "-w", relay["password"], host],
                                capture_output=True, text=True, timeout=12,
                            )
                        except subprocess.TimeoutExpired:
                            raise RuntimeError(f"{label} TURN relay timed out") from None
                        counts = re.findall(r"tot_send_msgs=(\d+),\s*tot_recv_msgs=(\d+)",
                                            run.stdout + run.stderr)
                        if run.returncode or not counts or tuple(map(int, counts[-1])) != (8, 8):
                            raise RuntimeError(f"{label} relay failed: exit={run.returncode}, counters={counts[-1:]}")
                        if len(received) - before != 8:
                            raise RuntimeError(f"{label} fixture expected eight packets from the allocation")
                        print(f"{label} to TURN, UDP media relay: 8 sent, 8 echoed, 8 received")
                finally:
                    if server.poll() is None:
                        server.terminate()
                    try:
                        server.wait(timeout=5)
                    except subprocess.TimeoutExpired:
                        server.kill()
                        server.wait()
                log.seek(0)
                counters = summarize(log, {relay["username"]})
                if counters != {"bidirectional_sessions": 2, "peer_rx_packets": 16,
                                "peer_rx_bytes": 1600, "peer_tx_packets": 16, "peer_tx_bytes": 1600}:
                    raise RuntimeError(f"Coturn media counters did not match the isolated echo test: {counters}")
                print(json.dumps(counters, sort_keys=True))
        finally:
            stopped.set()
            worker.join(timeout=2)


if __name__ == "__main__":
    main()
