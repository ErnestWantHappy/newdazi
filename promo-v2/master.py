import hashlib
import json
import re
import subprocess
import sys
from pathlib import Path

import cv2
import imageio_ffmpeg
import numpy as np
import soundfile as sf

from review import base, build, sheet, timeline


delivery = base / 'delivery'
ffmpeg = imageio_ffmpeg.get_ffmpeg_exe()
fps = timeline['fps']
duration = timeline['duration']
versions = {3840: '4K', 1920: '1080p'}


def require(condition, reason):
    if not condition:
        raise ValueError(reason)


def digest(path):
    result = hashlib.sha256()
    with path.open('rb') as stream:
        for block in iter(lambda: stream.read(2**20), b''):
            result.update(block)
    return result.hexdigest()


def read_json(path):
    return json.loads(path.read_text(encoding='utf-8'))


def write_json(path, obj):
    path.write_text(json.dumps(obj, ensure_ascii=False, indent=2), encoding='utf-8')


def movie(width):
    return delivery / f'看见成长_第二版_内部审片_{versions[width]}.mp4'


def run_ffmpeg(args, timeout=360, info=False):
    result = subprocess.run([ffmpeg, '-nostdin', '-hide_banner', '-nostats', '-loglevel',
                             'info' if info else 'error', '-xerror', '-y', *map(str, args)],
                            capture_output=True, timeout=timeout)
    report = result.stderr.decode('utf-8', errors='replace')
    require(result.returncode == 0, report[-1400:])
    return report


def sources():
    facts = read_json(base / 'assets/facts.json')
    stills = base / 'assets/stills'
    photos = read_json(stills / 'manifest.json')
    require(len(photos) == len({item['sha256'] for item in photos}) == 51, '照片数或去重不符')
    for index, item in enumerate(photos):
        require(item['src'] == f'p{index:02}.jpg' and digest(stills / item['src']) == item['sha256'], index)
    require(sorted(item['hero'] for item in photos if item['hero'] >= 0) == [0, 1, 2], '特写不符')
    require(sum(facts['attempts'].values()) == facts['retried'] == 59 and facts['attempts']['2'] == 32, '重试口径不符')
    require(sum(facts['bins']) == facts['total'] == 45 and facts['graded'] == [45, 45], '课堂口径不符')
    require(facts['bins'][5:7] == [14, 14], '一分钟分布不符')
    require(len(read_json(base / 'assets/flow.json')) == 5, '流程图份数不符')
    lessons = read_json(base / 'assets/cases.json')['lessons']
    require(len(lessons) == 3 and sum(len(lesson['resources']) for lesson in lessons) == facts['resources'] == 17, '课例不符')
    evidence = read_json(build / 'verified.json')
    require(all(evidence['checks'].get(name) is True for name in ('archive_art', 'flow', 'retry', 'classroom', 'cases')), '缺少核验')
    require(evidence['live_retry'] == facts['attempts'], '明细与汇总不符')
    timing = read_json(build / 'voice-timing.json')
    require(len(timing) == len(timeline['cues']), '旁白数不符')
    for (start, end, words), (onset, stop, speed) in zip(timeline['cues'], timing):
        require(start <= onset < stop <= end + .01, words)
    audio = sf.info(build / 'mix.wav')
    require((audio.frames, audio.samplerate, audio.channels) == (48000 * duration, 48000, 2), '混音规格不符')
    print('检查通过', len(photos), '张脱敏照片', len(timing), '句配音', duration, '秒')


def segment_list():
    entries = []
    expected_start = 0
    for shot in timeline['shots']:
        name = shot['id']
        require(re.fullmatch('[a-z]+', name) and shot['start'] == expected_start, name)
        expected_start = shot['end']
        folder = 'finale' if name == 'matrix' else 'uhd'
        path = build / folder / f'{name}.mp4'
        require(path.is_file(), str(path))
        media = cv2.VideoCapture(str(path))
        actual = [round(media.get(prop), 4) for prop in (cv2.CAP_PROP_FRAME_WIDTH, cv2.CAP_PROP_FRAME_HEIGHT, cv2.CAP_PROP_FPS, cv2.CAP_PROP_FRAME_COUNT)]
        media.release()
        expected = (shot['end'] - shot['start']) * fps
        require(actual == [3840, 2160, fps, expected], (name, actual))
        print(folder, name, expected)
        entries.append(f"file '{folder}/{name}.mp4'\n")
    require(expected_start == duration, '时间线长度不符')
    playlist = build / 'segments.ffconcat'
    playlist.write_text('ffconcat version 1.0\n' + ''.join(entries), encoding='ascii')
    return playlist


def encode():
    sources()
    delivery.mkdir(exist_ok=True)
    playlist = segment_list()
    meta = ['-map_metadata', '-1', '-metadata', 'title=看见成长 · 第二版 · 内部审片',
            '-metadata', 'comment=仅供内部审看，待核实对外宣传授权', '-movflags', '+faststart']
    for width in versions:
        temp = build / f'master-{width}.mp4'
        if width == 3840:
            args = ['-f', 'concat', '-safe', '1', '-i', playlist, '-i', build / 'mix.wav',
                    '-map', '0:v:0', '-map', '1:a:0', '-c:v', 'copy', '-c:a', 'aac', '-b:a', '320k', '-ar', '48000']
        else:
            args = ['-threads', '6', '-i', movie(3840), '-map', '0:v:0', '-map', '0:a:0',
                    '-vf', 'scale=1920:1080:flags=lanczos+accurate_rnd+full_chroma_int,setsar=1',
                    '-c:v', 'libx264', '-threads', '8', '-preset', 'fast', '-crf', '16', '-g', '50',
                    '-pix_fmt', 'yuv420p', '-colorspace', 'bt709', '-color_primaries', 'bt709', '-color_trc', 'bt709', '-c:a', 'copy']
        run_ffmpeg([*args, *meta, temp], timeout=630)
        temp.replace(movie(width))
        print('输出', width, movie(width).stat().st_size)


