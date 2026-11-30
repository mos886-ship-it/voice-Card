"""Run one real Breeze request through the production ASR handler on loopback."""

import argparse
from contextlib import redirect_stdout
import importlib.util
import json
import os
from pathlib import Path
import resource
import secrets
import shutil
import sys
import tempfile
import threading
import time
import types
import urllib.request
import wave

from http.server import ThreadingHTTPServer

HERE = Path(__file__).resolve().parent
MODULES = ("server", "workers", "pairing", "jobs", "usage", "talk", "fetchurl", "stun", "push")


def load_isolated_server(directory, token):
    for name in MODULES:
        shutil.copyfile(HERE / f"{name}.py", directory / f"{name}.py")
    domains = HERE.parent / "shared/src/main/assets/report_domains.json"
    shutil.copyfile(domains, directory / domains.name)
    config = directory / "config.json"
    config.touch(mode=0o600)
    config.write_text(json.dumps({"token": token}), encoding="utf-8")
    # server.py loads both report models at import. Replace their loaders in this
    # one-shot process, leaving the real MLX Whisper and ASR handler in place.
    funasr = types.ModuleType("funasr")
    funasr.AutoModel = lambda **kwargs: None
    llm = types.ModuleType("mlx_lm")
    llm.load = lambda repo: (None, None)
    sys.modules.update(funasr=funasr, mlx_lm=llm)
    sys.path.insert(0, str(directory))
    spec = importlib.util.spec_from_file_location("dylan_isolated_server", directory / "server.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    if module.CUR["state"] != "ready" or module.CUR["llm_obj"] != ("mlx", (None, None)):
        raise RuntimeError("無法確認報告模型已隔離")
    module.CUR.update(asr="breeze", llm=None, llm_obj=None)
    return module


def run(wav):
    token = secrets.token_urlsafe(32)
    with tempfile.TemporaryDirectory(prefix="dylan-breeze-check-") as tmp:
        with redirect_stdout(sys.stderr):
            module = load_isolated_server(Path(tmp), token)
        module.log = lambda message: print(message, file=sys.stderr, flush=True)

        class Handler(module.Handler):
            def do_POST(self):
                if self.path == "/v1/asr":
                    self._quick_asr()
                else:
                    self.send_error(404)

            def log_message(self, *args):
                pass

        with ThreadingHTTPServer(("127.0.0.1", 0), Handler) as host:
            thread = threading.Thread(target=host.serve_forever)
            thread.start()
            try:
                request = urllib.request.Request(
                    f"http://127.0.0.1:{host.server_port}/v1/asr",
                    data=wav.read_bytes(),
                    headers={"Authorization": f"Bearer {token}", "X-Lang": "nan"},
                )
                started = time.monotonic()
                opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))
                with opener.open(request, timeout=120) as response:
                    route = response.headers.get("X-Dylan-ASR-Route")
                    result = json.load(response)
                    if response.status != 200 or route != "local":
                        raise RuntimeError("未走隔離本機辨識路徑")
                return {
                    "http": 200, "route": route, "asr_ms": result["ms"],
                    "elapsed_ms": round((time.monotonic() - started) * 1000),
                    "peak_rss_bytes": resource.getrusage(resource.RUSAGE_SELF).ru_maxrss,
                    "text": result["text"],
                }
            finally:
                host.shutdown()
                thread.join()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("wav", type=Path, help="16 kHz 單聲道 16-bit PCM WAV，最多 30 秒")
    args = parser.parse_args()
    if sys.platform != "darwin":
        parser.error("此測試需要 macOS 與 MLX")
    try:
        with wave.open(str(args.wav), "rb") as wav:
            if (wav.getframerate(), wav.getnchannels(), wav.getsampwidth()) != (16000, 1, 2):
                parser.error("音檔須為 16 kHz 單聲道 16-bit PCM")
            if not 0 < wav.getnframes() <= 30 * 16000:
                parser.error("音檔須含聲音樣本且長度最多 30 秒")
    except (OSError, EOFError, wave.Error) as error:
        parser.error(str(error))
    os.environ["HF_HUB_OFFLINE"] = "1"
    print(json.dumps(run(args.wav), ensure_ascii=False))


if __name__ == "__main__":
    main()
