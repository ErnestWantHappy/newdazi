import importlib.util
import json
import shutil
import subprocess
import sys
from pathlib import Path

import imageio_ffmpeg
from PIL import Image, ImageDraw
from fontTools.ttLib import TTFont


ROOT = Path(__file__).resolve().parents[1]
REPO = ROOT.parent


def main():
    for relative in ["assets/fonts", "assets/brand", "assets/ui", "assets/audio", "assets/licenses", "build/logs", "build/qa", "build/stills"]:
        (ROOT / relative).mkdir(parents=True, exist_ok=True)
    for name in ["NotoSansSC-Regular.otf", "NotoSansSC-Light.otf", "NotoSerifSC-Light.otf"]:
        shutil.copy2(REPO / "promo/assets/fonts" / name, ROOT / "assets/fonts" / name)
    shutil.copy2(REPO / "RuoYi-Vue3/src/assets/logo/logo.png", ROOT / "assets/brand/logo.png")
    for name in ["ui_books.png", "ui_teacher.png"]:
        shutil.copy2(REPO / "promo/assets/ui" / name, ROOT / "assets/ui" / name)
    with Image.open(REPO / 'promo/assets/ui/ui_research.png') as research:
        research.crop((65, 0, 1758, 308)).save(ROOT / 'assets/ui/ui_research.png')
    assets = [(name, ROOT / "assets/ui" / name) for name in ["ui_books.png", "ui_teacher.png", "ui_research.png"]]
    assets.append(("original logo", ROOT / "assets/brand/logo.png"))
    sheet = Image.new("RGB", (1600, 1120), "#eeeae2")
    draw = ImageDraw.Draw(sheet)
    for index, (name, path) in enumerate(assets):
        image = Image.open(path).convert("RGBA")
        image.thumbnail((780, 510))
        left = (index % 2) * 800 + (800 - image.width) // 2
        top = (index // 2) * 560 + 36
        sheet.paste(image, (left, top), image)
        draw.text(((index % 2) * 800 + 18, (index // 2) * 560 + 8), name, fill="#112e32")
    sheet.save(ROOT / "build/qa/source-assets.jpg", quality=95)
    rights = []
    for path in sorted((ROOT / 'assets/fonts').glob('*.otf')):
        names = TTFont(path)['name']
        rights.extend([path.name] + [names.getDebugName(index) or '' for index in (0, 13, 14)])
    license_text = (REPO / 'RuoYi-Vue3/public/datalab/OFL.txt').read_text(encoding='utf-8')
    (ROOT / 'assets/licenses/OFL.txt').write_text('\n'.join(rights) + '\n' + license_text[license_text.index('This Font Software'):], encoding='utf-8')
    code = "times = [12, 18, 24]\ntotal = sum(times)\nprint(f'合计 {total} 分钟')"
    result = subprocess.run([sys.executable, '-X', 'utf8', '-c', code], capture_output=True, text=True, encoding='utf-8', timeout=10, check=True)
    assert result.stdout.strip() == '合计 54 分钟'
    (ROOT / 'assets/ui/python-result.json').write_text(json.dumps({'code': code, 'output': result.stdout.strip()}, ensure_ascii=False, indent=2), encoding='utf-8')
    environment = {"ffmpeg": imageio_ffmpeg.get_ffmpeg_exe(), "python": sys.executable, "edge_tts": importlib.util.find_spec("edge_tts") is not None, "source_assets": [{"name": name, "size": list(Image.open(path).size)} for name, path in assets]}
    (ROOT / "build/environment.json").write_text(json.dumps(environment, ensure_ascii=False, indent=2), encoding="utf-8")
    print(json.dumps(environment, ensure_ascii=False))


if __name__ == "__main__":
    main()
