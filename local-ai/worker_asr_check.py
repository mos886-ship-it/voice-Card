"""Check transcripts and routing on an isolated Dylan coordinator."""

import argparse
import getpass
import io
import json
import os
from pathlib import Path
import re
import sys
import time
import unicodedata
from urllib.parse import urlsplit
import warnings
import wave

from load_test import Client, TestFailure


def normalize(text):
    return "".join(char for char in unicodedata.normalize("NFKC", text).casefold() if char.isalnum())


def distance(reference, actual):
    previous = list(range(len(actual) + 1))
    for index, expected in enumerate(reference, 1):
        row = [index]
        for column, received in enumerate(actual, 1):
            row.append(min(row[-1] + 1, previous[column] + 1,
                           previous[column - 1] + (expected != received)))
        previous = row
    return previous[-1]


def read_cases(manifest):
    cases = json.loads(manifest.read_text(encoding="utf-8"))
    if not isinstance(cases, list) or not cases:
        raise ValueError("測試句組需至少有一筆")
    seen = set()
    for case in cases:
        name, expected = case["id"], case["text"]
        if not re.fullmatch(r"[A-Za-z0-9_-]{1,60}", name) or name in seen:
            raise ValueError("樣本 ID 格式不符或重複")
        if not normalize(expected):
            raise ValueError("逐字稿不可為空")
        seen.add(name)
        path = (manifest.parent / case["wav"]).resolve()
        if not path.is_relative_to(manifest.parent.resolve()):
            raise ValueError("音檔須位於句組資料夾中")
        if not 44 < path.stat().st_size <= 30 * 16000 * 2 + 4096:
            raise ValueError("音檔大小超出範圍")
        data = path.read_bytes()
        with wave.open(io.BytesIO(data), "rb") as sample:
            frames = sample.getnframes()
            if ((sample.getnchannels(), sample.getsampwidth(), sample.getframerate()) != (1, 2, 16000)
                    or not 0 < frames <= 30 * 16000 or len(sample.readframes(frames)) != frames * 2):
                raise ValueError("音檔須為完整的 16 kHz 單聲道 16-bit PCM WAV")
        yield name, expected, data


def run(client, cases, route):
    rows = []
    for name, expected, data in cases:
        start = time.monotonic()
        try:
            with client.open("POST", "/v1/asr", data, binary=True) as response:
                actual_route = response.headers.get("X-Dylan-ASR-Route")
                actual = json.load(response)["text"]
            if not isinstance(actual, str):
                raise ValueError
            error = None
        except (OSError, TestFailure, ValueError, KeyError):
            actual_route = actual = None
            error = "辨識請求失敗"
        reference = normalize(expected)
        rows.append(dict(id=name, route=actual_route, elapsed_ms=round((time.monotonic() - start) * 1000),
                         expected=expected, actual=actual, reference_chars=len(reference),
                         edits=None if actual is None else distance(reference, normalize(actual)),
                         error=error))
    routed = [row for row in rows if row["route"] == route and row["edits"] is not None]
    return dict(expected_route=route, samples=rows, route_passed=len(routed), total=len(rows),
                cer=sum(row["edits"] for row in routed) / sum(row["reference_chars"] for row in routed)
                if routed else None)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("manifest", type=Path)
    parser.add_argument("route", choices=("local", "worker"))
    parser.add_argument("output", type=Path)
    parser.add_argument("--isolated", action="store_true", help="確認目標是隔離總機")
    args = parser.parse_args()
    url = os.environ.get("DYLAN_TEST_URL", "")
    try:
        target = urlsplit(url)
        port = target.port
    except ValueError:
        parser.error("DYLAN_TEST_URL 格式不符")
    if (not args.isolated or target.scheme not in ("http", "https") or not target.hostname
            or not port or port == 8765 or target.username is not None
            or target.path not in ("", "/") or target.query or target.fragment):
        parser.error("請用 --isolated 並以 DYLAN_TEST_URL 指定使用獨立測試埠的隔離總機")
    if args.output.exists():
        parser.error("報告檔案已存在")
    try:
        cases = list(read_cases(args.manifest))
        token = os.environ.get("DYLAN_TEST_TOKEN")
        if not token:
            with warnings.catch_warnings():
                warnings.simplefilter("error", getpass.GetPassWarning)
                token = getpass.getpass("隔離總機管理者存取碼：")
        if not token:
            raise ValueError
        client = Client(url, token, 30, use_proxy=False)
        report = run(client, cases, args.route)
        with args.output.open("x", encoding="utf-8") as stream:
            json.dump(report, stream, ensure_ascii=False, indent=2)
    except (OSError, ValueError, TypeError, KeyError, EOFError, wave.Error, getpass.GetPassWarning):
        parser.exit(1, "無法讀取句組、取得存取碼或寫入報告。\n")
    print(f"派工路徑符合 {report['route_passed']}/{report['total']}，CER={report['cer']}")
    return int(report["route_passed"] != report["total"])


if __name__ == "__main__":
    sys.exit(main())
