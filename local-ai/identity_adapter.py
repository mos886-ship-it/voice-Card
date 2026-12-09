"""Resolve Mac AI request identities through a controlled loopback S1 tunnel."""

import http.client
import ipaddress
import json
import re
from urllib.parse import urlsplit


class IdentityError(Exception):
    def __init__(self, status):
        self.status = status


def valid_id(value):
    return isinstance(value, str) and re.fullmatch(r"[A-Za-z0-9_-]{1,128}", value) is not None


class IdentityAdapter:
    def __init__(self, origin):
        try:
            url = urlsplit(origin)
            host = ipaddress.ip_address(url.hostname or "")
            if (url.scheme != "http" or not host.is_loopback or url.port is None or url.port == 0
                    or url.username is not None or url.password is not None or url.path not in ("", "/")
                    or url.query or url.fragment):
                raise ValueError
        except ValueError as exc:
            raise ValueError("DYLAN_IDENTITY_ORIGIN must be an HTTP loopback origin with an explicit port") from exc
        self.host = str(host)
        self.port = url.port

    def resolve(self, bearer, client_ip, *, inventory=False):
        # HTTPConnection follows no redirects and consults no environment proxy.
        conn = http.client.HTTPConnection(self.host, self.port, timeout=2)
        limit = 1_048_576 if inventory else 4_096
        path = "/internal/v1/inventory" if inventory else "/internal/v1/identity"
        try:
            conn.request("GET", path, headers={
                "Authorization": bearer,
                "X-Dylan-Client-IP": client_ip,
                "Accept": "application/json",
            })
            response = conn.getresponse()
            if response.status in (401, 429):
                raise IdentityError(response.status)
            if response.status != 200 or response.headers.get_content_type() != "application/json":
                raise IdentityError(503)
            lengths = response.headers.get_all("Content-Length", [])
            if len(lengths) != 1 or not lengths[0].isascii() or not lengths[0].isdecimal():
                raise IdentityError(503)
            size = int(lengths[0])
            if not 0 < size <= limit:
                raise IdentityError(503)
            raw = response.read(size)
            if len(raw) != size:
                raise IdentityError(503)
            result = json.loads(raw)
            if (not isinstance(result, dict) or not valid_id(result.get("device"))
                    or type(result.get("admin")) is not bool):
                raise IdentityError(503)
            if inventory and not self._valid_inventory(result):
                raise IdentityError(503)
            return result
        except (OSError, ValueError, http.client.HTTPException):
            raise IdentityError(503) from None
        finally:
            conn.close()

    @staticmethod
    def _valid_inventory(result):
        devices = result.get("devices")
        contacts = result.get("contacts")
        return (
            type(result.get("password_set")) is bool
            and isinstance(devices, list)
            and all(isinstance(device, dict) and valid_id(device.get("id"))
                    and isinstance(device.get("name"), str) for device in devices)
            and isinstance(contacts, list)
            and all(
                isinstance(contact, dict) and valid_id(contact.get("id"))
                and isinstance(contact.get("name"), str)
                and (contact.get("device") is None or valid_id(contact["device"]))
                and type(contact.get("online")) is bool
                and "last_seen" in contact
                and (contact["last_seen"] is None or type(contact["last_seen"]) in (int, float))
                and isinstance(contact.get("call_rooms"), list) and all(map(valid_id, contact["call_rooms"]))
                and "chat_room" in contact
                and (contact["chat_room"] is None or valid_id(contact["chat_room"]))
                for contact in contacts
            )
        )
