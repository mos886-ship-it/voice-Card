"""Verify split ingress behavior against two independent loopback services."""
import asyncio
import unittest

try:
    from aiohttp import web
    from aiohttp.test_utils import TestClient, TestServer
except ImportError as exc:
    raise unittest.SkipTest("Optional async gateway dependencies are unavailable") from exc

from split_gateway import create_app


class SplitGatewayTest(unittest.IsolatedAsyncioTestCase):
    async def asyncSetUp(self):
        self.polling = asyncio.Event()
        self.release = asyncio.Event()

        async def s1(request):
            if request.path.endswith("/poll"):
                self.polling.set()
                await self.release.wait()
            if request.method == "POST":
                body = await request.read()
                return web.Response(body=body, headers={
                    "X-Observed-Client": request.headers.get("X-Dylan-Client-IP", ""),
                    "X-Observed-Recipient": request.headers.get("X-To", ""),
                    "Cache-Control": "no-store",
                })
            return web.json_response({"backend": "s1", "query": request.query_string})

        async def ai(request):
            if request.path == "/v1/chat/completions":
                response = web.StreamResponse(headers={"Content-Type": "text/event-stream"})
                await response.prepare(request)
                await response.write(b'data: {"fixture":true}\n\n')
                await response.write(b'data: [DONE]\n\n')
                await response.write_eof()
                return response
            return web.json_response({"backend": "ai"}, headers={
                "X-Observed-Client": request.headers.get("X-Dylan-Client-IP", ""),
            })

        s1_port = await self.upstream(s1)
        ai_port = await self.upstream(ai)
        self.gateway = TestClient(TestServer(create_app(ai_port, s1_port, limit=1)))
        await self.gateway.start_server()
        self.addAsyncCleanup(self.gateway.close)

    async def upstream(self, handler):
        app = web.Application()
        app.router.add_route("*", "/{tail:.*}", handler)
        server = TestServer(app)
        await server.start_server()
        self.addAsyncCleanup(server.close)
        return server.port

    async def test_routes_keep_query_and_hide_internal_identity(self):
        async with self.gateway.get("/v1/talk/groups?after=5&wait=25") as response:
            self.assertEqual(await response.json(), {"backend": "s1", "query": "after=5&wait=25"})
        async with self.gateway.get("/v1/usage/detail", headers={
            "X-Dylan-Client-IP": "203.0.113.4",
        }) as response:
            self.assertEqual(await response.json(), {"backend": "ai"})
            self.assertEqual(response.headers["X-Observed-Client"], "127.0.0.1")
        for path in ("/internal/v1/identity", "/internal/v1/admin/local-summary", "/v1/talkback", "/pair"):
            async with self.gateway.get(path) as response:
                self.assertEqual(response.status, 404)

    async def test_binary_body_and_verified_source(self):
        body = bytes(range(256)) * 1024
        async with self.gateway.post("/v1/talk/groups/fixture/relay", data=body, headers={
            "Content-Type": "application/octet-stream", "X-To": "fixture",
            "X-Dylan-Client-IP": "203.0.113.4",
        }) as response:
            self.assertEqual(response.status, 200)
            self.assertEqual(await response.read(), body)
            self.assertEqual(response.headers["X-Observed-Client"], "127.0.0.1")
            self.assertEqual(response.headers["X-Observed-Recipient"], "fixture")
            self.assertEqual(response.headers["Cache-Control"], "no-store")

    async def test_s1_wait_does_not_consume_ai_capacity(self):
        poll = asyncio.create_task(self.gateway.get("/v1/talk/poll"))
        try:
            await asyncio.wait_for(self.polling.wait(), 2)
            async with self.gateway.get("/v1/talk/groups") as response:
                self.assertEqual(response.status, 429)
            async with self.gateway.get("/v1/health") as response:
                self.assertEqual(await response.json(), {"backend": "ai"})
        finally:
            self.release.set()
            (await poll).release()

    async def test_ai_sse_completes_through_ingress(self):
        async with self.gateway.post("/v1/chat/completions", json={"stream": True}) as response:
            self.assertEqual(response.status, 200)
            self.assertEqual(response.content_type, "text/event-stream")
            self.assertEqual(await response.read(), b'data: {"fixture":true}\n\ndata: [DONE]\n\n')
