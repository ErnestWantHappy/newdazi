import hashlib
import json
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

import numpy as np
import soundfile as sf
from scipy.signal import resample_poly

from master import base, build, delivery, digest, movie, read_json, require, sources, timeline, versions, write_json
from screening import screening


def photo_index():
    catalog = read_json(build / 'catalog.json')
    chosen = read_json(build / 'chosen.json')
    photos = read_json(base / 'assets/stills/manifest.json')
    require(len({row['hash'] for row in catalog}) == len(catalog) == 76, '原始目录有重复')
    require(len({row[1] for row in chosen}) == len(chosen) == len(photos) == 51, '选片重复')
    topics = {}
    for index, serial, width, count, topic in chosen:
        photo, original = photos[index], catalog[serial]
        require(original['topic'] == topic and original['serial'] == serial, '主题与选片不符')
        require(photo['month'] == original['month'] and isinstance(topic, int), '选片月份不符')
        topics[photo['src']] = topic
    write_json(build / 'topics.json', topics)
    return screening()


def voice_alignment():
    narrator, rate = sf.read(build / 'narrator.wav', dtype='float32')
    audio, mix_rate = sf.read(build / 'decoded.wav', dtype='float32')
    require(mix_rate == rate * 2 == 48000 and audio.shape[1] == 2, '音轨规格有误')
    mono = resample_poly(audio.mean(axis=1), 1, 2)
    cues = read_json(build / 'voice-timing.json')
    ratios = read_json(build / 'balance.json')
    require(len(ratios) == len(cues) == len(timeline['cues']), '旁白数量有误')
    correlations = []
    for index, (start, end, speed) in enumerate(cues):
        region = slice(round(start * rate), round(end * rate))
        value = float(np.corrcoef(narrator[region], mono[region])[0, 1])
        require(value > .82, f'第 {index + 1} 句需排查')
        correlations.append(round(value, 4))
    print('旁白位置核对', len(cues), '最低相关系数', min(correlations), '最低对白相对配乐分贝', min(ratios))
    return correlations


def render_inputs():
    files = ['README.md', 'stage.html', 'timeline.json', 'package.json', 'requirements.txt',
             'film.js', 'matrix.js', 'optics.js', 'review.py', 'master.py', 'render.mjs',
             'run.ps1', 'score.py', 'narrate.py', 'screening.py', 'screening.html', 'playback.mjs']
    files += ['assets/' + name + '.json' for name in ['action', 'facts', 'flow', 'cases']]
    files += [f'assets/{kind}{index}.png' for kind in ['editor', 'panel'] for index in range(3)]
    files += ['assets/brand/logo.png', 'assets/licenses/OFL.txt', 'assets/stills/manifest.json',
              'assets/fonts/NotoSerifSC-Light.otf', 'assets/fonts/NotoSansSC-Light.otf',
              'assets/fonts/NotoSansSC-Regular.otf']
    files += [f'assets/stills/p{index:02}.jpg' for index in range(51)]
    files += ['build/' + name for name in ['verified.json', 'balance.json', 'voice-timing.json',
              'narrator.wav', 'score.wav', 'mix.wav', 'qc-1920.json', 'qc-3840.json', 'topics.json',
              'voice-review.json', 'playback.json', 'uhd-playback.json']]
    for name in files:
        path = base / name
        require(path.resolve() == path and path.is_file(), name)
        if path.suffix in ('.md', '.py', '.js', '.mjs', '.json', '.html', '.ps1'):
            text = path.read_text(encoding='utf-8')
            text = re.sub(r'"[a-f0-9]{64}"', '"digest"', text)
            require(not re.search(r'(?i)secrets\.local|(?:password|authorization|cookie)\s*[:=]|10\.52\.|(?<!\d)1[3-9]\d{9}(?!\d)', text), name)
        if path.suffix == '.jpg':
            require(b'Exif\x00\x00' not in path.read_bytes(), '拍摄元数据未去除')
    return files


