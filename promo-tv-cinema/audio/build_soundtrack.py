# -*- coding: utf-8 -*-
"""
物理建模电影配乐 + 真实拟音 + 音乐厅混响 + 智能人声闪避 + 广电 -16 LUFS 母带校准
全纯 NumPy/SciPy 算法合成，无需任何版权外部音源。
"""
import json
import math
import subprocess
from pathlib import Path

import imageio_ffmpeg
import numpy as np
from scipy.io import wavfile
from scipy.signal import butter, filtfilt

ROOT = Path(__file__).resolve().parent.parent
TIMELINE_PATH = ROOT / "timeline.json"
BUILD_AUDIO_DIR = ROOT / "build" / "audio"
OUT_ROOT_DIR = ROOT.parent / "宣传片_电视广告大片"
OUT_DELIVERY_DIR = OUT_ROOT_DIR / "阶段1_样片验收"
FFMPEG_EXE = imageio_ffmpeg.get_ffmpeg_exe()

SR = 48000
DURATION = 60.0
N_SAMPLES = int(SR * DURATION)


def midi_to_hz(midi: float) -> float:
    return 440.0 * (2.0 ** ((midi - 69.0) / 12.0))


def add_stereo(buf: np.ndarray, start_s: float, sig_lr: np.ndarray, gain: float = 1.0) -> None:
    i0 = int(round(start_s * SR))
    if i0 >= N_SAMPLES or i0 + sig_lr.shape[0] <= 0:
        return
    src_s = max(0, -i0)
    dst_s = max(0, i0)
    length = min(sig_lr.shape[0] - src_s, N_SAMPLES - dst_s)
    if length > 0:
        buf[dst_s:dst_s + length] += sig_lr[src_s:src_s + length] * gain


def synth_felt_piano_note(midi: float, dur_s: float, velocity: float = 0.75, pan: float = 0.0) -> np.ndarray:
    """物理建模近场毡钢琴：柔和瞬态 + 微失谐泛音 + 温润低通。"""
    n = int(SR * dur_s)
    t = np.arange(n, dtype=np.float64) / SR
    f0 = midi_to_hz(midi)

    # 越低音延音越久，越高音衰减越快
    tau = 2.6 * (0.975 ** max(0.0, midi - 48.0))
    env = (1.0 - np.exp(-t / 0.0045)) * (0.72 * np.exp(-t / tau) + 0.28 * np.exp(-t / (tau * 2.4)))

    # 泛音列（带极轻微琴弦刚度失谐）
    inharm = 0.00018 * ((midi / 60.0) ** 1.5)
    harmonics = [(1, 1.00), (2, 0.42), (3, 0.16), (4, 0.07), (5, 0.025)]
    wave = np.zeros(n, dtype=np.float64)
    for k, amp in harmonics:
        fk = f0 * k * math.sqrt(1.0 + inharm * k * k)
        if fk < 9500.0:
            h_env = np.exp(-t * (0.35 * k))
            wave += amp * h_env * np.sin(2.0 * np.pi * fk * t)

    # 软毡敲击瞬态（极短过滤噪声）
    rng = np.random.default_rng(int(midi * 100 + dur_s * 10))
    hammer = rng.normal(0.0, 1.0, min(n, int(0.028 * SR)))
    b_h, a_h = butter(2, min(1400.0, f0 * 4.5) / (SR * 0.5), btype="low")
    hammer = filtfilt(b_h, a_h, hammer) * np.exp(-np.arange(len(hammer)) / (0.005 * SR))
    wave[:len(hammer)] += 0.11 * velocity * hammer

    wave *= env * velocity * 0.24
    # 柔和尾音淡出防咔哒
    fade = min(n, int(0.04 * SR))
    wave[-fade:] *= np.linspace(1.0, 0.0, fade)

    l_gain = math.cos((pan + 1.0) * math.pi * 0.25)
    r_gain = math.sin((pan + 1.0) * math.pi * 0.25)
    return np.column_stack([wave * l_gain, wave * r_gain])


