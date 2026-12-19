"""Split public AI and S1 communications traffic between loopback backends."""
import argparse
import asyncio
import os
import ssl
from ipaddress import ip_address

from aiohttp import ClientError, ClientSession, ClientTimeout, DummyCookieJar, TCPConnector, web
from multidict import CIMultiDict
from yarl import URL

S1_PATHS = frozenset({
    "/join", "/invite", "/v1/pair", "/v1/devices", "/v1/devices/setup-code",
    "/v1/devices/revoke", "/v1/devices/admin", "/v1/password", "/v1/talk",
    "/v1/feedback", "/v1/fetch_url",
})
S1_PREFIXES = ("/v1/talk/", "/v1/accounts/", "/invite/")   # 帳號服務（公開註冊／登入／邀請／認領／招募查詢）走 S1；管理端不走這裡
AI_PATHS = frozenset({
    "/v1/health", "/v1/models", "/v1/asr", "/v1/chat/completions",
    "/v1/config", "/v1/process", "/v1/jobs", "/v1/usage",
})
AI_PREFIXES = ("/v1/jobs/", "/v1/usage/")
HOP_FIELDS = frozenset({
    "connection", "keep-alive", "proxy-authenticate", "proxy-authorization",
    "proxy-connection", "te", "trailer", "transfer-encoding", "upgrade",
})
CLIENT_FIELDS = frozenset({
    "host", "forwarded", "x-forwarded-for", "x-forwarded-host", "x-forwarded-proto",
    "x-real-ip", "x-dylan-client-ip",
})
CHUNK_SIZE = 16 * 1024


def backend_for(path):
    if path in S1_PATHS or path.startswith(S1_PREFIXES):
        return "s1"
    if path in AI_PATHS or path.startswith(AI_PREFIXES):
        return "ai"
    return None


def relay_headers(headers, additional_denied=()):
    denied = HOP_FIELDS.union(additional_denied)
    for connection in headers.getall("Connection", ()):
        denied = denied.union(part.strip().lower() for part in connection.split(","))
    return CIMultiDict((key, value) for key, value in headers.items() if key.lower() not in denied)


ASSETLINKS_PATH = os.path.join(os.path.dirname(os.path.abspath(__file__)), "assetlinks.json")


