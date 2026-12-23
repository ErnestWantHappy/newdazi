import json
import shutil
import subprocess
from pathlib import Path

import imageio_ffmpeg


ROOT = Path(__file__).resolve().parents[1]
BUILD = ROOT / 'build'
OUT = ROOT.parent / '宣传片_电影广告版'
EXTRA = OUT / '制作附件'
MASTER = OUT / '看见成长_4K.mp4'
HD = OUT / '看见成长_1080p.mp4'
PREVIEW = OUT / '看见成长_预览.mp4'
SAMPLE = EXTRA / '开场样片_12秒.mp4'
SCORE = EXTRA / '看见成长_无旁白配乐与音效.wav'
FFMPEG = imageio_ffmpeg.get_ffmpeg_exe()
TIMELINE = json.loads((ROOT / 'timeline.json').read_text(encoding='utf-8'))
COLOR = ['-colorspace', 'bt709', '-color_primaries', 'bt709', '-color_trc', 'bt709']


def run(*args, timeout=200):
    subprocess.run([FFMPEG, '-hide_banner', '-nostdin', '-v', 'error', '-xerror', '-y', *args], check=True, timeout=timeout)


def measure(source):
    result = subprocess.run([FFMPEG, '-hide_banner', '-nostats', '-i', source, '-vn', '-af', 'loudnorm=I=-16:LRA=9:TP=-1.6:print_format=json', '-f', 'null', '-'], capture_output=True, encoding='utf-8', errors='replace', timeout=35, check=True)
    start = result.stderr.rfind('{', 0, result.stderr.rindex('"input_i"'))
    return json.JSONDecoder().raw_decode(result.stderr, start)[0]


def main():
    EXTRA.mkdir(parents=True, exist_ok=True)
    concat = BUILD / 'master.ffconcat'
    concat.write_text('ffconcat version 1.0\n' + ''.join(f"file full/{shot['id']}.mp4\nduration {shot['end'] - shot['start']}\n" for shot in TIMELINE['shots']), encoding='ascii')
    mix = BUILD / 'mix.wav'
    levels = measure(mix)
    print('mix', levels['input_i'], levels['input_tp'])
    normalization = 'loudnorm=I=-16:LRA=9:TP=-1.6:linear=true:' + ':'.join(f'measured_{field}={levels["input_"+field]}' for field in ['i','lra','tp','thresh']) + ':offset=' + levels['target_offset']
    run('-f','concat','-i',concat,'-i',mix,'-map','0:v:0','-map','1:a:0','-c:v','copy','-af',normalization,'-ar','48000','-c:a','aac','-b:a','256k','-movflags','+faststart',MASTER)
    print('4K', MASTER.stat().st_size)
    run('-i',MASTER,'-filter_complex','[0:v]scale=1920:1080:flags=lanczos,split=2[main][small];[small]scale=960:540:flags=lanczos[low]',
        '-map','[main]','-map','0:a','-c:v','libx264','-threads','7','-preset','veryfast','-crf','16','-profile:v','high','-level:v','4.1','-g','50',*COLOR,'-c:a','copy','-movflags','+faststart',HD,
        '-map','[low]','-map','0:a','-c:v','libx264','-threads','4','-preset','veryfast','-crf','20','-g','50',*COLOR,'-c:a','copy','-movflags','+faststart',PREVIEW)
    print('1080p / 540p',HD.stat().st_size,PREVIEW.stat().st_size)
    run('-i',HD,'-t','12','-af','afade=t=out:st=11.3:d=0.7','-c:v','libx264','-crf','16','-preset','veryfast',*COLOR,'-c:a','aac','-b:a','192k','-movflags','+faststart',SAMPLE)
    for second, target in [(2.2,EXTRA/'01_晨光.jpg'),(9.4,OUT/'看见成长_封面.jpg'),(13.4,EXTRA/'02_教材.jpg'),(73,EXTRA/'03_落版.jpg')]:
        run('-ss',str(second),'-i',MASTER,'-frames:v','1','-vf','scale=in_color_matrix=bt709:out_color_matrix=bt601:out_range=pc','-q:v','1','-update','1',target)
    shutil.copyfile(BUILD / 'captions.srt',OUT/'看见成长_旁白.srt')
    shutil.copyfile(BUILD / 'music.wav',SCORE)
    shutil.copyfile(BUILD / 'voice.wav',EXTRA/'看见成长_独立旁白.wav')
    shutil.copyfile(ROOT/'assets/licenses/OFL.txt',EXTRA/'字体声明.txt')
    print('compose OK')


if __name__ == '__main__':
    main()
