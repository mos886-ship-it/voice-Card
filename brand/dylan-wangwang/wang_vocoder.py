# "汪" played by an instrument-like tone (talk-box / vocoder): a clean musical tone carrier takes the
# mouth shape (spectral envelope) of a spoken 汪, then rings out on "ng" with a smooth decay — a chime that says 汪.
import sys, wave
import numpy as np
from scipy.signal import stft, istft, resample

SR = 44100
src_path, out_dir = sys.argv[1], sys.argv[2]
w = wave.open(src_path)
x = np.frombuffer(w.readframes(w.getnframes()), np.int16) / 32768.0
a = np.abs(x); idx = np.where(a > 0.02 * a.max())[0]; x = x[idx[0]:idx[-1] + 1]

NFFT, HOP = 1024, 256


def envelope(frame_mag, lifter=30):
    """Smooth spectral envelope via cepstral liftering."""
    logm = np.log(frame_mag + 1e-6)
    cep = np.fft.irfft(logm)
    cep[lifter:-lifter] = 0
    return np.exp(np.fft.rfft(cep).real)


def carrier(n, f0_curve, bright=0.55):
    """Harmonic tone (soft square-ish, many harmonics so the vowel can be shaped)."""
    f0 = np.interp(np.linspace(0, 1, n), np.linspace(0, 1, len(f0_curve)), f0_curve)
    ph = 2 * np.pi * np.cumsum(f0) / SR
    s = np.zeros(n)
    for k in range(1, 24):
        if np.max(f0) * k > SR / 2 - 1000: break
        s += (bright ** (k - 1)) * np.sin(k * ph) / 1.0
    return s


def wang_tone(f0_curve, speed, tail_s, decay, name):
    v = resample(x, int(len(x) / speed))  # mouth-shape speed (shorter = snappier)
    # hold the last "ng" shape for the tail
    n_tail = int(tail_s * SR)
    n = len(v) + n_tail
    _, _, V = stft(v, SR, nperseg=NFFT, noverlap=NFFT - HOP)
    car = carrier(n, f0_curve)
    _, _, C = stft(car, SR, nperseg=NFFT, noverlap=NFFT - HOP)
    frames = C.shape[1]
    out = np.zeros_like(C)
    last = None
    for i in range(frames):
        if i < V.shape[1] - 1:
            e = envelope(np.abs(V[:, i])); last = e
        else:
            e = last
        out[:, i] = C[:, i] * e / (np.abs(C[:, i]).mean() + 1e-6)
    _, y = istft(out, SR, nperseg=NFFT, noverlap=NFFT - HOP)
    y = y[:n]
    # loudness shape: very fast attack, follow the voice, then smooth exponential ring-out
    t = np.arange(n) / SR
    env = np.ones(n)
    att = int(0.006 * SR); env[:att] = np.linspace(0, 1, att)
    body = len(v)
    env[body:] = np.exp(-(t[body:] - t[body]) * decay)
    rel = int(0.03 * SR); env[-rel:] *= np.linspace(1, 0, rel)
    y = y * env
    y = y / (np.max(np.abs(y)) + 1e-9) * 0.85
    with wave.open(f"{out_dir}/{name}.wav", "wb") as o:
        o.setnchannels(1); o.setsampwidth(2); o.setframerate(SR)
        o.writeframes((y * 32767).astype(np.int16).tobytes())
    print(name, "%.2f s" % (n / SR))


# A: mid-high tone, quick scoop up into the note, medium ring
wang_tone([440, 523, 523, 523, 515], 1.3, 0.40, 6.0, "wang-tone-a")
# B: higher, brighter, slightly longer ring
wang_tone([554, 659, 659, 659, 650], 1.4, 0.45, 5.5, "wang-tone-b")
# C: note that steps up during the vowel (playful), ring on the top note
wang_tone([523, 523, 698, 698, 690], 1.3, 0.45, 5.5, "wang-tone-c")
