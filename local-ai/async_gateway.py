"""Optional asynchronous ingress for the isolated chat and health APIs."""
import argparse
import asyncio

from aiohttp import ClientError, ClientSession, ClientTimeout, DummyCookieJar, TCPConnector, web

CHAT = "/v1/chat/completions"
HEALTH = "/v1/health"
MAX_CHAT_BODY = 400_000
REQUEST_HEADERS = ("Authorization", "Content-Type", "X-Dylan-Translation-Cache")
RESPONSE_HEADERS = ("Content-Type", "Cache-Control", "Retry-After", "WWW-Authenticate", "X-Dylan-Chat-Route")


def create_app(upstream_port, *, limit=128, keepalive=15):
    upstream = f"http://127.0.0.1:{upstream_port}"
    chat_slots = asyncio.Semaphore(limit)
    health_slots = asyncio.Semaphore(8)
    session_key = web.AppKey("upstream_session", ClientSession)

    async def upstream_session(app):
        timeout = ClientTimeout(total=None, sock_connect=3, sock_read=120)
        connector = TCPConnector(limit=limit + 8)
        async with ClientSession(connector=connector, timeout=timeout, auto_decompress=False,
                                 cookie_jar=DummyCookieJar(), skip_auto_headers={"Accept-Encoding"}) as session:
            app[session_key] = session
            yield

    async def relay(request):
        chat = request.path == CHAT
        slots = chat_slots if chat else health_slots
        if slots.locked():
            if chat:
                return web.json_response({"error": {"message": "入口忙碌，請稍後再試",
                                                     "type": "server_error", "code": "gateway_full"}},
                                         status=429)
            return web.json_response({"error": "健康檢查忙碌"}, status=503)

        await slots.acquire()
        sent = False
        try:
            try:
                async with asyncio.timeout(15):
                    data = await request.read() if chat else None
            except TimeoutError:
                return web.json_response({"error": "請求上傳逾時"}, status=408)
            if chat and not data:
                return web.json_response({"error": "請求不能是空的"}, status=400)
            headers = {key: request.headers[key] for key in REQUEST_HEADERS if key in request.headers}
            async with request.app[session_key].request(
                request.method, upstream + request.path, data=data, headers=headers, allow_redirects=False,
            ) as source:
                outgoing = {key: source.headers[key] for key in RESPONSE_HEADERS if key in source.headers}
                sse = source.content_type == "text/event-stream"
                response = web.StreamResponse(status=source.status, headers=outgoing)
                if source.content_length is not None:
                    response.content_length = source.content_length
                await response.prepare(request)
                sent = True
                done = False
                if sse:
                    async for line in source.content:
                        await response.write(line)
                        done |= line.rstrip(b"\r\n") == b"data: [DONE]"
                    if not done:
                        # Preserve the original stream interruption, including the missing DONE frame.
                        if request.transport is not None:
                            request.transport.close()
                        return response
                else:
                    async for chunk in source.content.iter_chunked(16_384):
                        await response.write(chunk)
                await response.write_eof()
                return response
        except (ClientError, OSError, TimeoutError):
            if not sent:
                return web.json_response({"error": "調度入口暫時無法連到總機"}, status=502)
            if request.transport is not None:
                request.transport.close()
            return response
        finally:
            slots.release()

    app = web.Application(client_max_size=MAX_CHAT_BODY, handler_args={"keepalive_timeout": keepalive})
    app.cleanup_ctx.append(upstream_session)
    app.router.add_post(CHAT, relay)
    app.router.add_get(HEALTH, relay, allow_head=False)
    return app


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--upstream-port", type=int, required=True)
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, default=48767)
    parser.add_argument("--limit", type=int, default=128)
    parser.add_argument("--keepalive", type=float, default=15)
    args = parser.parse_args()
    if (not 1 <= args.upstream_port <= 65535 or not 1 <= args.port <= 65535
            or args.port == args.upstream_port or not 1 <= args.limit <= 1024
            or not 1 <= args.keepalive <= 120):
        parser.error("invalid port, concurrency or keep-alive configuration")
    web.run_app(create_app(args.upstream_port, limit=args.limit, keepalive=args.keepalive),
                host=args.host, port=args.port, access_log=None, print=None,
                handler_cancellation=True, shutdown_timeout=5)


if __name__ == "__main__":
    main()
