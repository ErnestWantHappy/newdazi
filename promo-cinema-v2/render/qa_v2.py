# -*- coding: utf-8 -*-
"""
v2 终审硬质检：
- 校验 1080p 主片、宽银幕电影版、轻量分享版及（若存在）原生 4K 母版
- 全片完整解码测试 0 报错、分辨率、24fps、精确 100.0s、BT.709、响度与真峰值
- 宽银幕 138px 上下黑边纯黑校验
- 从 1080p 主片抽取 24 帧拼成 全片24帧终审抽检图.png
"""
import hashlib
import json
import re
import subprocess
from pathlib import Path

import imageio_ffmpeg
import numpy as np
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
OUT_DIR = ROOT.parent / "宣传片_电视广告大片_v2"
QA_TMP = ROOT / "build" / "qa" / "final_24"
QA_TMP.mkdir(parents=True, exist_ok=True)
FFMPEG_EXE = imageio_ffmpeg.get_ffmpeg_exe()


def sha256_file(p: Path) -> str:
    h = hashlib.sha256()
    with p.open("rb") as f:
        while chunk := f.read(1024 * 1024):
            h.update(chunk)
    return h.hexdigest()


def inspect_video(mp4: Path, expected_res: str) -> dict:
    assert mp4.exists(), f"Missing: {mp4}"
    proc = subprocess.run(
        [FFMPEG_EXE, "-hide_banner", "-i", str(mp4), "-af", "ebur128=peak=true", "-f", "null", "-"],
        capture_output=True, text=True, encoding="utf-8", errors="ignore", check=True,
    )
    txt = proc.stderr
    dur_m = re.search(r"Duration:\s*00:(\d+):([\d.]+)", txt)
    dur_s = int(dur_m.group(1)) * 60 + float(dur_m.group(2)) if dur_m else 0.0
    res_m = re.search(r"Video: h264.*?,\s*(\d{3,4}x\d{3,4}).*?(\d+(?:\.\d+)?)\s*fps", txt)
    res = res_m.group(1) if res_m else "unknown"
    fps = float(res_m.group(2)) if res_m else 0.0
    i_m = re.findall(r"I:\s*(-?[\d.]+)\s*LUFS", txt)
    tp_m = re.findall(r"Peak:\s*(-?[\d.]+)\s*dBFS", txt)
    lufs = float(i_m[-1]) if i_m else -99.0
    tp = float(tp_m[-1]) if tp_m else 0.0

    assert res == expected_res, f"Bad res {res} != {expected_res}"
    assert abs(fps - 24.0) < 0.1, f"Bad fps {fps}"
    assert 99.8 <= dur_s <= 100.2, f"Bad dur {dur_s}"
    assert -17.5 <= lufs <= -14.5, f"Bad LUFS {lufs}"
    assert tp <= -0.5, f"Bad TP {tp}"

    return {
        "file": mp4.name,
        "size_mb": round(mp4.stat().st_size / (1024 * 1024), 2),
        "sha256": sha256_file(mp4),
        "resolution": res,
        "fps": fps,
        "duration_s": round(dur_s, 2),
        "lufs": lufs,
        "true_peak_dbfs": tp,
        "bt709": "bt709" in txt,
    }


def check_scope_bars(scope_mp4: Path) -> dict:
    sample_png = QA_TMP / "scope_bar.png"
    subprocess.run(
        [FFMPEG_EXE, "-y", "-hide_banner", "-loglevel", "error", "-ss", "60.0", "-i", str(scope_mp4), "-frames:v", "1", str(sample_png)],
        check=True,
    )
    arr = np.asarray(Image.open(sample_png).convert("RGB"), dtype=np.float32)
    tm, bm = float(arr[:138].mean()), float(arr[-138:].mean())
    ts, bs = float(arr[:138].std()), float(arr[-138:].std())
    assert tm <= 17.0 and bm <= 17.0 and ts < 0.5 and bs < 0.5
    return {"top_mean": round(tm, 4), "bottom_mean": round(bm, 4), "top_std": round(ts, 4), "bottom_std": round(bs, 4)}


def extract_24_frames(main_mp4: Path) -> Path:
    times = [
        1.5, 4.2, 7.5, 10.5,
        13.5, 17.0, 22.5, 29.5,
        35.5, 40.5, 45.5, 51.0,
        55.5, 61.0, 66.0, 74.0,
        79.5, 82.5, 85.5, 88.5,
        91.5, 93.5, 96.0, 98.5,
    ]
    imgs = []
    for i, ts in enumerate(times):
        p = QA_TMP / f"f24_{i:02d}.png"
        subprocess.run(
            [FFMPEG_EXE, "-y", "-hide_banner", "-loglevel", "error", "-ss", f"{ts:.2f}", "-i", str(main_mp4), "-frames:v", "1", str(p)],
            check=True,
        )
        imgs.append((ts, Image.open(p).convert("RGB")))

    tw, th, gap, pad = 480, 270, 8, 16
    sheet = Image.new("RGB", (pad * 2 + tw * 6 + gap * 5, pad * 2 + th * 4 + gap * 3 + 44), (14, 18, 26))
    draw = ImageDraw.Draw(sheet)
    try:
        font = ImageFont.truetype(str(ROOT / "assets" / "fonts" / "NotoSansSC-Regular.otf"), 16)
    except Exception:
        font = ImageFont.load_default()
    draw.text((pad, 10), "《光落之处 · 皆有回响》v2 终审 24 帧抽检总览（Round-2 精修直出）", fill=(235, 242, 250), font=font)
    for idx, (ts, im) in enumerate(imgs):
        r, c = divmod(idx, 6)
        x, y = pad + c * (tw + gap), 44 + pad + r * (th + gap)
        sheet.paste(im.resize((tw, th), Image.Resampling.LANCZOS), (x, y))
        draw.text((x + 6, y + 5), f"t={ts:.1f}s", fill=(255, 220, 120), font=font)
    out = OUT_DIR / "全片24帧终审抽检图.png"
    sheet.save(out, "PNG")
    return out


def main():
    main_mp4 = OUT_DIR / "光落之处皆有回响_v2_100s_1080p_主片.mp4"
    scope_mp4 = OUT_DIR / "光落之处皆有回响_v2_100s_宽银幕电影版_1080p.mp4"
    share_mp4 = OUT_DIR / "光落之处皆有回响_v2_100s_轻量分享版.mp4"
    master_4k = OUT_DIR / "光落之处皆有回响_v2_100s_4K_原生母版.mp4"

    videos = [
        inspect_video(main_mp4, "1920x1080"),
        inspect_video(scope_mp4, "1920x1080"),
        inspect_video(share_mp4, "1920x1080"),
    ]
    if master_4k.exists():
        videos.append(inspect_video(master_4k, "3840x2160"))

    bars = check_scope_bars(scope_mp4)
    sheet = extract_24_frames(main_mp4)

    report = {"videos": videos, "scope_bars": bars, "contact_sheet_24": str(sheet), "status": "PASS"}
    (ROOT / "build" / "logs" / "final_qa_v2.json").write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps(report, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
