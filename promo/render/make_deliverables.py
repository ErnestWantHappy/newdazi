# -*- coding: utf-8 -*-
"""Build the SRT transcript and (optionally) the cover image."""
import json
import os
import subprocess
import sys

PROMO = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


def ts(seconds):
    ms = int(round(seconds * 1000))
    h, ms = divmod(ms, 3600000)
    m, ms = divmod(ms, 60000)
    s, ms = divmod(ms, 1000)
    return '%02d:%02d:%02d,%03d' % (h, m, s, ms)


def main():
    with open(os.path.join(PROMO, 'timeline.json'), 'r', encoding='utf-8') as fh:
        timeline = json.load(fh)
    with open(os.path.join(PROMO, 'build', 'audio', 'report.json'), 'r', encoding='utf-8') as fh:
        report = json.load(fh)
    ends = {n['id']: n['end'] for n in report['narration']}
    lines = []
    for i, n in enumerate(timeline['narration'], 1):
        end = ends.get(n['id'], n['start'] + 3.0)
        lines.append('%d\n%s --> %s\n%s\n' % (i, ts(n['start']), ts(end), n['text']))
    out = os.path.join(PROMO, 'build', '宣传片.srt')
    with open(out, 'w', encoding='utf-8-sig', newline='\r\n') as fh:
        fh.write('\n'.join(lines))
    print('srt ->', out)

    if len(sys.argv) > 3 and sys.argv[1] == '--cover':
        video = sys.argv[2]
        cover = sys.argv[3]
        ffmpeg = sys.argv[4] if len(sys.argv) > 4 else 'ffmpeg'
        at = sys.argv[5] if len(sys.argv) > 5 else '58.0'
        cmd = [ffmpeg, '-y', '-hide_banner', '-loglevel', 'error',
               '-ss', at, '-i', video, '-frames:v', '1', cover]
        subprocess.run(cmd, check=True)
        print('cover ->', cover)


if __name__ == '__main__':
    main()
