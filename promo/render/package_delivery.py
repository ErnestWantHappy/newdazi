# -*- coding: utf-8 -*-
"""Copy the finished promo into the project-root delivery folder."""
import hashlib
import os
import shutil
import subprocess

import imageio_ffmpeg


ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
BUILD = os.path.join(ROOT, 'promo', 'build')
OUT = os.path.join(ROOT, '宣传片')

FILES = [
    ('master_1080p_letterbox.mp4', '让每一次练习都有回响_60s_1080p.mp4'),
    ('master_1080p_clean.mp4', '让每一次练习都有回响_60s_1080p_无黑边.mp4'),
    ('preview_540p.mp4', '让每一次练习都有回响_预览_540p.mp4'),
    ('宣传片.srt', '让每一次练习都有回响_字幕.srt'),
]


def sha256(path):
    digest = hashlib.sha256()
    with open(path, 'rb') as fh:
        while True:
            chunk = fh.read(1024 * 1024)
            if not chunk:
                break
            digest.update(chunk)
    return digest.hexdigest().upper()


def main():
    os.makedirs(OUT, exist_ok=True)
    copied = []
    for src_name, dst_name in FILES:
        src = os.path.join(BUILD, src_name)
        dst = os.path.join(OUT, dst_name)
        if not os.path.isfile(src) or os.path.getsize(src) == 0:
            raise SystemExit('missing or too small: ' + src)
        shutil.copy2(src, dst)
        copied.append(dst)

    cover = os.path.join(OUT, '让每一次练习都有回响_封面.png')
    ffmpeg = imageio_ffmpeg.get_ffmpeg_exe()
    subprocess.run([
        ffmpeg, '-y', '-hide_banner', '-loglevel', 'error',
        '-ss', '58.3', '-i', os.path.join(BUILD, 'master_1080p_letterbox.mp4'),
        '-frames:v', '1', cover,
    ], check=True)
    copied.append(cover)

    plan_src = os.path.join(ROOT, '宣传片方案.md')
    plan_dst = os.path.join(OUT, '宣传片方案.md')
    shutil.copy2(plan_src, plan_dst)
    copied.append(plan_dst)

    hashes = {os.path.basename(path): sha256(path) for path in copied}
    lines = [
        '# 《让每一次练习，都有回响》交付说明',
        '',
        '## 看哪个',
        '',
        '- 评审、申报、校园大屏：看 `让每一次练习都有回响_60s_1080p.mp4`。',
        '- 需要重新裁切或贴到非 16:9 画面：用 `让每一次练习都有回响_60s_1080p_无黑边.mp4`。',
        '- 只想快速预览：看 `让每一次练习都有回响_预览_540p.mp4`。',
        '- 字幕：`让每一次练习都有回响_字幕.srt`；封面：`让每一次练习都有回响_封面.png`。',
        '',
        '## 规格与验收',
        '',
        '- 60.00 秒、1440 帧、1920×1080、24fps、H.264 High、yuv420p、BT.709。',
        '- AAC 48kHz 立体声；实测 -13.9 LUFS、真峰值 -1.5 dBFS、响度范围 5.8 LU。',
        '- 主片带 2.35:1 电影黑边；20 个时间点抽检，黑边平均亮度低于 0.01/255。',
        '- 两条 1080p 成片均完成全片解码检查，无解码错误。',
        '',
        '## 使用提醒',
        '',
        '- 片中真实界面已脱敏；学生榜为化名和演示分数，不用于对外发布真实成绩。',
        '- 旁白为 Huihui 机器语音，仍有合成味；正式电视投放如需真人质感，应替换旁白后重新混音。',
        '- 本轮未在校园电视墙、教室投影或专业音响上人工完整播放，正式使用前请在现场试播。',
        '- 未提交 Git、未改动正式服务器。',
        '',
        '## 文件校验（SHA-256）',
        '',
    ]
    for name in sorted(hashes):
        lines.append('- `%s`  `%s`' % (name, hashes[name]))
    lines.append('')
    readme = os.path.join(OUT, '交付说明.md')
    with open(readme, 'w', encoding='utf-8', newline='\r\n') as fh:
        fh.write('\n'.join(lines))
    print('delivery ->', OUT)
    for path in copied:
        print('%-56s %8.1f MB' % (os.path.basename(path), os.path.getsize(path) / 1048576.0))
    print('README ->', readme)


if __name__ == '__main__':
    main()
