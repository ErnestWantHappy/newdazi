# -*- coding: utf-8 -*-
"""Final video QA: decode, stream specs, loudness, letterbox and contact sheet."""
import argparse
import json
import os
import re
import subprocess

from PIL import Image, ImageDraw, ImageStat
import imageio_ffmpeg


DEFAULT_TIMES = [
    0.5, 2.0, 4.0, 6.5, 9.0, 11.5, 16.0, 21.0, 25.0, 28.0,
    32.0, 35.0, 38.0, 41.0, 44.0, 48.0, 52.0, 56.0, 58.3, 59.5,
]


def run(cmd, timeout=300):
    return subprocess.run(
        cmd, stdout=subprocess.PIPE, stderr=subprocess.PIPE,
        text=True, encoding='utf-8', errors='replace', timeout=timeout,
        check=False,
    )


def probe(ffmpeg, video):
    proc = run([ffmpeg, '-hide_banner', '-i', video])
    text = proc.stderr
    match = re.search(r'Duration: (\d+):(\d+):(\d+(?:\.\d+)?)', text)
    if not match:
        raise SystemExit('cannot read duration:\n' + text[-2000:])
    h, m, s = match.groups()
    duration = int(h) * 3600 + int(m) * 60 + float(s)
    video_width = video_height = fps = None
    video_line = audio_line = None
    for line in text.splitlines():
        if 'Video:' in line and video_width is None:
            video_line = line.strip()
            size = re.search(r',\s*(\d+)x(\d+)(?:[,\s])', line)
            rate = re.search(r'(\d+(?:\.\d+)?) fps', line)
            if size:
                video_width, video_height = int(size.group(1)), int(size.group(2))
            if rate:
                fps = float(rate.group(1))
        if 'Audio:' in line and audio_line is None:
            audio_line = line.strip()
    return {
        'duration_sec': duration,
        'width': video_width,
        'height': video_height,
        'fps': fps,
        'video_stream': video_line,
        'audio_stream': audio_line,
    }


def full_decode(ffmpeg, video):
    cmd = [
        ffmpeg, '-hide_banner', '-v', 'error', '-nostats', '-progress', 'pipe:1',
        '-i', video, '-map', '0:v:0', '-map', '0:a:0', '-f', 'null', 'NUL',
    ]
    proc = run(cmd, timeout=300)
    if proc.returncode != 0:
        raise SystemExit('decode failed:\n' + proc.stderr[-2000:])
    frames = None
    out_time = None
    for line in proc.stdout.splitlines():
        if line.startswith('frame='):
            frames = int(line.split('=', 1)[1])
        elif line.startswith('out_time_us='):
            out_time = int(line.split('=', 1)[1]) / 1e6
    return {'frames': frames, 'decoded_sec': out_time}


def loudness(ffmpeg, video):
    cmd = [
        ffmpeg, '-hide_banner', '-nostats', '-i', video,
        '-map', '0:a:0', '-af', 'ebur128=peak=true', '-f', 'null', 'NUL',
    ]
    proc = run(cmd, timeout=300)
    if proc.returncode != 0:
        raise SystemExit('loudness scan failed:\n' + proc.stderr[-2000:])
    text = proc.stderr
    tail = text[text.rfind('Summary:'):]
    integrated = re.search(r'I:\s*(-?\d+(?:\.\d+)?) LUFS', tail)
    lra = re.search(r'LRA:\s*(-?\d+(?:\.\d+)?) LU', tail)
    peak = re.search(r'Peak:\s*(-?\d+(?:\.\d+)?) dBFS', tail)
    if not (integrated and lra and peak):
        raise SystemExit('cannot parse loudness summary:\n' + tail[-2000:])
    return {
        'integrated_lufs': float(integrated.group(1)),
        'lra_lu': float(lra.group(1)),
        'true_peak_dbfs': float(peak.group(1)),
    }


