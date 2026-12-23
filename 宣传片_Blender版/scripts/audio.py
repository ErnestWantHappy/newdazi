"""
《风起时·向海而行》音频制作

- 旁白：edge-tts 合成中文女声（zh-CN-XiaoxiaoNeural），缓速、低音调
- 配乐：numpy 合成钢琴与弦乐铺底，带简单混响，和画面 30 秒对齐
- 音效：海浪环境声（滤波噪声）贯穿全片，镜头切换处加轻微提示音

输出：build/audio/narration.wav、music.wav、sfx.wav，以及合并好的 mix.wav
"""

import asyncio
import hashlib
import json
import os
import subprocess
import sys

import numpy as np


ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BUILD = os.path.join(ROOT, "build")
AUDIO = os.path.join(BUILD, "audio")
ASSETS = os.path.join(ROOT, "assets", "audio")
RATE = 48000
DURATION = 30.0
SIZE = int(RATE * DURATION)
RNG = np.random.default_rng(2026)

VOICE = "zh-CN-XiaoxiaoNeural"

# 旁白：按镜头切分，给每句留出呼吸空间
NARRATION = [
    {"id": "n1", "start": 1.2, "text": "每一次专注，都值得被看见。"},
    {"id": "n2", "start": 6.8, "text": "从一堂课开始，让资源触手可及。"},
    {"id": "n3", "start": 11.2, "text": "多维度测评，教师认真回应。"},
    {"id": "n4", "start": 15.0, "text": "让练习走进真实的任务。"},
    {"id": "n5", "start": 21.0, "text": "让教学更从容，"},
    {"id": "n6", "start": 23.4, "text": "让成长被看见。"},
    # 落版这句留足 3.2 秒，避免被片尾截短
    {"id": "n7", "start": 26.5, "text": "信息科技学业测评平台。"},
]


def ffmpeg_exe():
    try:
        import imageio_ffmpeg
        return imageio_ffmpeg.get_ffmpeg_exe()
    except Exception:
        for candidate in (
            r"D:\programSoftware\Trae CN\resources\app\bin\ffmpeg.exe",
            "ffmpeg",
        ):
            if os.path.exists(candidate) or candidate == "ffmpeg":
                return candidate
    raise RuntimeError("找不到 FFmpeg")


def clock(duration):
    return np.arange(int(round(duration * RATE))) / RATE


def place(bus, sample, start, volume=1.0, pan=0.0):
    """把一段单声道素材叠加到立体声总线，带等功率声像。"""
    offset = int(round(start * RATE))
    count = min(len(sample), SIZE - offset)
    if count <= 0:
        return
    bus[offset:offset + count] += sample[:count, None] * (volume * np.sqrt([1 - pan, 1 + pan]))


def normalize(track, target_db=-18.0):
    rms = np.sqrt(np.mean(track ** 2)) + 1e-9
    return track * (10 ** (target_db / 20) / rms)


def write_wav(path, data):
    import soundfile as sf
    os.makedirs(os.path.dirname(path), exist_ok=True)
    sf.write(path, np.clip(data, -1, 1), RATE, subtype="PCM_16")
    print("写入", path, f"{len(data)/RATE:.2f}s")


# ----------------------------------------------------------------------------
# 旁白
# ----------------------------------------------------------------------------

async def narration():
    import edge_tts
    os.makedirs(ASSETS, exist_ok=True)
    bus = np.zeros((SIZE, 2), np.float32)
    ff = ffmpeg_exe()
    cues = []
    for index, line in enumerate(NARRATION):
        key = hashlib.sha256((VOICE + line["text"] + "-10Hz").encode()).hexdigest()[:10]
        path = os.path.join(ASSETS, f"{line['id']}-{key}.mp3")
        if not os.path.exists(path) or os.path.getsize(path) < 1500:
            for attempt in range(3):
                try:
                    speaker = edge_tts.Communicate(line["text"], VOICE, rate="-18%", pitch="-10Hz")
                    await asyncio.wait_for(speaker.save(path), 25)
                    break
                except Exception as exc:
                    print("重试", line["id"], attempt, exc)
                    if attempt == 2:
                        raise
                    await asyncio.sleep(1.5)
        raw = subprocess.check_output([ff, "-v", "error", "-i", path, "-ar", str(RATE), "-ac", "1", "-f", "f32le", "-"], timeout=20)
        wave = np.frombuffer(raw, "<f4").astype(np.float32)
        voiced = np.flatnonzero(np.abs(wave) > 0.004)
        if len(voiced):
            wave = wave[max(0, voiced[0] - 2400):voiced[-1] + 7000]
        # 轻微高通去低频轰鸣，再做一点柔和饱和
        from scipy import signal
        wave = signal.sosfilt(signal.butter(2, 110, "high", fs=RATE, output="sos"), wave)
        wave = np.tanh(normalize(wave, -18.0) * 1.1)
        dur = len(wave) / RATE
        stop = NARRATION[index + 1]["start"] - 0.3 if index + 1 < len(NARRATION) else DURATION - 0.5
        if line["start"] + dur > stop:
            keep = max(0.3, stop - line["start"])
            wave = wave[:int(keep * RATE)]
            dur = keep
            print("警告：旁白被截短", line["id"], line["text"])
        place(bus, normalize(wave, -19.0), line["start"])
        cues.append({"id": line["id"], "start": line["start"], "end": round(line["start"] + dur, 3), "text": line["text"]})
        print("旁白", line["id"], f"{dur:.2f}s", line["text"])
    write_wav(os.path.join(AUDIO, "narration.wav"), bus)
    with open(os.path.join(AUDIO, "cues.json"), "w", encoding="utf-8") as fh:
        json.dump(cues, fh, ensure_ascii=False, indent=2)
    return bus, cues


