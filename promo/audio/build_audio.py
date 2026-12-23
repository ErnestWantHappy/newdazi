# -*- coding: utf-8 -*-
"""Build the promo soundtrack: narration processing + synthesized score + SFX + mix.

Usage:  python promo/audio/build_audio.py
Output: promo/build/audio/{music,sfx,vo,mix}.wav, spectrogram.png, report.json
Everything except the narration WAVs is synthesized here with numpy/scipy,
so the result is fully reproducible (fixed random seed).
"""
import json
import math
import os

import numpy as np
import soundfile as sf
from scipy import signal

SR = 48000
ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT = os.path.join(ROOT, 'build', 'audio')
os.makedirs(OUT, exist_ok=True)

with open(os.path.join(ROOT, 'timeline.json'), encoding='utf-8') as fh:
    TL = json.load(fh)
DUR = float(TL['duration'])
N = int(SR * DUR)
rng = np.random.default_rng(20261213)

# Master balance (relative levels; the final mix is peak-normalized afterwards).
MUSIC_GAIN = 0.32
SFX_GAIN = 1.0
VO_GAIN = 1.5
DUCK_DEPTH = 0.60

NOTE = {'C': 0, 'D': 2, 'E': 4, 'F': 5, 'G': 7, 'A': 9, 'B': 11}


def hz(name):
    """Convert a note name such as A4 or C#5 to frequency in Hz."""
    semis = NOTE[name[0]]
    idx = 1
    if name[idx] == '#':
        semis += 1
        idx += 1
    elif name[idx] == 'b':
        semis -= 1
        idx += 1
    midi = 12 * (int(name[idx:]) + 1) + semis
    return 440.0 * 2 ** ((midi - 69) / 12.0)


def lp(x, fc, order=2):
    return signal.sosfilt(signal.butter(order, fc, 'low', fs=SR, output='sos'), x, axis=0)


def hp(x, fc, order=2):
    return signal.sosfilt(signal.butter(order, fc, 'high', fs=SR, output='sos'), x, axis=0)


def bp(x, f1, f2, order=2):
    return signal.sosfilt(signal.butter(order, [f1, f2], 'band', fs=SR, output='sos'), x, axis=0)


def make_ir(rt=2.6, seed=7):
    """Synthetic stereo reverb impulse response: decaying filtered noise."""
    n = int(SR * rt * 1.3)
    t = np.arange(n) / SR
    local = np.random.default_rng(seed)
    ir = local.standard_normal((n, 2)) * np.exp(-6.91 * t / rt)[:, None]
    ir = hp(lp(ir, 5200), 180)
    ir = np.vstack([np.zeros((int(0.018 * SR), 2)), ir])
    return ir / np.sqrt((ir ** 2).sum(axis=0)).max()


def reverb(x, ir, wet):
    y = np.stack([signal.fftconvolve(x[:, c], ir[:, c])[:len(x)] for c in range(2)], axis=1)
    return x + wet * y


def put(dry, send, sig, t, gain=1.0, pan=0.0, send_gain=0.3):
    """Place a mono or stereo signal on a bus at time t (seconds)."""
    start = int(round(t * SR))
    if start >= N or start < 0:
        return
    if sig.ndim == 1:
        left = math.cos((pan + 1) * math.pi / 4)
        right = math.sin((pan + 1) * math.pi / 4)
        sig = np.stack([sig * left, sig * right], axis=1)
    n = min(len(sig), N - start)
    dry[start:start + n] += gain * sig[:n]
    if send_gain > 0:
        send[start:start + n] += gain * send_gain * sig[:n]


