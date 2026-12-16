# Offline voice engine experiment

Independent research APK `app.bluemagpie.voice.prototype`, not included in Dylan.
No INTERNET permission. CPU backend only. Default synthesis returns a complete
waveform. Experimental streaming is explicitly selected by the research client
with `dylan.streaming=true`; it is not enabled for ordinary TTS callers.

## Reproduce

1. Run `tools/own_voice_offline_setup.ps1` from the repo root. It pins the MIT
   Android runtime at `35738304b31c425cc08fb5405372fedfd6531b3b`, native runtime
   `4562731dc612cb87b4cd1eedac275a17d1078773`, and GGML
   `eced84c86f8b012c752c016f7fe789adea168e1e`. Models and cloned sources remain in
   ignored `build/own-voice/`. Model licenses are Apache-2.0.
2. Install SDK NDK 28.2.13676358 and CMake 3.22.1, build
   `gradlew :voice-engine:assembleDebug`. Both x86_64 and arm64-v8a are built.
   The x86_64 emulator requires AVX2/FMA/F16C; ARM64 uses its own GGML CPU path.
   Release variants are disabled; this is a debug research application.
3. Use an explicitly selected emulator serial for every adb command. Install
   this APK only to an emulator unless the user gives fresh physical permission.
4. Create a reference with `tools/own_voice_synthetic_reference.ps1`. Place the
   two models at private `files/models/` and that WAV at `files/synthetic.wav`
   via `adb push` and `run-as app.bluemagpie.voice.prototype`.
5. Launch `app.bluemagpie.voice.prototype/app.bluemagpie.voice.ProbeActivity` with `--es operation prepare`.
   It extracts `files/voices/synthetic.bin`. No human recording is bundled.
6. Relaunch with `--es operation full --es language en --es text "A previously unseen sentence."`.
   It binds the actual Android TTS service and uses `synthesizeToFile`, logging
   available voices, first PCM and completion. Repeat with zh/ko and novel text.
7. Verify airplane mode and Wi-Fi/mobile data off on the emulator, then repeat.
   Retain raw `DylanOfflineVoice` logs and output WAVs in ignored build output.
   `tools/own_voice_offline_probe.ps1 -Mode full` automates en cold / zh warm / ko warm
   and records sampled PSS. Run with no simultaneous build or other load.
   `tools/own_voice_pack.ps1` creates the separate speaker-profile ZIP.

`-Mode stream` opts into 0.64-second PCM chunks with two-second left context,
records chunk count/gaps, and disables collection of a second complete waveform.
The launcher alone does not start inference. Debug operations `cancelEarly`
(stop after 500 ms) and `cancelAfterFirst` exercise cancellation. Loading is not
interruptible; an early stop prevents generation after loading completes.
During streaming the next audio callback checks the stop flag and returns false
to cancel native generation. Do not promise immediate native cancellation during
prefill or between callbacks. See round-two results before proposing deployment.

The setup applies `speaker-embedding-binary.patch`: upstream's loader interpreted
any binary containing byte `0x5b` as JSON. Binary embedding data must not be
classified by arbitrary payload bytes. JSON now requires the `.json` extension.

The service advertises installed voices only after models and speaker data exist.
The prototype profile is synthetic, not the user's voice. Its local recording and
voice removal buttons require a confirmation. They have not been clicked during
the synthesis benchmark. Friend sharing, revocation, installation UI, system settings integration beyond
the TTS service, and listening preference controls are not production features.
Never treat their specification as completed implementation.

## Space accounting

Physical wireless testing requires fresh user approval in the acting chat.
`tools/own_voice_device_probe.sh` runs on-device with nohup while Wi-Fi is off,
restores the saved airplane/Wi-Fi state on exit, and starts an independent
ten-minute recovery watchdog. It never changes the default system TTS engine.
Do not use it without recording the original settings or treat another chat's
approval as installation permission. It leaves its synthetic test files intact.

`models.json` is the complete required model download manifest, not all optional
variants in the upstream repository. Add APK bytes, native-library extraction,
speaker profile, retained recordings, generated WAV/cache, and temporary download
space to installed footprint. Model file sum alone is not installed usage or RAM.
Package import must use hashes and atomic replacement. Never import file names or
paths supplied by a remote friend directly.