# ----------------------------------------------------------------------------
# 配乐：钢琴 + 弦乐铺底
# ----------------------------------------------------------------------------

def piano_tone(freq, duration, velocity=1.0):
    """简易钢琴：基频 + 衰减泛音 + 轻微失谐，带指数衰减包络。"""
    t = clock(duration)
    tone = np.zeros_like(t)
    for partial, amp in ((1, 1.0), (2, 0.45), (3, 0.22), (4, 0.12), (5, 0.06)):
        detune = 1 + RNG.uniform(-0.0008, 0.0008)
        tone += amp * np.sin(2 * np.pi * freq * partial * detune * t)
    env = np.exp(-t * 2.2) * (1 - np.exp(-t * 180))
    attack = np.minimum(1, t * 400)
    return tone * env * attack * velocity


def string_pad(freqs, duration, velocity=0.5):
    """弦乐铺底：多个略微失谐的正弦叠加 + 慢起慢落包络。"""
    t = clock(duration)
    pad = np.zeros_like(t)
    for freq in freqs:
        for detune in (-0.004, 0.0, 0.004):
            pad += np.sin(2 * np.pi * freq * (1 + detune) * t + RNG.uniform(0, 6.28))
    pad /= (len(freqs) * 3)
    env = np.minimum(1, t / 1.2) * np.minimum(1, (duration - t) / 1.5)
    env = np.clip(env, 0, 1)
    return pad * env * velocity


def midi(note):
    return 440.0 * 2 ** ((note - 69) / 12)


def reverb(track, amount=0.25, decay=0.35):
    """简单 Schroeder 混响：几条不同延迟的梳状滤波并联。"""
    out = track.copy()
    for delay_ms, gain in ((37, 0.6), (53, 0.5), (71, 0.42), (89, 0.36)):
        d = int(RATE * delay_ms / 1000)
        echo = np.zeros_like(track)
        echo[d:] = track[:-d] * gain
        # 二次回声
        echo[d * 2:] += track[:-d * 2] * gain * decay
        out += echo * amount
    return out


def music():
    """30 秒配乐：C 大调钢琴主题，中段加入弦乐，结尾收束。"""
    bus = np.zeros((SIZE, 2), np.float32)

    # 和弦进行（C - G/B - Am - F），每 4 秒一换
    chords = [
        (60, [60, 64, 67]),          # C
        (59, [59, 62, 67]),          # G/B
        (57, [57, 60, 64]),          # Am
        (53, [53, 57, 60]),          # F
        (60, [60, 64, 67]),          # C
        (55, [55, 59, 62]),          # G
        (57, [57, 60, 64]),          # Am
        (53, [53, 57, 60]),          # F
    ]
    for i, (bass, chord) in enumerate(chords):
        start = i * 4.0
        if start >= DURATION:
            break
        seg_end = min(DURATION, start + 4.0)
        # 低音
        place(bus, piano_tone(midi(bass - 12), 3.8, 0.55), start, 0.9, -0.15)
        # 分解和弦
        for j, note in enumerate(chord):
            t_off = start + 0.5 + j * 0.45
            if t_off < seg_end - 0.2:
                place(bus, piano_tone(midi(note), 3.0, 0.32), t_off, 0.8, 0.25 - j * 0.2)
        # 高音点缀
        if i % 2 == 1:
            place(bus, piano_tone(midi(chord[-1] + 12), 2.5, 0.22), start + 2.0, 0.7, 0.35)

    # 弦乐铺底：12 秒进入，26 秒开始收
    for i, (bass, chord) in enumerate(chords):
        start = i * 4.0
        if start < 12.0 or start >= 28.0:
            continue
        freqs = [midi(n) for n in chord]
        vel = 0.28 if start < 20 else 0.36
        place(bus, string_pad(freqs, min(4.2, DURATION - start), vel), start, 0.85)

    # 开场：单独一个钢琴音，配画面第一帧
    place(bus, piano_tone(midi(72), 4.0, 0.5), 0.3, 0.9, 0.1)

    bus = reverb(bus, amount=0.3)
    # 整体淡入淡出
    fade_in = int(1.0 * RATE)
    fade_out = int(2.5 * RATE)
    bus[:fade_in] *= np.linspace(0, 1, fade_in)[:, None]
    bus[-fade_out:] *= np.linspace(1, 0, fade_out)[:, None]
    bus = normalize(bus, -21.0)
    write_wav(os.path.join(AUDIO, "music.wav"), bus)
    return bus