# ---------------------------------------------------------------- instruments
def piano(f, dur=4.0, vel=0.8):
    n = int(SR * dur)
    t = np.arange(n) / SR
    out = np.zeros(n)
    for k in range(1, 10):
        fk = f * k * math.sqrt(1 + 0.00035 * k * k)
        if fk > 8000:
            break
        tau = 2.4 / (1 + 0.5 * (k - 1)) * (220.0 / f) ** 0.3
        out += (1.0 / k ** 1.25) * np.sin(2 * np.pi * fk * t + rng.uniform(0, 6.28)) * np.exp(-t / tau)
    hn = int(0.025 * SR)
    hammer = lp(rng.standard_normal(hn) * np.exp(-np.arange(hn) / (0.004 * SR)), 3000)
    out[:hn] += 0.12 * hammer
    a = int(0.003 * SR)
    out[:a] *= np.linspace(0, 1, a)
    r = int(0.05 * SR)
    out[-r:] *= np.linspace(1, 0, r)
    return out * vel * 0.5


def pad(freqs, dur, attack=1.5, release=2.0, bright=2200.0):
    """Soft string-like pad: detuned additive voices, slow envelope, low-passed."""
    n = int((dur + release) * SR)
    t = np.arange(n) / SR
    out = np.zeros((n, 2))
    for f in freqs:
        for det, pan in ((-7.0, -0.7), (0.0, 0.0), (7.0, 0.7)):
            ff = f * 2 ** (det / 1200.0)
            vib = 1 + 0.002 * np.sin(2 * np.pi * rng.uniform(3.8, 4.8) * t + rng.uniform(0, 6.28))
            ph = 2 * np.pi * np.cumsum(ff * vib) / SR
            voice = np.zeros(n)
            for k in range(1, 9):
                if ff * k > 7000:
                    break
                voice += np.sin(k * ph + rng.uniform(0, 6.28)) * math.exp(-k / 3.2) / k ** 0.7
            left = math.cos((pan + 1) * math.pi / 4)
            right = math.sin((pan + 1) * math.pi / 4)
            out[:, 0] += voice * left
            out[:, 1] += voice * right
    env = np.ones(n)
    a = min(int(attack * SR), n)
    env[:a] = np.linspace(0, 1, a) ** 1.6
    r = min(int(release * SR), n)
    env[-r:] *= np.linspace(1, 0, r) ** 1.6
    out *= env[:, None]
    return lp(out, bright) * 0.22


def bass(f, dur):
    n = int(SR * dur)
    t = np.arange(n) / SR
    v = np.sin(2 * np.pi * f * t) + 0.35 * np.sin(2 * np.pi * 2 * f * t) + 0.12 * np.sin(2 * np.pi * 3 * f * t)
    env = 0.75 + 0.25 * np.exp(-t / 0.6)
    a = int(0.02 * SR)
    env[:a] *= np.linspace(0, 1, a)
    r = min(int(0.25 * SR), n)
    env[-r:] *= np.linspace(1, 0, r)
    return v * env * 0.5


def kick(vel=1.0):
    n = int(0.45 * SR)
    t = np.arange(n) / SR
    f = 46 + 80 * np.exp(-t / 0.028)
    v = np.sin(2 * np.pi * np.cumsum(f) / SR) * np.exp(-t / 0.14)
    c = int(0.004 * SR)
    v[:c] += 0.15 * rng.standard_normal(c) * np.linspace(1, 0, c)
    return v * vel


def pluck(f, dur=1.2):
    n = int(SR * dur)
    t = np.arange(n) / SR
    v = np.zeros(n)
    for k in range(1, 9):
        if f * k > 6000:
            break
        v += np.sin(2 * np.pi * f * k * t) * math.exp(-k / 2.5) / k
    v *= np.exp(-t / 0.32)
    a = int(0.002 * SR)
    v[:a] *= np.linspace(0, 1, a)
    return lp(v, 3800) * 0.5


def bell(f, dur=4.0):
    n = int(SR * dur)
    t = np.arange(n) / SR
    ratios = [0.5, 1.0, 1.183, 1.506, 2.0, 2.514, 2.662, 3.011, 4.166]
    amps = [0.25, 1.0, 0.35, 0.25, 0.45, 0.2, 0.15, 0.2, 0.1]
    v = np.zeros(n)
    for ratio, amp in zip(ratios, amps):
        if f * ratio > 9000:
            continue
        v += amp * np.sin(2 * np.pi * f * ratio * t + rng.uniform(0, 6.28)) * np.exp(-t / (2.6 / ratio ** 0.8))
    a = int(0.006 * SR)
    v[:a] *= np.linspace(0, 1, a)
    return v * 0.35


