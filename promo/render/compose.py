# -*- coding: utf-8 -*-
"""Compose the rendered shot clips into the final film.

The capture tool writes every shot with half of each transition as a handle on
both sides. Here the handles are consumed by xfade, so the final duration stays
exactly 60 seconds. The same filter graph handles the preview and the 1080p
master; only the encoding settings differ.
"""
import argparse
import json
import os
import subprocess
import sys

PROMO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def load_timeline():
    with open(os.path.join(PROMO, 'timeline.json'), 'r', encoding='utf-8') as fh:
        return json.load(fh)


def transition_map(timeline):
    result = {}
    prev = None
    for shot in timeline['shots']:
        if prev is not None:
            tr = next((t for t in timeline['transitions'] if t['from'] == prev and t['to'] == shot['id']), None)
            if tr is None:
                raise SystemExit('missing transition %s -> %s' % (prev, shot['id']))
            result[(prev, shot['id'])] = tr
        prev = shot['id']
    return result


def build_filter(timeline, letterbox, out_height=1080):
    shots = timeline['shots']
    trans = transition_map(timeline)
    n = len(shots)
    parts = []
    chain = '0:v'
    for i in range(1, n):
        tr = trans[(shots[i - 1]['id'], shots[i]['id'])]
        dur = float(tr['duration'])
        offset = sum(float(s['end']) - float(s['start']) for s in shots[:i]) - dur / 2.0
        out = 'vx%d' % i
        parts.append('[%s][%d:v]xfade=transition=%s:duration=%.3f:offset=%.3f[%s]' % (
            chain, i, tr['type'], dur, offset, out))
        chain = out
    # Gentle bloom: blur only the highlights and screen them back.
    parts.append('[%s]split=3[base][glow1][glow2]' % chain)
    parts.append("[glow1]gblur=sigma=14,curves=all='0/0 0.30/0.01 0.62/0.42 1/1'[b1]")
    parts.append("[glow2]gblur=sigma=42,curves=all='0/0 0.45/0 0.82/0.42 1/1'[b2]")
    parts.append('[base][b1]blend=all_mode=screen:all_opacity=0.24[m1]')
    parts.append('[m1][b2]blend=all_mode=screen:all_opacity=0.12[bloom]')
    # Teal shadows, warm highlights, soft film curve, vignette and grain.
    # Final shadow lift keeps the classroom, UI text and end card readable on
    # ordinary screens without lifting pure black or flattening the highlights.
    grade = (
        "colorbalance=rs=-0.025:gs=0.005:bs=0.045:rm=0.012:bm=-0.018:rh=0.055:gh=0.018:bh=-0.045,"
        "eq=contrast=1.035:saturation=1.045:gamma=0.995,"
        "curves=master='0/0 0.06/0.052 0.5/0.515 0.93/0.955 1/1',"
        "curves=master='0/0 0.03/0.05 0.10/0.14 0.30/0.38 0.55/0.62 0.82/0.87 1/1',"
        "eq=gamma=1.05,"
        "unsharp=5:5:0.35:3:3:0,"
        "vignette=angle=PI/5.6,"
        "noise=alls=4:allf=t+u"
    )
    parts.append('[bloom]' + grade + '[graded]')
    if letterbox:
        bar = int(round(out_height * 132.0 / 1080.0))
        parts.append('[graded]drawbox=x=0:y=0:w=iw:h=%d:color=black@1:t=fill,'
                     'drawbox=x=0:y=%d:w=iw:h=%d:color=black@1:t=fill[vout]' % (
                         bar, out_height - bar, bar))
    else:
        parts.append('[graded]null[vout]')
    return ';'.join(parts)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--mode', choices=['preview', 'full'], default='full')
    ap.add_argument('--timeline', default=os.path.join(PROMO, 'timeline.json'))
    ap.add_argument('--clip-dir', default='')
    ap.add_argument('--out', required=True)
    ap.add_argument('--audio', default=os.path.join(PROMO, 'build', 'audio', 'mix.wav'))
    ap.add_argument('--ffmpeg', required=True)
    ap.add_argument('--crf', type=int, default=16)
    ap.add_argument('--preset', default='slow')
    ap.add_argument('--letterbox', type=int, default=1)
    ap.add_argument('--preview-width', type=int, default=960)
    args = ap.parse_args()

    with open(args.timeline, 'r', encoding='utf-8') as fh:
        timeline = json.load(fh)
    clip_dir = args.clip_dir or os.path.join(PROMO, 'build', 'clips_' + args.mode)
    clips = []
    for shot in timeline['shots']:
        p = os.path.join(clip_dir, shot['id'] + '.mp4')
        if not os.path.isfile(p) or os.path.getsize(p) < 50000:
            raise SystemExit('missing or too small clip: ' + p)
        clips.append(p)
    if not os.path.isfile(args.audio):
        raise SystemExit('missing audio: ' + args.audio)

    out_height = 1080 if args.mode == 'full' else int(args.preview_width * 9 / 16)
    vf = build_filter(timeline, bool(args.letterbox), out_height)
    cmd = [args.ffmpeg, '-y', '-hide_banner', '-loglevel', 'warning', '-stats']
    for p in clips:
        cmd += ['-i', p]
    cmd += ['-i', args.audio]
    audio_index = len(clips)
    af = '[%d:a]loudnorm=I=-14:TP=-1.5:LRA=11:print_format=summary[aout]' % audio_index
    graph = vf + ';' + af
    cmd += ['-filter_complex', graph, '-map', '[vout]', '-map', '[aout]']
    if args.mode == 'preview':
        cmd += ['-s', '%dx%d' % (args.preview_width, int(args.preview_width * 9 / 16))]
    cmd += ['-c:v', 'libx264', '-preset', args.preset, '-crf', str(args.crf),
            '-profile:v', 'high', '-level', '4.1', '-pix_fmt', 'yuv420p',
            '-color_range', 'tv', '-colorspace', 'bt709',
            '-color_primaries', 'bt709', '-color_trc', 'bt709',
            '-r', str(timeline['fps']), '-g', str(timeline['fps'] * 2),
            '-c:a', 'aac', '-b:a', '320k' if args.mode == 'full' else '192k', '-ar', '48000',
            '-movflags', '+faststart', '-t', str(timeline['duration']), args.out]

    os.makedirs(os.path.dirname(os.path.abspath(args.out)), exist_ok=True)
    print('compose:', args.out)
    print('filter:', graph)
    proc = subprocess.run(cmd, stdout=sys.stdout, stderr=sys.stderr)
    if proc.returncode != 0:
        raise SystemExit('ffmpeg failed with code %d' % proc.returncode)
    size = os.path.getsize(args.out)
    print('done: %s (%.1f MB)' % (args.out, size / 1048576.0))


if __name__ == '__main__':
    main()
