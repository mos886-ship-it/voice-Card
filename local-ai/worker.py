"""Windows quick ASR worker. Configuration belongs outside the repository."""

import argparse
from concurrent.futures import FIRST_COMPLETED, Future, ThreadPoolExecutor, wait
from contextlib import closing
import getpass
import io
import json
import math
import os
from pathlib import Path
import re
import sysconfig
import threading
import time
from urllib.error import HTTPError, URLError
from urllib.parse import urlsplit
from urllib.request import HTTPRedirectHandler, ProxyHandler, Request, build_opener
import warnings
import wave

from workers import MAX_ASR_SLOTS, MAX_WORKER_SLOTS


DEFAULT_MODEL = "WizardForest/faster-whisper-Breeze-ASR-26-int8"
MAX_AUDIO = 30 * 16000 * 2 + 4096
READY_LINE = "Dylan ASR worker ready"


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        return None


class WorkerClient:
    def __init__(self, host, token):
        url = urlsplit(host)
        if (url.scheme not in ("http", "https") or not url.hostname or url.username is not None
                or url.path not in ("", "/") or url.query or url.fragment):
            raise ValueError("總機網址格式不符")
        self.host = host.rstrip("/")
        self.token = token
        self.opener = build_opener(ProxyHandler({}), NoRedirect())

    def request(self, path, body=None, lease="", audio=False):
        headers = {"X-Worker-Token": self.token, "X-Worker-Lease": lease}
        if body is not None:
            headers["Content-Type"] = "application/json"
            body = json.dumps(body).encode("utf-8")
        with self.opener.open(Request(self.host + "/v1/worker/" + path, body, headers),
                              timeout=24 if path == "next" else 5) as response:
            if response.status == 204:
                return None
            if audio:
                data = response.read(MAX_AUDIO + 1)
                if not 44 < len(data) <= MAX_AUDIO:
                    raise ValueError("音檔大小不符")
                return data
            return json.load(response)

    def run_task(self, task, recognize, translate=None, *, batch=False, asr_model="breeze-ct2-int8"):
        task_id = task["id"]
        lease = task["lease"]
        if task["type"] == "report" and translate is not None:
            if not (re.fullmatch(r"\d{14}-[0-9a-f]{8}", task_id)
                    and re.fullmatch(r"[A-Za-z0-9_-]{32}", lease)):
                raise ValueError("報告識別碼或租約格式不符")
            return self.run_report(task, translate)
        if not (re.fullmatch(r"[0-9a-f]{32}", task_id) and re.fullmatch(r"[0-9a-f]{32}", lease)):
            raise ValueError("工作識別碼或租約格式不符")
        if task["type"] in ("chat", "report_llm") and translate is not None:
            return self.run_chat(task, translate)
        if task["type"] != "quick_asr" or task["params"]["lang"] != "nan":
            result = {"error": "unsupported_task"}
        else:
            timing = {} if task.get("asr_timing") is True else None
            started = time.monotonic()
            remaining = task.get("asr_remaining_ms")
            deadline = task.get("_received_at", started) + remaining / 1000 if type(remaining) is int else float("inf")
            try:
                data = self.request(f"input/{task_id}", lease=lease, audio=True)
            except HTTPError as exc:
                exc.close()
                if exc.code == 404:
                    return True
                raise
            try:
                if timing is not None:
                    timing["fetch_ms"] = int((time.monotonic() - started) * 1000)
                if batch:
                    text = recognize(data, timing=timing, deadline=deadline)
                    if time.monotonic() >= deadline:
                        return True
                elif timing is not None:
                    text = recognize(data, timing=timing)
                else:
                    text = recognize(data)
                result = {"text": text, "model": asr_model}
                if timing is not None:
                    result["timing"] = timing
            except TimeoutError:
                if batch and time.monotonic() >= deadline:
                    return True
                result = {"error": "recognition_failed"}
            except Exception:
                result = {"error": "recognition_failed"}
        try:
            self.request(f"result/{task_id}", result, lease=lease)
        except HTTPError as exc:
            exc.close()
            if exc.code != 404:
                raise
        return "error" not in result

    def run_chat(self, task, translate):
        path = "result/" + task["id"]
        lease = task["lease"]

        def send(event, seq):
            body = {**event, "seq": seq}
            for attempt in range(2):
                try:
                    self.request(path, body, lease=lease)
                    return True
                except HTTPError as exc:
                    exc.close()
                    if exc.code == 404:
                        return False
                    raise
                except (URLError, TimeoutError, OSError):
                    if attempt:
                        raise

        received = time.monotonic()
        first_deadline = received + task.get("first_remaining_ms", float("inf")) / 1000
        deadline = received + task.get("remaining_ms", float("inf")) / 1000
        if time.monotonic() >= min(first_deadline, deadline):
            return True
        seq = 0
        with closing(translate(task["params"])) as events:
            for event in events:
                expires = deadline if seq else min(first_deadline, deadline)
                if time.monotonic() >= expires or not send(event, seq):
                    return True
                seq += 1
        return True

    def run_report(self, task, translate):
        task_id, lease = task["id"], task["lease"]
        stopped = threading.Event()
        revoked = threading.Event()

        def heartbeat():
            while not stopped.wait(5):
                try:
                    self.request("report-heartbeat/" + task_id, {}, lease=lease)
                except HTTPError as exc:
                    exc.close()
                    if exc.code == 404:
                        revoked.set()
                        return
                except (URLError, TimeoutError, OSError):
                    continue

        thread = threading.Thread(target=heartbeat, daemon=True)
        thread.start()
        try:
            parts, model, result = [], None, {"error": True}
            with closing(translate(task["params"])) as events:
                for event in events:
                    if revoked.is_set():
                        return True
                    if event["event"] == "delta":
                        model = model or event["model"]
                        parts.append(event["text"])
                    elif event["event"] == "done" and event["finish"] == "stop" and parts:
                        result = {"text": "".join(parts), "model": model}
            if revoked.is_set():
                return True
            try:
                self.request("report-result/" + task_id, result, lease=lease)
            except HTTPError as exc:
                exc.close()
                if exc.code != 404:
                    raise
            return True
        finally:
            stopped.set()
            thread.join(timeout=6)

    def run(self, recognize, translate=None, *, slots=1, asr_slots=1, asr_batch_size=1,
            asr_model="breeze-ct2-int8"):
        if type(slots) is not int or not 1 <= slots <= MAX_WORKER_SLOTS:
            raise ValueError(f"工作機 slots 必須是 1 到 {MAX_WORKER_SLOTS} 的整數")
        if type(asr_slots) is not int or not 1 <= asr_slots <= min(slots, MAX_ASR_SLOTS):
            raise ValueError(f"工作機 asr_slots 必須是 1 到 {min(slots, MAX_ASR_SLOTS)} 的整數")
        check_asr_batch_size(asr_batch_size, asr_slots)
        if recognize is None:
            if translate is None or slots != 1:
                raise ValueError("純報告工作機需要文字後端及單槽")
            caps = {"caps": {"report": True, "slots": 1}}
        else:
            caps = {"caps": {"quick": True, "asr": ["breeze"], "slots": slots, "asr_slots": asr_slots}}
            if translate is not None:
                caps["caps"].update(chat=True, report=True)
        asr_gate = threading.BoundedSemaphore(asr_slots)

        def recognize_with_limit(audio, *, timing=None, deadline=None):
            started = time.monotonic()
            with asr_gate:
                if timing is not None:
                    timing["gate_ms"] = int((time.monotonic() - started) * 1000)
                if deadline is not None:
                    return recognize(audio, timing=timing, deadline=deadline)
                return recognize(audio, timing=timing) if timing is not None else recognize(audio)

        def process(task):
            try:
                if recognize is None and task["type"] != "report":
                    raise ValueError("純報告工作機收到不支援的工作")
                if not self.run_task(task, recognize_with_limit, translate, batch=asr_batch_size > 1,
                                     asr_model=asr_model):
                    print("工作未完成，稍後重試。", flush=True)
            except (URLError, TimeoutError, ValueError, KeyError, OSError) as exc:
                log_failure(exc)

        def log_failure(exc):
            if isinstance(exc, HTTPError):
                exc.close()
            # urllib errors can contain the coordinator URL.
            print(f"工作機連線或協定失敗（{type(exc).__name__}），稍後重試。", flush=True)

        announced = False
        delay = 1
        active = set()
        with ThreadPoolExecutor(max_workers=slots, thread_name_prefix="dylan-task") as pool:
            while True:
                try:
                    self.request("hello", caps)
                    if not announced:
                        print("Dylan report-only worker ready" if recognize is None else READY_LINE, flush=True)
                        announced = True
                    while True:
                        active = {future for future in active if not future.done()}
                        if len(active) == slots:
                            _, active = wait(active, return_when=FIRST_COMPLETED)
                        task = self.request("next", caps)
                        if task is not None:
                            task["_received_at"] = time.monotonic()
                            active.add(pool.submit(process, task))
                        delay = 1
                except (URLError, TimeoutError, ValueError, KeyError, OSError) as exc:
                    log_failure(exc)
                time.sleep(delay)
                delay = min(delay * 2, 60)


