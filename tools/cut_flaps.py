"""Cuts individual flap hits out of a split-flap board recording.

usage: cut_flaps.py recording.wav flaps.wav     (input: 48 kHz mono, 16 bit)

Source: "mab-bigboard-mono-lowcut" by mab, https://freesound.org/s/23025/ (CC BY 3.0).
Output: COUNT hits of LENGTH samples each, back to back, best isolated first.
"""
import sys

import numpy as np
from scipy.io import wavfile
from scipy.signal import butter, find_peaks, istft, sosfiltfilt, stft

COUNT, LENGTH, PRE = 24, 2880, 96  # 60 ms per hit, 2 ms before the onset

rate, x = wavfile.read(sys.argv[1])
assert rate == 48000 and x.ndim == 1
x = sosfiltfilt(butter(2, 350, "hp", fs=rate, output="sos"), x / 32768)

# Remove the waiting-room ambience: its spectrum is what remains in the quietest frames.
f, t, S = stft(x, rate, nperseg=512, noverlap=384)
noise = np.percentile(np.abs(S), 12, axis=1, keepdims=True)
gain = np.clip(1 - 1.6 * noise / (np.abs(S) + 1e-9), 0.04, 1)
_, y = istft(S * gain, rate, nperseg=512, noverlap=384)

env = np.sqrt(np.convolve(y * y, np.ones(96) / 96, "same"))
peaks, _ = find_peaks(env, distance=int(rate * 0.008), height=np.percentile(env, 90))

scored = []
for p in peaks:
    if p < 6000 or p + LENGTH + 1000 > len(y):
        continue
    onset = p - 240 + int(np.argmax(np.abs(y[p - 240 : p + 48]) > 0.35 * np.abs(y[p - 240 : p + 240]).max()))
    before = env[onset - 480 : onset - 60].mean()
    after = env[onset + 1200 : onset + LENGTH].mean()
    scored.append((env[p] / (before + after + 1e-6), onset))
scored.sort(reverse=True)

hits, used = [], []
for score, onset in scored:
    if any(abs(onset - u) < LENGTH for u in used):
        continue
    used.append(onset)
    g = y[onset - PRE : onset - PRE + LENGTH].copy()
    g[:PRE] *= np.linspace(0, 1, PRE)
    g[1000:] *= np.exp(-np.arange(LENGTH - 1000) / 420)  # keep later neighbours out
    g[-200:] *= np.linspace(1, 0, 200)
    g /= np.sqrt((g[:1200] ** 2).mean())
    hits.append(g)
    print(f"{onset / rate:6.2f}s  isolation {score:.1f}  crest {np.abs(g).max():.1f}")
    if len(hits) == COUNT:
        break

out = np.concatenate(hits)
out *= 0.95 / np.abs(out).max()
wavfile.write(sys.argv[2], rate, (out * 32767).astype(np.int16))