def synth_lush_strings(chord_midis: list[float], dur_s: float, brightness_hz: float, gain: float) -> np.ndarray:
    """5声部微失谐温暖电影弦乐铺底。"""
    n = int(SR * dur_s)
    t = np.arange(n, dtype=np.float64) / SR
    atk = min(1.3, dur_s * 0.35)
    rel = min(1.6, dur_s * 0.35)
    env = np.ones(n, dtype=np.float64)
    a_n = int(atk * SR)
    r_n = int(rel * SR)
    if a_n > 0:
        env[:a_n] = np.sin(np.linspace(0, np.pi * 0.5, a_n)) ** 2
    if r_n > 0:
        env[-r_n:] = np.cos(np.linspace(0, np.pi * 0.5, r_n)) ** 2

    vib = 0.0022 * np.sin(2.0 * np.pi * 5.1 * t)
    detunes = [-0.006, -0.0025, 0.0, 0.0027, 0.0062]
    pans = [-0.55, -0.25, 0.0, 0.25, 0.55]
    stereo = np.zeros((n, 2), dtype=np.float64)

    for m in chord_midis:
        f0 = midi_to_hz(m)
        for dt, p in zip(detunes, pans):
            phase = np.cumsum(2.0 * np.pi * f0 * (1.0 + dt + vib) / SR)
            # 软锯齿叠加
            sig = (np.sin(phase) + 0.45 * np.sin(2.0 * phase) + 0.22 * np.sin(3.0 * phase)) * 0.55
            lg = math.cos((p + 1.0) * math.pi * 0.25)
            rg = math.sin((p + 1.0) * math.pi * 0.25)
            stereo[:, 0] += sig * lg
            stereo[:, 1] += sig * rg

    b, a = butter(4, min(brightness_hz, 4200.0) / (SR * 0.5), btype="low")
    stereo[:, 0] = filtfilt(b, a, stereo[:, 0])
    stereo[:, 1] = filtfilt(b, a, stereo[:, 1])
    stereo *= env[:, None] * (gain / max(1, len(chord_midis))) * 0.11
    return stereo


def synth_warm_bass(midi: float, dur_s: float, gain: float) -> np.ndarray:
    n = int(SR * dur_s)
    t = np.arange(n, dtype=np.float64) / SR
    f0 = midi_to_hz(midi)
    env = (1.0 - np.exp(-t / 0.08)) * np.exp(-t / (dur_s * 0.9))
    fade = min(n, int(0.08 * SR))
    env[-fade:] *= np.linspace(1.0, 0.0, fade)
    w = (0.78 * np.sin(2.0 * np.pi * f0 * t) + 0.22 * np.sin(2.0 * np.pi * 2.0 * f0 * t)) * env * gain * 0.26
    return np.column_stack([w, w])


def synth_keycap_click(seed: int) -> np.ndarray:
    """清脆克制的机械键盘敲击拟音。"""
    n = int(0.045 * SR)
    t = np.arange(n, dtype=np.float64) / SR
    rng = np.random.default_rng(seed)
    noise = rng.normal(0.0, 1.0, n)
    b, a = butter(2, [900.0 / (SR * 0.5), 4200.0 / (SR * 0.5)], btype="band")
    click = filtfilt(b, a, noise) * np.exp(-t / 0.0065)
    body = np.sin(2.0 * np.pi * (240.0 + (seed % 5) * 18.0) * t) * np.exp(-t / 0.009)
    sig = (click * 0.55 + body * 0.45) * 0.14
    pan = ((seed % 7) - 3) * 0.12
    return np.column_stack([sig * (1.0 - pan), sig * (1.0 + pan)])