def audio_check(path):
    output = run_ffmpeg(['-i', path, '-map', '0:a:0', '-af', 'loudnorm=I=-16:TP=-1.5:LRA=12:print_format=json',
                         '-f', 'null', '-'], timeout=95, info=True)
    require('48000 Hz, stereo' in output and 'bt709' in output and 'yuv420p' in output, output[:850])
    measures = json.loads(output[output.rindex('{'):output.rindex('}') + 1])
    loudness, peak = float(measures['input_i']), float(measures['input_tp'])
    require(-18 < loudness < -14 and peak < -1, (loudness, peak))
    audio_path = build / 'decoded.wav'
    run_ffmpeg(['-i', path, '-map', '0:a:0', '-c:a', 'pcm_f32le', audio_path], timeout=60)
    wave, rate = sf.read(audio_path, dtype='float32')
    original, native = sf.read(build / 'mix.wav', dtype='float32')
    require(rate == native and abs(len(wave) - len(original)) < 1025, len(wave))
    samples = min(len(wave), len(original))
    match = float(np.corrcoef(wave[:samples:12, 0], original[:samples:12, 0])[0, 1])
    require(match > .97, ('音轨对齐异常', match))
    return dict(lufs=loudness, true_peak=peak, lra=float(measures['input_lra']), correlation=round(match, 5), samples=len(wave))


def inspect(width):
    path = movie(width)
    audio = audio_check(path)
    print(versions[width], audio)
    media = cv2.VideoCapture(str(path))
    require(media.isOpened() and media.get(cv2.CAP_PROP_FPS) == fps, '无法打开或帧率错误')
    require(media.get(cv2.CAP_PROP_FRAME_WIDTH) == width and media.get(cv2.CAP_PROP_FRAME_HEIGHT) == width*9//16, '分辨率不符')
    data = []
    cuts = {shot['start']*fps for shot in timeline['shots']}
    selected = [2, 6, 10, 14, 19, 23, 27, 29, 31, 34, 40, 44, 47, 51, 55, 59, 63, 67, 70, 73, 77, 81, 84, 87, 90, 91, 93, 95, 98, 100, 102, 103, 104, 105, 107, 108, 108.5, 109, 110, 111, 113, 115]
    picks = {round(stamp*fps) for stamp in selected}
    frames = []
    previous = None
    count = 0
    while True:
        success, frame = media.read()
        if not success:
            break
        small = cv2.resize(frame, (192, 108), interpolation=cv2.INTER_LINEAR)
        gray = cv2.cvtColor(small, cv2.COLOR_BGR2GRAY)
        change = np.mean(cv2.absdiff(previous, gray)) if previous is not None else 0
        data.append((float(gray.mean()), float(gray.std()), float(change)))
        previous = gray
        if count in picks:
            frames.append((round(count/fps, 2), cv2.resize(frame, (480, 270), interpolation=cv2.INTER_AREA)))
        if width == 3840 and count == 105*fps:
            encoded, image = cv2.imencode('.jpg', frame, [cv2.IMWRITE_JPEG_QUALITY, 95])
            require(encoded, '封面写入失败')
            (delivery / '教研影像墙_内部审片.jpg').write_bytes(image.tobytes())
        count += 1
        if count % 500 == 0:
            print(width, count, 'frames')
    media.release()
    require(count == duration * fps, (width, count))
    values = np.array(data)
    blank = np.where((values[:, 0] < 3) | (values[:, 0] > 252) | (values[:, 1] < 1))[0].tolist()
    still = []
    start = 0
    for index, delta in enumerate(values[:, 2]):
        if delta >= .35 or index in cuts or index == count - 1:
            if index - start > fps:
                still.append([round(start/fps, 2), round(index/fps, 2)])
            start = index
    jumps = [(round(index/fps, 2), round(float(values[index, 2]), 2)) for index in np.argsort(values[:, 2])[::-1] if index not in cuts][:10]
    require(not blank, ('异常空帧', blank[:10]))
    for offset in range(0, len(frames), 21):
        sheet(frames[offset:offset+21], f'qc-{width}-{offset//21}', 3, 480)
    stats = dict(width=width, height=width*9//16, frames=count, fps=fps, seconds=count/fps,
                 blank=blank, low_motion=still, changes=jumps, audio=audio, bytes=path.stat().st_size, sha256=digest(path))
    write_json(build / f'qc-{width}.json', stats)
    print(versions[width], count, '空帧', len(blank), '低运动区间', still, '最大变化', jumps[:4])
    return stats


if __name__ == '__main__':
    mode = sys.argv[1] if len(sys.argv) > 1 else 'all'
    require(mode in ('all', 'check', 'encode', 'qc', 'hd', 'uhd'), mode)
    if mode == 'check':
        sources()
    if mode in ('all', 'encode'):
        encode()
    if mode in ('all', 'qc', 'hd'):
        inspect(1920)
    if mode in ('all', 'qc', 'uhd'):
        inspect(3840)