def replay(archive):
    with tempfile.TemporaryDirectory(dir=build, prefix='replay-') as folder:
        root = Path(folder)
        archive.extractall(root)
        for library, fallback in [('playwright', 'RuoYi-Vue3'), ('playwright-core', 'RuoYi-Vue3'), ('three', 'promo-cinematic')]:
            relative = Path('node_modules') / library
            origin = base / relative if (base / relative).exists() else base.parent / fallback / relative
            shutil.copytree(origin, root / relative)
        subprocess.run([sys.executable, '-X', 'utf8', 'master.py', 'check'], cwd=root, check=True, timeout=60)
        subprocess.run([sys.executable, '-X', 'utf8', 'screening.py'], cwd=root, check=True, timeout=40)
        page = '内部审片与选片索引.html'
        require(digest(root / 'delivery' / page) == digest(delivery / page), '审片页复现不一致')
        stamps = '15,33,42,59,73,85,95,105,109.6,115'
        subprocess.run(['node', 'render.mjs', 'stills', '1280', stamps], cwd=root, check=True, timeout=120)
        for stamp in stamps.split(','):
            require((root / 'build/stills' / (stamp + '.jpg')).stat().st_size > 8000, stamp)
        print('独立解包复现通过', stamps)


def package():
    sources()
    page = photo_index()
    correlations = voice_alignment()
    playback = read_json(build / 'playback.json')
    require(playback['realtime']['ended'] and playback['realtime']['frames'] == 2925, '未验证全片播放')
    require(playback['uhdPlayedFrom'] == 83 and playback['photos'] == 51 and playback['themes'] == 8, '选片播放范围有误')
    uhd = read_json(build / 'uhd-playback.json')
    require(uhd['uhdPlayedFrom'] == 0 and uhd['realtime']['ended'] and uhd['realtime']['width'] == 3840, '4K 播放记录不全')
    voices = read_json(build / 'voice-review.json')
    require([(source, index, words) for source, index, words, actual in voices if actual] == [
        (name, index, cue[2]) for name in ('decoded', 'narrator') for index, cue in enumerate(timeline['cues'])
    ], '语音检验记录和时间线不符')
    files = render_inputs()
    results = [read_json(build / f'qc-{width}.json') for width in versions]
    for width, result in zip(versions, results):
        require(result['sha256'] == digest(movie(width)) and not result['blank'], '成片与验收记录不一致')
        require(result['frames'] == 2925 and result['width'] == width, '规格不符')
    photos = read_json(build / 'inspected.json')
    require(len(photos) == 51 and not any(item['qr'] for item in photos), '选片复核待查')
    flagged = [item['index'] for item in photos if item['faces']]
    print('检测器提示复看', flagged)
    names = {name: digest(base / name) for name in files}
    record = {'files': names, 'narration_match': correlations, 'review_photo_indices': flagged}
    project = delivery / '看见成长_第二版_离线工程_内部审片.zip'
    temp = build / 'package.part.zip'
    with zipfile.ZipFile(temp, 'w', compression=zipfile.ZIP_DEFLATED, compresslevel=4) as archive:
        for name in files:
            archive.write(base / name, name)
        archive.writestr('manifest.json', json.dumps(record, ensure_ascii=False, indent=2))
    with zipfile.ZipFile(temp) as archive:
        require(set(archive.namelist()) == set(files) | {'manifest.json'}, '包文件范围有误')
        for name, expected in names.items():
            require(hashlib.sha256(archive.read(name)).hexdigest() == expected, name)
        replay(archive)
    temp.replace(project)
    outputs = [movie(width) for width in versions] + [project, page, delivery / '教研影像墙_内部审片.jpg', delivery / '简明验收报告.md']
    lines = [f'{digest(path)}  {path.name}' for path in outputs]
    (delivery / 'SHA256.txt').write_text('\n'.join(lines) + '\n', encoding='utf-8')
    print('压缩包文件数', len(files) + 1, '字节', project.stat().st_size)
    print('\n'.join(lines))


if __name__ == '__main__':
    package()
