"""
把渲染好的帧序列与混音合成为成片，并输出技术验收数据。

输出：
  成片.mp4            1920x1080 / 25fps / H.264 / AAC，带旁白与配乐
  成片_无字幕.mp4     同上但不烧字幕（备用）
  build/qa.json        帧数、时长、响度、峰值等技术指标
"""

import json
import os
import re
import subprocess
import sys


ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
BUILD = os.path.join(ROOT, "build")
FRAMES = os.path.join(BUILD, "frames")
AUDIO = os.path.join(BUILD, "audio", "mix.wav")
SUBTITLES = os.path.join(BUILD, "subtitles.srt")
OUT_DIR = ROOT
OUT_MP4 = os.path.join(OUT_DIR, "风起时_向海而行_1080p.mp4")
OUT_NOSUB = os.path.join(OUT_DIR, "风起时_向海而行_1080p_无字幕.mp4")
FPS = 25
SHOTS = ["01", "02", "03", "04", "05"]


def ffmpeg_exe():
    try:
        import imageio_ffmpeg
        return imageio_ffmpeg.get_ffmpeg_exe()
    except Exception:
        return r"D:\programSoftware\Trae CN\resources\app\bin\ffmpeg.exe"


def ffprobe_exe():
    exe = ffmpeg_exe()
    candidate = os.path.join(os.path.dirname(exe), "ffprobe.exe")
    return candidate if os.path.exists(candidate) else None


def count_frames():
    total = 0
    per_shot = {}
    for shot in SHOTS:
        d = shot_dir(shot)
        files = sorted(f for f in os.listdir(d) if f.endswith(".png")) if os.path.isdir(d) else []
        per_shot[shot] = len(files)
        total += len(files)
    return total, per_shot


def shot_dir(shot):
    """优先使用 <镜号>_v2 重渲目录（修正镜头时用），否则用原目录。"""
    v2 = os.path.join(FRAMES, f"{shot}_v2")
    if os.path.isdir(v2) and any(f.endswith(".png") for f in os.listdir(v2)):
        return v2
    return os.path.join(FRAMES, shot)


def encode_shot_segments():
    """按镜头把 PNG 序列编码成无声视频段，再 concat。

    直接对 750 张图用 concat demuxer 在 FFmpeg 9 下会只读到少数几帧，
    改用图片序列输入（-framerate）逐镜头编码更稳。
    """
    ff = ffmpeg_exe()
    seg_dir = os.path.join(BUILD, "segments")
    os.makedirs(seg_dir, exist_ok=True)
    seg_paths = []
    for shot in SHOTS:
        d = shot_dir(shot)
        if not os.path.isdir(d):
            continue
        files = sorted(x for x in os.listdir(d) if x.endswith(".png"))
        if not files:
            continue
        seg = os.path.join(seg_dir, f"shot_{shot}.mp4")
        # 用 %04d 序列模式，让 FFmpeg 自动按编号读取整段；Blender 按全局帧号命名，
        # 所以要显式告诉 FFmpeg 起始编号
        pattern = os.path.join(d, "frame_%04d.png").replace("\\", "/")
        start_number = int(re.search(r"(\d+)", files[0]).group(1))
        cmd = [
            ff, "-y", "-v", "error",
            "-framerate", str(FPS), "-start_number", str(start_number), "-i", pattern,
            "-c:v", "libx264", "-preset", "medium", "-crf", "16",
            "-pix_fmt", "yuv420p", "-r", str(FPS),
            seg,
        ]
        subprocess.run(cmd, check=True, timeout=600)
        print("镜头段", shot, len(files), "帧 ->", os.path.basename(seg))
        seg_paths.append(seg)
    list_path = os.path.join(seg_dir, "segments.txt")
    with open(list_path, "w", encoding="utf-8") as fh:
        for p in seg_paths:
            fh.write(f"file '{p.replace(chr(92), '/')}'\n")
    return list_path, len(seg_paths)


def escape_filter_text(text):
    return text.replace("\\", "\\\\").replace(":", "\\:").replace("'", "\\'").replace("[", "\\[").replace("]", "\\]").replace(",", "\\,")


