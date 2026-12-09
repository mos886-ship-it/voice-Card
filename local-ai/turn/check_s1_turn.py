"""Check that the installed TURN candidate is armed and exclusively uses the reviewed profile."""

from ipaddress import IPv4Address
import os
from pathlib import Path
import re
import stat


def read_root_file(path, mode_mask):
    fd = os.open(path, os.O_RDONLY | os.O_NOFOLLOW | os.O_NONBLOCK)
    with os.fdopen(fd, "rb") as handle:
        meta = os.fstat(handle.fileno())
        if meta.st_uid != 0 or not stat.S_ISREG(meta.st_mode) or meta.st_mode & mode_mask:
            raise ValueError("unsafe TURN file permissions")
        data = handle.read(65537)
    if len(data) > 65536:
        raise ValueError("oversize TURN file")
    return data.decode("ascii")


def validate_config(rendered, template):
    fields = {}
    for line in rendered.splitlines():
        name, _, value = line.partition("=")
        if name in ("listening-ip", "external-ip", "static-auth-secret"):
            if name in fields:
                raise ValueError("duplicated TURN config field")
            fields[name] = value
    relay = IPv4Address(fields["listening-ip"])
    external, local = fields["external-ip"].split("/")
    public = IPv4Address(external)
    secret = fields["static-auth-secret"]
    if (relay.is_unspecified or relay.is_loopback or relay.is_multicast or relay.is_link_local
            or not public.is_global or public.is_multicast or local != str(relay)
            or not re.fullmatch(r"[A-Za-z0-9_+/-]{32,256}={0,2}", secret)):
        raise ValueError("invalid TURN listener, mapping or secret")
    expected = (template.replace("@S1_RELAY_IPV4@", str(relay)).replace("@TURN_PUBLIC_IPV4@", str(public))
                .replace("@TURN_REST_SECRET@", secret))
    if rendered != expected:
        raise ValueError("TURN config does not match reviewed policy")


if __name__ == "__main__":
    try:
        settings = Path("/etc/dylan-s1-turn")
        if read_root_file(settings / "armed", 0o022) != "ENABLE_S1_TURN\n":
            raise ValueError("TURN not armed")
        validate_config(read_root_file(settings / "turn.conf", 0o037),
                        read_root_file(Path(__file__).with_name("turnserver.s1-candidate.conf.example"), 0o022))
    except (OSError, ValueError, KeyError):
        raise SystemExit("TURN activation blocked: check the private config, policy template and arm marker") from None
