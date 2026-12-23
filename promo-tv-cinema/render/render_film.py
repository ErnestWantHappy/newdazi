# -*- coding: utf-8 -*-
"""
全片 9 镜 RTX 4060 硬件加速并行渲染器
支持：
  --quick-check : 快速渲染 9 镜各 1 帧核心定格并拼成 build/qa/pre_render_9shots.png
  --workers N   : 并行浏览器工作进程数（默认 3）
  --shots s1,s2 : 仅渲染指定镜头（支持单镜定向重渲）
  --force       : 强制覆盖已存在的 shotXX.mp4
"""
import argparse
import concurrent.futures
import functools
import http.server
import subprocess
import threading
import time
from pathlib import Path

import imageio_ffmpeg
from PIL import Image, ImageDraw, ImageFont
from playwright.sync_api import sync_playwright

ROOT = Path(__file__).resolve().parent.parent
SHOTS_DIR = ROOT / "build" / "shots"
QA_DIR = ROOT / "build" / "qa"
SHOTS_DIR.mkdir(parents=True, exist_ok=True)
QA_DIR.mkdir(parents=True, exist_ok=True)
FFMPEG_EXE = imageio_ffmpeg.get_ffmpeg_exe()

FPS = 24
# 每个镜头（除最后一镜）多渲染 0.5s 用于 xfade 电影叠化转场
SHOT_PLAN = [
    ("shot01", 0.0,  6.5, 3.2),
    ("shot02", 6.0,  6.5, 3.4),
    ("shot03", 12.0, 7.5, 3.8),
    ("shot04", 19.0, 8.5, 4.8),
    ("shot05", 27.0, 8.5, 4.6),
    ("shot06", 35.0, 7.5, 4.4),
    ("shot07", 42.0, 7.5, 4.0),
    ("shot08", 49.0, 5.5, 3.0),
    ("shot09", 54.0, 6.0, 4.0),
]


class QuietHandler(http.server.SimpleHTTPRequestHandler):
    def log_message(self, format, *args):
        pass


def start_server():
    handler = functools.partial(QuietHandler, directory=str(ROOT))
    httpd = http.server.ThreadingHTTPServer(("127.0.0.1", 0), handler)
    port = httpd.server_address[1]
    t = threading.Thread(target=httpd.serve_forever, daemon=True)
    t.start()
    return httpd, port


def run_quick_check(port: int) -> None:
    url = f"http://127.0.0.1:{port}/engine/index.html"
    console_errors, page_errors = [], []
    tiles = []

    with sync_playwright() as p:
        browser = p.chromium.launch(
            headless=True, channel="chrome",
            args=["--use-gl=angle", "--use-angle=d3d11", "--enable-webgl", "--ignore-gpu-blocklist"],
        )
        page = browser.new_page(viewport={"width": 1920, "height": 1080}, device_scale_factor=1.0)
        page.on("console", lambda m: console_errors.append(m.text) if m.type == "error" else None)
        page.on("pageerror", lambda e: page_errors.append(str(e)))
        page.goto(url, wait_until="networkidle")
        page.wait_for_function("() => window.CinemaStage && window.CinemaStage.ready === true", timeout=60000)

        for sid, g_start, dur, sample_lt in SHOT_PLAN:
            page.evaluate(
                "([s, lt, gt]) => window.CinemaStage.renderFrame(s, lt, gt, { cinemaBars: false })",
                [sid, sample_lt, g_start + sample_lt],
            )
            page.wait_for_timeout(80)
            out_png = QA_DIR / f"check_{sid}.png"
            page.screenshot(path=str(out_png))
            tiles.append((sid, out_png))
            print(f"[QUICK_CHECK] {sid} ok")
        browser.close()

    assert not console_errors and not page_errors, f"Errors: {console_errors} {page_errors}"

    # 拼成 3x3 构图总览图
    tw, th = 640, 360
    gap, pad = 14, 20
    W = pad * 2 + tw * 3 + gap * 2
    H = pad * 2 + th * 3 + gap * 2 + 44
    sheet = Image.new("RGB", (W, H), (14, 18, 26))
    draw = ImageDraw.Draw(sheet)
    try:
        font = ImageFont.truetype(str(ROOT / "assets" / "fonts" / "NotoSansSC-Regular.otf"), 18)
    except Exception:
        font = ImageFont.load_default()
    draw.text((pad, 12), "全片 9 镜构图快检（3×3 总览，确认无文字叠压与黑屏后开全帧渲染）", fill=(235, 242, 250), font=font)

    for idx, (sid, p_img) in enumerate(tiles):
        r, c = divmod(idx, 3)
        x = pad + c * (tw + gap)
        y = 44 + pad + r * (th + gap)
        im = Image.open(p_img).convert("RGB").resize((tw, th), Image.Resampling.LANCZOS)
        sheet.paste(im, (x, y))
        draw.text((x + 10, y + 8), sid, fill=(255, 225, 130), font=font)

    out_sheet = QA_DIR / "pre_render_9shots.png"
    sheet.save(out_sheet, "PNG")
    print("QUICK_CHECK_SHEET:", out_sheet)


