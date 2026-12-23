# -*- coding: utf-8 -*-
"""
100 秒史诗级电影配乐 + 精准拟音 + 音乐厅混响 + 智能人声闪避 + -16 LUFS 母带
"""
import math
import subprocess
from pathlib import Path

import imageio_ffmpeg
import numpy as np
from scipy.io import wavfile
from scipy.signal import butter, filtfilt

ROOT = Path(__file__).resolve().parent.parent
BUILD_AUDIO = ROOT / "build" / "audio"
OUT_DIR = ROOT.parent / "宣传片_电视广告大片_v2"
OUT_DIR.mkdir(parents=True, exist_ok=True)
FFMPEG_EXE = imageio_ffmpeg.get_ffmpeg_exe()

SR = 48000
DUR = 100.0
N = int(SR * DUR)


def m2hz(m: float) -> float:
    return 440.0 * (2.0 ** ((m - 69.0) / 12.0))


def add_stereo(buf: np.ndarray, t_s: float, sig: np.ndarray, gain: float = 1.0) -> None:
    i0 = int(round(t_s * SR))
    if i0 >= N or i0 + sig.shape[0] <= 0:
        return
    ss = max(0, -i0)
    ds = max(0, i0)
    ln = min(sig.shape[0] - ss, N - ds)
    if ln > 0:
        buf[ds:ds + ln] += sig[ss:ss + ln] * gain


def felt_piano(midi: float, dur_s: float, vel: float = 0.72, pan: float = 0.0) -> np.ndarray:
    n = int(SR * dur_s)
    t = np.arange(n, dtype=np.float64) / SR
    f0 = m2hz(midi)
    tau = 2.8 * (0.975 ** max(0.0, midi - 48.0))
    env = (1.0 - np.exp(-t / 0.0045)) * (0.72 * np.exp(-t / tau) + 0.28 * np.exp(-t / (tau * 2.5)))
    inh = 0.00018 * ((midi / 60.0) ** 1.5)
    w = np.zeros(n, dtype=np.float64)
    for k, a in [(1, 1.0), (2, 0.42), (3, 0.16), (4, 0.065), (5, 0.02)]:
        fk = f0 * k * math.sqrt(1.0 + inh * k * k)
        if fk < 9500.0:
            w += a * np.exp(-t * 0.34 * k) * np.sin(2.0 * np.pi * fk * t)
    rng = np.random.default_rng(int(midi * 100 + dur_s * 17))
    hm = rng.normal(0.0, 1.0, min(n, int(0.025 * SR)))
    b, a = butter(2, min(1400.0, f0 * 4.5) / (SR * 0.5), btype="low")
    hm = filtfilt(b, a, hm) * np.exp(-np.arange(len(hm)) / (0.005 * SR))
    w[:len(hm)] += 0.10 * vel * hm
    w *= env * vel * 0.22
    fade = min(n, int(0.04 * SR))
    w[-fade:] *= np.linspace(1.0, 0.0, fade)
    lg, rg = math.cos((pan + 1.0) * math.pi * 0.25), math.sin((pan + 1.0) * math.pi * 0.25)
    return np.column_stack([w * lg, w * rg])


def lush_strings(midis: list[float], dur_s: float, bright_hz: float, gain: float) -> np.ndarray:
    n = int(SR * dur_s)
    t = np.arange(n, dtype=np.float64) / SR
    atk = min(1.5, dur_s * 0.32)
    rel = min(1.8, dur_s * 0.32)
    env = np.ones(n, dtype=np.float64)
    an, rn = int(atk * SR), int(rel * SR)
    if an > 0:
        env[:an] = np.sin(np.linspace(0, np.pi * 0.5, an)) ** 2
    if rn > 0:
        env[-rn:] = np.cos(np.linspace(0, np.pi * 0.5, rn)) ** 2

    vib = 0.0022 * np.sin(2.0 * np.pi * 5.0 * t)
    det = [-0.0065, -0.0026, 0.0, 0.0028, 0.0064]
    pans = [-0.6, -0.25, 0.0, 0.25, 0.6]
    st = np.zeros((n, 2), dtype=np.float64)
    for m in midis:
        f0 = m2hz(m)
        for d, p in zip(det, pans):
            ph = np.cumsum(2.0 * np.pi * f0 * (1.0 + d + vib) / SR)
            s = (np.sin(ph) + 0.48 * np.sin(2.0 * ph) + 0.24 * np.sin(3.0 * ph)) * 0.52
            st[:, 0] += s * math.cos((p + 1.0) * math.pi * 0.25)
            st[:, 1] += s * math.sin((p + 1.0) * math.pi * 0.25)
    b, a = butter(4, min(bright_hz, 4600.0) / (SR * 0.5), btype="low")
    st[:, 0] = filtfilt(b, a, st[:, 0])
    st[:, 1] = filtfilt(b, a, st[:, 1])
    st *= env[:, None] * (gain / max(1, len(midis))) * 0.12
    return st