def synth_chime_bell(midi: float, dur_s: float) -> np.ndarray:
    """尾声清越电影泛音钟鸣。"""
    n = int(SR * dur_s)
    t = np.arange(n, dtype=np.float64) / SR
    f0 = midi_to_hz(midi)
    ratios = [(1.0, 1.0, 2.2), (2.0, 0.45, 1.6), (3.01, 0.22, 1.1), (4.16, 0.10, 0.7)]
    w = np.zeros(n, dtype=np.float64)
    for r, amp, tau in ratios:
        w += amp * np.sin(2.0 * np.pi * f0 * r * t) * np.exp(-t / tau)
    w *= (1.0 - np.exp(-t / 0.005)) * 0.14
    return np.column_stack([w, w * 0.96])


def apply_hall_reverb(stereo: np.ndarray, wet: float = 0.26) -> np.ndarray:
    """多抽头舒缓音乐厅立体声混响（带高频空气阻尼）。"""
    taps_l = [(int(0.029 * SR), 0.36), (int(0.047 * SR), 0.28), (int(0.079 * SR), 0.22), (int(0.123 * SR), 0.16), (int(0.191 * SR), 0.10)]
    taps_r = [(int(0.031 * SR), 0.36), (int(0.053 * SR), 0.28), (int(0.083 * SR), 0.22), (int(0.131 * SR), 0.16), (int(0.199 * SR), 0.10)]
    rev = np.zeros_like(stereo)
    for d, g in taps_l:
        rev[d:, 0] += stereo[:-d, 0] * g + stereo[:-d, 1] * (g * 0.35)
    for d, g in taps_r:
        rev[d:, 1] += stereo[:-d, 1] * g + stereo[:-d, 0] * (g * 0.35)
    b, a = butter(2, 3200.0 / (SR * 0.5), btype="low")
    rev[:, 0] = filtfilt(b, a, rev[:, 0])
    rev[:, 1] = filtfilt(b, a, rev[:, 1])
    return stereo * (1.0 - wet * 0.35) + rev * wet