def blip(f, dur=0.5):
    n = int(SR * dur)
    t = np.arange(n) / SR
    v = (np.sin(2 * np.pi * f * t) + 0.3 * np.sin(2 * np.pi * 2 * f * t)) * np.exp(-t / 0.12)
    a = int(0.003 * SR)
    v[:a] *= np.linspace(0, 1, a)
    return v * 0.5


def key_click():
    n = int(0.06 * SR)
    t = np.arange(n) / SR
    click = lp(rng.standard_normal(n) * np.exp(-t / 0.004), rng.uniform(3000, 5500))
    thump = np.sin(2 * np.pi * rng.uniform(110, 170) * t) * np.exp(-t / 0.018)
    return (0.8 * click + 0.6 * thump) * 0.5


def tick():
    n = int(0.03 * SR)
    t = np.arange(n) / SR
    return hp(rng.standard_normal(n) * np.exp(-t / 0.006), 6000) * 0.5


def whoosh(dur, f0, f1, bw=0.7):
    """Band-passed noise sweep built in the STFT domain."""
    n = int(dur * SR)
    x = rng.standard_normal(n)
    f, tt, spec = signal.stft(x, SR, nperseg=1024, noverlap=768)
    fc = f0 * (f1 / f0) ** (tt / dur)
    gain = np.exp(-0.5 * (np.log2(np.maximum(f[:, None], 20.0) / fc[None, :]) / bw) ** 2)
    _, y = signal.istft(spec * gain, SR, nperseg=1024, noverlap=768)
    y = y[:n] if len(y) >= n else np.pad(y, (0, n - len(y)))
    return y * np.sin(np.pi * np.linspace(0, 1, n)) ** 1.6 * 0.6


def riser(dur):
    n = int(dur * SR)
    t = np.arange(n) / SR
    k = t / dur
    tone = np.sin(2 * np.pi * np.cumsum(180 * (1400 / 180.0) ** k) / SR) * 0.3
    noise = whoosh(dur, 500, 6000, 0.9) * 1.2
    trem = 0.6 + 0.4 * np.sin(2 * np.pi * np.cumsum(4 + 12 * k) / SR)
    return (tone + noise) * k ** 2 * trem * 0.6


def boom():
    n = int(2.2 * SR)
    t = np.arange(n) / SR
    v = np.sin(2 * np.pi * np.cumsum(34 + 40 * np.exp(-t / 0.25)) / SR) * np.exp(-t / 0.55)
    burst = lp(rng.standard_normal(n) * np.exp(-t / 0.12), 400) * 0.5
    return (v + burst) * 0.8


# ---------------------------------------------------------------- buses
M = np.zeros((N, 2))   # music dry
MS = np.zeros((N, 2))  # music reverb send
S = np.zeros((N, 2))   # sfx dry
SS = np.zeros((N, 2))  # sfx reverb send
V = np.zeros((N, 2))   # narration dry
VS = np.zeros((N, 2))  # narration reverb send

# ================================================================ A  0-9s
tone = lp(rng.standard_normal((int(10 * SR), 2)), 700) * 0.012
tone *= np.minimum(1, np.linspace(0, 1, len(tone)) * 4)[:, None]
tone[-int(1.2 * SR):] *= np.linspace(1, 0, int(1.2 * SR))[:, None]
put(S, SS, tone, 0.0, 1.0, send_gain=0.1)

put(M, MS, pad([hz('A1'), hz('A2'), hz('E3')], 9.2, attack=3.0, release=1.2, bright=420), 0.0, 0.30, send_gain=0.35)
put(M, MS, lp(bell(hz('E5'), 3.0), 2600), 0.45, 0.10, pan=-0.3, send_gain=0.9)
put(M, MS, lp(bell(hz('C5'), 3.5), 2600), 1.05, 0.10, pan=-0.3, send_gain=0.9)

