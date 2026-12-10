"""Exercise the real main entry point with fake models and isolated listeners."""

import json
import os
from pathlib import Path
import socket
import struct
import subprocess
import sys
import tempfile
import unittest

from identity_http_test import available_port, request, wait_for

HERE = Path(__file__).resolve().parent
LAUNCHER = """
import runpy
import sys
import types
from pathlib import Path

server = Path(sys.argv[1])
sys.path.insert(0, str(server.parent))
sys.argv = [str(server)]
for name in ("numpy", "opencc", "funasr", "mlx_lm"):
    sys.modules[name] = types.ModuleType(name)
sys.modules["opencc"].OpenCC = lambda *_: None
sys.modules["funasr"].AutoModel = lambda **_: None
sys.modules["mlx_lm"].load = lambda *_: (None, None)
runpy.run_path(str(server), run_name="__main__")
"""


def environment(folder):
    env = dict(os.environ)
    for name in ("DYLAN_HTTP_PORT", "DYLAN_STUN_BIND_HOST"):
        env.pop(name, None)
    env.update(DYLAN_SERVICE_MODE="full", DYLAN_DATA_DIR=str(folder), DYLAN_BIND_HOST="127.0.0.1",
               DYLAN_IDENTITY_ORIGIN="", DYLAN_TRUSTED_PROXY_IP="", DYLAN_TALK_PG="")
    return env


class ListenerConfigTest(unittest.TestCase):
    def test_override_http_and_stun_without_rewriting_config(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            old_http, http = available_port(), available_port()
            self.assertNotEqual(old_http, http)
            with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as reserved:
                reserved.bind(("127.0.0.2", 0))
                stun = reserved.getsockname()[1]
            cfg = root / "config.json"
            cfg.write_text(json.dumps({"port": old_http, "token": "synthetic-listener-key",
                                       "admin_migrated": True}))
            original = cfg.read_bytes()
            env = environment(root)
            env.update(DYLAN_HTTP_PORT=str(http), DYLAN_STUN_BIND_HOST="127.0.0.2",
                       DYLAN_STUN_PORT=str(stun))
            with subprocess.Popen([sys.executable, "-c", LAUNCHER, str(HERE / "server.py")],
                                  env=env, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL) as host:
                try:
                    wait_for(http, "synthetic-listener-key")
                    status, health = request(http, "/v1/health", token="synthetic-listener-key")
                    self.assertEqual(status, 200)
                    self.assertEqual(health["state"], "ready")
                    self.assertTrue(health["jobs"])
                    self.assertEqual(health["queue"], 0)
                    self.assertFalse(health["busy"])
                    status, models = request(http, "/v1/models", token="synthetic-listener-key")
                    self.assertEqual(status, 200)
                    self.assertTrue(models["data"])
                    self.assertEqual(request(http, "/v1/config", token="synthetic-listener-key",
                                             method="POST", value={})[0], 200)
                    self.assertEqual(json.loads(cfg.read_text())["port"], old_http)
                    self.assertEqual(json.loads(original)["port"], old_http)
                    with self.assertRaises(OSError):
                        socket.create_connection(("127.0.0.1", old_http), timeout=.2)
                    transaction = b"stun-fixture"
                    packet = struct.pack("!HHI12s", 1, 0, 0x2112A442, transaction)
                    with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as client:
                        client.settimeout(1)
                        client.sendto(packet, ("127.0.0.2", stun))
                        reply, origin = client.recvfrom(512)
                    self.assertEqual(origin, ("127.0.0.2", stun))
                    self.assertEqual(reply[:2], b"\x01\x01")
                    self.assertEqual(reply[8:20], transaction)
                finally:
                    if host.poll() is None:
                        host.terminate()
                    host.wait(timeout=5)

    def test_invalid_or_non_ai_overrides_fail_before_loading_models(self):
        with tempfile.TemporaryDirectory() as directory:
            base = environment(directory)
            for change, expected in (
                ({"DYLAN_HTTP_PORT": "0"}, "DYLAN_HTTP_PORT must be an integer"),
                ({"DYLAN_HTTP_PORT": "65536"}, "DYLAN_HTTP_PORT must be an integer"),
                ({"DYLAN_STUN_BIND_HOST": "localhost"}, "literal IPv4"),
                ({"DYLAN_SERVICE_MODE": "non-ai", "DYLAN_STUN_BIND_HOST": "0.0.0.0"},
                 "only supported in full mode"),
            ):
                with self.subTest(change=change):
                    result = subprocess.run([sys.executable, str(HERE / "server.py")],
                                            env={**base, **change}, capture_output=True, text=True, timeout=5)
                    self.assertNotEqual(result.returncode, 0)
                    self.assertIn(expected, result.stderr)
            self.assertFalse(Path(directory, "config.json").exists())


if __name__ == "__main__":
    unittest.main()
