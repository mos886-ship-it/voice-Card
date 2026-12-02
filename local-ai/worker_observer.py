"""Run from a separate provisioned state directory. Never accept or dispatch jobs."""
import ipaddress
import os
import threading
from http.server import ThreadingHTTPServer

if __name__ == "__main__":
    # Refuse to import the server until the observation-only settings are checked.
    import json
    from pathlib import Path

    directory = Path(__file__).resolve().parent
    if directory == Path.home() / "dylan-local":
        raise SystemExit("Observer must use its own state directory.")
    config = json.loads((directory / "config.json").read_text(encoding="utf-8"))
    if config.get("coordinator_only") is not True or any(
        config.get(key) is not False for key in (
            "worker_asr", "worker_chat", "worker_reports", "worker_audio_reports", "worker_asr_jobs"
        )
    ):
        raise SystemExit("Observer requires coordinator-only mode and all dispatch flags off.")

    from server import Handler

    class ObservationHandler(Handler):
        def do_GET(self):
            if self.client_address[0] == "127.0.0.1" and self.path == "/v1/health":
                return super().do_GET()
            self._json(404, {"error": "觀察總機只提供本機狀態查詢"})

        def do_POST(self):
            if self.path in ("/v1/worker/hello", "/v1/worker/next"):
                return self._worker_route("POST")
            self._json(404, {"error": "觀察總機不接受工作"})

        def do_DELETE(self):
            self._json(404, {"error": "觀察總機不接受資料變更"})

        def log_message(self, *_args):
            pass

    port = int(config["port"])
    bind = ipaddress.IPv4Address(os.environ.get("DYLAN_OBSERVER_BIND", "127.0.0.1"))
    if not (bind.is_loopback or bind in ipaddress.IPv4Network("10.0.0.0/8")
            or bind in ipaddress.IPv4Network("172.16.0.0/12")
            or bind in ipaddress.IPv4Network("192.168.0.0/16")):
        raise SystemExit("Observer requires a loopback or LAN interface.")

    locations = [("127.0.0.1", port)]
    if not bind.is_loopback:
        locations.append((str(bind), port))
    listeners = [ThreadingHTTPServer(location, ObservationHandler) for location in locations]
    for listener in listeners[1:]:
        threading.Thread(target=listener.serve_forever, daemon=True).start()
    print("Worker observer ready", flush=True)
    listeners[0].serve_forever()
