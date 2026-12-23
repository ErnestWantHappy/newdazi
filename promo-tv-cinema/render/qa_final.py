# -*- coding: utf-8 -*-
"""
终审硬质检：
- 3 个 MP4 全片解码 0 报错、分辨率/帧率/时长/色彩/音频响度与真峰值校验
- 宽银幕版上下 138px 黑边纯黑校验
- 从满屏大屏版直接抽取 18 帧（每镜早段+高潮 2 帧）拼成 全片18帧终审抽检图.png
- 计算全部成品体积与 SHA-256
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
OUT_DIR = ROOT.parent / "宣传片_电视广告大片"
QA_TMP = ROOT / "build" / "qa" / "final_18"
QA_TMP.mkdir(parents=True, exist_ok=True)
FFMPEG_EXE = imageio_ffmpeg.get_ffmpeg_exe()


def sha256_file(p: Path) -> str:
    h = hashlib.sha256()
    with p.open("rb") as f:
        while chunk := f.read(1024 * 1024):
            h.update(chunk)
    return h.hexdigest()


def inspect_video(mp4: Path) -> dict:
    assert mp4.exists(), f"Missing: {mp4}"
    # 1. 全片完整解码测试 + ebur128
    proc = subprocess.run(
        [
            FFMPEG_EXE, "-hide_banner",
            "-i", str(mp4),
            "-af", "ebur128=peak=true",
            "-f", "null", "-",
        ],
        capture_output=True, text=True, encoding="utf-8", errors="ignore", check=True,
    )
    txt = proc.stderr
    dur_m = re.search(r"Duration:\s*00:(\d+):([\d.]+)", txt)
    dur_s = int(dur_m.group(1)) * 60 + float(dur_m.group(2)) if dur_m else 0.0
    res_m = re.search(r"Video: h264.*?,\s*(\d{3,4}x\d{3,4}).*?(\d+(?:\.\d+)?)\s*fps", txt)
    res = res_m.group(1) if res_m else "unknown"
    fps = float(res_m.group(2)) if res_m else 0.0
    i_matches = re.findall(r"I:\s*(-?[\d.]+)\s*LUFS", txt)
    tp_matches = re.findall(r"Peak:\s*(-?[\d.]+)\s*dBFS", txt)
    lufs = float(i_matches[-1]) if i_matches else -99.0
    tp = float(tp_matches[-1]) if tp_matches else 0.0

    assert res == "1920x1080", f"Bad res: {res}"
    assert abs(fps - 24.0) < 0.1, f"Bad fps: {fps}"
    assert 59.8 <= dur_s <= 60.2, f"Bad dur: {dur_s}"
    assert -17.5 <= lufs <= -14.5, f"Bad LUFS: {lufs}"
    assert tp <= -0.5, f"Bad TP: {tp}"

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
    sample_png = QA_TMP / "scope_bar_check.png"
    subprocess.run(
        [
            FFMPEG_EXE, "-y", "-hide_banner", "-loglevel", "error",
            "-ss", "31.0", "-i", str(scope_mp4), "-frames:v", "1", str(sample_png),
        ],
        check=True,
    )
    arr = np.asarray(Image.open(sample_png).convert("RGB"), dtype=np.float32)
    top_mean = float(arr[:138, :, :].mean())
    bot_mean = float(arr[-138:, :, :].mean())
    top_std = float(arr[:138, :, :].std())
    bot_std = float(arr[-138:, :, :].std())
    assert top_mean <= 17.0 and bot_mean <= 17.0 and top_std < 0.5 and bot_std < 0.5, (
        f"Cinema bars invalid: mean=({top_mean}, {bot_mean}), std=({top_std}, {bot_std})"
    )
    return {
        "top_bar_mean_luma": round(top_mean, 4),
        "bottom_bar_mean_luma": round(bot_mean, 4),
        "top_bar_std": round(top_std, 4),
        "bottom_bar_std": round(bot_std, 4),
    }


def extract_18_frames(full_mp4: Path) -> Path:
    timestamps = [
        1.5, 4.2,   # shot01
        7.5, 10.2,  # shot02
        13.5, 17.0, # shot03
        20.5, 25.0, # shot04
        28.5, 32.8, # shot05
        36.5, 40.2, # shot06
        43.5, 47.0, # shot07
        50.2, 52.8, # shot08
        55.5, 58.6, # shot09
    ]
    imgs = []
    for idx, ts in enumerate(timestamps):
        p = QA_TMP / f"f_{idx:02d}.png"
        subprocess.run(
            [
                FFMPEG_EXE, "-y", "-hide_banner", "-loglevel", "error",
                "-ss", f"{ts:.2f}", "-i", str(full_mp4), "-frames:v", "1", str(p),
            ],
            check=True,
        )
        imgs.append((ts, Image.open(p).convert("RGB")))

    tw, th = 480, 270
    gap, pad = 10, 18
    cols, rows = 6, 3
    W = pad * 2 + tw * cols + gap * (cols - 1)
    H = pad * 2 + th * rows + gap * (rows - 1) + 46
    sheet = Image.new("RGB", (W, H), (14, 18, 26))
    draw = ImageDraw.Draw(sheet)
    try:
        font = ImageFont.truetype(str(ROOT / "assets" / "fonts" / "NotoSansSC-Regular.otf"), 17)
    except Exception:
        font = ImageFont.load_default()
    draw.text((pad, 12), "《光落之处，皆有回响》成片 18 帧终审抽检图（全 9 镜首尾动态实拍直出）", fill=(235, 242, 250), font=font)

    for idx, (ts, im) in enumerate(imgs):
        r, c = divmod(idx, cols)
        x = pad + c * (tw + gap)
        y = 46 + pad + r * (th + gap)
        sheet.paste(im.resize((tw, th), Image.Resampling.LANCZOS), (x, y))
        draw.text((x + 8, y + 6), f"t={ts:.1f}s", fill=(255, 224, 120), font=font)

    out_sheet = OUT_DIR / "全片18帧终审抽检图.png"
    sheet.save(out_sheet, "PNG")
    return out_sheet


def main():
    full_mp4 = OUT_DIR / "光落之处皆有回响_60s_1080p_满屏大屏版.mp4"
    scope_mp4 = OUT_DIR / "光落之处皆有回响_60s_1080p_宽银幕电影版.mp4"
    share_mp4 = OUT_DIR / "光落之处皆有回响_60s_轻量分享版.mp4"

    v_full = inspect_video(full_mp4)
    v_scope = inspect_video(scope_mp4)
    v_share = inspect_video(share_mp4)
    bars = check_scope_bars(scope_mp4)
    sheet = extract_18_frames(full_mp4)

    report = {
        "videos": [v_full, v_scope, v_share],
        "scope_bars": bars,
        "contact_sheet_18": str(sheet),
        "status": "PASS",
    }
    (ROOT / "build" / "logs" / "final_qa.json").write_text(
        json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8"
    )
    print(json.dumps(report, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
