"""Smoke-test the production backends through a temporary loopback gateway."""

import asyncio
import json
from pathlib import Path
import sys

from aiohttp.test_utils import TestClient, TestServer

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from split_gateway import create_app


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
        async with client.post("/v1/chat/completions", headers=auth, json=request, timeout=60) as response:
            print(f"Mac AI SSE: {response.status}", flush=True)
            if response.status != 200 or response.content_type != "text/event-stream":
                raise SystemExit("Mac AI did not return a successful SSE response.")
            done = False
            content = False
            async for line in response.content:
                if line.rstrip() == b"data: [DONE]":
                    done = True
                    continue
                if line.startswith(b"data: "):
                    event = json.loads(line[6:])
                    content |= any(bool(choice.get("delta", {}).get("content"))
                                   for choice in event.get("choices", []))
            if not done or not content:
                raise SystemExit("Mac AI SSE did not contain both content and the DONE marker.")
            print("Mac AI SSE: content and DONE verified.", flush=True)


if __name__ == "__main__":
    try:
        asyncio.run(verify())
    except Exception:
        raise SystemExit("Loopback smoke test interrupted.") from None
