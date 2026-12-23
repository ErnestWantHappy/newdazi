# 《风起时·向海而行》— Blender 三维宣传片

信息科技学业测评平台 30 秒宣传片，**全程使用 Blender 5.3 三维渲染**，由 Codex 通过 Python（bpy）脚本驱动完成。

## 成片

- `风起时_向海而行_1080p.mp4` — 主片，1920×1080 / 25 fps / H.264 / AAC，带旁白、配乐与烧录字幕
- `风起时_向海而行_1080p_无字幕.mp4` — 同上但不烧字幕，便于二次剪辑
- `build/subtitles.srt` — 独立字幕文件
- `build/audio/` — 旁白、配乐、音效、混音四条独立音轨（WAV 48kHz）

## 创意

平台标识是一艘蓝绿配色的帆船。本片把二维标识**三维化**为实体模型，放在 Blender 海洋修改器生成的黎明月海面上：

| 镜号 | 时间 | 内容 |
| --- | --- | --- |
| 01 | 0–6s | 黎明海面，帆船从远处驶来 |
| 02 | 6–14s | 四块玻璃界面面板从海面升起，展示教材、测评、批改、教研真实界面 |
| 03 | 14–20s | 镜头推近帆船特写，海面飞沫 |
| 04 | 20–26s | 帆船侧身，口号浮现 |
| 05 | 26–30s | 落版：标识 + 产品名 + 口号 |

旁白：`zh-CN-XiaoxiaoNeural` 合成女声，缓速低音调。配乐：numpy 合成的 C 大调钢琴主题 + 弦乐铺底。音效：滤波噪声合成的海浪环境声。

## 技术路线（验证 Codex 能否驾驭 Blender）

| 项目 | 选择 | 说明 |
| --- | --- | --- |
| 渲染器 | **EEVEE** | 1080p 约 2 秒/帧。Cycles 因本机 NVIDIA 驱动过旧导致 OptiX 不可用，需 119 秒/帧，不划算 |
| 海面 | **Ocean 修改器** | DISPLACE 模式，Phillips 波谱，带 time 关键帧驱动流动 |
| 帆船 | 程序化建模 | UV 球切半做船体、三点三角面鼓起做帆、贝塞尔曲线做波浪装饰 |
| 界面 | 图片自发光材质 | 真实 UI 截图贴在平面上，保证可读 |
| 文字 | Noto 字体曲线 | 转发光材质，深色海面上清晰 |
| 辉光 | 合成器 Glare 节点 | Fog Glow，让灯光和文字有柔光 |
| 隐藏/显示 | `hide_render` 关键帧 | 常量插值，避免穿帮 |

### 适配 Blender 5.3 的 6 处 API 变化

Blender 5.x 相对 4.x 改了不少脚本接口，本工程已全部兼容：

1. 天空纹理 `NISHITA` → `MULTIPLE_SCATTERING`
2. 动画曲线 `action.fcurves` → 分层 Action 的 `layers[].strips[].channelbags[].fcurves`
3. 粒子实例对象 `settings.object` → `settings.instance_object`
4. 合成器 `scene.node_tree` → `scene.compositing_node_group`（节点组模式）
5. 合成输出节点 `CompositorNodeComposite` → `NodeGroupOutput` + 接口声明
6. 辉光参数从属性改为输入插槽，枚举值 `FOG_GLOW` → `Fog Glow`

## 重建

```powershell
# 1. 渲染（断点续渲，已存在的帧会跳过）
& .\scripts\render_safe.ps1 -Quality final -Engine EEVEE -Samples 64

# 2. 音频（需要联网，旁白 mp3 有缓存）
python -X utf8 .\scripts\audio.py

# 3. 合成 + 验收
python -X utf8 .\scripts\compose.py
```

依赖：Blender 5.3（`D:\programSoftware\Blender\blender-5.3.1-windows-x64`）、Python 3.10、`edge-tts`、`numpy`、`scipy`、`soundfile`、`imageio_ffmpeg`。

## 文件结构

```
宣传片_Blender版/
  scripts/
    scene.py          # 核心场景：建模、材质、灯光、相机、动画（~950 行）
    audio.py          # 旁白、配乐、音效、混音
    compose.py        # FFmpeg 合成与验收
    render_safe.ps1   # 带硬超时的断点续渲
  assets/             # 标识、字体、UI 截图、旁白缓存
  build/
    frames/01..05/    # 750 帧 PNG
    audio/            # 四条音轨
    qa/               # 抽帧检查图
    qa.json           # 技术验收数据
    logs/             # 渲染日志
```

## 素材与授权

- 标识、UI 截图、Noto Sans SC / Noto Serif SC 字体来自项目 `promo/assets/`，字体为 SIL OFL 1.1
- 旁白由 edge-tts 合成，公开发布前请核实合成语音服务的使用许可
- 配乐与音效由本工程代码合成，无外部素材
- 片中不含真实师生肖像、姓名或成绩数据
