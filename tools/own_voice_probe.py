"""Measure local multilingual TTS using a synthetic or explicitly approved reference clip."""

import argparse
import json
from pathlib import Path
import time


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--reference", required=True, type=Path)
    parser.add_argument("--out", required=True, type=Path)
    parser.add_argument("--device", choices=["cpu", "cuda"], default="cuda")
    args = parser.parse_args()
    if not args.reference.is_file():
        parser.error("reference audio is missing")
    args.out.mkdir(parents=True, exist_ok=True)

    import torch
    import torchaudio
    from chatterbox.mtl_tts import ChatterboxMultilingualTTS

    if args.device == "cuda" and not torch.cuda.is_available():
        parser.error("this environment has no CUDA-enabled PyTorch")
    start = time.perf_counter()
    model = ChatterboxMultilingualTTS.from_pretrained(device=args.device)
    load_time = time.perf_counter() - start
    start = time.perf_counter()
    model.prepare_conditionals(str(args.reference))
    conditioning_time = time.perf_counter() - start
    samples = {
        "zh": "你好，我明天早上九點到。",
        "en": "Hi, I will be there tomorrow at nine.",
        "ko": "안녕하세요. 내일 아침 아홉 시에 도착해요.",
    }
    results = []
    for language, text in samples.items():
        for run in range(1, 3):
            if args.device == "cuda":
                torch.cuda.synchronize()
            start = time.perf_counter()
            audio = model.generate(text, language_id=language)
            if args.device == "cuda":
                torch.cuda.synchronize()
            elapsed = time.perf_counter() - start
            seconds = audio.shape[-1] / model.sr
            torchaudio.save(str(args.out / f"{language}-{run}.wav"), audio.cpu(), model.sr)
            results.append({"language": language, "run": run, "seconds": elapsed, "audioSeconds": seconds})
    report = {"device": args.device, "loadSeconds": load_time, "conditioningSeconds": conditioning_time, "runs": results}
    (args.out / "timing.json").write_text(json.dumps(report, indent=2), encoding="utf-8")
    print(json.dumps(report))


if __name__ == "__main__":
    main()
