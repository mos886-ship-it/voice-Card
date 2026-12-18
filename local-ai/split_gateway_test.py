"""Verify split ingress behavior against two independent loopback services."""
import asyncio
import contextlib
import io
import json
import os
import tempfile
import unittest
from unittest.mock import patch

try:
    from aiohttp import web
    from aiohttp.test_utils import TestClient, TestServer
except ImportError as exc:
    raise unittest.SkipTest("Optional async gateway dependencies are unavailable") from exc

from split_gateway import create_app, main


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
        self.nginx_gateway = TestClient(TestServer(create_app(ai_port, s1_port, trust_local_nginx=True)))
        await self.nginx_gateway.start_server()
        self.addAsyncCleanup(self.nginx_gateway.close)
        self.gateway = TestClient(TestServer(create_app(ai_port, s1_port, limit=1)))
        await self.gateway.start_server()
        self.addAsyncCleanup(self.gateway.close)

    async def test_assetlinks_served_without_touching_backends(self):
        with tempfile.TemporaryDirectory() as d:
            path = os.path.join(d, "assetlinks.json")
            body = [{"relation": ["delegate_permission/common.get_login_creds"],
                     "target": {"namespace": "android_app", "package_name": "com.example.wristai",
                                "sha256_cert_fingerprints": ["AA:" + "BB:"]}}]
            with open(path, "w", encoding="utf-8") as f:
                json.dump(body, f)
            client = TestClient(TestServer(self._app_with(assetlinks_path=path)))
            await client.start_server()
            self.addAsyncCleanup(client.close)
            res = await client.get("/.well-known/assetlinks.json")
            self.assertEqual(res.status, 200)
            self.assertEqual(await res.json(), body)
            self.assertIn("application/json", res.headers["Content-Type"])
            # 檔案不存在 → 404（不會掉到後端）
            missing = TestClient(TestServer(self._app_with(assetlinks_path=os.path.join(d, "none.json"))))
            await missing.start_server()
            self.addAsyncCleanup(missing.close)
            self.assertEqual((await missing.get("/.well-known/assetlinks.json")).status, 404)

    async def test_apple_association(self):
        import tempfile
        from pathlib import Path
        with tempfile.TemporaryDirectory() as d:
            client = TestClient(TestServer(self._app_with(assetlinks_path=str(Path(d) / "assetlinks.json"))))
            await client.start_server()
            self.addAsyncCleanup(client.close)
            url = "/.well-known/apple-app-site-association"
            self.assertEqual((await client.get(url)).status, 404)
            file = Path(d) / "apple-app-site-association"
            file.write_bytes(b'{"webcredentials":{"apps":["EXAMPLE.app"]}}')
            response = await client.get(url, allow_redirects=False)
            self.assertEqual(response.status, 200)
            self.assertEqual(response.content_type, "application/json")
            self.assertEqual(await response.read(), file.read_bytes())
            self.assertEqual((await client.head(url)).status, 200)
            file.write_bytes(b"x" * 131073)
            self.assertEqual((await client.get(url)).status, 404)

    def _app_with(self, **kwargs):
        # 測試用：重用 self 裡的 upstream 埠（asyncSetUp 已啟動）
        import split_gateway
        sig = split_gateway.create_app
        # 由呼叫端動態建；這裡直接從既有 gateway 拿埠較麻煩，改為建立指向 dummy 的 app（這條路由不經後端）
        return sig(1, 2, **kwargs)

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
        # 帳號服務（公開）走 S1；管理端（/v1/admin/*）不經公開閘道。
        for path in ("/v1/accounts/register/begin", "/v1/accounts/campaign/abc"):
            async with self.gateway.get(path) as response:
                self.assertEqual((await response.json())["backend"], "s1", path)
        for path in ("/v1/admin/settings", "/v1/admin/people", "/v1/accounts"):
            async with self.gateway.get(path) as response:
                self.assertEqual(response.status, 404, path)

    async def test_only_nginx_listener_uses_overwritten_client_address(self):
        headers = {"X-Real-IP": "198.51.100.4", "X-Dylan-Client-IP": "203.0.113.4"}
        for client, source in ((self.nginx_gateway, "198.51.100.4"), (self.gateway, "127.0.0.1")):
            async with client.get("/v1/health", headers=headers) as response:
                self.assertEqual(response.headers["X-Observed-Client"], source)
        for headers in ({}, {"X-Real-IP": "invalid"}, [("X-Real-IP", "198.51.100.4"), ("X-Real-IP", "198.51.100.5")]):
            async with self.nginx_gateway.get("/v1/health", headers=headers) as response:
                self.assertEqual(response.status, 400)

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


class SplitGatewayBindTest(unittest.TestCase):
    args = ["split_gateway", "--ai-port", "48768", "--s1-port", "48769",
            "--host", "192.0.2.10"]

    @patch("split_gateway.web.run_app")
    def test_public_http_requires_explicit_opt_in(self, run_app):
        with patch("sys.argv", self.args), contextlib.redirect_stderr(io.StringIO()):
            with self.assertRaises(SystemExit) as exc:
                main()
        self.assertEqual(exc.exception.code, 2)
        run_app.assert_not_called()

        with patch("sys.argv", self.args + ["--allow-public-http"]):
            main()
        self.assertEqual(run_app.call_args.kwargs["host"], "192.0.2.10")
        self.assertIsNone(run_app.call_args.kwargs["ssl_context"])

    @patch("split_gateway.web.run_app")
    def test_http_opt_in_conflicts_with_tls(self, run_app):
        args = self.args + ["--allow-public-http", "--tls-cert", "unused", "--tls-key", "unused"]
        with patch("sys.argv", args), contextlib.redirect_stderr(io.StringIO()):
            with self.assertRaises(SystemExit) as exc:
                main()
        self.assertEqual(exc.exception.code, 2)
        run_app.assert_not_called()