def warm_bass(midi: float, dur_s: float, gain: float) -> np.ndarray:
    n = int(SR * dur_s)
    t = np.arange(n, dtype=np.float64) / SR
    f0 = m2hz(midi)
    env = (1.0 - np.exp(-t / 0.09)) * np.exp(-t / (dur_s * 0.92))
    fade = min(n, int(0.08 * SR))
    env[-fade:] *= np.linspace(1.0, 0.0, fade)
    w = (0.76 * np.sin(2.0 * np.pi * f0 * t) + 0.24 * np.sin(2.0 * np.pi * 2.0 * f0 * t)) * env * gain * 0.26
    return np.column_stack([w, w])


def taiko_boom(gain: float = 0.35) -> np.ndarray:
    """电影史诗级深沉低音鼓冲击。"""
    n = int(1.6 * SR)
    t = np.arange(n, dtype=np.float64) / SR
    freq = 44.0 + 68.0 * np.exp(-t / 0.045)
    ph = np.cumsum(2.0 * np.pi * freq / SR)
    sub = np.sin(ph) * np.exp(-t / 0.48)
    rng = np.random.default_rng(777)
    thump = rng.normal(0.0, 1.0, n)
    b, a = butter(2, 240.0 / (SR * 0.5), btype="low")
    thump = filtfilt(b, a, thump) * np.exp(-t / 0.07)
    w = (sub * 0.8 + thump * 0.35) * (1.0 - np.exp(-t / 0.004)) * gain
    return np.column_stack([w, w * 0.98])


def whoosh(dur_s: float = 0.85, gain: float = 0.08) -> np.ndarray:
    n = int(dur_s * SR)
    t = np.arange(n, dtype=np.float64) / SR
    rng = np.random.default_rng(int(dur_s * 1000))
    noise = rng.normal(0.0, 1.0, n)
    b, a = butter(2, [220.0 / (SR * 0.5), 1800.0 / (SR * 0.5)], btype="band")
    w = filtfilt(b, a, noise) * np.sin(np.pi * t / dur_s) ** 1.6 * gain
    return np.column_stack([w, w * 0.95])


def chime(midi: float, dur_s: float, gain: float = 0.14) -> np.ndarray:
    n = int(SR * dur_s)
    t = np.arange(n, dtype=np.float64) / SR
    f0 = m2hz(midi)
    w = np.zeros(n, dtype=np.float64)
    for r, amp, tau in [(1.0, 1.0, 2.4), (2.0, 0.45, 1.7), (3.01, 0.22, 1.1)]:
        w += amp * np.sin(2.0 * np.pi * f0 * r * t) * np.exp(-t / tau)
    w *= (1.0 - np.exp(-t / 0.005)) * gain
    return np.column_stack([w, w * 0.96])


def hall_reverb(st: np.ndarray, wet: float = 0.30) -> np.ndarray:
    taps_l = [(int(0.031 * SR), 0.35), (int(0.053 * SR), 0.27), (int(0.089 * SR), 0.21), (int(0.141 * SR), 0.15), (int(0.211 * SR), 0.09)]
    taps_r = [(int(0.037 * SR), 0.35), (int(0.059 * SR), 0.27), (int(0.097 * SR), 0.21), (int(0.149 * SR), 0.15), (int(0.223 * SR), 0.09)]
    rev = np.zeros_like(st)
    for d, g in taps_l:
        rev[d:, 0] += st[:-d, 0] * g + st[:-d, 1] * (g * 0.35)
    for d, g in taps_r:
        rev[d:, 1] += st[:-d, 1] * g + st[:-d, 0] * (g * 0.35)
    b, a = butter(2, 3000.0 / (SR * 0.5), btype="low")
    rev[:, 0] = filtfilt(b, a, rev[:, 0])
    rev[:, 1] = filtfilt(b, a, rev[:, 1])
    return st * (1.0 - wet * 0.35) + rev * wet


