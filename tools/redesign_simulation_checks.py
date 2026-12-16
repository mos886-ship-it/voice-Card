"""Run local contract/regression suites, excluding CLI model and live load experiments.

This does not deploy, contact a configured host or run physical-device tests.
"""
import json
import importlib
import os
from pathlib import Path
import shutil
import sys
import unittest

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "local-ai"))
MODULES = ["account_sandbox_test", "admin_http_test", "dp1_test", "fetchurl_test", "jobs_test",
           "load_test_test", "memory_probe_test", "split_gateway_test", "sticker_sandbox_test",
           "stun_test", "talk_test"]
excluded = {"asr_test": "CLI ASR/model experiment, not a unittest suite",
            "breeze_test": "Mac MLX model experiment, outside this Android simulation",
            "llm_test": "Mac MLX model experiment, outside this Android simulation",
            "load_test": "Load-test CLI, never auto-run against a host"}
if not shutil.which("openssl") and shutil.which("git"):
    git_root = Path(shutil.which("git")).resolve().parent.parent
    for relative in ("mingw64/bin", "usr/bin"):
        candidate = git_root / relative
        if (candidate / "openssl.exe").is_file():
            os.environ["PATH"] = str(candidate) + os.pathsep + os.environ.get("PATH", "")
            break
if shutil.which("openssl"):
    MODULES.append("push_test")
else:
    excluded["push_test"] = "OpenSSL executable unavailable; signing/request mocks not run"

if __name__ == "__main__":
    suite = unittest.TestSuite()
    for name in MODULES:
        try:
            module = importlib.import_module(name)
        except unittest.SkipTest as error:
            reason = str(error)
            def skipped(reason=reason):
                raise unittest.SkipTest(reason)
            suite.addTest(unittest.FunctionTestCase(skipped, description=name))
        else:
            suite.addTests(unittest.TestLoader().loadTestsFromModule(module))
    result = unittest.TextTestRunner(verbosity=1).run(suite)
    report = {"modules": MODULES, "tests": result.testsRun, "failures": len(result.failures),
              "errors": len(result.errors), "skipped": [(str(test), reason) for test, reason in result.skipped],
              "excluded": excluded}
    output = ROOT / "build" / "redesign-contract-report.json"
    output.parent.mkdir(exist_ok=True)
    output.write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps(report, ensure_ascii=False))
    sys.exit(0 if result.wasSuccessful() else 1)
