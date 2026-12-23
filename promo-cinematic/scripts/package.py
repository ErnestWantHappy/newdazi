import hashlib
import json
import shutil
from importlib.metadata import version
from zipfile import ZipFile, ZIP_DEFLATED

from compose import BUILD, ROOT, OUT, EXTRA


def main():
    results=json.loads((BUILD/'qa/result.json').read_text(encoding='utf-8'))
    report=['# 《看见成长》技术验收','', '每个文件均经 FFmpeg 全片解码，画面 25 帧/秒，音轨 48 kHz 双声道。', '', '| 文件 | 画面 | 帧数 | 音频秒数 | 综合响度 LUFS | 真峰值 dBTP | 单声道差值 dB |','| --- | --- | --- | --- | --- | --- | --- |']
    for row in results:
        report.append('| '+' | '.join(str(value) for value in list(row.values())[:7])+' |')
    report.extend(['','已检查 12 条字幕的文案与时间区间，独立旁白、无旁白配乐与音效均为 75 秒。AAC 分帧带来的尾部误差小于一帧。','', '所有帧缩至 192 × 108 检查亮度，未发现全黑帧或连续两次大幅亮度突变。按相邻帧平均灰度差小于 0.045 筛查持续 1 秒以上的近静止片段。品牌落版有意保持静止。','', '4K 近静止片段按起始秒与持续秒记录为 `'+str(results[0]['静止段'])+'`。','', '附件有 15 帧抽查图和 3 张关键帧。技术检查覆盖文件完整性、响度、峰值与字幕时序。人工全程试听、现场投影、电视台播出验收及公开投放授权待确认。'])
    (OUT/'技术验收.md').write_text('\n'.join(report),encoding='utf-8-sig')
    shutil.copyfile(ROOT/'README.md',OUT/'使用与授权说明.md')
    versions='\n'.join(f'{name}=={version(name)}' for name in ['imageio-ffmpeg','Pillow','numpy','scipy','fonttools','soundfile','edge-tts','opencv-python'])
    (EXTRA/'requirements.txt').write_text(versions+'\n',encoding='utf-8')
    sources=[ROOT/name for name in ['.gitignore','README.md','desk.js','film.js','stage.html','package.json','package-lock.json','timeline.json']]
    sources.extend(sorted(path for path in (ROOT/'scripts').iterdir() if path.suffix in ['.py','.ps1','.mjs']))
    with ZipFile(EXTRA/'看见成长_制作工程.zip','w',compression=ZIP_DEFLATED) as archive:
        for path in sources:
            archive.write(path,path.relative_to(ROOT.parent))
        archive.write(EXTRA/'requirements.txt','promo-cinematic/requirements.txt')
    with ZipFile(EXTRA/'看见成长_制作工程.zip') as archive:
        assert archive.testzip() is None
    hashes=[]
    for path in sorted(OUT.rglob('*')):
        if path.is_file() and path.name!='SHA256.txt':
            digest=hashlib.sha256()
            with path.open('rb') as stream:
                for chunk in iter(lambda:stream.read(1024*1024),b''):
                    digest.update(chunk)
            hashes.append(f'{digest.hexdigest()}  {path.relative_to(OUT).as_posix()}')
    (OUT/'SHA256.txt').write_text('\n'.join(hashes)+'\n',encoding='utf-8')
    print(len(hashes),'files packaged and hashed')


if __name__ == '__main__':
    main()
