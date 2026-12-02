#!/usr/bin/env bash
# Manage one Ubuntu Qwen text engine on the worker's existing loopback endpoint.
set -euo pipefail
umask 077

data="${XDG_DATA_HOME:-$HOME/.local/share}/dylan-worker-ubuntu"
lab="$data/dspine-lab"
vllm="${DYLAN_VLLM_VENV:-$HOME/vllm}"
unit=dylan-ubuntu-text-engine
legacy=dylan-ubuntu-observe-qwen-llm
port=18087
model="$lab/target-awq"
ready_url="http://127.0.0.1:$port/health"
slots="${DYLAN_LLM_SLOTS:-4}"
ready_seconds="${DYLAN_LLM_READY_SECONDS:-450}"
sleep_on_idle="${DYLAN_SGLANG_SLEEP_ON_IDLE:-1}"

healthy() {
    curl --max-time 5 -fs "$ready_url" >/dev/null
}

await_ready() {
    local service="$1" end=$((SECONDS + ready_seconds))
    while (( SECONDS < end )); do
        if healthy; then return 0; fi
        if ! systemctl --user is-active --quiet "$service"; then break; fi
        sleep 2
    done
    printf '引擎啟動失敗或逾時。可查 journalctl --user -u %s -n 80\n' "$service" >&2
    return 1
}

validate() {
    case "$1" in
        vllm) test -x "$vllm/bin/vllm" ;;
        sglang|sglang-dspine) test -x "$lab/venv/bin/sglang" ;;
        *) printf '%s\n' '引擎須為 vllm、sglang 或 sglang-dspine。' >&2; return 2 ;;
    esac || { printf '%s\n' '找不到所選引擎的 Ubuntu 虛擬環境。' >&2; return 1; }
    test -s "$model/config.json" && test -s "$model/model.safetensors.index.json" ||
        { printf '%s\n' '找不到 Qwen3-8B AWQ 本機權重。' >&2; return 1; }
    if [[ "$1" == sglang-dspine ]]; then
        test -s "$lab/draft/model.safetensors" ||
            { printf '%s\n' '找不到 DSpine 草稿模型。' >&2; return 1; }
    fi
}

start() {
    local mode="$1" cuda="$lab/venv/lib/python3.12/site-packages/nvidia/cu13"
    local -a executable options env
    if [[ -n "$(ss -H -lnt "( sport = :$port )")" ]]; then
        printf '%s\n' '翻譯埠已有引擎。請先停止該引擎，或使用 switch 切換觀察用 llama-server。' >&2
        return 1
    fi
    env=(--setenv=HF_HUB_OFFLINE=1 --setenv=NO_PROXY=127.0.0.1,localhost
         --setenv="CUDA_HOME=$cuda" --setenv="PATH=$lab/venv/bin:$cuda/bin:/usr/bin:/bin")
    options=(--host 127.0.0.1 --port "$port" --served-model-name qwen3-8b --dtype bfloat16)
    case "$mode" in
        vllm)
            executable=("$vllm/bin/vllm" serve "$model")
            options+=(--enforce-eager --max-model-len 4096 --max-num-seqs "$slots"
                      --gpu-memory-utilization 0.68 --kv-cache-memory-bytes 805306368 --generation-config vllm)
            ;;
        sglang|sglang-dspine)
            env+=(--setenv=SGLANG_ENABLE_HEALTH_ENDPOINT_GENERATION=false)
            executable=("$lab/venv/bin/sglang" serve --model-path "$model")
            options+=(--attention-backend triton --page-size 1 --context-length 4096
                      --max-total-tokens 4096 --max-running-requests "$slots"
                      --disable-cuda-graph --mem-fraction-static 0.93)
            if [[ "$sleep_on_idle" == 1 ]]; then options+=(--sleep-on-idle); fi
            if [[ "$mode" == sglang-dspine ]]; then
                options+=(--speculative-algorithm DSPINE --speculative-draft-model-path "$lab/draft"
                          --speculative-num-draft-tokens 16 --speculative-draft-attention-backend triton)
            fi
            ;;
    esac
    systemctl --user reset-failed "$unit" 2>/dev/null || true
    systemd-run --user --collect --unit="$unit" --description="Dylan Ubuntu Qwen3-8B ($mode)" \
        --property=TimeoutStopSec=30 "${env[@]}" "${executable[@]}" "${options[@]}" || return
    if ! await_ready "$unit"; then
        systemctl --user stop "$unit" 2>/dev/null || true
        return 1
    fi
    printf 'Qwen3-8B 已就緒（%s，最多 %s 個並行請求）。\n' "$mode" "$slots"
}

restore() {
    local model_path="$data/models/Qwen3-8B-Q4_K_M.gguf"
    local engine=/usr/local/lib/ollama
    if systemctl --user is-active --quiet "$legacy"; then
        await_ready "$legacy"
        return
    fi
    test -s "$model_path" && test -x "$engine/llama-server" || return 1
    if [[ -n "$(ss -H -lnt "( sport = :$port )")" ]]; then
        printf '%s\n' '翻譯埠仍有使用中的程序，無法恢復 llama-server。' >&2
        return 1
    fi
    systemd-run --user --unit="$legacy" \
        --setenv="GGML_BACKEND_PATH=$engine/cuda_v12/libggml-cuda.so" \
        --setenv="LD_LIBRARY_PATH=$engine:$engine/cuda_v12" \
        "$engine/llama-server" --model "$model_path" --alias qwen3-8b \
        --host 127.0.0.1 --port "$port" --n-gpu-layers 99 --parallel 4 --ctx-size 16384 --reasoning off || return
    await_ready "$legacy" || return
    printf '%s\n' '原本的 llama-server 已就緒。'
}

stop() {
    if systemctl --user is-active --quiet "$unit"; then
        systemctl --user stop "$unit"
    fi
}

case "${1:-status}" in
    start|switch)
        [[ $# == 2 && "$slots" =~ ^([1-9]|[12][0-9]|3[0-2])$ &&
           "$ready_seconds" =~ ^[1-9][0-9]{0,3}$ && "$sleep_on_idle" =~ ^[01]$ ]] || exit 2
        validate "$2"
        if [[ "$1" == switch ]] && systemctl --user is-active --quiet "$legacy"; then
            systemctl --user stop "$legacy"
            if ! start "$2"; then
                printf '%s\n' '新引擎未就緒，正在恢復 llama-server。' >&2
                restore
                exit 1
            fi
        else
            start "$2"
        fi
        ;;
    stop) stop ;;
    restore) stop; restore ;;
    status)
        for service in "$legacy" "$unit"; do
            printf '%s: ' "$service"
            systemctl --user is-active "$service" || true
        done
        if healthy; then printf '%s\n' 'HTTP health 200'; else printf '%s\n' 'HTTP 尚未就緒'; fi
        ;;
    logs) exec journalctl --user -u "$unit" -n 80 --no-pager ;;
    *) printf '%s\n' '用法：ubuntu_text_engine.sh start|switch {vllm|sglang|sglang-dspine}，或 stop|restore|status|logs' >&2; exit 2 ;;
esac
