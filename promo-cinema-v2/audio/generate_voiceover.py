# -*- coding: utf-8 -*-
"""
100 秒电影级广播旁白合成（zh-CN-YunjianNeural，语速 -6%、音调 -2Hz）
输出：build/audio/voice_100s.wav，并回写精确起止时间到 timeline.json
"""
import asyncio
import json
import subprocess
from pathlib import Path

import edge_tts
import imageio_ffmpeg
from pydub import AudioSegment
from pydub.silence import detect_nonsilent

ROOT = Path(__file__).resolve().parent.parent
TIMELINE_PATH = ROOT / "timeline.json"
BUILD_AUDIO = ROOT / "build" / "audio"
CLIPS_DIR = BUILD_AUDIO / "clips"
CLIPS_DIR.mkdir(parents=True, exist_ok=True)
FFMPEG_EXE = imageio_ffmpeg.get_ffmpeg_exe()

VOICE = "zh-CN-YunjianNeural"
RATE = "-6%"
PITCH = "-2Hz"
SR = 48000


async def synth(text: str, out_mp3: Path) -> None:
    c = edge_tts.Communicate(text=text, voice=VOICE, rate=RATE, pitch=PITCH)
    await c.save(str(out_mp3))


def clean_wav(mp3: Path, wav: Path) -> float:
    tmp = wav.with_suffix(".tmp.wav")
    af = (
        "highpass=f=80,"
        "equalizer=f=220:t=q:w=1.2:g=1.4,"
        "equalizer=f=3400:t=q:w=1.4:g=2.1,"
        "acompressor=threshold=-18dB:ratio=2.5:attack=15:release=140:makeup=2.4dB,"
        "alimiter=limit=0.89"
    )
    subprocess.run(
        [FFMPEG_EXE, "-y", "-hide_banner", "-loglevel", "error", "-i", str(mp3), "-af", af, "-ar", str(SR), "-ac", "2", "-c:a", "pcm_s16le", str(tmp)],
        check=True,
    )
    seg = AudioSegment.from_wav(str(tmp))
    ranges = detect_nonsilent(seg, min_silence_len=80, silence_thresh=-48)
    if ranges:
        seg = seg[max(0, ranges[0][0] - 35):min(len(seg), ranges[-1][1] + 75)]
    seg = seg.fade_in(18).fade_out(35)
    seg.export(str(wav), format="wav")
    if tmp.exists():
        tmp.unlink()
    return len(seg) / 1000.0


async def main() -> None:
    tl = json.loads(TIMELINE_PATH.read_text(encoding="utf-8"))
    master = AudioSegment.silent(duration=int(tl["duration"] * 1000), frame_rate=SR).set_channels(2)

    for item in tl["narration"]:
        nid = item["id"]
        raw = CLIPS_DIR / f"{nid}.mp3"
        wav = CLIPS_DIR / f"{nid}.wav"
        await synth(item["text"], raw)
        dur = clean_wav(raw, wav)

        s0 = float(item["slotStart"])
        s1 = float(item["slotEnd"])
        if s0 + dur > s1:
            s0 = max(0.2, s1 - dur)
        item["start"] = round(s0, 3)
        item["end"] = round(s0 + dur, 3)

        seg = AudioSegment.from_wav(str(wav))
        master = master.overlay(seg, position=int(s0 * 1000))
        print(f"  [{nid}] {item['start']:6.2f}s -> {item['end']:6.2f}s ({dur:4.2f}s): {item['text']}")

    out_wav = BUILD_AUDIO / "voice_100s.wav"
    master.export(str(out_wav), format="wav")
    TIMELINE_PATH.write_text(json.dumps(tl, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print("Saved:", out_wav)


if __name__ == "__main__":
    asyncio.run(main())
