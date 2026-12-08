"""Check a Korean copy-only change against its Git baseline."""

import argparse
from collections import Counter
import json
from pathlib import Path
import re
import subprocess


STRINGS = "shared/src/main/assets/i18n/strings.json"
PLACEHOLDERS = re.compile(r"\{\d+\}")
NEWLINES = re.compile(r"\r\n|\r|\n")
PRINTF = re.compile(r"%(?:\d+\$)?[sdif@%]")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("base", help="Git revision before the Korean copy change")
    args = parser.parse_args()

    root = Path(__file__).resolve().parents[1]
    baseline = json.loads(
        subprocess.check_output(["git", "show", f"{args.base}:{STRINGS}"], cwd=root)
    )
    current = json.loads((root / STRINGS).read_text(encoding="utf-8"))
    if list(current) != list(baseline):
        raise SystemExit("Source keys or their order changed")

    changes = 0
    for key, before in baseline.items():
        after = current[key]
        if {k: v for k, v in after.items() if k != "ko"} != {
            k: v for k, v in before.items() if k != "ko"
        }:
            raise SystemExit(f"Non-Korean values changed for {key!r}")

        old, new = before["ko"], after["ko"]
        if Counter(PLACEHOLDERS.findall(new)) != Counter(PLACEHOLDERS.findall(key)):
            raise SystemExit(f"Placeholder mismatch for {key!r}")
        if NEWLINES.findall(new) != NEWLINES.findall(old):
            raise SystemExit(f"Newlines changed for {key!r}")
        if Counter(PRINTF.findall(new)) != Counter(PRINTF.findall(old)):
            raise SystemExit(f"Printf formatting changed for {key!r}")
        if old.strip() and not new.strip():
            raise SystemExit(f"Korean copy became blank for {key!r}")
        changes += old != new

    print(f"Validated {len(current)} Korean strings ({changes} changed)")


if __name__ == "__main__":
    main()