def extract_frames(ffmpeg, video, out_dir, times):
    os.makedirs(out_dir, exist_ok=True)
    frames = []
    for t in times:
        path = os.path.join(out_dir, 't%05.1f.png' % t)
        cmd = [
            ffmpeg, '-y', '-hide_banner', '-loglevel', 'error',
            '-ss', '%.3f' % t, '-i', video, '-frames:v', '1', path,
        ]
        proc = run(cmd, timeout=60)
        if proc.returncode != 0:
            raise SystemExit('frame extraction failed at %.1fs:\n%s' % (t, proc.stderr[-1000:]))
        frames.append((t, path))
    return frames


def black_band_stats(frames, bar):
    values = []
    for t, path in frames:
        img = Image.open(path).convert('RGB')
        top = img.crop((0, 0, img.width, bar))
        bottom = img.crop((0, img.height - bar, img.width, img.height))
        top_gray = top.convert('L')
        bottom_gray = bottom.convert('L')
        top_stat = ImageStat.Stat(top_gray)
        bottom_stat = ImageStat.Stat(bottom_gray)
        values.append({
            'sec': t,
            'top_mean': round(top_stat.mean[0], 4),
            'bottom_mean': round(bottom_stat.mean[0], 4),
            'top_max': top_gray.getextrema()[1],
            'bottom_max': bottom_gray.getextrema()[1],
        })
    return values


def contact_sheet(frames, out_path, cols=4, thumb_w=480):
    thumb_h = int(thumb_w * 9 / 16)
    row_h = thumb_h + 26
    rows = (len(frames) + cols - 1) // cols
    sheet = Image.new('RGB', (thumb_w * cols, row_h * rows), (8, 8, 8))
    draw = ImageDraw.Draw(sheet)
    for index, (t, path) in enumerate(frames):
        img = Image.open(path).convert('RGB').resize((thumb_w, thumb_h), Image.LANCZOS)
        x = (index % cols) * thumb_w
        y = (index // cols) * row_h
        sheet.paste(img, (x, y))
        draw.text((x + 10, y + thumb_h + 5), '%.1fs' % t, fill=(220, 220, 220))
    sheet.save(out_path, quality=90)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--video', required=True)
    ap.add_argument('--out-dir', required=True)
    ap.add_argument('--letterbox', type=int, default=1)
    ap.add_argument('--contact', type=int, default=1)
    ap.add_argument('--ffmpeg', default='')
    args = ap.parse_args()

    ffmpeg = args.ffmpeg or imageio_ffmpeg.get_ffmpeg_exe()
    os.makedirs(args.out_dir, exist_ok=True)
    report = {
        'video': os.path.abspath(args.video),
        'size_bytes': os.path.getsize(args.video),
        'probe': probe(ffmpeg, args.video),
    }
    report['decode'] = full_decode(ffmpeg, args.video)
    report['loudness'] = loudness(ffmpeg, args.video)
    frames = extract_frames(ffmpeg, args.video, os.path.join(args.out_dir, 'frames'), DEFAULT_TIMES)
    if args.letterbox:
        bar = int(round(report['probe']['height'] * 132.0 / 1080.0))
        report['black_bands'] = black_band_stats(frames, bar)
        report['black_bands_pass'] = all(
            item['top_mean'] < 0.01 and item['bottom_mean'] < 0.01 and
            item['top_max'] < 8 and item['bottom_max'] < 8
            for item in report['black_bands']
        )
    if args.contact:
        path = os.path.join(args.out_dir, 'contact.jpg')
        contact_sheet(frames, path)
        report['contact_sheet'] = path
    report_path = os.path.join(args.out_dir, 'report.json')
    with open(report_path, 'w', encoding='utf-8') as fh:
        json.dump(report, fh, ensure_ascii=False, indent=2)
    print(json.dumps(report, ensure_ascii=False, indent=2))


if __name__ == '__main__':
    main()
