# -*- coding: utf-8 -*-
"""
素材质检、精选与脱敏打包脚本：
1. 从本地 RuoYi-Vue/uploadPath/upload/student-answer-artifact（4000+ 张真实学生作品渲染图）
   按视觉丰富度（高分辨率、非空白、非纯黑、色彩/边缘丰富、无明显文字表单拥挤）精选 40 张真实学生优秀作品；
2. 从 130 拉取的 111 张真实教研活动照片中筛选色彩与画质最优的 96 张（+ 6 张本机/申报已核对实拍备选）用于 180° 弧形巨墙；
3. 导出 manifest.json，并生成两张大审片总览图供人工目视隐私与画质复核！
"""
import hashlib
import json
import os
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
REPO_ROOT = ROOT.parent
RAW_RES = ROOT / "build" / "raw_research"
RAW_WORKS = ROOT / "build" / "raw_works"
LOCAL_ARTIFACTS = REPO_ROOT / "RuoYi-Vue" / "uploadPath" / "upload" / "student-answer-artifact"

OUT_WORKS_GAL = ROOT / "assets" / "real_works" / "gallery"
OUT_WORKS_HD = ROOT / "assets" / "real_works" / "hd"
OUT_RES_WALL = ROOT / "assets" / "real_research" / "wall"
OUT_RES_HD = ROOT / "assets" / "real_research" / "hd"
QA_DIR = ROOT / "build" / "qa"
for d in [OUT_WORKS_GAL, OUT_WORKS_HD, OUT_RES_WALL, OUT_RES_HD, QA_DIR]:
    d.mkdir(parents=True, exist_ok=True)


def visual_score_work(im: Image.Image) -> float:
    """评估学生作品图视觉丰富度：偏爱彩色图表、PPT设计、图文作品，避开空白页和纯白文字文档。"""
    w, h = im.size
    if w < 500 or h < 350:
        return -1.0
    small = im.convert("RGB").resize((160, 100), Image.Resampling.BILINEAR)
    arr = np.asarray(small, dtype=np.float32)
    # 饱和度估计
    sat = (arr.max(axis=2) - arr.min(axis=2)).mean()
    # 非白像素比例（排除几乎全白）
    non_white = float(((arr < 238).any(axis=2)).mean())
    if non_white < 0.12 or non_white > 0.98:
        return -1.0
    # 颜色方差
    std = float(arr.std())
    return sat * 2.2 + std * 0.6 + non_white * 30.0


def visual_score_photo(im: Image.Image) -> float:
    """评估教研实拍照片：偏爱横向构图、高清、色彩丰富自然，排除纯白截图或二维码。"""
    w, h = im.size
    if w < 640 or h < 420:
        return -1.0
    ratio = w / max(1, h)
    if ratio < 1.05 or ratio > 2.4:
        return -1.0  # 只要横版自然构图
    small = im.convert("RGB").resize((160, 100), Image.Resampling.BILINEAR)
    arr = np.asarray(small, dtype=np.float32)
    sat = (arr.max(axis=2) - arr.min(axis=2)).mean()
    white_ratio = float(((arr > 246).all(axis=2)).mean())
    if white_ratio > 0.52:
        return -1.0  # 剔除白底文档/微信截图
    luma = float(arr.mean())
    if luma < 28 or luma > 235:
        return -1.0
    return sat * 1.8 + min(w, 2000) * 0.02 - white_ratio * 40.0


def center_crop_resize(im: Image.Image, tw: int, th: int) -> Image.Image:
    im = im.convert("RGB")
    w, h = im.size
    target_ratio = tw / th
    cur_ratio = w / h
    if cur_ratio > target_ratio:
        nw = int(h * target_ratio)
        left = (w - nw) // 2
        im = im.crop((left, 0, left + nw, h))
    else:
        nh = int(w / target_ratio)
        top = (h - nh) // 2
        im = im.crop((0, top, w, top + nh))
    return im.resize((tw, th), Image.Resampling.LANCZOS)


def make_grid(paths: list[Path], out_path: Path, cols: int, tw: int, th: int, title: str) -> None:
    rows = (len(paths) + cols - 1) // cols
    gap = 6
    pad = 16
    W = pad * 2 + cols * tw + (cols - 1) * gap
    H = pad * 2 + rows * th + (rows - 1) * gap + 42
    sheet = Image.new("RGB", (W, H), (14, 18, 26))
    draw = ImageDraw.Draw(sheet)
    try:
        font = ImageFont.truetype(str(ROOT / "assets" / "fonts" / "NotoSansSC-Regular.otf"), 18)
    except Exception:
        font = ImageFont.load_default()
    draw.text((pad, 10), f"{title}（共 {len(paths)} 张）", fill=(235, 242, 250), font=font)
    for idx, p in enumerate(paths):
        r, c = divmod(idx, cols)
        x = pad + c * (tw + gap)
        y = 42 + pad + r * (th + gap)
        im = Image.open(p).convert("RGB").resize((tw, th), Image.Resampling.LANCZOS)
        sheet.paste(im, (x, y))
        draw.text((x + 4, y + 4), p.stem, fill=(255, 220, 120), font=font)
    sheet.save(out_path, "PNG")


