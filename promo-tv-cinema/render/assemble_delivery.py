# -*- coding: utf-8 -*-
"""
全片合成与交付物生成：
- 9 镜 xfade 电影转场（精确 60.00s，1440 帧）
- 混入 -16 LUFS 母带音频（AAC 320k 48kHz）
- 输出：宽银幕电影版 / 满屏大屏版 / 轻量分享版 / 外挂精准 .srt 字幕 / 视频封面海报
"""
import json
import shutil
import subprocess
from pathlib import Path

import imageio_ffmpeg
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
SHOTS_DIR = ROOT / "build" / "shots"
AUDIO_MASTER = ROOT / "build" / "audio" / "mix_60s_master.wav"
TIMELINE = json.loads((ROOT / "timeline.json").read_text(encoding="utf-8"))
OUT_DIR = ROOT.parent / "宣传片_电视广告大片"
OUT_DIR.mkdir(parents=True, exist_ok=True)
FFMPEG_EXE = imageio_ffmpeg.get_ffmpeg_exe()


def fmt_srt_time(sec: float) -> str:
    ms = int(round(sec * 1000))
    h, rem = divmod(ms, 3600000)
    m, rem = divmod(rem, 60000)
    s, ms = divmod(rem, 1000)
    return f"{h:02d}:{m:02d}:{s:02d},{ms:03d}"


def build_srt() -> Path:
    lines = []
    for idx, shot in enumerate(TIMELINE["shots"], start=1):
        lines.append(str(idx))
        lines.append(f"{fmt_srt_time(shot['narrationStart'])} --> {fmt_srt_time(shot['narrationEnd'])}")
        lines.append(shot["narration"].strip())
        lines.append("")
    srt_path = OUT_DIR / "光落之处皆有回响_字幕.srt"
    srt_path.write_text("\n".join(lines), encoding="utf-8")
    print("SRT:", srt_path)
    return srt_path


def build_cover() -> Path:
    # 优先使用阶段1精修的 03_Python与画程流程图_1080p 或 01_晨光教室开场_1080p 作为干净高级封面
    src = OUT_DIR / "阶段1_样片验收" / "01_晨光教室开场_1080p.png"
    dst = OUT_DIR / "光落之处皆有回响_视频封面.png"
    if src.exists():
        shutil.copy2(src, dst)
    else:
        im = Image.new("RGB", (1920, 1080), (14, 22, 34))
        im.save(dst, "PNG")
    print("COVER:", dst)
    return dst


def assemble_videos() -> None:
    inputs = []
    for i in range(1, 10):
        p = SHOTS_DIR / f"shot0{i}.mp4"
        assert p.exists(), f"Missing shot: {p}"
        inputs.extend(["-i", str(p)])
    inputs.extend(["-i", str(AUDIO_MASTER)])

    # 8 处 xfade 转场，偏移依次为 6, 12, 19, 27, 35, 42, 49, 54
    transitions = [
        ("0", "1", "fade",      6.0,  "v01"),
        ("v01", "2", "fadewhite", 12.0, "v02"),
        ("v02", "3", "fade",      19.0, "v03"),
        ("v03", "4", "fade",      27.0, "v04"),
        ("v04", "5", "fade",      35.0, "v05"),
        ("v05", "6", "fade",      42.0, "v06"),
        ("v06", "7", "fade",      49.0, "v07"),
        ("v07", "8", "fadewhite", 54.0, "v08"),
    ]
    fc_parts = []
    for a, b, tr, off, out_lbl in transitions:
        in_a = f"[{a}:v]" if a.isdigit() else f"[{a}]"
        fc_parts.append(f"{in_a}[{b}:v]xfade=transition={tr}:duration=0.5:offset={off:.3f}[{out_lbl}]")

    # 片头 0.55s 黑场渐亮，结尾稳稳定格
    fc_parts.append("[v08]fade=t=in:st=0:d=0.55[vfull]")
    # 宽银幕 2.39:1 上下精确 138px 纯黑遮幅版
    fc_parts.append("[vfull]split=2[vscreen][vscope_in]")
    fc_parts.append("[vscope_in]drawbox=x=0:y=0:w=iw:h=138:color=black@1:t=fill,drawbox=x=0:y=ih-138:w=iw:h=138:color=black@1:t=fill[vscope]")

    filter_complex = ";".join(fc_parts)

    out_full = OUT_DIR / "光落之处皆有回响_60s_1080p_满屏大屏版.mp4"
    out_scope = OUT_DIR / "光落之处皆有回响_60s_1080p_宽银幕电影版.mp4"
    out_share = OUT_DIR / "光落之处皆有回响_60s_轻量分享版.mp4"

    # 一次性输出 满屏大屏版 & 宽银幕电影版（节省一半编码耗时）
    cmd = [
        FFMPEG_EXE, "-y", "-hide_banner", "-loglevel", "warning",
        *inputs,
        "-filter_complex", filter_complex,
        "-map", "[vscreen]", "-map", "9:a",
        "-c:v", "libx264", "-preset", "slow", "-crf", "16", "-pix_fmt", "yuv420p",
        "-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709",
        "-c:a", "aac", "-b:a", "320k", "-ar", "48000",
        "-t", "60.0", "-movflags", "+faststart",
        str(out_full),
        "-map", "[vscope]", "-map", "9:a",
        "-c:v", "libx264", "-preset", "slow", "-crf", "16", "-pix_fmt", "yuv420p",
        "-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709",
        "-c:a", "aac", "-b:a", "320k", "-ar", "48000",
        "-t", "60.0", "-movflags", "+faststart",
        str(out_scope),
    ]
    print("正在合成 1080p 满屏大屏版 & 宽银幕电影版...")
    subprocess.run(cmd, check=True)

    # 轻量分享版（方便微信/钉钉秒发高清浏览）
    cmd_share = [
        FFMPEG_EXE, "-y", "-hide_banner", "-loglevel", "warning",
        "-i", str(out_full),
        "-c:v", "libx264", "-preset", "slow", "-crf", "22", "-pix_fmt", "yuv420p",
        "-c:a", "aac", "-b:a", "192k", "-ar", "48000",
        "-movflags", "+faststart",
        str(out_share),
    ]
    print("正在压制轻量分享版...")
    subprocess.run(cmd_share, check=True)
    print("全部视频合成完成！")


def main():
    build_srt()
    build_cover()
    assemble_videos()


if __name__ == "__main__":
    main()
