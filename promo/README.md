# 宣传片工程说明

60 秒横版宣传片《让每一次练习，都有回响》的全部工程文件都在本目录。

## 最终交付位置

项目根目录 `宣传片/`：

- `让每一次练习都有回响_60s_1080p.mp4`：主片，2.35:1 电影黑边
- `让每一次练习都有回响_60s_1080p_无黑边.mp4`：无黑边版，便于二次剪裁
- `让每一次练习都有回响_字幕.srt`：旁白字幕
- `让每一次练习都有回响_封面.png`：封面图
- `让每一次练习都有回响_预览_540p.mp4`：960×540 预览小样

## 构建产物位置

- `build/master_1080p_letterbox.mp4`：主片源文件
- `build/master_1080p_clean.mp4`：无黑边源文件
- `build/宣传片.srt`：旁白字幕
- `build/preview_540p.mp4`：960×540 预览小样

## 一键重建

需要：Node.js 18+、Playwright（项目 `RuoYi-Vue3/node_modules/playwright` 已有）、
Python 3.10（numpy / Pillow / opencv）、imageio-ffmpeg。

```powershell
# 低清预览（约 2 分钟）
powershell -NoProfile -ExecutionPolicy Bypass -File promo/render/build.ps1 -Mode preview -Parallel 3

# 1080p 正式（本机实测约 17.5 分钟，含两条成片合成）
powershell -NoProfile -ExecutionPolicy Bypass -File promo/render/build.ps1 -Mode full -Parallel 3
```

只重做合成、不重渲镜头：

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File promo/render/build.ps1 -Mode full -OnlyCompose
```

把成片、预览、字幕、封面和方案复制到项目根目录 `宣传片/`：

```powershell
python -X utf8 promo/render/package_delivery.py
```

## 单镜头重渲

```powershell
$ff = (python -c "import imageio_ffmpeg; print(imageio_ffmpeg.get_ffmpeg_exe())").Trim()
node promo/render/capture.mjs --mode clip --shot s05 --out promo/build/clips_full/s05.mp4 `
  --width 1920 --height 1080 --scale 1.5 --subframes 4 `
  --handle-in 0.3 --handle-out 0.35 --crf 10 --ffmpeg $ff
```

## 关键设计

- 所有画面是“时间 t”的纯函数，逐帧可复现，不依赖真实时钟。
- 每个镜头单独渲染，首尾按转场时长留手柄，再用 ffmpeg `xfade` 拼接。
- 每个输出帧渲染 4 个子帧，按 180° 快门做运动模糊。
- 截图以 1.5 倍超采样，JPEG q96 管道直送 ffmpeg，再用 Lanczos 缩到 1080p。
- 调色：柔光辉光 → 青蓝暗部/暖金高光 → 电影曲线 → 暗角 → 胶片颗粒 → 2.35:1 遮幅。
- 声音：Huihui 机器旁白 + numpy 合成配乐/音效，旁白时配乐自动压低，loudnorm 到 -14 LUFS。

## 最终验收

```powershell
python -X utf8 promo/render/qa_final.py `
  --video promo/build/master_1080p_letterbox.mp4 `
  --out-dir promo/build/qa/final_letterbox
```

本轮结果：60.00 秒、1440 帧、1920×1080/24fps；H.264 High / yuv420p / BT.709；
AAC 48kHz 立体声；实测 -13.9 LUFS、真峰值 -1.5 dBFS；全片解码与黑边检查通过。

## 隐私

- 不使用含教师姓名的题库工作台截图。
- 教研活动截图裁掉第二条含姓名的通知。
- 学生榜全部为化名和演示分数。
