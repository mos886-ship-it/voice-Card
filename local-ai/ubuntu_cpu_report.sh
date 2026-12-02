#!/usr/bin/env bash
# Start the Ubuntu CPU-only text backend and optionally its report-only worker.
set -euo pipefail
umask 077

repo="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
data="${XDG_DATA_HOME:-$HOME/.local/share}/dylan-worker-ubuntu"
config="${XDG_CONFIG_HOME:-$HOME/.config}/dylan-worker-ubuntu/cpu-report-worker.json"
engine=/usr/local/lib/ollama/llama-server
model="$data/models/Qwen3-8B-Q4_K_M.gguf"
python="${DYLAN_CPU_REPORT_PYTHON:-python3.12}"
threads="${DYLAN_CPU_REPORT_THREADS:-4}"
port=18092
unit=dylan-ubuntu-cpu-report
url="http://127.0.0.1:$port/health"

case "${1:-status}" in
start|start-engine)
    [[ "$threads" =~ ^(2|4|6)$ ]] || { echo 'CPU 執行緒可設 2、4 或 6。' >&2; exit 2; }
    if [[ "$1" == start ]]; then
        [[ -f "$config" && "$(stat -c '%a' "$config")" == 600 ]] ||
            { echo '需要 Ubuntu 獨立純報告設定且權限為 600。' >&2; exit 1; }
        "$python" - "$config" "$port" <<'PY'
import json
import sys
from pathlib import Path

config = json.loads(Path(sys.argv[1]).read_text())
expected = {"url": f"http://127.0.0.1:{sys.argv[2]}", "model": "qwen3-8b-cpu"}
if config.get("worker_mode") != "report-only" or config.get("report_backend") != expected:
    raise SystemExit("純報告工作機必須使用獨立的本機 CPU 後端。")
PY
    fi
    test -x "$engine" && test -s "$model"
    test -z "$(ss -H -lnt "( sport = :$port )")" ||
        { echo 'CPU 報告埠已有程序。' >&2; exit 1; }
    systemd-run --user --collect --unit="$unit-engine" --setenv=CUDA_VISIBLE_DEVICES=-1 \
        --property=Nice=10 --property=TimeoutStopSec=15 "$engine" --model "$model" --device none --n-gpu-layers 0 \
        --parallel 1 --threads "$threads" --threads-batch "$threads" --ctx-size 4096 \
        --alias qwen3-8b-cpu --reasoning off --host 127.0.0.1 --port "$port"
    trap 'systemctl --user stop "$unit-worker" "$unit-engine" 2>/dev/null || true' EXIT
    for _ in {1..45}; do
        if curl -fs --max-time 2 "$url" >/dev/null; then break; fi
        systemctl --user is-active --quiet "$unit-engine"
        sleep 1
    done
    curl -fs --max-time 2 "$url" >/dev/null
    if [[ "$1" == start ]]; then
        systemd-run --user --collect --unit="$unit-worker" --setenv=CUDA_VISIBLE_DEVICES=-1 \
            --property=Nice=10 --property=TimeoutStopSec=15 "$python" "$repo/worker.py" --config "$config"
        invocation="$(systemctl --user show "$unit-worker" -p InvocationID --value)"
        test -n "$invocation"
        worker_ready() {
            journalctl --user "_SYSTEMD_INVOCATION_ID=$invocation" --output=cat --no-pager |
                grep -Fx 'Dylan report-only worker ready' >/dev/null
        }
        for _ in {1..45}; do
            if worker_ready; then break; fi
            systemctl --user is-active --quiet "$unit-worker"
            sleep 1
        done
        worker_ready || { echo '純報告工作機尚未獲總機確認。' >&2; exit 1; }
    fi
    trap - EXIT
    ;;
stop)
    for suffix in worker engine; do
        if systemctl --user is-active --quiet "$unit-$suffix"; then
            systemctl --user stop "$unit-$suffix"
        fi
    done
    ;;
status)
    for suffix in engine worker; do
        printf '%s: ' "$unit-$suffix"
        systemctl --user is-active "$unit-$suffix" || true
    done
    if curl -fs --max-time 2 "$url" >/dev/null; then printf '%s\n' 'HTTP health 200'; fi
    ;;
*) echo '用法：ubuntu_cpu_report.sh start|start-engine|stop|status' >&2; exit 2 ;;
esac