# ----------------------------------------------------------------------------
# 音效：海浪环境声 + 镜头切换提示音
# ----------------------------------------------------------------------------

def sfx():
    from scipy import signal
    bus = np.zeros((SIZE, 2), np.float32)
    # 海浪：粉红噪声 + 缓慢幅度起伏，左右声道稍微错开营造宽度
    t = clock(DURATION)
    white = RNG.normal(0, 1, SIZE)
    # 用一阶低通 + 一阶高通做出"海浪"般的带限噪声
    sos_lp = signal.butter(2, 900, "low", fs=RATE, output="sos")
    sos_hp = signal.butter(2, 90, "high", fs=RATE, output="sos")
    wave = signal.sosfilt(sos_hp, signal.sosfilt(sos_lp, white)).astype(np.float32)
    # 缓慢起伏：两个不同频率的正弦包络
    env = 0.55 + 0.3 * np.sin(2 * np.pi * 0.12 * t) + 0.15 * np.sin(2 * np.pi * 0.07 * t + 1.7)
    env = np.clip(env, 0.1, 1.0)
    left = wave * env
    right = np.roll(wave, 937) * np.roll(env, 211)
    stereo = np.stack([left, right], axis=1)
    bus += normalize(stereo, -26.0) * 0.9

    # 镜头切换提示音：柔和的铃音，落在每次切换后 0.15 秒
    for cut in (6.0, 14.0, 20.0, 26.0):
        tone = piano_tone(midi(84), 1.8, 0.18)
        place(bus, tone, cut + 0.15, 0.55, 0.3)
    # 落版：低频柔和冲击
    boom_t = clock(2.0)
    boom = np.sin(2 * np.pi * 55 * boom_t) * np.exp(-boom_t * 2.5)
    place(bus, boom.astype(np.float32), 26.0, 0.5)
    bus = normalize(bus, -24.0)
    write_wav(os.path.join(AUDIO, "sfx.wav"), bus)
    return bus


def mix(narr, mus, effects):
    # 旁白优先，音乐在旁白期间自动压低（简易侧链）
    env = np.abs(narr).mean(axis=1)
    kernel = np.ones(int(0.4 * RATE)) / int(0.4 * RATE)
    env = np.convolve(env, kernel, mode="same")
    duck = 1.0 - 0.55 * np.clip(env / (env.max() + 1e-9) * 3, 0, 1)
    final = narr * 1.0 + mus * duck[:, None] * 0.9 + effects * 0.8
    # 软限幅，防止削波
    final = np.tanh(final * 1.05) * 0.92
    final = normalize(final, -16.0)
    write_wav(os.path.join(AUDIO, "mix.wav"), final)
    return final


def write_srt(cues):
    def stamp(sec):
        ms = int(round(sec * 1000))
        m, ms = divmod(ms, 60000)
        s, ms = divmod(ms, 1000)
        return f"00:{m:02d}:{s:02d},{ms:03d}"

    lines = []
    # 落版那句画面里已经有产品名，字幕不再重复显示（旁白照常保留）
    visible = [c for c in cues if c["id"] != "n7"]
    for i, cue in enumerate(visible, 1):
        lines.append(f"{i}\n{stamp(cue['start'])} --> {stamp(cue['end'])}\n{cue['text']}\n")
    path = os.path.join(BUILD, "subtitles.srt")
    with open(path, "w", encoding="utf-8-sig") as fh:
        fh.write("\n".join(lines))
    print("字幕", path)


def main():
    os.makedirs(AUDIO, exist_ok=True)
    narr, cues = asyncio.run(narration())
    mus = music()
    effects = sfx()
    mix(narr, mus, effects)
    write_srt(cues)
    print("音频完成")


if __name__ == "__main__":
    main()