def create_app(ai_port, s1_port, *, limit=128, keepalive=30, trust_local_nginx=False,
               assetlinks_path=None):
    # Each backend must be local or reached through a restricted loopback tunnel.
    upstreams = {"ai": f"http://127.0.0.1:{ai_port}", "s1": f"http://127.0.0.1:{s1_port}"}
    capacity = {"ai": asyncio.Semaphore(limit), "s1": asyncio.Semaphore(limit)}
    session_key = web.AppKey("sessions", dict)
    assetlinks_file = assetlinks_path or os.environ.get("DYLAN_ASSETLINKS_PATH") or ASSETLINKS_PATH

    async def assetlinks(request):
        """Android Digital Asset Links（Passkey rpId 綁定用；同檔 /opt/dylan-s1/ingress/assetlinks.json）。"""
        try:
            with open(assetlinks_file, "rb") as f:
                data = f.read(8192)
        except OSError:
            raise web.HTTPNotFound()
        return web.Response(body=data, content_type="application/json",
                            headers={"Cache-Control": "public, max-age=300"})

    async def apple_association(request):
        path = os.path.join(os.path.dirname(assetlinks_file), "apple-app-site-association")
        try:
            with open(path, "rb") as f:
                data = f.read(131073)
        except OSError:
            raise web.HTTPNotFound()
        if not data or len(data) > 131072:
            raise web.HTTPNotFound()
        return web.Response(body=data, content_type="application/json",
                            headers={"Cache-Control": "public, max-age=300"})

    async def sessions(app):
        common = {"auto_decompress": False, "cookie_jar": DummyCookieJar(),
                  "skip_auto_headers": {"Accept-Encoding"}}
        async with ClientSession(connector=TCPConnector(limit=limit),
                                 timeout=ClientTimeout(total=None, sock_connect=3, sock_read=90),
                                 **common) as s1, ClientSession(
                                     connector=TCPConnector(limit=limit),
                                     timeout=ClientTimeout(total=None, sock_connect=3, sock_read=1530),
                                     **common) as ai:
            app[session_key] = {"s1": s1, "ai": ai}
            yield

    async def relay(request):
        raw_path = request.rel_url.raw_path
        backend = backend_for(raw_path)
        if backend is None or backend != backend_for(request.path):
            raise web.HTTPNotFound()
        if request.can_read_body and request.content_length is None:
            raise web.HTTPLengthRequired()
        slots = capacity[backend]
        if slots.locked():
            return web.json_response({"error": "入口忙碌，請稍後再試"}, status=429)
        await slots.acquire()
        response = None
        try:
            headers = relay_headers(request.headers, CLIENT_FIELDS)
            source = request.remote
            if trust_local_nginx:
                forwarded = request.headers.getall("X-Real-IP", [])
                if source != "127.0.0.1" or len(forwarded) != 1:
                    raise web.HTTPBadRequest()
                source = forwarded[0]
            if source:
                try:
                    headers["X-Dylan-Client-IP"] = str(ip_address(source))
                except ValueError:
                    raise web.HTTPBadRequest() from None
            if request.can_read_body and "Content-Length" not in headers:
                raise web.HTTPLengthRequired()
            data = request.content.iter_chunked(CHUNK_SIZE) if request.can_read_body else None
            address = URL(upstreams[backend] + request.rel_url.raw_path_qs, encoded=True)
            async with request.app[session_key][backend].request(
                request.method, address, data=data, headers=headers, allow_redirects=False,
            ) as source:
                response = web.StreamResponse(status=source.status, headers=relay_headers(source.headers))
                await response.prepare(request)
                if raw_path == "/v1/chat/completions" and source.content_type == "text/event-stream":
                    done = False
                    async for line in source.content:
                        await response.write(line)
                        done |= line.rstrip(b"\r\n") == b"data: [DONE]"
                    if not done:
                        if request.transport is not None:
                            request.transport.close()
                        return response
                else:
                    async for chunk in source.content.iter_chunked(CHUNK_SIZE):
                        await response.write(chunk)
                await response.write_eof()
                return response
        except (ClientError, OSError, TimeoutError):
            if response is None:
                return web.json_response({"error": "入口暫時無法連到後端"}, status=502)
            if request.transport is not None:
                request.transport.close()
            return response
        finally:
            slots.release()

    app = web.Application(handler_args={"keepalive_timeout": keepalive, "auto_decompress": False})
    app.cleanup_ctx.append(sessions)
    app.router.add_get("/.well-known/apple-app-site-association", apple_association)
    app.router.add_get("/.well-known/assetlinks.json", assetlinks)
    app.router.add_route("*", "/{tail:.*}", relay)
    return app


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--ai-port", type=int, required=True)
    parser.add_argument("--s1-port", type=int, required=True)
    parser.add_argument("--port", type=int, default=48767)
    parser.add_argument("--host", default="127.0.0.1", help="IP address to bind (default: loopback)")
    parser.add_argument("--limit", type=int, default=128)
    parser.add_argument("--trust-local-nginx", action="store_true")
    parser.add_argument("--tls-cert")
    parser.add_argument("--tls-key")
    parser.add_argument("--allow-public-http", action="store_true",
                        help="explicitly preserve the existing HTTP App URL on a non-loopback bind")
    args = parser.parse_args()
    ports = (args.ai_port, args.s1_port, args.port)
    if any(not 1 <= port <= 65535 for port in ports) or len(set(ports)) != 3 or not 1 <= args.limit <= 1024:
        parser.error("invalid or duplicate ports, or invalid concurrency")
    try:
        host = ip_address(args.host)
    except ValueError:
        parser.error("--host must be an IP address")
    if args.trust_local_nginx and str(host) != "127.0.0.1":
        parser.error("--trust-local-nginx requires a 127.0.0.1 bind")
    if bool(args.tls_cert) != bool(args.tls_key):
        parser.error("--tls-cert and --tls-key must be specified together")
    if args.allow_public_http and args.tls_cert:
        parser.error("--allow-public-http cannot be combined with TLS")
    if not host.is_loopback and not (args.tls_cert or args.allow_public_http):
        parser.error("non-loopback binding requires TLS or explicit --allow-public-http")
    context = None
    if args.tls_cert:
        context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        context.minimum_version = ssl.TLSVersion.TLSv1_2
        context.load_cert_chain(args.tls_cert, args.tls_key)
    web.run_app(create_app(args.ai_port, args.s1_port, limit=args.limit, trust_local_nginx=args.trust_local_nginx),
                host=str(host), port=args.port, ssl_context=context, access_log=None, print=None,
                handler_cancellation=True, shutdown_timeout=5)


if __name__ == "__main__":
    main()
