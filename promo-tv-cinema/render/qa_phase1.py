# -*- coding: utf-8 -*-
"""
阶段 1 自动化硬质检：分辨率、非黑帧/不过曝、RTX 4060 命中、0 错误、音频 -16 LUFS 与真峰值校验
"""
import json
import re
import subprocess
from pathlib import Path

import imageio_ffmpeg
import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
OUT_DIR = ROOT.parent / "宣传片_电视广告大片" / "阶段1_样片验收"
META_PATH = ROOT / "build" / "logs" / "phase1_render_meta.json"
FFMPEG_EXE = imageio_ffmpeg.get_ffmpeg_exe()


def check_images() -> list[dict]:
    names = [
        "01_晨光教室开场_1080p.png",
        "02_电子教材与智能学伴_1080p.png",
        "03_Python与画程流程图_1080p.png",
        "04_帆船启航品牌落版_1080p.png",
        "宽银幕比例预览_镜05.png",
    ]
    results = []
    for n in names:
        p = OUT_DIR / n
        assert p.exists(), f"Missing image: {p}"
        im = Image.open(p).convert("RGB")
        assert im.size == (1920, 1080), f"Bad size for {n}: {im.size}"
        arr = np.asarray(im, dtype=np.float32)
        mean_luma = float(arr.mean())
        p99 = float(np.percentile(arr, 99))
        p01 = float(np.percentile(arr, 1))
        assert mean_luma > 10.0 and mean_luma < 248.0, f"Abnormal luma for {n}: {mean_luma}"
        results.append({"file": n, "size": "1920x1080", "mean_luma": round(mean_luma, 1), "p01": round(p01, 1), "p99": round(p99, 1)})
    return results


def check_audio(mp3_path: Path) -> dict:
    assert mp3_path.exists(), f"Missing audio: {mp3_path}"
    proc = subprocess.run(
        [
            FFMPEG_EXE, "-hide_banner", "-i", str(mp3_path),
            "-af", "ebur128=peak=true", "-f", "null", "-",
        ],
        capture_output=True, text=True, encoding="utf-8", errors="ignore", check=True,
    )
    txt = proc.stderr
    dur_m = re.search(r"Duration:\s*00:(\d+):([\d.]+)", txt)
    dur_s = int(dur_m.group(1)) * 60 + float(dur_m.group(2)) if dur_m else 0.0
    i_matches = re.findall(r"I:\s*(-?[\d.]+)\s*LUFS", txt)
    tp_matches = re.findall(r"Peak:\s*(-?[\d.]+)\s*dBFS", txt)
    lufs = float(i_matches[-1]) if i_matches else -99.0
    tp = float(tp_matches[-1]) if tp_matches else 0.0
    assert 59.5 <= dur_s <= 60.5, f"Unexpected audio duration: {dur_s}"
    assert -17.5 <= lufs <= -14.5, f"LUFS out of target range: {lufs}"
    assert tp <= -0.5, f"True peak too high: {tp}"
    return {"file": mp3_path.name, "duration_s": round(dur_s, 2), "lufs": lufs, "true_peak_dbfs": tp}


def main() -> None:
    meta = json.loads(META_PATH.read_text(encoding="utf-8"))
    assert "RTX 4060" in meta.get("gpu_renderer", ""), f"GPU not matched: {meta.get('gpu_renderer')}"
    assert len(meta.get("console_errors", [])) == 0
    assert len(meta.get("page_errors", [])) == 0

    imgs = check_images()
    aud_mix = check_audio(OUT_DIR / "试听_60秒旁白与电影配乐混音.mp3")
    aud_voice = check_audio(OUT_DIR / "试听_60秒纯人声旁白_Yunjian.mp3")

    report = {
        "gpu_renderer": meta["gpu_renderer"],
        "images": imgs,
        "audio": [aud_mix, aud_voice],
        "status": "PASS",
    }
    (ROOT / "build" / "logs" / "phase1_qa.json").write_text(
        json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8"
    )
    print(json.dumps(report, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
