# -*- coding: utf-8 -*-
"""Prepare promo assets: copy the verified screenshots and trace the logo outline.

Usage: python promo/tools/prep_assets.py
Input: promo/assets/ui/image1..6.png (extracted from the application document) and the app logo.
Output: promo/assets/ui/ui_*.png, promo/assets/logo/logo.png, promo/assets/logo/logo_paths.json

image4.png (question bank) is deliberately NOT used in the film because it shows
real teacher names; the film only uses screenshots without personal names.
"""
import json
import os
import shutil

import cv2
import numpy as np
from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
UI = os.path.join(ROOT, 'promo', 'assets', 'ui')
LOGO_DIR = os.path.join(ROOT, 'promo', 'assets', 'logo')
os.makedirs(LOGO_DIR, exist_ok=True)


def prep_logo():
    src = os.path.join(ROOT, 'RuoYi-Vue3', 'src', 'assets', 'logo', 'logo.png')
    img = Image.open(src).convert('RGBA')
    arr = np.array(img)
    if arr[0, 0, 3] > 0:
        # Opaque white background: make near-white pixels transparent.
        whiteness = arr[:, :, :3].astype(np.int32).min(axis=2)
        alpha = np.clip((250 - whiteness) * 12, 0, 255).astype(np.uint8)
        arr[:, :, 3] = np.minimum(arr[:, :, 3], alpha)
        img = Image.fromarray(arr, 'RGBA')
    img.save(os.path.join(LOGO_DIR, 'logo.png'))

    alpha = np.array(img)[:, :, 3]
    blur = cv2.GaussianBlur(alpha, (0, 0), 2.0)
    _, binary = cv2.threshold(blur, 110, 255, cv2.THRESH_BINARY)
    contours, _ = cv2.findContours(binary, cv2.RETR_LIST, cv2.CHAIN_APPROX_NONE)
    paths = []
    for contour in contours:
        area = cv2.contourArea(contour)
        if area < 350:
            continue
        approx = cv2.approxPolyDP(contour, 1.1, True)
        pts = approx.reshape(-1, 2)
        if len(pts) < 3:
            continue
        length = float(cv2.arcLength(approx, True))
        paths.append({'points': pts.tolist(), 'length': round(length, 1), 'area': round(float(area), 1)})
    paths.sort(key=lambda p: -p['area'])
    payload = {'width': img.size[0], 'height': img.size[1], 'paths': paths}
    with open(os.path.join(LOGO_DIR, 'logo_paths.json'), 'w', encoding='utf-8') as fh:
        json.dump(payload, fh)
    with open(os.path.join(LOGO_DIR, 'logo_paths.js'), 'w', encoding='utf-8') as fh:
        fh.write('window.LOGO_PATHS = ')
        json.dump(payload, fh, separators=(',', ':'))
        fh.write(';\n')
    return img.size, len(paths)


def main():
    for src_name, dst_name in [('image1.png', 'ui_overview.png'), ('image2.png', 'ui_exam.png'),
                              ('image3.png', 'ui_teacher.png'), ('image5.png', 'ui_books.png')]:
        shutil.copyfile(os.path.join(UI, src_name), os.path.join(UI, dst_name))
    # The research page mentions a real teacher in the second notice: keep only the
    # header and the first notice.
    research = Image.open(os.path.join(UI, 'image6.png')).convert('RGB')
    research.crop((0, 0, research.size[0], 520)).save(os.path.join(UI, 'ui_research.png'))
    size, count = prep_logo()
    print('logo size:', size, 'contour paths:', count)
    print('assets written to', UI)


if __name__ == '__main__':
    main()
