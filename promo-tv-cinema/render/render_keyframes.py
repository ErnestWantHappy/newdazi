# -*- coding: utf-8 -*-
"""
阶段 1：RTX 4060 WebGL2 硬件加速超采样渲染 4 张 1080p 电影关键帧 + 总览对照图 + 宽银幕预览
"""
import functools
import http.server
import json
import socketserver
import threading
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont
from playwright.sync_api import sync_playwright

ROOT = Path(__file__).resolve().parent.parent
TIMELINE = json.loads((ROOT / "timeline.json").read_text(encoding="utf-8"))
BUILD_FRAMES = ROOT / "build" / "frames"
OUT_DIR = ROOT.parent / "宣传片_电视广告大片" / "阶段1_样片验收"
BUILD_FRAMES.mkdir(parents=True, exist_ok=True)
OUT_DIR.mkdir(parents=True, exist_ok=True)

TARGETS = [
    ("shot01", "01_晨光教室开场_1080p.png", False),
    ("shot03", "02_电子教材与智能学伴_1080p.png", False),
    ("shot05", "03_Python与画程流程图_1080p.png", False),
    ("shot09", "04_帆船启航品牌落版_1080p.png", False),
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


def make_contact_sheet(image_paths: list[Path], out_path: Path) -> None:
    tile_w, tile_h = 960, 540
    gap = 20
    pad = 24
    W = pad * 2 + tile_w * 2 + gap
    H = pad * 2 + tile_h * 2 + gap + 48
    sheet = Image.new("RGB", (W, H), (14, 18, 26))
    draw = ImageDraw.Draw(sheet)

    try:
        font = ImageFont.truetype(str(ROOT / "assets" / "fonts" / "NotoSansSC-Regular.otf"), 20)
    except Exception:
        font = ImageFont.load_default()

    draw.text((pad, 14), "《光落之处，皆有回响》阶段 1 · 4 镜电影关键帧总览（1920×1080 超采样成片）", fill=(230, 238, 248), font=font)

    coords = [
        (pad, 48 + pad),
        (pad + tile_w + gap, 48 + pad),
        (pad, 48 + pad + tile_h + gap),
        (pad + tile_w + gap, 48 + pad + tile_h + gap),
    ]
    for p, (x, y) in zip(image_paths, coords):
        im = Image.open(p).convert("RGB").resize((tile_w, tile_h), Image.Resampling.LANCZOS)
        sheet.paste(im, (x, y))

    sheet.save(out_path, "PNG")


def main() -> None:
    httpd, port = start_server()
    url = f"http://127.0.0.1:{port}/engine/index.html"
    console_errors = []
    page_errors = []

    with sync_playwright() as p:
        browser = p.chromium.launch(
            headless=True,
            channel="chrome",
            args=[
                "--use-gl=angle",
                "--use-angle=d3d11",
                "--enable-webgl",
                "--ignore-gpu-blocklist",
            ],
        )
        # 1.5x 超采样（2880x1620）后用 Lanczos 高质量缩回 1920x1080
        context = browser.new_context(
            viewport={"width": 1920, "height": 1080},
            device_scale_factor=1.5,
        )
        page = context.new_page()
        page.on("console", lambda msg: console_errors.append(msg.text) if msg.type == "error" else None)
        page.on("pageerror", lambda err: page_errors.append(str(err)))

        page.goto(url, wait_until="networkidle")
        page.wait_for_function("() => window.CinemaStage && window.CinemaStage.ready === true", timeout=60000)

        gpu_info = page.evaluate("""() => {
            const c = document.getElementById('webgl-stage');
            const gl = c.getContext('webgl2') || c.getContext('webgl');
            const ext = gl ? gl.getExtension('WEBGL_debug_renderer_info') : null;
            return ext ? gl.getParameter(ext.UNMASKED_RENDERER_WEBGL) : 'unknown';
        }""")
        print("GPU_RENDERER:", gpu_info)

        rendered_paths = []
        sample_times = TIMELINE["sampleTimes"]

        for shot_id, filename, use_bars in TARGETS:
            st = sample_times[shot_id]
            page.evaluate(
                "([sid, lt, gt, bars]) => window.CinemaStage.renderFrame(sid, lt, gt, { cinemaBars: bars })",
                [shot_id, st["localT"], st["globalT"], use_bars],
            )
            page.wait_for_timeout(120)

            hi_path = BUILD_FRAMES / f"hi_{filename}"
            out_path = OUT_DIR / filename
            page.screenshot(path=str(hi_path))

            im = Image.open(hi_path).convert("RGB")
            if im.size != (1920, 1080):
                im = im.resize((1920, 1080), Image.Resampling.LANCZOS)
            im.save(out_path, "PNG")
            rendered_paths.append(out_path)
            print("RENDERED:", out_path)

        # 额外输出 1 张 2.39:1 宽银幕电影遮幅效果预览（以镜05为例）
        st5 = sample_times["shot05"]
        page.evaluate(
            "([sid, lt, gt]) => window.CinemaStage.renderFrame(sid, lt, gt, { cinemaBars: true })",
            ["shot05", st5["localT"], st5["globalT"]],
        )
        page.wait_for_timeout(120)
        hi_bar = BUILD_FRAMES / "hi_scope_shot05.png"
        out_bar = OUT_DIR / "宽银幕比例预览_镜05.png"
        page.screenshot(path=str(hi_bar))
        im_bar = Image.open(hi_bar).convert("RGB").resize((1920, 1080), Image.Resampling.LANCZOS)
        im_bar.save(out_bar, "PNG")
        print("RENDERED_SCOPE:", out_bar)

        browser.close()

    httpd.shutdown()

    sheet_path = OUT_DIR / "四镜总览对照图.png"
    make_contact_sheet(rendered_paths, sheet_path)
    print("CONTACT_SHEET:", sheet_path)
    print("CONSOLE_ERRORS:", len(console_errors), console_errors)
    print("PAGE_ERRORS:", len(page_errors), page_errors)

    meta = {
        "gpu_renderer": gpu_info,
        "console_errors": console_errors,
        "page_errors": page_errors,
        "frames": [str(p) for p in rendered_paths],
    }
    (ROOT / "build" / "logs" / "phase1_render_meta.json").write_text(
        json.dumps(meta, ensure_ascii=False, indent=2), encoding="utf-8"
    )
    if console_errors or page_errors:
        raise SystemExit(1)


if __name__ == "__main__":
    main()