for t in [4.4, 5.4, 6.4, 7.2, 7.8, 8.3, 8.7]:
    put(S, SS, lp(kick(1.0), 180), t, 0.35 + 0.04 * (t - 4.4), send_gain=0.15)
for t in sorted(rng.uniform(4.6, 8.6, 9)):
    put(S, SS, key_click(), t, rng.uniform(0.10, 0.2), pan=rng.uniform(-0.7, 0.7), send_gain=0.25)
put(S, SS, riser(1.2), 7.8, 0.18, send_gain=0.3)
put(S, SS, whoosh(0.9, 300, 5000), 8.75, 0.30, send_gain=0.4)

# ================================================================ B  9-18s
for name, t, g in [('A4', 9.0, 0.5), ('C5', 9.75, 0.45), ('E5', 10.5, 0.5), ('A5', 11.5, 0.6), ('G5', 13.0, 0.4)]:
    put(M, MS, piano(hz(name), 5.0, 0.7), t, g, pan=rng.uniform(-0.2, 0.2), send_gain=0.5)
put(M, MS, piano(hz('A2'), 6.0, 0.6), 11.5, 0.5, send_gain=0.3)
put(M, MS, pad([hz(n) for n in ['A2', 'E3', 'A3', 'B3', 'C4', 'E4']], 4.6, attack=2.2, release=1.5), 9.4, 0.5, send_gain=0.4)
put(M, MS, pad([hz(n) for n in ['F2', 'C3', 'F3', 'A3', 'C4', 'E4']], 4.4, attack=1.2, release=1.4), 13.8, 0.55, send_gain=0.4)
for name, dt, g in [('F4', 0.0, 0.35), ('A4', 0.08, 0.33), ('C5', 0.16, 0.35)]:
    put(M, MS, piano(hz(name), 5.0, 0.6), 14.0 + dt, g, pan=rng.uniform(-0.25, 0.25), send_gain=0.5)
put(M, MS, piano(hz('C5'), 4.0, 0.55), 16.0, 0.32, send_gain=0.5)
put(M, MS, piano(hz('A4'), 4.0, 0.55), 17.0, 0.30, send_gain=0.5)
put(S, SS, whoosh(0.8, 400, 3500), 13.8, 0.20, send_gain=0.4)
for i, name in enumerate(['C5', 'D5', 'E5', 'G5', 'A5', 'C6', 'D6', 'E6', 'G6']):
    put(S, SS, blip(hz(name)), 14.35 + i * 0.36, 0.16, pan=-0.8 + 0.2 * i, send_gain=0.5)

# ================================================================ C  18-44s
CHORDS = [
    (18, 22, ['C3', 'G3', 'C4', 'E4', 'G4'], 'C2', ['C4', 'E4', 'G4', 'C5', 'E5']),
    (22, 26, ['B2', 'G3', 'B3', 'D4', 'G4'], 'B1', ['B3', 'D4', 'G4', 'B4', 'D5']),
    (26, 30, ['A2', 'E3', 'A3', 'C4', 'E4'], 'A1', ['A3', 'C4', 'E4', 'A4', 'C5']),
    (30, 34, ['F2', 'C3', 'F3', 'A3', 'C4'], 'F2', ['F3', 'A3', 'C4', 'F4', 'A4']),
    (34, 38, ['E2', 'C3', 'G3', 'C4', 'E4'], 'E2', ['E3', 'G3', 'C4', 'E4', 'G4']),
    (38, 42, ['F2', 'C3', 'F3', 'A3', 'C4'], 'F2', ['F3', 'A3', 'C4', 'F4', 'A4']),
    (42, 44, ['G2', 'D3', 'G3', 'B3', 'D4'], 'G2', ['G3', 'B3', 'D4', 'G4', 'B4']),
]
ARP = [0, 2, 1, 3, 2, 4, 3, 1]

