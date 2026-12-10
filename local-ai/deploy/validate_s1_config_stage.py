"""Read-only validation of a private S1 config handoff before any installation."""

import argparse
import json
import os
from pathlib import Path
import re
import stat
import sys
from urllib.parse import urlsplit

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "turn"))
from check_s1_turn import validate_config


def check_directory(path):
    info = path.lstat()
    if not stat.S_ISDIR(info.st_mode) or info.st_uid != os.getuid() or info.st_mode & 0o077:
        raise ValueError("staging directories must be owned and private")


def read_private(path):
    fd = os.open(path, os.O_RDONLY | os.O_NOFOLLOW | os.O_NONBLOCK)
    with os.fdopen(fd, "rb") as stream:
        info = os.fstat(stream.fileno())
        if not stat.S_ISREG(info.st_mode) or info.st_uid != os.getuid() or info.st_mode & 0o077:
            raise ValueError("staging files must be owned, private regular files")
        raw = stream.read(4 * 1024 * 1024 + 1)
    if len(raw) > 4 * 1024 * 1024:
        raise ValueError("configuration file is too large")
    return raw


def object_file(path):
    def distinct(pairs):
        result = dict(pairs)
        if len(result) != len(pairs):
            raise ValueError("duplicate JSON key")
        return result

    obj = json.loads(read_private(path), object_pairs_hook=distinct)
    if not isinstance(obj, dict):
        raise ValueError("expected a JSON object")
    return obj


def require_text(obj, *fields):
    if not all(isinstance(obj.get(name), str) and obj[name] for name in fields):
        raise ValueError("required configuration field is missing")


def check_names(path, names):
    if {p.name for p in path.iterdir()} != set(names):
        raise ValueError("unexpected staging path")


def validate(root, template):
    check_directory(root)
    check_names(root, ("config.json", "push", "turn.conf"))
    config = object_file(root / "config.json")
    require_text(config, "token", "public_url")
    public = urlsplit(config["public_url"])
    if (type(config.get("port")) is not int or config["port"] != 48769
            or public.scheme not in ("https", "http") or not public.hostname
            or public.username is not None or public.password is not None or public.query or public.fragment):
        raise ValueError("configuration must use the approved S1 port and Mac entry URL")
    devices = config.get("devices", [])
    if not isinstance(devices, list):
        raise ValueError("invalid device list")
    device_ids = set()
    for device in devices:
        if not isinstance(device, dict):
            raise ValueError("invalid device record")
        require_text(device, "id", "name", "hash")
        if device["id"] in device_ids or not re.fullmatch(r"[0-9a-f]{64}", device["hash"]):
            raise ValueError("duplicate device ID or invalid device hash")
        device_ids.add(device["id"])

    push = root / "push"
    check_directory(push)
    apns = object_file(push / "apns.json")
    require_text(apns, "key_file", "key_id", "team_id", "topic")
    key_file = apns["key_file"]
    if not re.fullmatch(r"[A-Za-z0-9_-]+\.p8", key_file):
        raise ValueError("APNs key must be a local p8 filename")
    check_names(push, ("apns.json", "fcm.json", key_file))
    if not read_private(push / key_file).startswith(b"-----BEGIN PRIVATE KEY-----"):
        raise ValueError("expected APNs PEM")
    fcm = object_file(push / "fcm.json")
    require_text(fcm, "client_email", "project_id", "private_key")
    if (fcm.get("token_uri", "https://oauth2.googleapis.com/token") != "https://oauth2.googleapis.com/token"
            or not fcm["private_key"].startswith("-----BEGIN PRIVATE KEY-----")):
        raise ValueError("unexpected FCM OAuth configuration")
    validate_config(read_private(root / "turn.conf").decode("ascii"),
                    template.read_text(encoding="ascii"))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("directory", type=Path)
    args = parser.parse_args()
    template = Path(__file__).resolve().parents[1] / "turn" / "turnserver.s1-candidate.conf.example"
    try:
        validate(args.directory, template)
    except (OSError, KeyError, ValueError, TypeError, RecursionError) as error:
        raise SystemExit(f"S1 staging validation failed ({type(error).__name__}); no configuration printed.") from None
    print("Private pairing, APNs/FCM and TURN configuration shape verified; no services changed.")


if __name__ == "__main__":
    main()
