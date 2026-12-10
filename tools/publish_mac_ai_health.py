"""Publish a fresh local Mac AI health sample over the existing S1 SSH tunnel."""

import http.client
import json
from pathlib import Path
import sys

CONFIG = Path.home() / "dylan-local" / "config.json"


def request(port, method, path, token, body=None):
    connection = http.client.HTTPConnection("127.0.0.1", port, timeout=5)
    try:
        connection.request(method, path, body, {
            "Authorization": "Bearer " + token,
            "Content-Type": "application/json",
        })
        response = connection.getresponse()
        return response.status, response.read(65537)
    finally:
        connection.close()


def sample_health(health):
    if (
        health.get("ok") is not True or health.get("jobs") is not True
        or health.get("state") not in ("ready", "loading", "error")
        or type(health.get("busy")) is not bool
        or type(health.get("queue")) is not int or health["queue"] < 0
    ):
        raise ValueError("invalid AI health")
    return {key: health[key] for key in ("state", "busy", "queue")}


def main():
    try:
        token = json.loads(CONFIG.read_text(encoding="utf-8"))["token"]
        status, body = request(48778, "GET", "/v1/health", token)
        if status != 200 or len(body) > 65536:
            print("Mac AI health unavailable; no sample sent", file=sys.stderr)
            return 1
        sample = sample_health(json.loads(body))
        status, _ = request(
            48770, "POST", "/internal/v1/admin/mac-ai-sample", token,
            json.dumps(sample).encode("utf-8")
        )
        if status != 200:
            print(f"S1 sample rejected (HTTP {status})", file=sys.stderr)
            return 1
        return 0
    except (OSError, http.client.HTTPException, ValueError, TypeError, KeyError, AttributeError):
        print("Mac AI sample unavailable", file=sys.stderr)
        return 1


if __name__ == "__main__":
    sys.exit(main())
