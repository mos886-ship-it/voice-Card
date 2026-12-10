"""Read-only private S1 directory, authorized by Linux Unix-socket peer UID."""

from http.server import BaseHTTPRequestHandler
import json
import os
from pathlib import Path
import socket
import socketserver
import struct
import threading

SOCKET = "/run/dylan-s1-directory/inventory.sock"
PATH = "/v1/local-directory"
USER_FIELDS = ("id", "name", "device", "last_seen", "online")
DEVICE_FIELDS = ("id", "name", "created", "last_seen", "via", "admin")
PEER_CREDENTIALS = struct.Struct("3i")


def inventory(users, devices):
    return {
        "schema_version": 1,
        "users": [{key: user.get(key) for key in USER_FIELDS} for user in users],
        "devices": [{key: device.get(key) for key in DEVICE_FIELDS} for device in devices],
    }


class DirectoryServer(socketserver.ThreadingMixIn, socketserver.UnixStreamServer):
    daemon_threads = True

    def __init__(self, path, allowed_uid, read):
        self.allowed_uid = allowed_uid
        self.read = read
        super().__init__(path, DirectoryHandler)

    def verify_request(self, request, _address):
        try:
            credentials = request.getsockopt(socket.SOL_SOCKET, socket.SO_PEERCRED, PEER_CREDENTIALS.size)
            _, uid, _ = PEER_CREDENTIALS.unpack(credentials)
            return uid == self.allowed_uid
        except OSError:
            return False


class DirectoryHandler(BaseHTTPRequestHandler):
    timeout = 3

    def log_message(self, _format, *_args):
        pass

    def do_GET(self):
        if self.path != PATH:
            self.send_error(404)
            return
        try:
            body = json.dumps(self.server.read(), ensure_ascii=False).encode()
        except Exception:
            self.send_error(503)
            return
        self.send_response(200)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Cache-Control", "no-store")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        try:
            self.wfile.write(body)
        except OSError:
            pass


def start(allowed_uid, read, log):
    path = Path(SOCKET)
    try:
        uid = int(allowed_uid)
        if uid <= 0:
            raise ValueError
        if path.is_socket():
            path.unlink()
        server = DirectoryServer(str(path), uid, read)
        try:
            # Linux checks SO_PEERCRED for every accepted connection.
            path.chmod(0o666)
        except OSError:
            server.server_close()
            raise
    except (OSError, ValueError):
        log("S1 local directory listener unavailable")
        return
    threading.Thread(target=server.serve_forever, name="s1-local-directory", daemon=True).start()
