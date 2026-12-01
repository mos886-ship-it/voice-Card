"""Loopback tests for the optional HTTP/1.1 async chat ingress."""
import asyncio
import unittest

try:
    from aiohttp import ClientError, web
    from aiohttp.test_utils import TestClient, TestServer
except ImportError as exc:
    raise unittest.SkipTest("Optional async gateway dependencies are unavailable") from exc

from async_gateway import CHAT, HEALTH, create_app


class AsyncGatewayTest(unittest.IsolatedAsyncioTestCase):
    async def asyncSetUp(self):
        self.received = asyncio.Event()
        self.cancelled = asyncio.Event()
        self.release = asyncio.Event()
        self.upstream_calls = 0

        async def upstream_chat(request):
            self.upstream_calls += 1
            if request.headers.get("Authorization") != "Bearer fixture":
                return web.json_response({"error": "denied"}, status=401)
            body = await request.json()
            mode = body["mode"]
            if mode in ("wait", "cancel"):
                self.received.set()
                try:
                    await self.release.wait()
                except asyncio.CancelledError:
                    self.cancelled.set()
                    raise
            if mode in ("stream", "interrupted"):
                response = web.StreamResponse(headers={"Content-Type": "text/event-stream",
                                                       "Connection": "close", "X-Dylan-Chat-Route": "worker"})
                await response.prepare(request)
                await response.write(b'data: {"delta":"hello"}\n\n')
                if mode == "stream":
                    await response.write(b"data: [DONE]\n\n")
                return response
            if mode == "busy":
                return web.json_response({"error": {"code": "admission_full"}}, status=429,
                                         headers={"Retry-After": "1"})
            return web.json_response({"answer": "hello"})

        async def upstream_health(_request):
            return web.json_response({"ok": True})

        upstream = web.Application()
        upstream.router.add_post(CHAT, upstream_chat)
        upstream.router.add_get(HEALTH, upstream_health)
        self.upstream = TestServer(upstream, handler_cancellation=True)
        await self.upstream.start_server()
        self.addAsyncCleanup(self.upstream.close)

        app = create_app(self.upstream.port, limit=1)
        self.transports = []

        @web.middleware
        async def trace(request, handler):
            self.transports.append(request.transport)
            return await handler(request)

        app.middlewares.append(trace)
        self.client = TestClient(TestServer(app, handler_cancellation=True))
        await self.client.start_server()
        self.addAsyncCleanup(self.client.close)

    def post(self, mode, *, auth=True):
        headers = {"Authorization": "Bearer fixture"} if auth else {}
        return self.client.post(CHAT, json={"mode": mode}, headers=headers)

    async def test_tcp_reuse_across_json_sse_rejection_and_health(self):
        async with self.post("json") as response:
            self.assertEqual(await response.json(), {"answer": "hello"})
        async with self.post("stream") as response:
            self.assertIn(b"data: [DONE]", await response.read())
            self.assertEqual(response.headers["X-Dylan-Chat-Route"], "worker")
            self.assertNotEqual(response.headers.get("Connection"), "close")
        async with self.post("busy") as response:
            self.assertEqual(response.status, 429)
            self.assertEqual(response.headers["Retry-After"], "1")
            self.assertEqual((await response.json())["error"]["code"], "admission_full")
        async with self.post("json", auth=False) as response:
            self.assertEqual(response.status, 401)
            await response.read()
        async with self.client.get(HEALTH) as response:
            self.assertEqual(await response.json(), {"ok": True})
        self.assertEqual(len(self.transports), 5)
        self.assertEqual(len(set(self.transports)), 1)
        async with self.client.get("/v1/asr") as response:
            self.assertEqual(response.status, 404)

    async def test_interruption_never_synthesizes_done(self):
        async with self.post("interrupted") as response:
            self.assertEqual(response.status, 200)
            self.assertIn(b"hello", await response.content.readline())
            with self.assertRaises(ClientError):
                await response.content.read()

    async def test_backpressure_preserves_health_and_cancel_releases_slot(self):
        # Cancel while the upstream is still waiting to send the first headers.
        request = asyncio.create_task(self.post("cancel"))
        await asyncio.wait_for(self.received.wait(), 2)
        async with self.post("json") as response:
            self.assertEqual(response.status, 429)
            self.assertEqual((await response.json())["error"]["code"], "gateway_full")
        self.assertEqual(self.upstream_calls, 1)
        async with self.client.get(HEALTH) as response:
            self.assertEqual(await response.json(), {"ok": True})
        request.cancel()
        with self.assertRaises(asyncio.CancelledError):
            await request
        await asyncio.wait_for(self.cancelled.wait(), 2)
        async with self.post("json") as response:
            self.assertEqual(response.status, 200)
            await response.read()

    async def test_body_limit_and_empty_body(self):
        async with self.client.post(CHAT, data=b"x" * 400_001) as response:
            self.assertEqual(response.status, 413)
            await response.read()
        async with self.client.post(CHAT, data=b"") as response:
            self.assertEqual(response.status, 400)
            await response.read()
        self.assertEqual(self.upstream_calls, 0)


if __name__ == "__main__":
    unittest.main()
