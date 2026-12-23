# -*- coding: utf-8 -*-
"""
v2 电影级渲染器（支持 1080p / 原生 4K / 快门子帧运动模糊 / 3 路并行 / 断点续渲 / 快速基准）
"""
import argparse
import concurrent.futures
import functools
import http.server
import io
import json
import subprocess
import threading
import time
from pathlib import Path

import imageio_ffmpeg
import numpy as np
from PIL import Image, ImageDraw, ImageFont
from playwright.sync_api import sync_playwright

ROOT = Path(__file__).resolve().parent.parent
TL = json.loads((ROOT / "timeline.json").read_text(encoding="utf-8"))
QA_DIR = ROOT / "build" / "qa"
QA_DIR.mkdir(parents=True, exist_ok=True)
FFMPEG_EXE = imageio_ffmpeg.get_ffmpeg_exe()
FPS = 24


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
    errs = []
    shots = []
    with sync_playwright() as p:
        b = p.chromium.launch(
            headless=True, channel="chrome",
            args=["--use-gl=angle", "--use-angle=d3d11", "--enable-webgl", "--ignore-gpu-blocklist"],
        )
        pg = b.new_page(viewport={"width": 1920, "height": 1080}, device_scale_factor=1.0)
        pg.on("console", lambda m: errs.append(m.text) if m.type == "error" else None)
        pg.on("pageerror", lambda e: errs.append(str(e)))
        pg.goto(url, wait_until="networkidle")
        pg.wait_for_function("() => window.CinemaV2 && window.CinemaV2.ready === true", timeout=90000)

        for act in TL["acts"]:
            aid = act["id"]
            dur = act["renderEnd"] - act["start"]
            for frac in (0.28, 0.76):
                lt = round(dur * frac, 2)
                pg.evaluate("([a, l, g]) => window.CinemaV2.renderFrame(a, l, g, { cinemaBars: false })", [aid, lt, act["start"] + lt])
                pg.wait_for_timeout(60)
                out_p = QA_DIR / f"qc_{aid}_{int(frac*100)}.png"
                pg.screenshot(path=str(out_p))
                shots.append((f"{aid} @{lt:.1f}s", out_p))
        b.close()

    assert not errs, f"Console/Page errors: {errs}"
    tw, th = 480, 270
    gap, pad = 10, 16
    W = pad * 2 + tw * 4 + gap * 3
    H = pad * 2 + th * 3 + gap * 2 + 42
    sheet = Image.new("RGB", (W, H), (14, 18, 26))
    draw = ImageDraw.Draw(sheet)
    try:
        font = ImageFont.truetype(str(ROOT / "assets" / "fonts" / "NotoSansSC-Regular.otf"), 17)
    except Exception:
        font = ImageFont.load_default()
    draw.text((pad, 10), "v2 六大幕 12 帧快检（确认无黑屏、无控制台错误后再启动全帧渲染）", fill=(235, 242, 250), font=font)
    for idx, (lbl, p_img) in enumerate(shots):
        r, c = divmod(idx, 4)
        x = pad + c * (tw + gap)
        y = 42 + pad + r * (th + gap)
        sheet.paste(Image.open(p_img).convert("RGB").resize((tw, th), Image.Resampling.LANCZOS), (x, y))
        draw.text((x + 8, y + 6), lbl, fill=(255, 224, 120), font=font)
    out_sheet = QA_DIR / "v2_quick_check_12.png"
    sheet.save(out_sheet, "PNG")
    print("QUICK_CHECK_OK:", out_sheet)


def run_4k_benchmark(port: int) -> None:
    url = f"http://127.0.0.1:{port}/engine/index.html"
    with sync_playwright() as p:
        b = p.chromium.launch(
            headless=True, channel="chrome",
            args=["--use-gl=angle", "--use-angle=d3d11", "--enable-webgl", "--ignore-gpu-blocklist"],
        )
        pg = b.new_page(viewport={"width": 3840, "height": 2160}, device_scale_factor=1.0)
        pg.goto(url, wait_until="networkidle")
        pg.wait_for_function("() => window.CinemaV2 && window.CinemaV2.ready === true", timeout=90000)
        pg.evaluate("() => window.CinemaV2.setViewport(3840, 2160)")
        t0 = time.time()
        for f in range(12):
            pg.evaluate("([l]) => window.CinemaV2.renderFrame('act04', l, 54 + l, { cinemaBars: false })", [14.0 + f / 24.0])
            _ = pg.screenshot(type="jpeg", quality=94)
        dt = time.time() - t0
        b.close()
    per_frame = dt / 12.0
    est_2workers_min = (2472 * per_frame / 2.0) / 60.0
    print(f"4K_BENCHMARK: 12 frames in {dt:.2f}s ({per_frame:.3f}s/frame), est 2-worker full 2472 frames: {est_2workers_min:.1f} min")


