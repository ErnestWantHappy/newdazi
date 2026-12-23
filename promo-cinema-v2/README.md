# 《光落之处 · 皆有回响》v2 — 独立 3D 电影工程（`promo-cinema-v2`）

本工程与主业务代码及 v1（`promo-tv-cinema/`）完全隔离，全部数据与图片均经 130 只读脱敏提取并存储于 `data/real_bundle/` 与 `assets/`。

## 一键重建命令
```powershell
python -X utf8 promo-cinema-v2/data/extract_real_assets.py
python -X utf8 promo-cinema-v2/data/curate_assets.py
python -X utf8 promo-cinema-v2/audio/generate_voiceover.py
python -X utf8 promo-cinema-v2/audio/build_soundtrack.py
python -X utf8 promo-cinema-v2/render/render_v2.py --res 1080 --workers 3 --subframes 2 --force
python -X utf8 promo-cinema-v2/render/assemble_v2.py --mode final
python -X utf8 promo-cinema-v2/render/render_v2.py --res 4k --workers 2 --subframes 1 --force
python -X utf8 promo-cinema-v2/render/assemble_v2.py --mode 4k
python -X utf8 promo-cinema-v2/render/qa_v2.py
```
