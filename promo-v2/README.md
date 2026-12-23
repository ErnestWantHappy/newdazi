# 《看见成长》第二版 · 内部审片工程

117 秒，25 帧每秒。以画线为主线，依次经过编程、流程图、重试、分项批改、课堂提交分布和教研。第 83 秒进入教研照片长镜头，第 105 秒可查看弧墙，第 109 秒显出帆船。需要外宣时，先核对照片、肖像、学生作品、课件与插画的许可范围。请将压缩包与片源一并按内部资料管理。

## 在独立目录复现

用 Windows、Python 3.10、Node.js 22 和支持 WebGL 2 的显卡。预留约 10 GB，建议使用短英文路径。以下命令在解压后的工程目录执行。安装依赖和浏览器后，渲染只使用本机材料。无须启动平台、连接数据库或重新下载照片。

```powershell
python -m pip install -r requirements.txt
npm.cmd install --ignore-scripts --no-audit --no-fund
npx.cmd playwright install chromium
python -X utf8 master.py check
node render.mjs stills 1920 15,33,59,85,95,105,109.6,115
```

在 `build/stills` 检查构图后执行下列命令。PowerShell 运行器把进度写到 `build/logs`，每个任务带超时。按本机显卡速度调整 `Limit`，每一步返回成功后再进行下一步。合成会更新解压目录内 `delivery` 的同名审片和封面。

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\run.ps1 -Job render -Options 'uhd 3840 tide,ink,rose,turn,glass,gallery,again,mark,class,sound,cases,book' -Limit 2400
powershell -NoProfile -ExecutionPolicy Bypass -File .\run.ps1 -Job render -Options 'finale 3840 matrix' -Limit 1500
powershell -NoProfile -ExecutionPolicy Bypass -File .\run.ps1 -Job master -Options all -Limit 1000
python -X utf8 screening.py
```

`film.js` 负责镜头和字幕，`optics.js` 负责景深、辉光和色彩，`matrix.js` 用 GPU 实例化处理 51 张照片、2040 个分片和平台标志。主图保留独立纹理。`timeline.json` 使用绝对秒数。若修改时间，需要同步更新镜头、字幕、声音和校验配置。`assets/action.json` 记录离线操作，截图来自原项目组件。脱敏素材的指纹见 `assets/stills/manifest.json`。`build/verified.json` 为当次核对快照，离线校验不会刷新线上结果。

## 音轨与资料范围

`build/narrator.wav` 是本地中文合成旁白，`build/score.wav` 是配乐和声音设计，`build/mix.wav` 是合成用的 48 kHz 立体声。`python -X utf8 score.py` 可按现有旁白重新生成音乐和混音。替换旁白时，使用 24 kHz、单声道、117 秒，并同步 `build/voice-timing.json`。`narrate.py` 仅供参考，原始合成需要另备 Kokoro-82M-v1.1-zh-ONNX、zf_001、misaki 中文前端和 ONNX Runtime，复现画面与既有声音无须这些模型。

源码包只含离线制作需要的代码、匿名汇总、加工后的素材、三条声音、字体及许可和检验记录。线上采集脚本、业务源码、原图、课件原件、身份映射、模型权重与登录资料均不随包提供。原工程中的 `capture.mjs` 依赖业务仓库，复现时直接载入已脱敏的界面纹理。显卡、字体栅格化和编码器差异可能造成逐像素差异。

`screening.py` 将 `screening.html` 和脱敏选片合成一个本地审片页。将该页和两档影片放在同一个目录，双击打开即可跳转章节和查看选片。`build/topics.json` 只保留选片与平台教研主题编号的对应关系。主题编号供核对原活动，不能证明已获外宣许可。

`powershell -NoProfile -ExecutionPolicy Bypass -File .\run.ps1 -Job playback -Limit 230` 在已装 Chrome 的本机离线检查审片页、4K 结尾和 1080p 全片。浏览器静音播放，结果写到 `build/playback.json`。加上 `-Options uhd` 可通播原生 4K 全片，结果写到 `build/uhd-playback.json`。

`build/voice-review.json` 是本次本地识别记录，包含混音和独立旁白的识别文字，台词里的 `{retry}` 取自 `assets/facts.json` 的 `retried`。识别文字可能含同音字，不用于制作字幕。
