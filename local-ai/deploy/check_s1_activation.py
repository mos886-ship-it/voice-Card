"""Fail closed unless the system unit has been deliberately armed."""

import json
import os
from pathlib import Path
import stat
from urllib.parse import urlsplit


def read_regular_file(path, *, owner, forbidden_mode):
    fd = os.open(path, os.O_RDONLY | os.O_NOFOLLOW | os.O_NONBLOCK)
    with os.fdopen(fd, "rb") as stream:
        meta = os.fstat(stream.fileno())
        if not stat.S_ISREG(meta.st_mode) or meta.st_uid != owner or meta.st_mode & forbidden_mode:
            raise ValueError("unsafe activation file metadata")
        data = stream.read(4 * 1024 * 1024 + 1)
    if len(data) > 4 * 1024 * 1024:
        raise ValueError("activation file is too large")
    return data


def check_activation(marker, config, *, administrator_uid, service_uid):
    armed = read_regular_file(marker, owner=administrator_uid, forbidden_mode=0o022)
    if armed != b"ENABLE_S1_NON_AI\n":
        raise ValueError("activation marker has not been armed")

    settings = json.loads(read_regular_file(config, owner=service_uid, forbidden_mode=0o077))
    if not isinstance(settings, dict) or type(settings.get("port")) is not int or settings["port"] != 48769:
        raise ValueError("service port is not the approved loopback port")
    token = settings.get("token")
    if not isinstance(token, str) or not token:
        raise ValueError("no configured pairing authority")
    public = urlsplit(settings.get("public_url", ""))
    if (public.scheme not in ("http", "https") or not public.hostname
            or public.username is not None or public.password is not None or public.query or public.fragment):
        raise ValueError("Mac public entry is not configured")


if __name__ == "__main__":
    try:
        check_activation(Path("/etc/dylan-s1/armed"), Path("/var/lib/dylan-s1/config.json"),
                         administrator_uid=0, service_uid=os.getuid())
    except (OSError, TypeError, ValueError, AttributeError):
        raise SystemExit("S1 activation blocked: check marker and private service configuration") from None