def render_one_shot(args):
    sid, g_start, dur, _, port, force = args
    out_mp4 = SHOTS_DIR / f"{sid}.mp4"
    if out_mp4.exists() and out_mp4.stat().st_size > 100_000 and not force:
        print(f"[SKIP] {sid} 已存在 ({out_mp4.stat().st_size // 1024} KB)")
        return sid

    n_frames = int(round(dur * FPS))
    url = f"http://127.0.0.1:{port}/engine/index.html"
    t0 = time.time()

    ff_cmd = [
        FFMPEG_EXE, "-y", "-hide_banner", "-loglevel", "error",
        "-f", "image2pipe", "-vcodec", "mjpeg", "-r", str(FPS), "-i", "-",
        "-c:v", "libx264", "-preset", "fast", "-crf", "12",
        "-pix_fmt", "yuv420p",
        "-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709",
        str(out_mp4),
    ]
    ff_proc = subprocess.Popen(ff_cmd, stdin=subprocess.PIPE)

    with sync_playwright() as p:
        browser = p.chromium.launch(
            headless=True, channel="chrome",
            args=["--use-gl=angle", "--use-angle=d3d11", "--enable-webgl", "--ignore-gpu-blocklist"],
        )
        page = browser.new_page(viewport={"width": 1920, "height": 1080}, device_scale_factor=1.0)
        page.goto(url, wait_until="networkidle")
        page.wait_for_function("() => window.CinemaStage && window.CinemaStage.ready === true", timeout=60000)

        for f in range(n_frames):
            lt = f / FPS
            gt = g_start + lt
            page.evaluate(
                "([s, l, g]) => window.CinemaStage.renderFrame(s, l, g, { cinemaBars: false })",
                [sid, lt, gt],
            )
            jpg_bytes = page.screenshot(type="jpeg", quality=97)
            ff_proc.stdin.write(jpg_bytes)

        browser.close()

    ff_proc.stdin.close()
    rc = ff_proc.wait()
    if rc != 0:
        raise RuntimeError(f"FFmpeg failed for {sid} with code {rc}")
    elapsed = time.time() - t0
    print(f"[DONE] {sid}: {n_frames} 帧 -> {out_mp4.name} ({elapsed:.1f}s)")
    return sid


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--quick-check", action="store_true")
    ap.add_argument("--workers", type=int, default=3)
    ap.add_argument("--shots", type=str, default="")
    ap.add_argument("--force", action="store_true")
    args = ap.parse_args()

    httpd, port = start_server()
    try:
        if args.quick_check:
            run_quick_check(port)
            return

        selected = set(s.strip() for s in args.shots.split(",") if s.strip())
        tasks = [
            (*row, port, args.force)
            for row in SHOT_PLAN
            if not selected or row[0] in selected
        ]
        t_all = time.time()
        with concurrent.futures.ThreadPoolExecutor(max_workers=args.workers) as ex:
            list(ex.map(render_one_shot, tasks))
        print(f"ALL_SHOTS_DONE in {time.time() - t_all:.1f}s")
    finally:
        httpd.shutdown()


if __name__ == "__main__":
    main()
