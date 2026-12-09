"""Print only aggregate bidirectional coturn media counters from a scoped log."""

import argparse
import json
from pathlib import Path
import re
import sys

PEER = re.compile(
    r"\bsession (\d+):\s+peer usage:.*?username=<([^>]*)>,\s*"
    r"rp=(\d+),\s*rb=(\d+),\s*sp=(\d+),\s*sb=(\d+)"
)


def summarize(lines, usernames=None):
    sessions = {}
    for line in lines:
        match = PEER.search(line)
        if match is None:
            continue
        session, username, *counters = match.groups()
        if usernames is None or username in usernames:
            sessions[session] = tuple(map(int, counters))

    both = [item for item in sessions.values() if all(item)]
    totals = [sum(counter[index] for counter in both) for index in range(4)]
    return dict(zip(("peer_rx_packets", "peer_rx_bytes", "peer_tx_packets", "peer_tx_bytes"), totals),
                bidirectional_sessions=len(both))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--usernames-file", type=Path,
                        help="Private file with one authorized test allocation username per line")
    parser.add_argument("--require-sessions", type=int, default=2)
    args = parser.parse_args()
    if args.require_sessions < 1:
        parser.error("at least one bidirectional allocation must be required")
    usernames = None
    if args.usernames_file:
        usernames = {name for line in args.usernames_file.read_text().splitlines() if (name := line.strip())}
        if not usernames:
            parser.error("the username filter is empty")
    result = summarize(sys.stdin, usernames)
    print(json.dumps(result, sort_keys=True))
    if result["bidirectional_sessions"] < args.require_sessions:
        sys.exit(1)


if __name__ == "__main__":
    main()