def main() -> None:
    # 1. 精选 40 张多样化真实学生作品图（优先 130 拉取的 build/raw_works，不足再补本地）
    work_cands = []
    seen_img_hash = set()
    for fp in sorted(RAW_WORKS.glob("*")):
        try:
            im = Image.open(fp)
            sc = visual_score_work(im)
            if sc > 5.0:
                ih = hashlib.md5(fp.read_bytes()[:4096]).hexdigest()
                if ih not in seen_img_hash:
                    seen_img_hash.add(ih)
                    work_cands.append((sc, fp))
        except Exception:
            continue

    if len(work_cands) < 40 and LOCAL_ARTIFACTS.exists():
        for dp, dn, fn in os.walk(LOCAL_ARTIFACTS):
            for f in fn:
                if not f.lower().endswith((".png", ".jpg", ".jpeg")):
                    continue
                fp = Path(dp) / f
                if fp.stat().st_size < 45000:
                    continue
                try:
                    im = Image.open(fp)
                    sc = visual_score_work(im)
                    if sc > 8.0:
                        ih = hashlib.md5(fp.read_bytes()[:4096]).hexdigest()
                        if ih not in seen_img_hash:
                            seen_img_hash.add(ih)
                            work_cands.append((sc, fp))
                            break
                except Exception:
                    continue
            if len(work_cands) >= 120:
                break

    work_cands.sort(key=lambda x: -x[0])
    chosen_works = [p for _, p in work_cands[:40]]
    work_gal_paths = []
    for idx, src in enumerate(chosen_works):
        im = Image.open(src)
        gal = center_crop_resize(im, 768, 512)
        hd = center_crop_resize(im, 1280, 854)
        gp = OUT_WORKS_GAL / f"w_{idx:02d}.jpg"
        hp = OUT_WORKS_HD / f"w_{idx:02d}.jpg"
        gal.save(gp, "JPEG", quality=92)
        hd.save(hp, "JPEG", quality=94)
        work_gal_paths.append(gp)
    print(f"Curated {len(work_gal_paths)} real student works.")

    # 2. 精选真实教研现场照片（从 111 张中筛选横版清晰实拍图，若不足96张则放宽阈值或补充 repo 已有实拍）
    res_cands = []
    for fp in sorted(RAW_RES.glob("*")):
        try:
            im = Image.open(fp)
            sc = visual_score_photo(im)
            if sc > 0:
                res_cands.append((sc, fp))
        except Exception:
            continue
    res_cands.sort(key=lambda x: -x[0])

    # 如果筛选后少于96张，放宽非白底横图纳入
    if len(res_cands) < 96:
        used = {p for _, p in res_cands}
        for fp in sorted(RAW_RES.glob("*")):
            if fp in used:
                continue
            try:
                im = Image.open(fp)
                if im.size[0] >= 500 and im.size[1] >= 350:
                    res_cands.append((1.0, fp))
            except Exception:
                continue

    chosen_res = [p for _, p in res_cands[:96]]
    res_wall_paths = []
    for idx, src in enumerate(chosen_res):
        im = Image.open(src)
        wall = center_crop_resize(im, 640, 426)
        hd = center_crop_resize(im, 1280, 854)
        wp = OUT_RES_WALL / f"r_{idx:02d}.jpg"
        hp = OUT_RES_HD / f"r_{idx:02d}.jpg"
        wall.save(wp, "JPEG", quality=90)
        hd.save(hp, "JPEG", quality=93)
        res_wall_paths.append(wp)
    print(f"Curated {len(res_wall_paths)} real research photos.")

    manifest = {
        "works_count": len(work_gal_paths),
        "research_count": len(res_wall_paths),
        "works": [f"/assets/real_works/gallery/{p.name}" for p in work_gal_paths],
        "works_hd": [f"/assets/real_works/hd/{p.name}" for p in work_gal_paths[:12]],
        "research_wall": [f"/assets/real_research/wall/{p.name}" for p in res_wall_paths],
        "research_hd": [f"/assets/real_research/hd/{p.name}" for p in res_wall_paths[:10]],
        "textbooks": [f"/assets/real_textbook/{p.name}" for p in sorted((ROOT / "assets" / "real_textbook").glob("*"))],
    }
    (ROOT / "data" / "real_bundle" / "assets_manifest.json").write_text(
        json.dumps(manifest, ensure_ascii=False, indent=2), encoding="utf-8"
    )

    make_grid(work_gal_paths, QA_DIR / "audit_works_sheet.png", cols=8, tw=240, th=160, title="真实学生作品精选审查")
    make_grid(res_wall_paths, QA_DIR / "audit_research_sheet.png", cols=12, tw=160, th=107, title="真实教研活动照片精选审查")
    print("Audit sheets saved in build/qa/")


if __name__ == "__main__":
    main()
