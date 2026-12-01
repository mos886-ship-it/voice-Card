#!/usr/bin/env bash
# Launch the Ubuntu worker using its own environment and configuration.
set -euo pipefail
umask 077

if [[ "$(uname -s)" != Linux || ! -r /etc/os-release ]]; then
    echo "此啟動器只適用於 Ubuntu。" >&2
    exit 2
fi
source /etc/os-release
if [[ "${ID:-}" != ubuntu ]]; then
    echo "此啟動器只適用於 Ubuntu。" >&2
    exit 2
fi

worker_source="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")" && pwd)"
ubuntu_worker_root="${XDG_DATA_HOME:-$HOME/.local/share}/dylan-worker-ubuntu"
ubuntu_worker_config="${XDG_CONFIG_HOME:-$HOME/.config}/dylan-worker-ubuntu"
python="$ubuntu_worker_root/venv/bin/python"
config="$ubuntu_worker_config/worker.json"

if [[ "${1:-run}" != configure && -f "$config" ]]; then
    # Read only the backend name so credentials stay out of the shell.
    backend="$(python3 -c 'import json, sys; print(json.load(open(sys.argv[1])).get("asr_backend", "breeze"))' "$config" 2>/dev/null)" ||
        { echo "Ubuntu 工作機設定無法讀取。" >&2; exit 1; }
    if [[ "$backend" == qwen3-asr-1.7b ]]; then
        python="$ubuntu_worker_root/venv-qwen-asr/bin/python"
    fi
fi

if [[ ! -x "$python" ]]; then
    echo "請先建立 Ubuntu 工作機的 Python 環境。" >&2
    exit 1
fi

# Linux NVIDIA wheels ship their libraries under site-packages/nvidia/*/lib.
cuda_libs="$("$python" - <<'PY'
from pathlib import Path
import sysconfig
root = Path(sysconfig.get_path("platlib")) / "nvidia"
print(":".join(str(path) for path in sorted(root.glob("*/lib")) if path.is_dir()))
PY
)"
if [[ -n "$cuda_libs" ]]; then
    export LD_LIBRARY_PATH="$cuda_libs${LD_LIBRARY_PATH:+:$LD_LIBRARY_PATH}"
fi

case "${1:-run}" in
    configure)
        mkdir -p -m 700 -- "$ubuntu_worker_config"
        exec "$python" "$worker_source/worker.py" --config "$config" --configure
        ;;
    check)
        exec "$python" "$worker_source/worker.py" --config "$config" --check-model
        ;;
    run)
        if [[ ! -f "$config" ]]; then
            echo "Ubuntu 工作機尚未設定。請先執行 configure。" >&2
            exit 1
        fi
        if [[ "$(stat -c '%a' -- "$config")" != 600 ]]; then
            echo "Ubuntu 工作機設定檔權限須為 600。" >&2
            exit 1
        fi
        exec "$python" "$worker_source/worker.py" --config "$config"
        ;;
    *)
        echo "用法：bash start_ubuntu_worker.sh [configure|check|run]" >&2
        exit 2
        ;;
esac