for t0, t1, pad_notes, bass_note, arp_notes in CHORDS:
    length = t1 - t0
    put(M, MS, pad([hz(n) for n in pad_notes], length, attack=1.0, release=1.2, bright=2400), t0, 0.5, send_gain=0.4)
    put(M, MS, bass(hz(bass_note), length - 0.2), t0, 0.30, send_gain=0.05)
    for i in range(int(length / 0.5)):
        t = t0 + i * 0.5
        note = arp_notes[ARP[i % 8]]
        if t < 26:
            level = 0.16
        elif t < 32:
            level = 0.20
        elif t < 38:
            if i % 2 == 1:
                continue
            level = 0.12
        else:
            level = 0.22
        put(M, MS, pluck(hz(note), 1.2), t, level, pan=0.35 * (-1) ** i, send_gain=0.35)
        if t >= 38 and i % 2 == 0:
            put(M, MS, pluck(hz(note) * 2, 1.0), t + 0.25, level * 0.6, pan=-0.35 * (-1) ** i, send_gain=0.4)

for t in range(18, 32):
    put(M, MS, kick(0.8), float(t), 0.28, send_gain=0.05)
for t in range(38, 44):
    put(M, MS, kick(1.0), float(t), 0.34, send_gain=0.05)
for t in np.arange(42.0, 44.0, 0.5):
    put(M, MS, kick(0.7), float(t), 0.22, send_gain=0.05)
for t in list(np.arange(26.25, 32.0, 1.0)) + list(np.arange(38.25, 42.0, 1.0)) + list(np.arange(42.25, 44.0, 0.5)):
    put(S, SS, tick(), float(t), 0.05, pan=0.3, send_gain=0.1)
for t in np.arange(38.0, 44.0, 0.5):
    put(M, MS, bass(hz('F2') if t < 42 else hz('G2'), 0.42), float(t), 0.16, send_gain=0.05)

MELODY = [
    (18, 'E5'), (19, 'G5'), (20, 'C6'), (21, 'G5'), (22, 'D5'), (23, 'G5'), (24, 'B5'), (25, 'G5'),
    (26, 'C5'), (27, 'E5'), (28, 'A5'), (29, 'E5'), (30, 'C5'), (31, 'F5'), (32, 'A5'),
    (34, 'G5'), (35, 'E5'), (36, 'C5'), (37, 'E5'), (38, 'A5'), (39, 'C6'), (40, 'F5'), (41, 'A5'),
    (42, 'G5'), (43, 'B5'), (43.5, 'D6'),
]
for t, name in MELODY:
    put(M, MS, piano(hz(name), 3.5, 0.6), t, 0.30, pan=rng.uniform(-0.15, 0.15), send_gain=0.5)

for t in [17.8, 24.8, 31.8, 37.8]:
    put(S, SS, whoosh(0.8, 350, 4200), t, 0.18, send_gain=0.4)
for t in np.arange(25.2, 31.8, 0.25):
    if rng.uniform() < 0.75:
        put(S, SS, key_click(), float(t) + rng.uniform(-0.02, 0.02), rng.uniform(0.07, 0.12), pan=rng.uniform(-0.6, 0.6), send_gain=0.2)
for t in [19.5, 20.3, 21.1, 21.9]:
    put(S, SS, blip(hz('E6'), 0.3), t, 0.07, pan=rng.uniform(-0.5, 0.5), send_gain=0.4)
for i, name in enumerate(['C5', 'E5', 'G5', 'A5', 'C6']):
    put(S, SS, blip(hz(name)), 25.6 + i * 1.3, 0.10, pan=-0.6 + 0.3 * i, send_gain=0.5)
for t in np.arange(33.0, 37.0, 0.4):
    put(S, SS, tick(), float(t), 0.035, pan=rng.uniform(-0.5, 0.5), send_gain=0.2)