def main() -> None:
    voice_path = BUILD_AUDIO_DIR / "voice_60s.wav"
    sr_v, voice_i16 = wavfile.read(str(voice_path))
    assert sr_v == SR
    voice = voice_i16.astype(np.float64) / 32768.0
    if voice.shape[0] < N_SAMPLES:
        voice = np.pad(voice, ((0, N_SAMPLES - voice.shape[0]), (0, 0)))
    else:
        voice = voice[:N_SAMPLES]

    music = np.zeros((N_SAMPLES, 2), dtype=np.float64)
    sfx = np.zeros((N_SAMPLES, 2), dtype=np.float64)

    # 1. 清晨空气感底噪 (0-14s 柔和渐隐)
    rng = np.random.default_rng(42)
    air = rng.normal(0.0, 1.0, int(15 * SR))
    b_air, a_air = butter(2, 420.0 / (SR * 0.5), btype="low")
    air = filtfilt(b_air, a_air, air)
    t_air = np.arange(len(air)) / SR
    air_env = np.sin(np.clip(t_air / 15.0, 0.0, 1.0) * np.pi) * 0.018
    add_stereo(music, 0.0, np.column_stack([air * air_env, air * air_env]))

    # 2. 温暖电影和弦进行（90 BPM -> 每小节 2.667s，共约 22 小节 + 尾音）
    # Cmaj9 -> Am9 -> Fmaj9 -> G6sus4 -> Cmaj9 -> Em7 -> Fmaj9 -> G13 ...
    progression = [
        (0.8,  4.0, [48, 55, 60, 64, 67, 71], 36, 0.45, 780),   # 镜01：纯净开机单音感
        (6.0,  5.8, [45, 52, 60, 64, 67, 71], 33, 0.60, 1050),  # 镜02：大提琴与温暖 Am9
        (12.0, 6.8, [41, 48, 57, 60, 64, 67], 41, 0.72, 1350),  # 镜03：Fmaj9 展开
        (19.0, 7.8, [43, 50, 59, 62, 67, 69], 43, 0.80, 1700),  # 镜04：G6sus4 动能
        (27.0, 7.8, [48, 55, 62, 64, 67, 71], 36, 0.86, 2100),  # 镜05：Cmaj9 明亮科技感
        (35.0, 6.8, [45, 52, 59, 60, 64, 67], 45, 0.78, 1650),  # 镜06：Am9 温情回应
        (42.0, 6.8, [41, 48, 57, 60, 64, 72], 41, 0.94, 2400),  # 镜07：Fmaj7 高潮推升
        (49.0, 5.0, [43, 50, 59, 62, 67, 74], 43, 1.00, 2750),  # 镜08：G13 辉煌星河（54s 骤收）
        (54.2, 5.8, [48, 55, 60, 64, 67, 74], 36, 0.55, 1100),  # 镜09：Cmaj9 温柔落版衰减
    ]

    for start_s, dur_s, notes, bass_m, intensity, bright in progression:
        # 弦乐铺底（镜01后半段才柔柔进入）
        if start_s >= 5.5:
            st = synth_lush_strings(notes[1:], dur_s, bright, intensity)
            add_stereo(music, start_s, st)
        # 深沉根音
        if start_s >= 5.5:
            bs = synth_warm_bass(bass_m, dur_s, intensity * 0.85)
            add_stereo(music, start_s, bs)

        # 质感毡钢琴旋律织体
        if start_s < 5.0:
            # 镜01：两颗极具呼吸感的清澈单音
            add_stereo(music, 1.2, synth_felt_piano_note(72, 3.8, 0.58, -0.15))
            add_stereo(music, 3.6, synth_felt_piano_note(76, 3.4, 0.52, 0.15))
        elif start_s >= 54.0:
            # 镜09：尾声温暖和弦 + 清越钟鸣
            for idx, m in enumerate(notes[1:]):
                add_stereo(music, 54.4 + idx * 0.09, synth_felt_piano_note(m, 5.2, 0.62, (idx - 2) * 0.15))
            add_stereo(sfx, 55.2, synth_chime_bell(84, 4.5), 0.75)
        else:
            step = 0.66 if dur_s > 6.5 else 0.55
            n_notes = int((dur_s - 0.5) / step)
            pattern = [notes[1], notes[3], notes[4], notes[5], notes[4], notes[2], notes[3], notes[5]]
            for i in range(n_notes):
                m = pattern[i % len(pattern)]
                vel = (0.48 + 0.22 * intensity) * (1.0 if i % 4 == 0 else 0.78)
                pan = math.sin(i * 0.7) * 0.28
                add_stereo(music, start_s + 0.15 + i * step, synth_felt_piano_note(m, 2.4, vel, pan))

    # 3. 全片精致拟音卡点
    # 镜03 轻柔翻页气音
    rng_p = np.random.default_rng(303)
    page_n = rng_p.normal(0.0, 1.0, int(0.18 * SR))
    bp, ap = butter(2, [600.0 / (SR * 0.5), 2600.0 / (SR * 0.5)], btype="band")
    page_s = filtfilt(bp, ap, page_n) * np.sin(np.linspace(0, np.pi, len(page_n))) * 0.045
    add_stereo(sfx, 13.2, np.column_stack([page_s, page_s * 0.9]))
    # 镜04 节奏化机械键帽敲击
    for k_i in range(14):
        add_stereo(sfx, 20.4 + k_i * 0.24 + (k_i % 3) * 0.04, synth_keycap_click(100 + k_i), 0.65)
    # 镜05 Python 判题通过微光和弦 (31.3s)
    add_stereo(sfx, 31.3, synth_chime_bell(79, 2.0), 0.44)
    # 镜06 教师采用确认轻盈提示音 (38.8s)
    add_stereo(sfx, 38.8, synth_chime_bell(81, 1.6), 0.36)

    music = apply_hall_reverb(music, wet=0.28)
    bg_mix = music + sfx

    # 4. 智能人声闪避（Sidechain Ducking）
    voice_mono = np.mean(np.abs(voice), axis=1)
    win = int(0.18 * SR)
    kernel = np.ones(win, dtype=np.float64) / win
    env_v = np.convolve(voice_mono, kernel, mode="same")
    # 超过阈值柔和压低至 0.42（约 -7.5 dB）
    duck = np.clip(1.0 - (env_v / 0.045) * 0.58, 0.42, 1.0)
    b_d, a_d = butter(2, 6.0 / (SR * 0.5), btype="low")
    duck = filtfilt(b_d, a_d, duck)
    bg_ducked = bg_mix * duck[:, None]

    final_mix = voice * 1.05 + bg_ducked * 0.92
    peak = np.max(np.abs(final_mix))
    if peak > 0.95:
        final_mix *= 0.92 / peak

    mix_wav = BUILD_AUDIO_DIR / "mix_60s_raw.wav"
    wavfile.write(str(mix_wav), SR, np.clip(final_mix * 32767.0, -32767, 32767).astype(np.int16))

    bg_only = bg_mix.copy()
    bg_peak = np.max(np.abs(bg_only))
    if bg_peak > 0.92:
        bg_only *= 0.90 / bg_peak
    bg_wav = BUILD_AUDIO_DIR / "bg_only_60s_raw.wav"
    wavfile.write(str(bg_wav), SR, np.clip(bg_only * 32767.0, -32767, 32767).astype(np.int16))

    # 5. FFmpeg 广播级 -16 LUFS 母带校准，导出无损母带 WAV + 交付 MP3
    OUT_DELIVERY_DIR.mkdir(parents=True, exist_ok=True)
    OUT_ROOT_DIR.mkdir(parents=True, exist_ok=True)
    master_wav = BUILD_AUDIO_DIR / "mix_60s_master.wav"
    out_mix_mp3 = OUT_DELIVERY_DIR / "试听_60秒旁白与电影配乐混音.mp3"
    out_voice_mp3 = OUT_DELIVERY_DIR / "试听_60秒纯人声旁白_Yunjian.mp3"
    out_bg_mp3 = OUT_ROOT_DIR / "光落之处皆有回响_无旁白纯配乐.mp3"

    subprocess.run(
        [
            FFMPEG_EXE, "-y", "-hide_banner", "-loglevel", "error",
            "-i", str(mix_wav),
            "-af", "loudnorm=I=-16:TP=-1.2:LRA=9",
            "-ar", "48000", "-ac", "2", "-c:a", "pcm_s16le",
            str(master_wav),
        ],
        check=True,
    )
    subprocess.run(
        [
            FFMPEG_EXE, "-y", "-hide_banner", "-loglevel", "error",
            "-i", str(master_wav),
            "-ar", "48000", "-b:a", "320k",
            str(out_mix_mp3),
        ],
        check=True,
    )
    subprocess.run(
        [
            FFMPEG_EXE, "-y", "-hide_banner", "-loglevel", "error",
            "-i", str(bg_wav),
            "-af", "loudnorm=I=-16:TP=-1.2:LRA=9",
            "-ar", "48000", "-b:a", "320k",
            str(out_bg_mp3),
        ],
        check=True,
    )
    subprocess.run(
        [
            FFMPEG_EXE, "-y", "-hide_banner", "-loglevel", "error",
            "-i", str(voice_path),
            "-af", "loudnorm=I=-16:TP=-1.2:LRA=8",
            "-ar", "48000", "-b:a", "320k",
            str(out_voice_mp3),
        ],
        check=True,
    )
    print(f"母带 WAV 完成 -> {master_wav}")
    print(f"无旁白纯配乐完成 -> {out_bg_mp3}")


if __name__ == "__main__":
    main()