def render_one_act(args):
    act, port, w, h, out_dir, subframes, force = args
    aid = act["id"]
    out_mp4 = out_dir / f"{aid}.mp4"
    if out_mp4.exists() and out_mp4.stat().st_size > 120_000 and not force:
        print(f"[SKIP] {aid} ({out_mp4.stat().st_size // 1024} KB)")
        return aid

    dur = act["renderEnd"] - act["start"]
    n_frames = int(round(dur * FPS))
    url = f"http://127.0.0.1:{port}/engine/index.html?act={aid}"
    t0 = time.time()

    ff_cmd = [
        FFMPEG_EXE, "-y", "-hide_banner", "-loglevel", "error",
        "-f", "image2pipe", "-vcodec", "mjpeg", "-r", str(FPS), "-i", "-",
        "-c:v", "libx264", "-preset", "fast", "-crf", "12", "-pix_fmt", "yuv420p",
        "-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709",
        str(out_mp4),
    ]
    ff = subprocess.Popen(ff_cmd, stdin=subprocess.PIPE)

    # 仅高速运动幕 (act02, act04) 开启快门子帧运动模糊
    use_sub = subframes if aid in ("act02", "act04") else 1

    with sync_playwright() as p:
        b = p.chromium.launch(
            headless=True, channel="chrome",
            args=["--use-gl=angle", "--use-angle=d3d11", "--enable-webgl", "--ignore-gpu-blocklist"],
        )
        pg = b.new_page(viewport={"width": w, "height": h}, device_scale_factor=1.0)
        pg.goto(url, wait_until="networkidle")
        pg.wait_for_function("() => window.CinemaV2 && window.CinemaV2.ready === true", timeout=90000)
        if w != 1920 or h != 1080:
            pg.evaluate("([ww, hh]) => window.CinemaV2.setViewport(ww, hh)", [w, h])

        for f in range(n_frames):
            if use_sub <= 1:
                lt = f / FPS
                pg.evaluate("([a, l, g]) => window.CinemaV2.renderFrame(a, l, g, { cinemaBars: false })", [aid, lt, act["start"] + lt])
                ff.stdin.write(pg.screenshot(type="jpeg", quality=96))
            else:
                acc = None
                for s in range(use_sub):
                    lt = (f + (s / use_sub) * 0.5) / FPS  # 180度快门模拟
                    pg.evaluate("([a, l, g]) => window.CinemaV2.renderFrame(a, l, g, { cinemaBars: false })", [aid, lt, act["start"] + lt])
                    arr = np.asarray(Image.open(io.BytesIO(pg.screenshot(type="jpeg", quality=96))), dtype=np.float32)
                    acc = arr if acc is None else (acc + arr)
                avg = Image.fromarray(np.clip(acc / use_sub, 0, 255).astype(np.uint8))
                buf = io.BytesIO()
                avg.save(buf, format="JPEG", quality=96)
                ff.stdin.write(buf.getvalue())
        b.close()

    ff.stdin.close()
    rc = ff.wait()
    if rc != 0:
        raise RuntimeError(f"FFmpeg failed for {aid}")
    print(f"[DONE] {aid} ({w}x{h}, sub={use_sub}): {n_frames} 帧 ({time.time()-t0:.1f}s)")
    return aid


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--quick-check", action="store_true")
    ap.add_argument("--benchmark-4k", action="store_true")
    ap.add_argument("--res", choices=["1080", "4k"], default="1080")
    ap.add_argument("--workers", type=int, default=3)
    ap.add_argument("--subframes", type=int, default=2)
    ap.add_argument("--acts", type=str, default="")
    ap.add_argument("--force", action="store_true")
    args = ap.parse_args()

    httpd, port = start_server()
    try:
        if args.quick_check:
            run_quick_check(port)
            return
        if args.benchmark_4k:
            run_4k_benchmark(port)
            return

        w, h = (3840, 2160) if args.res == "4k" else (1920, 1080)
        out_dir = ROOT / "build" / ("acts_4k" if args.res == "4k" else "acts_1080")
        out_dir.mkdir(parents=True, exist_ok=True)
        sel = set(x.strip() for x in args.acts.split(",") if x.strip())
        tasks = [
            (act, port, w, h, out_dir, args.subframes, args.force)
            for act in TL["acts"]
            if not sel or act["id"] in sel
        ]
        t0 = time.time()
        with concurrent.futures.ThreadPoolExecutor(max_workers=args.workers) as ex:
            list(ex.map(render_one_act, tasks))
        print(f"ALL_ACTS_RENDERED ({args.res}) in {time.time() - t0:.1f}s")
    finally:
        httpd.shutdown()


if __name__ == "__main__":
    main()