def main() -> None:
    sr_v, v_i16 = wavfile.read(str(BUILD_AUDIO / "voice_100s.wav"))
    assert sr_v == SR
    voice = v_i16.astype(np.float64) / 32768.0
    voice = voice[:N] if voice.shape[0] >= N else np.pad(voice, ((0, N - voice.shape[0]), (0, 0)))

    music = np.zeros((N, 2), dtype=np.float64)
    sfx = np.zeros((N, 2), dtype=np.float64)

    # 1. 开场海风微晨空气声 (0-13s)
    rng = np.random.default_rng(100)
    air = rng.normal(0.0, 1.0, int(14 * SR))
    ba, aa = butter(2, 380.0 / (SR * 0.5), btype="low")
    air = filtfilt(ba, aa, air) * np.sin(np.linspace(0, np.pi, len(air))) * 0.018
    add_stereo(music, 0.0, np.column_stack([air, air]))

    # 2. 100 秒六幕交响感现代电影和声行进
    prog = [
        # Act 1 (0-12s): 极简清澈毡钢琴呼唤
        (0.8,  5.2, [48, 55, 60, 64, 67, 71], 36, 0.35, 720,  0),
        (6.2,  5.6, [45, 52, 60, 64, 67, 71], 33, 0.50, 960,  1),
        # Act 2 (12-34s): 作品长廊流动织体 + 代码脉冲
        (12.0, 5.4, [41, 48, 57, 60, 64, 67], 41, 0.72, 1450, 2),
        (17.5, 5.4, [43, 50, 59, 62, 67, 71], 43, 0.80, 1750, 2),
        (23.0, 5.4, [48, 55, 62, 64, 67, 72], 36, 0.85, 2000, 2),
        (28.5, 5.4, [45, 52, 59, 60, 64, 69], 45, 0.82, 1850, 2),
        # Act 3 (34-54s): 数据三维生长（开阔上扬）
        (34.0, 6.5, [41, 48, 57, 60, 64, 72], 41, 0.88, 2200, 2),
        (40.6, 6.5, [43, 50, 59, 62, 67, 74], 43, 0.92, 2450, 2),
        (47.2, 6.6, [48, 55, 64, 67, 71, 76], 36, 0.95, 2700, 2),
        # Act 4 (54-78s): 百图齐飞 -> 180度弧墙巅峰
        (54.0, 6.5, [45, 52, 60, 64, 67, 74], 33, 0.98, 2900, 3),
        (60.6, 7.2, [41, 48, 57, 60, 64, 72], 41, 1.05, 3200, 3),
        (68.0, 9.8, [43, 50, 59, 62, 67, 74], 43, 1.18, 3600, 4),
        # Act 5 (78-90s): 生态星河宏大推升至 88.8s 戏剧性骤收
        (78.0, 10.8, [48, 55, 60, 64, 67, 76], 36, 1.15, 3800, 4),
        # Act 6 (90-100s): 回归纯净品牌落版
        (90.4, 9.4, [48, 55, 60, 64, 67, 72], 36, 0.55, 1100, 5),
    ]

    for st_s, dur_s, notes, bass_m, inten, bright, mode in prog:
        if mode >= 1:
            add_stereo(music, st_s, lush_strings(notes[1:], dur_s, bright, inten))
            add_stereo(music, st_s, warm_bass(bass_m, dur_s, inten * 0.85))
        if mode == 0:
            add_stereo(music, 1.1, felt_piano(72, 4.0, 0.56, -0.15))
            add_stereo(music, 3.6, felt_piano(76, 3.8, 0.52, 0.15))
        elif mode == 5:
            for idx, m in enumerate(notes[1:]):
                add_stereo(music, 90.6 + idx * 0.11, felt_piano(m, 6.5, 0.62, (idx - 2) * 0.15))
            add_stereo(sfx, 91.2, chime(84, 5.0, 0.14), 0.8)
        else:
            step = 0.50 if mode >= 3 else 0.60
            cnt = int((dur_s - 0.4) / step)
            pat = [notes[1], notes[3], notes[4], notes[5], notes[4], notes[2], notes[3], notes[5]]
            for i in range(cnt):
                m = pat[i % len(pat)]
                vel = (0.48 + 0.24 * min(1.0, inten)) * (1.0 if i % 4 == 0 else 0.78)
                pan = math.sin(i * 0.7) * 0.30
                add_stereo(music, st_s + 0.12 + i * step, felt_piano(m, 2.2, vel, pan))

        # Act 4/5 史诗低音鼓脉冲
        if mode == 4:
            for b_t in np.arange(st_s, st_s + dur_s - 1.0, 2.0):
                add_stereo(music, float(b_t), taiko_boom(0.28 * min(1.1, inten)))

    # 3. 精准电影转场与高潮拟音卡点
    add_stereo(sfx, 11.7, whoosh(0.9, 0.07))   # 进入作品长廊
    add_stereo(sfx, 25.0, chime(79, 1.8, 0.10))   # Python 实跑通过微光
    add_stereo(sfx, 33.7, whoosh(0.9, 0.08))   # 进入数据生长
    add_stereo(sfx, 53.7, whoosh(1.0, 0.10))   # 百图齐飞
    add_stereo(sfx, 68.0, taiko_boom(0.36))     # 180°巨墙拉开震撼低音
    add_stereo(sfx, 89.8, whoosh(1.1, 0.09))   # 粒子归位品牌落版

    music = hall_reverb(music, wet=0.30)
    bg_mix = music + sfx

    # 4. 智能人声闪避
    vm = np.mean(np.abs(voice), axis=1)
    win = int(0.18 * SR)
    env_v = np.convolve(vm, np.ones(win) / win, mode="same")
    duck = np.clip(1.0 - (env_v / 0.045) * 0.56, 0.44, 1.0)
    bd, ad = butter(2, 6.0 / (SR * 0.5), btype="low")
    duck = filtfilt(bd, ad, duck)

    final_mix = voice * 1.05 + bg_mix * duck[:, None] * 0.92
    pk = np.max(np.abs(final_mix))
    if pk > 0.94:
        final_mix *= 0.92 / pk

    raw_mix = BUILD_AUDIO / "mix_100s_raw.wav"
    wavfile.write(str(raw_mix), SR, np.clip(final_mix * 32767.0, -32767, 32767).astype(np.int16))

    bg_only = bg_mix.copy()
    pk_bg = np.max(np.abs(bg_only))
    if pk_bg > 0.92:
        bg_only *= 0.90 / pk_bg
    raw_bg = BUILD_AUDIO / "bg_100s_raw.wav"
    wavfile.write(str(raw_bg), SR, np.clip(bg_only * 32767.0, -32767, 32767).astype(np.int16))

    master_wav = BUILD_AUDIO / "mix_100s_master.wav"
    out_bg_mp3 = OUT_DIR / "光落之处皆有回响_v2_无旁白纯配乐.mp3"

    subprocess.run(
        [FFMPEG_EXE, "-y", "-hide_banner", "-loglevel", "error", "-i", str(raw_mix), "-af", "loudnorm=I=-16:TP=-1.2:LRA=9", "-ar", "48000", "-ac", "2", "-c:a", "pcm_s16le", str(master_wav)],
        check=True,
    )
    subprocess.run(
        [FFMPEG_EXE, "-y", "-hide_banner", "-loglevel", "error", "-i", str(raw_bg), "-af", "loudnorm=I=-16:TP=-1.2:LRA=9", "-ar", "48000", "-b:a", "320k", str(out_bg_mp3)],
        check=True,
    )
    print("Master audio ready:", master_wav, "| Music-only:", out_bg_mp3)


if __name__ == "__main__":
    main()