PENTA = ['C6', 'D6', 'E6', 'G6', 'A6', 'C7']
for t in sorted(rng.uniform(38.3, 41.2, 30)):
    put(S, SS, blip(hz(PENTA[int(rng.integers(0, len(PENTA)))]), 0.25), float(t), rng.uniform(0.025, 0.05), pan=rng.uniform(-0.9, 0.9), send_gain=0.6)
put(S, SS, riser(2.0), 42.0, 0.25, send_gain=0.3)
put(S, SS, boom(), 44.0, 0.50, send_gain=0.2)

# ================================================================ D  44-52s
put(M, MS, pad([hz(n) for n in ['A2', 'E3', 'A3', 'C4', 'E4']], 4.0, attack=1.5, release=1.5), 44.3, 0.35, send_gain=0.5)
put(M, MS, pad([hz(n) for n in ['F2', 'C3', 'F3', 'A3', 'C4']], 4.3, attack=1.5, release=1.5), 48.0, 0.38, send_gain=0.5)
for t, name, g in [(45.0, 'A4', 0.40), (46.0, 'C5', 0.38), (47.0, 'E5', 0.40), (48.0, 'A5', 0.45), (49.0, 'A4', 0.38), (50.0, 'C5', 0.38), (51.0, 'F5', 0.40)]:
    put(M, MS, piano(hz(name), 5.0, 0.6), t, g, pan=rng.uniform(-0.2, 0.2), send_gain=0.6)

# ================================================================ E  52-60s
put(S, SS, whoosh(0.9, 300, 5000), 51.8, 0.25, send_gain=0.4)
put(M, MS, pad([hz(n) for n in ['C2', 'G2', 'C3', 'D3', 'E3', 'G3', 'C4']], 6.5, attack=1.8, release=3.0), 52.0, 0.5, send_gain=0.5)
for t, name, g in [(52.5, 'C4', 0.45), (53.0, 'E4', 0.45), (53.5, 'G4', 0.45), (54.5, 'C5', 0.45), (56.0, 'E5', 0.5), (57.0, 'G5', 0.4), (58.0, 'C6', 0.3)]:
    put(M, MS, piano(hz(name), 5.0, 0.65), t, g, pan=rng.uniform(-0.2, 0.2), send_gain=0.6)
put(M, MS, bell(hz('C6'), 4.5), 56.0, 0.22, send_gain=0.9)
put(M, MS, bell(hz('G5'), 3.0), 58.0, 0.12, send_gain=0.9)

IR = make_ir()
music = reverb(M, IR, 1.0)
sfx = reverb(S, IR, 1.0)

# ---------------------------------------------------------------- narration
def trim(x, thr=0.012, pad_s=0.03):
    idx = np.where(np.abs(x) > thr)[0]
    a = max(0, idx[0] - int(pad_s * SR))
    b = min(len(x), idx[-1] + int(0.08 * SR))
    y = x[a:b].copy()
    f = int(0.01 * SR)
    y[:f] *= np.linspace(0, 1, f)
    y[-f:] *= np.linspace(1, 0, f)
    return y


def compress(x, thr_db=-22.0, ratio=3.0):
    env = np.maximum(lp(np.abs(x), 12.0, 1), 1e-6)
    over = np.maximum(0.0, 20 * np.log10(env) - thr_db)
    return x * 10 ** (-over * (1 - 1 / ratio) / 20.0)


def vo_chain(x):
    x = hp(x, 85)
    x = x + 0.2 * bp(x, 2200, 5200)
    x = lp(x, 11500)
    x = compress(x)
    active = x[np.abs(x) > 0.01]
    rms = math.sqrt(float(np.mean(active ** 2))) if len(active) else 1.0
    return x * (0.11 / rms)


report = {'narration': []}
for line in TL['narration']:
    path = os.path.join(OUT, 'vo', line['id'] + '.wav')
    x, sr = sf.read(path)
    if sr != SR:
        raise SystemExit('narration sample rate mismatch: %s' % path)
    if x.ndim > 1:
        x = x.mean(axis=1)
    x = vo_chain(trim(x))
    start = float(line['start'])
    put(V, VS, x, start, 1.0, send_gain=0.06)
    report['narration'].append({'id': line['id'], 'text': line['text'], 'start': round(start, 2), 'end': round(start + len(x) / SR, 2)})