def local_chat_backend(host, model, *, timeout=20):
    parsed = urlsplit(host)
    if (parsed.scheme != "http" or parsed.hostname not in ("127.0.0.1", "::1", "localhost")
            or not parsed.port or parsed.username is not None or parsed.path not in ("", "/")
            or parsed.query or parsed.fragment or not re.fullmatch(r"[A-Za-z0-9_.:-]{1,100}", model)):
        raise ValueError("翻譯後端必須在本機回送位址")
    opener = build_opener(ProxyHandler({}), NoRedirect())

    def translate(params):
        body = {"messages": params["messages"], "model": model, "max_tokens": params["max_tokens"],
                "temperature": params["temperature"], "stream": True, "stream_options": {"include_usage": True},
                "chat_template_kwargs": {"enable_thinking": params["think"]}}
        request = Request(host.rstrip("/") + "/v1/chat/completions", json.dumps(body).encode(),
                          {"Content-Type": "application/json"})
        finish, usage = None, None
        try:
            with opener.open(request, timeout=timeout) as response:
                for line in response:
                    if not line.startswith(b"data:"):
                        continue
                    event = line[5:].strip()
                    if event == b"[DONE]":
                        if finish in ("stop", "length") and usage is not None:
                            yield {"event": "done", "finish": finish,
                                   "prompt_tokens": int(usage["prompt_tokens"]),
                                   "completion_tokens": int(usage["completion_tokens"])}
                            return
                        break
                    chunk = json.loads(event)
                    if chunk.get("error"):
                        break
                    usage = chunk.get("usage") or usage
                    for choice in chunk.get("choices", ()):
                        finish = choice.get("finish_reason") or finish
                        text = choice.get("delta", {}).get("content")
                        if isinstance(text, str):
                            for i in range(0, len(text), 400):
                                yield {"event": "delta", "text": text[i:i+400], "model": model}
        except (URLError, TimeoutError, OSError, KeyError, TypeError, ValueError) as exc:
            if isinstance(exc, HTTPError):
                exc.close()
        yield {"event": "error"}

    return translate