def compose(with_subtitles=True, out_path=OUT_MP4):
    ff = ffmpeg_exe()
    list_path, n_seg = encode_shot_segments()
    if n_seg == 0:
        raise SystemExit("没有找到任何渲染帧")
    print(f"共 {n_seg} 个镜头段")

    cmd = [
        ff, "-y", "-v", "error",
        "-f", "concat", "-safe", "0", "-i", list_path,
        "-i", AUDIO,
    ]
    if with_subtitles and os.path.exists(SUBTITLES):
        # subtitles 滤镜路径要特殊转义（Windows 盘符冒号）
        sub = SUBTITLES.replace("\\", "/").replace(":", "\\:")
        cmd += ["-vf", f"subtitles='{sub}':force_style='FontName=Noto Sans SC,FontSize=22,PrimaryColour=&H00FFFFFF,OutlineColour=&H80000000,BorderStyle=1,Outline=1.4,Shadow=0.6,MarginV=36'"]
    cmd += [
        "-c:v", "libx264", "-preset", "slow", "-crf", "18",
        "-pix_fmt", "yuv420p", "-r", str(FPS),
        "-c:a", "aac", "-b:a", "192k", "-ar", "48000", "-ac", "2",
        "-movflags", "+faststart",
        "-shortest",
        out_path,
    ]
    print("合成中…", out_path)
    subprocess.run(cmd, check=True, timeout=900)
    print("完成", out_path, f"{os.path.getsize(out_path)/1024/1024:.1f} MB")
    return out_path


def probe(path):
    """用 FFmpeg 解码全片校验，并提取时长/码率；响度用 ebur128 滤镜测。"""
    ff = ffmpeg_exe()
    info = {}
    # 全片解码，确认无坏帧
    r = subprocess.run([ff, "-v", "error", "-i", path, "-f", "null", "-"], capture_output=True, text=True, timeout=600)
    info["decode_errors"] = r.stderr.strip().splitlines()[:20]
    info["decode_ok"] = r.returncode == 0 and not r.stderr.strip()
    # 响度与峰值
    r2 = subprocess.run([ff, "-hide_banner", "-i", path, "-af", "ebur128=peak=true", "-f", "null", "-"], capture_output=True, text=True, timeout=600)
    summary = r2.stderr[r2.stderr.rfind("Summary:"):] if "Summary:" in r2.stderr else r2.stderr
    info["loudness_summary"] = summary.strip()[:1200]
    m_i = re.search(r"I:\s*(-?[\d\.]+)\s*LUFS", summary)
    m_peak = re.search(r"Peak:\s*(-?[\d\.]+)\s*dBFS", summary)
    info["integrated_lufs"] = float(m_i.group(1)) if m_i else None
    info["true_peak_dbfs"] = float(m_peak.group(1)) if m_peak else None
    # 时长与帧数
    r3 = subprocess.run([ff, "-hide_banner", "-i", path], capture_output=True, text=True, timeout=60)
    m_dur = re.search(r"Duration:\s*(\d+):(\d+):([\d\.]+)", r3.stderr)
    if m_dur:
        info["duration_seconds"] = int(m_dur.group(1)) * 3600 + int(m_dur.group(2)) * 60 + float(m_dur.group(3))
    info["size_bytes"] = os.path.getsize(path)
    return info


def extract_check_frames(path):
    """按镜头抽 10 帧存成 QA 图，便于人工复核。"""
    ff = ffmpeg_exe()
    qa_dir = os.path.join(BUILD, "qa")
    os.makedirs(qa_dir, exist_ok=True)
    picks = [1, 4, 8, 12, 16, 19, 22, 24, 27, 29]
    for sec in picks:
        out = os.path.join(qa_dir, f"check_{sec:02d}s.png")
        subprocess.run([ff, "-y", "-v", "error", "-ss", str(sec), "-i", path, "-frames:v", "1", out], check=True, timeout=60)
    return qa_dir


def main():
    total, per_shot = count_frames()
    print("每镜头帧数:", per_shot, "合计:", total)
    if total < 700:
        print("警告：帧数不足 700，可能渲染未完成")
    compose(with_subtitles=True, out_path=OUT_MP4)
    compose(with_subtitles=False, out_path=OUT_NOSUB)
    info = probe(OUT_MP4)
    info["frames_per_shot"] = per_shot
    info["frames_total"] = total
    qa_dir = extract_check_frames(OUT_MP4)
    info["qa_dir"] = qa_dir
    with open(os.path.join(BUILD, "qa.json"), "w", encoding="utf-8") as fh:
        json.dump(info, fh, ensure_ascii=False, indent=2)
    print(json.dumps(info, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