vo = reverb(V, IR, 1.0)

# ---------------------------------------------------------------- ducking
env = lp(np.abs(V).max(axis=1), 5.0, 1)
duck = np.clip(env / (env.max() * 0.35 + 1e-9), 0.0, 1.0)
duck = lp(duck, 4.0, 1)[:, None]
music *= MUSIC_GAIN * (1 - DUCK_DEPTH * duck)
sfx *= SFX_GAIN * (1 - 0.30 * duck)
vo *= VO_GAIN

# ---------------------------------------------------------------- master
tail = int(1.2 * SR)
fade = np.ones(N)
fade[-tail:] = np.linspace(1, 0, tail) ** 1.5
music *= fade[:, None]
sfx *= fade[:, None]
mix = hp(music * 1.0 + sfx * 1.0 + vo * 1.0, 28)
peak = np.abs(mix).max()
mix = np.tanh(mix / peak * 1.15) / math.tanh(1.15) * 0.89

for name, data in [('music', music), ('sfx', sfx), ('vo', vo), ('mix', mix)]:
    sf.write(os.path.join(OUT, name + '.wav'), np.clip(data, -1, 1), SR, subtype='PCM_16')


def db(x):
    return round(20 * math.log10(max(float(x), 1e-9)), 1)


report['levels_dbfs'] = {
    'music_rms': db(np.sqrt(np.mean(music ** 2))),
    'sfx_rms': db(np.sqrt(np.mean(sfx ** 2))),
    'vo_rms': db(np.sqrt(np.mean(vo ** 2))),
    'mix_rms': db(np.sqrt(np.mean(mix ** 2))),
    'mix_peak': db(np.abs(mix).max()),
}
report['mix_rms_per_5s'] = [db(np.sqrt(np.mean(mix[i * 5 * SR:(i + 1) * 5 * SR] ** 2))) for i in range(int(DUR / 5))]
report['music_rms_per_5s'] = [db(np.sqrt(np.mean(music[i * 5 * SR:(i + 1) * 5 * SR] ** 2))) for i in range(int(DUR / 5))]
report['vo_rms_per_5s'] = [db(np.sqrt(np.mean(vo[i * 5 * SR:(i + 1) * 5 * SR] ** 2))) for i in range(int(DUR / 5))]
report['nan'] = bool(np.isnan(mix).any())
with open(os.path.join(OUT, 'report.json'), 'w', encoding='utf-8') as fh:
    json.dump(report, fh, ensure_ascii=False, indent=2)

try:
    import matplotlib
    matplotlib.use('Agg')
    import matplotlib.pyplot as plt

    mono = mix.mean(axis=1)
    fig, axes = plt.subplots(2, 1, figsize=(16, 7), sharex=True)
    axes[0].plot(np.arange(N) / SR, mono, lw=0.3, color='#1b6ca8')
    axes[0].set_ylabel('amplitude')
    f, tt, spec = signal.spectrogram(mono, SR, nperseg=2048, noverlap=1024)
    axes[1].pcolormesh(tt, f[:340], 10 * np.log10(spec[:340] + 1e-12), shading='auto', cmap='magma', vmin=-110, vmax=-40)
    axes[1].set_ylabel('Hz')
    axes[1].set_xlabel('seconds')
    for ax in axes:
        for s in TL['shots']:
            ax.axvline(s['start'], color='white' if ax is axes[1] else '#999999', lw=0.6, ls='--')
    fig.tight_layout()
    fig.savefig(os.path.join(OUT, 'spectrogram.png'), dpi=100)
except Exception as exc:  # plotting is only a sanity aid
    print('spectrogram skipped:', exc)

print(json.dumps(report, ensure_ascii=False, indent=2))