def check_asr_batch_size(size, asr_slots):
    if type(size) is not int or size not in (1, 2, 4) or size > asr_slots:
        raise ValueError("工作機 asr_batch_size 須為 1、2 或 4，且不可大於 asr_slots")


class ASRMicrobatch:
    """Coalesce compatible clips. The first caller leads each batch."""

    def __init__(self, size, decode, *, window=.05, metrics=False):
        self.size = size
        self.decode = decode
        self.window = window
        self.metrics = metrics
        self.condition = threading.Condition()
        self.buckets = {}

    def transcribe(self, key, features, deadline):
        future = Future()
        with self.condition:
            now = time.monotonic()
            group, cutoff = self.buckets.get(key, (None, 0))
            leader = group is None or len(group) == self.size or now >= cutoff
            if leader:
                group = []
                cutoff = min(now + self.window, deadline)
                self.buckets[key] = (group, cutoff)
            group.append((features, deadline, future))
            self.condition.notify_all()
            if leader:
                opened = now
                while len(group) < self.size:
                    remaining = min(cutoff, *(item[1] for item in group)) - time.monotonic()
                    if remaining <= 0:
                        break
                    self.condition.wait(remaining)
                if self.buckets.get(key, (None, 0))[0] is group:
                    del self.buckets[key]

        if not leader:
            timeout = max(0, deadline - time.monotonic()) if math.isfinite(deadline) else None
            return future.result(timeout=timeout)

        now = time.monotonic()
        valid = []
        for item in group:
            if item[1] <= now:
                item[2].set_exception(TimeoutError())
            else:
                valid.append(item)
        if valid:
            if self.metrics:
                print(f"Breeze CT2 batch size={len(valid)} wait_ms={round((now - opened) * 1000)}", flush=True)
            try:
                results = self.decode([item[0] for item in valid], key[1])
                if len(results) != len(valid):
                    raise RuntimeError("ASR batch result count mismatch")
            except Exception as exc:
                for _, _, result in valid:
                    result.set_exception(exc)
            else:
                for (_, _, result), value in zip(valid, results):
                    result.set_result(value)
        return future.result()


