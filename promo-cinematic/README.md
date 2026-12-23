# 《看见成长》制作工程

信息科技学业测评平台，75 秒，25 帧/秒。此次制作只涉及本地宣传片目录。运行时不会登录平台，也不会读写业务数据库。

## 播放和剪辑

电脑播放建议先用 1080p 版。4K 版供高分辨率屏幕展示，预览版为 960 × 540。三版均为横版、H.264、YUV 4:2:0、BT.709、AAC 立体声。成片已带字幕，开场和落版直接用标题呈现对应旁白。另附完整 SRT 供剪辑，播放时无需叠加。两个独立 WAV 音轨均从第零秒对齐。配乐与音效轨不含人声，也没有成片中随人声压低音量的包络。

## 素材与使用范围

- `desk.js` 使用 Three.js 制作场景、键帽、木纹、纸船、光照与景深。`film.js` 使用代码绘制数字图形、打字、统计、流程图和帆船插画《风起时》。项目标识来自 `RuoYi-Vue3/src/assets/logo/logo.png`。
- 书架和教研顶部来自既有 `promo/assets/ui/` 截图，用于局部排版与屏幕合成。教研活动正文、作者和链接已裁掉。屏幕上的品牌画面、教研与书架组合是广告排版。书封取自原截图，其细节受原始分辨率限制。
- 中段采用题型、流程、打字、评分和学情动态图示。示例程序由本机 Python 实际运行，其他示例均为虚构。30 份作答中 24 份正确，对应 80%。打字从历史最高 32 字/分到本次 38 字/分，差 6 字/分。演示不代表教学成效。全片不含师生肖像或真实个人成绩。
- Noto Sans SC 和 Noto Serif SC 来自原工程，字体元数据及 SIL OFL 1.1 声明随附。代码与键帽同时使用本机 Consolas 和 Arial 渲染，未分发系统字体文件。
- 音乐与环境声由 `scripts/audio.py` 用振荡器、包络、滤波和混响合成。旁白使用 edge-tts 合成的中文晓晓声线，仅向合成服务发送广告文案及语音参数。当前供内部审看。公开发布前请核实合成语音服务的使用许可、项目标志、界面及教材封面展示授权，必要时替换或重新录制配音。未按特定电视台送播标准制作。

## 本机重建

在原仓库根目录执行。需要 Windows、Node.js 22、npm.cmd、原项目 `RuoYi-Vue3/node_modules/playwright` 和已安装的 Chromium、支持 WebGL 2 的显卡、Python 3.10。Python 依赖见附件中的版本文件。依赖包和语音缓存首次获取需要网络。脚本按同名覆盖本版输出，修改前请先保留需要的历史版本。

```powershell
$runner = './promo-cinematic/scripts/run-safe.ps1'
& $runner -Mode setup -TimeoutSeconds 240
& $runner -Mode audio -TimeoutSeconds 300
& $runner -Mode stills -Width 1920 -TimeoutSeconds 90
& $runner -Mode sample -Width 1920 -TimeoutSeconds 180
& $runner -Mode preview -Width 960 -TimeoutSeconds 240
& $runner -Mode full -Width 3840 -TimeoutSeconds 1200
& $runner -Mode compose -TimeoutSeconds 380
& $runner -Mode qa -TimeoutSeconds 400
& $runner -Mode package -TimeoutSeconds 120
```

`build/logs` 记录各步输出。单镜重做可在 `full` 命令末尾加 `-Shots '03,10'`，随后重新执行合成、检查和打包。`timeline.json` 记录分镜和文案。如调整时长，请同时检查 `film.js` 动画、`audio.py` 音乐节拍和检查脚本中的帧数。视觉采集通过本机回环地址完成。工程归档按原目录解压到同一项目根目录使用，依赖原项目中已有的字体、页面图片、标识和 Playwright。
