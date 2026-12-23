# -*- coding: utf-8 -*-
"""
广播级中文电影旁白生成脚本
- 使用 edge_tts zh-CN-YunjianNeural（磁性深情男声）
- 按 9 个镜头分别生成 -> 去头尾静音 -> 广播级 EQ/轻压缩 -> 精确对齐 60 秒时间轴
- 将实际旁白起止时间回写 timeline.json，供后续声画严格卡点使用
"""
import asyncio
import json
import os
import subprocess
from pathlib import Path

import edge_tts
import imageio_ffmpeg
from pydub import AudioSegment
from pydub.silence import detect_nonsilent

ROOT = Path(__file__).resolve().parent.parent
TIMELINE_PATH = ROOT / "timeline.json"
BUILD_AUDIO_DIR = ROOT / "build" / "audio"
CLIPS_DIR = BUILD_AUDIO_DIR / "clips"
CLIPS_DIR.mkdir(parents=True, exist_ok=True)

FFMPEG_EXE = imageio_ffmpeg.get_ffmpeg_exe()
VOICE = "zh-CN-YunjianNeural"
RATE = "-5%"
PITCH = "-2Hz"
SAMPLE_RATE = 48000


async def synth_one(text: str, out_mp3: Path) -> None:
    communicate = edge_tts.Communicate(text=text, voice=VOICE, rate=RATE, pitch=PITCH)
    await communicate.save(str(out_mp3))


def process_clip(raw_mp3: Path, clean_wav: Path) -> float:
    """转 48kHz 立体声 WAV，做广播级高通+人声空气感微提+轻压缩，并裁剪首尾多余空白。"""
    tmp_wav = clean_wav.with_suffix(".tmp.wav")
    af = (
        "highpass=f=80,"
        "equalizer=f=240:t=q:w=1.2:g=1.2,"
        "equalizer=f=3400:t=q:w=1.4:g=2.0,"
        "acompressor=threshold=-18dB:ratio=2.6:attack=15:release=140:makeup=2.5dB,"
        "alimiter=limit=0.89"
    )
    subprocess.run(
        [
            FFMPEG_EXE, "-y", "-hide_banner", "-loglevel", "error",
            "-i", str(raw_mp3),
            "-af", af,
            "-ar", str(SAMPLE_RATE), "-ac", "2", "-c:a", "pcm_s16le",
            str(tmp_wav),
        ],
        check=True,
    )
    seg = AudioSegment.from_wav(str(tmp_wav))
    ranges = detect_nonsilent(seg, min_silence_len=80, silence_thresh=-48)
    if ranges:
        start_ms = max(0, ranges[0][0] - 40)
        end_ms = min(len(seg), ranges[-1][1] + 80)
        seg = seg[start_ms:end_ms]
    seg = seg.fade_in(18).fade_out(35)
    seg.export(str(clean_wav), format="wav")
    if tmp_wav.exists():
        tmp_wav.unlink()
    return len(seg) / 1000.0


async def main() -> None:
    timeline = json.loads(TIMELINE_PATH.read_text(encoding="utf-8"))
    shots = timeline["shots"]
    total_ms = int(timeline["duration"] * 1000)
    master_voice = AudioSegment.silent(duration=total_ms, frame_rate=SAMPLE_RATE).set_channels(2)

    print(f"使用音色: {VOICE} (rate={RATE}, pitch={PITCH})")
    for shot in shots:
        sid = shot["id"]
        text = shot["narration"].strip()
        raw_mp3 = CLIPS_DIR / f"{sid}_raw.mp3"
        clean_wav = CLIPS_DIR / f"{sid}_clean.wav"
        await synth_one(text, raw_mp3)
        dur_s = process_clip(raw_mp3, clean_wav)

        slot_start = float(shot["start"])
        slot_end = float(shot["end"])
        slot_dur = slot_end - slot_start

        # 默认在镜头开始后 0.45s 起声，留出画面呼吸空间；若台词较长则居中/微提前但不越界
        lead = 0.45 if sid != "shot01" else 0.65
        if lead + dur_s > slot_dur - 0.25:
            lead = max(0.15, (slot_dur - dur_s) * 0.5)

        actual_start = round(slot_start + lead, 3)
        actual_end = round(actual_start + dur_s, 3)
        shot["narrationStart"] = actual_start
        shot["narrationEnd"] = actual_end

        clip_seg = AudioSegment.from_wav(str(clean_wav))
        master_voice = master_voice.overlay(clip_seg, position=int(actual_start * 1000))
        print(f"  [{sid}] {actual_start:5.2f}s -> {actual_end:5.2f}s ({dur_s:4.2f}s / 槽位 {slot_dur:4.2f}s): {text}")

    out_wav = BUILD_AUDIO_DIR / "voice_60s.wav"
    master_voice.export(str(out_wav), format="wav")
    TIMELINE_PATH.write_text(json.dumps(timeline, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"旁白合成完成 -> {out_wav}")


if __name__ == "__main__":
    asyncio.run(main())