def read_quick_wav(data):
    with wave.open(io.BytesIO(data), "rb") as wav:
        if (wav.getnchannels(), wav.getsampwidth(), wav.getframerate()) != (1, 2, 16000):
            raise ValueError("音檔必須是 16 kHz 單聲道 16-bit PCM WAV")
        frames = wav.getnframes()
        if not 0 < frames <= 30 * 16000:
            raise ValueError("音檔長度不符")
        pcm = wav.readframes(frames)
        if len(pcm) != frames * 2:
            raise ValueError("音檔不完整")
    return frames, pcm


def load_recognizer(model_name, *, asr_slots=1, asr_batch_size=1, batch_metrics=False):
    import numpy as np
    from faster_whisper import WhisperModel
    from opencc import OpenCC
    from workers import normalize_quick_text

    check_asr_batch_size(asr_batch_size, asr_slots)
    model = WhisperModel(model_name, device="cuda", compute_type="int8_float16",
                         num_workers=1 if asr_batch_size > 1 else asr_slots)
    converter = OpenCC("s2twp")
    converter_lock = threading.Lock()

    if asr_batch_size > 1:
        from faster_whisper.audio import pad_or_trim
        from faster_whisper.tokenizer import Tokenizer
        from faster_whisper.transcribe import get_suppressed_tokens
        from faster_whisper.vad import VadOptions, collect_chunks, get_speech_timestamps

        tokenizer = Tokenizer(model.hf_tokenizer, model.model.is_multilingual, task="transcribe", language="zh")
        prompt = model.get_prompt(tokenizer, [])
        suppressed = get_suppressed_tokens(tokenizer, [-1])

        def decode_batch(features, token_budget):
            encoder = model.encode(np.stack(features))
            generated = model.model.generate(
                encoder, [prompt.copy() for _ in features], beam_size=1,
                max_length=len(prompt) + token_budget, suppress_tokens=suppressed,
                max_initial_timestamp_index=50, return_scores=True, return_no_speech_prob=True,
            )
            output = []
            for result in generated:
                tokens = result.sequences_ids[0]
                average = result.scores[0] * len(tokens) / (len(tokens) + 1)
                output.append("" if result.no_speech_prob > .6 and average <= -1 else tokenizer.decode(tokens))
            return output

        microbatch = ASRMicrobatch(asr_batch_size, decode_batch, metrics=batch_metrics)

    def recognize(data, *, vad=True, timing=None, deadline=float("inf")):
        started = time.monotonic()
        frames, pcm = read_quick_wav(data)
        audio = np.frombuffer(pcm, dtype="<i2").astype(np.float32) / 32768.0
        # Bound decoding for short clips, including audio with no intelligible speech.
        token_budget = min(256, max(32, (frames * 12 + 15999) // 16000))
        if time.monotonic() >= deadline:
            raise TimeoutError
        if asr_batch_size > 1 and vad and frames <= 8 * 16000:
            chunks, _ = collect_chunks(audio, get_speech_timestamps(audio, VadOptions()))
            speech = np.concatenate(chunks)
            features = pad_or_trim(model.feature_extractor(speech)) if speech.size else None
            model_start = time.monotonic()
            bucket = 2 if frames <= 2 * 16000 else 4 if frames <= 4 * 16000 else 8
            raw = microbatch.transcribe((bucket, token_budget), features, deadline) if features is not None else ""
        else:
            model_start = time.monotonic()
            segments, _ = model.transcribe(audio, language="zh", beam_size=1,
                                           condition_on_previous_text=False, temperature=0.0,
                                           max_new_tokens=token_budget, vad_filter=vad)
            raw = "".join(segment.text for segment in segments)
        model_end = time.monotonic()
        with converter_lock:
            text = normalize_quick_text(raw, converter.convert)
        if timing is not None:
            timing.update(preprocess_ms=int((model_start - started) * 1000),
                          model_ms=int((model_end - model_start) * 1000),
                          postprocess_ms=int((time.monotonic() - model_end) * 1000))
        return text

    return recognize


def load_qwen_recognizer(model_path):
    import numpy as np
    import torch
    from faster_whisper.vad import VadOptions, get_speech_timestamps
    from opencc import OpenCC
    from qwen_asr import Qwen3ASRModel
    from workers import normalize_quick_text

    if not torch.cuda.is_available():
        raise RuntimeError("Qwen3-ASR 需要 CUDA")
    if not Path(model_path).is_dir():
        raise FileNotFoundError("Qwen3-ASR 模型目錄不存在")
    model = Qwen3ASRModel.from_pretrained(
        str(model_path), dtype=torch.bfloat16 if torch.cuda.is_bf16_supported() else torch.float16,
        device_map="cuda:0", max_inference_batch_size=1, max_new_tokens=256,
    )
    converter = OpenCC("s2twp")
    vad_options = VadOptions()

    def recognize(data, *, vad=True, timing=None, deadline=float("inf")):
        started = time.monotonic()
        _, pcm = read_quick_wav(data)
        audio = np.frombuffer(pcm, dtype="<i2").astype(np.float32) / 32768.0
        speech = not vad or bool(get_speech_timestamps(audio, vad_options))
        model_start = time.monotonic()
        if model_start >= deadline:
            raise TimeoutError
        raw = model.transcribe(audio=(audio, 16000), language=None)[0].text if speech else ""
        model_end = time.monotonic()
        text = normalize_quick_text(raw, converter.convert)
        if timing is not None:
            timing.update(preprocess_ms=int((model_start - started) * 1000),
                          model_ms=int((model_end - model_start) * 1000),
                          postprocess_ms=int((time.monotonic() - model_end) * 1000))
        return text

    return recognize


def configure(path):
    host = input("測試總機網址：").strip()
    with warnings.catch_warnings():
        warnings.simplefilter("error", getpass.GetPassWarning)
        token = getpass.getpass("工作機專用存取碼：")
    if not re.fullmatch(r"[A-Za-z0-9_-]{32,128}", token):
        raise ValueError("工作機存取碼格式不符")
    WorkerClient(host, token)
    with path.open("x", encoding="utf-8") as config:
        json.dump({"host": host, "token": token}, config, indent=2)


def run_report_only(settings, *, check=False):
    slots = settings.get("slots", 1)
    if type(slots) is not int or slots != 1:
        raise ValueError("純報告工作機僅支援單槽")
    if not isinstance(settings.get("report_backend"), dict):
        raise ValueError("純報告工作機需要 report_backend 設定")
    backend = settings["report_backend"]
    generate = local_chat_backend(backend["url"], backend["model"], timeout=120)
    if check:
        events = generate({"messages": [{"role": "user", "content": "Reply with OK."}],
                           "max_tokens": 16, "temperature": 0, "think": False})
        with closing(events):
            if not any(event["event"] == "done" and event["finish"] == "stop" for event in events):
                raise RuntimeError("純報告後端未完成文字推論")
        print("純報告後端推論檢查通過。")
        return
    WorkerClient(settings["host"], settings["token"]).run(None, generate)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--config", type=Path)
    parser.add_argument("--configure", action="store_true")
    parser.add_argument("--check-model", action="store_true")
    parser.add_argument("--cuda-bin", action="append", default=[])
    args = parser.parse_args()
    config = args.config or Path.home() / "dylan-worker" / "worker.json"
    if args.configure:
        try:
            configure(config)
        except (ValueError, OSError, EOFError, getpass.GetPassWarning) as exc:
            parser.exit(1, f"工作機設定失敗（{type(exc).__name__}）。\n")
        return
    dll_handles = []
    try:
        settings = ({} if args.check_model and (args.config is None or not config.exists())
                    else json.loads(config.read_text(encoding="utf-8")))
        worker_mode = settings.get("worker_mode", "default")
        if worker_mode == "report-only":
            run_report_only(settings, check=args.check_model)
            return
        if worker_mode != "default":
            raise ValueError("未知的 worker_mode")
        if os.name == "nt":
            wheel_home = Path(sysconfig.get_path("platlib")) / "nvidia"
            dll_dirs = args.cuda_bin or [str(path) for path in sorted(wheel_home.glob("*/bin"))]
            os.environ["PATH"] = os.pathsep.join([*dll_dirs, os.environ.get("PATH", "")])
            for path in dll_dirs:
                dll_handles.append(os.add_dll_directory(path))
        slots = settings.get("slots", 1)
        asr_slots = settings.get("asr_slots", 1)
        if type(slots) is not int or not 1 <= slots <= MAX_WORKER_SLOTS:
            raise ValueError("工作機 slots 設定無效")
        if type(asr_slots) is not int or not 1 <= asr_slots <= min(slots, MAX_ASR_SLOTS):
            raise ValueError("工作機 asr_slots 設定無效")
        asr_batch_size = settings.get("asr_batch_size", 1)
        asr_backend = settings.get("asr_backend", "breeze")
        if asr_backend == "breeze":
            asr_model = "breeze-ct2-int8"
            recognize = load_recognizer(settings.get("model", DEFAULT_MODEL), asr_slots=asr_slots,
                                         asr_batch_size=asr_batch_size,
                                         batch_metrics=settings.get("asr_batch_metrics") is True)
        elif asr_backend == "qwen3-asr-1.7b":
            if type(asr_batch_size) is not int or asr_slots != 1 or asr_batch_size != 1:
                raise ValueError("Qwen3-ASR 僅支援單槽、單筆辨識")
            asr_model = asr_backend
            data_home = Path(os.environ.get("XDG_DATA_HOME", Path.home() / ".local/share"))
            default_path = data_home / "dylan-worker-ubuntu/models/Qwen3-ASR-1.7B"
            recognize = load_qwen_recognizer(settings.get("qwen_asr_model", default_path))
        else:
            raise ValueError("未知的 asr_backend")
        sample = io.BytesIO()
        with wave.open(sample, "wb") as output:
            output.setparams((1, 2, 16000, 0, "NONE", ""))
            output.writeframes(bytes(16000))
        recognize(sample.getvalue(), vad=False)
        if args.check_model:
            print(f"{asr_model} CUDA 推論檢查通過。")
            return
        backend = settings.get("chat_backend")
        translate = local_chat_backend(backend["url"], backend["model"]) if backend else None
        WorkerClient(settings["host"], settings["token"]).run(
            recognize, translate, slots=slots, asr_slots=asr_slots, asr_batch_size=asr_batch_size,
            asr_model=asr_model,
        )
    except KeyboardInterrupt:
        return
    except Exception as exc:
        parser.exit(1, f"工作機啟動失敗（{type(exc).__name__}）。\n")
    finally:
        for handle in dll_handles:
            handle.close()


if __name__ == "__main__":
    main()
