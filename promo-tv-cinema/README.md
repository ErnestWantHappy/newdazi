# 《光落之处，皆有回响》— 电视广告大片独立工程（`promo-tv-cinema`）

> 本目录与主业务系统（`RuoYi-Vue/`、`RuoYi-Vue3/`）及已有宣传片目录（`promo/`、`promo-cinematic/`、`宣传片/`）完全隔离。

## 目录结构
- `timeline.json`：9 镜 60 秒 24fps 时间轴与旁白精确落点
- `assets/`：品牌 Logo、思源字体、实感空镜底板、UI 参考图
- `audio/generate_voiceover.py`：Edge-TTS `zh-CN-YunjianNeural` 播音旁白合成与广播级 EQ 处理
- `audio/build_soundtrack.py`：物理建模毡钢琴 + 5 声部弦乐 + 拟音 + 音乐厅混响 + 智能闪避 + `-16 LUFS` 广电母带校准
- `engine/`：Three.js WebGL2 + GLSL 体积光束/颗粒/ACES 电影调色 + 2K 活态产品界面渲染引擎
- `render/render_keyframes.py`：RTX 4060 硬件加速 1.5x 超采样关键帧渲染
- `render/qa_phase1.py`：图像尺寸/亮度分布、GPU 命中、0 错误、音频响度与真峰值硬质检

## 重建阶段 1 产物
```powershell
python -X utf8 promo-tv-cinema/audio/generate_voiceover.py
python -X utf8 promo-tv-cinema/audio/build_soundtrack.py
python -X utf8 promo-tv-cinema/render/render_keyframes.py
python -X utf8 promo-tv-cinema/render/qa_phase1.py
```
