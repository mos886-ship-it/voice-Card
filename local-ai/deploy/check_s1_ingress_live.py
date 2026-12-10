"""Smoke-test the production backends through a temporary loopback gateway."""

import asyncio
import json
from pathlib import Path
import sys
import time

from aiohttp import ClientTimeout
from aiohttp.test_utils import TestClient, TestServer

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from split_gateway import create_app


def has_content(event):
    if not isinstance(event, dict):
        return False
    if event.get("type") == "response.output_text.delta":
        delta = event.get("delta")
        return isinstance(delta, str) and bool(delta)
    choices = event.get("choices")
    if not isinstance(choices, list):
        return False
    for choice in choices:
        if not isinstance(choice, dict):
            continue
        delta = choice.get("delta")
        text = delta.get("content") if isinstance(delta, dict) else delta
        if isinstance(text, str) and text:
            return True
    return False


async def verify():
    config = Path("/var/lib/dylan-s1/config.json")
    try:
        token = json.loads(config.read_text())["token"]
        if not isinstance(token, str) or not token:
            raise ValueError()
    except (OSError, KeyError, ValueError, TypeError):
        raise SystemExit("Could not read the existing S1 service token.") from None
    auth = {"Authorization": f"Bearer {token}"}

    async with TestClient(TestServer(create_app(48768, 48769))) as client:
        for path in ("/v1/devices", "/v1/talk/activity", "/v1/health"):
            async with client.get(path, headers=auth, timeout=10) as response:
                print(f"{path}: {response.status}", flush=True)
                if response.status != 200:
                    raise SystemExit("Authenticated route verification failed.")
        for path in ("/internal/v1/identity", "/internal/v1/admin/local-summary"):
            async with client.get(path, headers=auth, timeout=10) as response:
                print(f"{path}: {response.status}", flush=True)
                if response.status != 404:
                    raise SystemExit("Private route rejection failed.")

        request = {
            "messages": [{"role": "user", "content": "Reply with OK only."}],
            "stream": True, "max_tokens": 8, "temperature": 0,
        }
        done = False
        content = False
        events = 0
        started = time.monotonic()
        phase = "response headers"
        try:
            timeout = ClientTimeout(total=180, sock_connect=5, sock_read=120)
            async with client.post("/v1/chat/completions", headers=auth, json=request, timeout=timeout) as response:
                print(f"Mac AI SSE: {response.status}", flush=True)
                if response.status != 200 or response.content_type != "text/event-stream":
                    raise SystemExit("Mac AI did not return a successful SSE response.")
                phase = "stream body"
                async for line in response.content:
                    if line.rstrip() == b"data: [DONE]":
                        done = True
                        break
                    if line.startswith(b"data: "):
                        events += 1
                        event = json.loads(line[6:])
                        if isinstance(event, dict) and event.get("error"):
                            raise SystemExit("Mac AI reported an error event after opening SSE.")
                        content |= has_content(event)
        except Exception as exc:
            elapsed = time.monotonic() - started
            raise SystemExit(
                f"Mac AI SSE interrupted: {type(exc).__name__}, phase={phase}, "
                f"events={events}, content={content}, done={done}, elapsed={elapsed:.1f}s."
            ) from None
        if not done or not content:
            raise SystemExit(f"Mac AI SSE incomplete: events={events}, content={content}, done={done}.")
        print("Mac AI SSE: content and DONE verified.", flush=True)


if __name__ == "__main__":
    try:
        asyncio.run(verify())
    except Exception as exc:
        raise SystemExit(f"Loopback smoke test interrupted: {type(exc).__name__}.") from None
