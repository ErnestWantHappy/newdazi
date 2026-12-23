# -*- coding: utf-8 -*-
"""
v2 全片合成脚本：
- 支持 Round-1 快速审查版 (--mode round1)
- 支持最终全套交付 (--mode final)，含 1080p 主片、宽银幕电影版、轻量分享版、可选原生 4K 母版、SRT 字幕与封面
"""
import argparse
import json
import subprocess
from pathlib import Path

import imageio_ffmpeg

ROOT = Path(__file__).resolve().parent.parent
TL = json.loads((ROOT / "timeline.json").read_text(encoding="utf-8"))
AUDIO_MASTER = ROOT / "build" / "audio" / "mix_100s_master.wav"
OUT_DIR = ROOT.parent / "宣传片_电视广告大片_v2"
OUT_DIR.mkdir(parents=True, exist_ok=True)
FFMPEG_EXE = imageio_ffmpeg.get_ffmpeg_exe()


def fmt_srt(sec: float) -> str:
    ms = int(round(sec * 1000))
    h, r = divmod(ms, 3600000)
    m, r = divmod(r, 60000)
    s, ms = divmod(r, 1000)
    return f"{h:02d}:{m:02d}:{s:02d},{ms:03d}"


def build_srt():
    lines = []
    for idx, item in enumerate(TL["narration"], start=1):
        lines.append(str(idx))
        lines.append(f"{fmt_srt(item['start'])} --> {fmt_srt(item['end'])}")
        lines.append(item["text"].strip())
        lines.append("")
    p = OUT_DIR / "光落之处皆有回响_v2_字幕.srt"
    p.write_text("\n".join(lines), encoding="utf-8")
    print("SRT:", p)


def build_filter_complex(include_scope: bool = False):
    transitions = [
        ("0", "1", "fade",      12.0, "v01"),
        ("v01", "2", "fade",     34.0, "v02"),
        ("v02", "3", "fade",     54.0, "v03"),
        ("v03", "4", "fade",     78.0, "v04"),
        ("v04", "5", "fadewhite", 90.0, "v05"),
    ]
    parts = []
    for a, b, tr, off, out_lbl in transitions:
        in_a = f"[{a}:v]" if a.isdigit() else f"[{a}]"
        parts.append(f"{in_a}[{b}:v]xfade=transition={tr}:duration=0.6:offset={off:.3f}[{out_lbl}]")
    parts.append("[v05]fade=t=in:st=0:d=0.60[vfull]")
    if include_scope:
        parts.append("[vfull]split=2[vscreen][vscope_in]")
        parts.append("[vscope_in]drawbox=x=0:y=0:w=iw:h=138:color=black@1:t=fill,drawbox=x=0:y=ih-138:w=iw:h=138:color=black@1:t=fill[vscope]")
    return ";".join(parts)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--mode", choices=["round1", "final", "4k"], default="round1")
    args = ap.parse_args()

    acts_dir = ROOT / "build" / ("acts_4k" if args.mode == "4k" else "acts_1080")
    inputs = []
    for i in range(1, 7):
        p = acts_dir / f"act0{i}.mp4"
        assert p.exists(), f"Missing {p}"
        inputs.extend(["-i", str(p)])
    inputs.extend(["-i", str(AUDIO_MASTER)])

    if args.mode == "round1":
        fc = build_filter_complex(include_scope=False)
        out_r1 = ROOT / "build" / "round1_1080p.mp4"
        cmd = [
            FFMPEG_EXE, "-y", "-hide_banner", "-loglevel", "warning",
            *inputs, "-filter_complex", fc,
            "-map", "[vfull]", "-map", "6:a",
            "-c:v", "libx264", "-preset", "fast", "-crf", "17", "-pix_fmt", "yuv420p",
            "-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709",
            "-c:a", "aac", "-b:a", "320k", "-ar", "48000", "-t", "100.0",
            str(out_r1),
        ]
        subprocess.run(cmd, check=True)
        print("ROUND1_DONE:", out_r1)
        return

    if args.mode == "4k":
        fc = build_filter_complex(include_scope=False)
        out_4k = OUT_DIR / "光落之处皆有回响_v2_100s_4K_原生母版.mp4"
        cmd = [
            FFMPEG_EXE, "-y", "-hide_banner", "-loglevel", "warning",
            *inputs, "-filter_complex", fc,
            "-map", "[vfull]", "-map", "6:a",
            "-c:v", "libx264", "-preset", "medium", "-crf", "16", "-pix_fmt", "yuv420p",
            "-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709",
            "-c:a", "aac", "-b:a", "320k", "-ar", "48000", "-t", "100.0", "-movflags", "+faststart",
            str(out_4k),
        ]
        subprocess.run(cmd, check=True)
        print("4K_MASTER_DONE:", out_4k)
        return

    # final 1080p suite
    build_srt()
    fc = build_filter_complex(include_scope=True)
    out_main = OUT_DIR / "光落之处皆有回响_v2_100s_1080p_主片.mp4"
    out_scope = OUT_DIR / "光落之处皆有回响_v2_100s_宽银幕电影版_1080p.mp4"
    out_share = OUT_DIR / "光落之处皆有回响_v2_100s_轻量分享版.mp4"

    cmd = [
        FFMPEG_EXE, "-y", "-hide_banner", "-loglevel", "warning",
        *inputs, "-filter_complex", fc,
        "-map", "[vscreen]", "-map", "6:a",
        "-c:v", "libx264", "-preset", "slow", "-crf", "15", "-pix_fmt", "yuv420p",
        "-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709",
        "-c:a", "aac", "-b:a", "320k", "-ar", "48000", "-t", "100.0", "-movflags", "+faststart",
        str(out_main),
        "-map", "[vscope]", "-map", "6:a",
        "-c:v", "libx264", "-preset", "slow", "-crf", "15", "-pix_fmt", "yuv420p",
        "-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709",
        "-c:a", "aac", "-b:a", "320k", "-ar", "48000", "-t", "100.0", "-movflags", "+faststart",
        str(out_scope),
    ]
    subprocess.run(cmd, check=True)

    subprocess.run(
        [
            FFMPEG_EXE, "-y", "-hide_banner", "-loglevel", "warning",
            "-i", str(out_main),
            "-c:v", "libx264", "-preset", "slow", "-crf", "23", "-pix_fmt", "yuv420p",
            "-c:a", "aac", "-b:a", "192k", "-ar", "48000", "-movflags", "+faststart",
            str(out_share),
        ],
        check=True,
    )
    # 抽第 68.5s（180度百图弧形巨墙震撼全景）作为视频封面海报
    cover = OUT_DIR / "光落之处皆有回响_v2_视频封面.png"
    subprocess.run(
        [FFMPEG_EXE, "-y", "-hide_banner", "-loglevel", "error", "-ss", "73.0", "-i", str(out_main), "-frames:v", "1", str(cover)],
        check=True,
    )
    print("FINAL_1080P_SUITE_DONE!")


if __name__ == "__main__":
    main()
