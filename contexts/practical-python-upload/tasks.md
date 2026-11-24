# 2026-11-04 实施与验证

> **正式状态**：本功能已随 **1.30.72**（2026-11-05，release `20261105_review_py_workbench_v2`）上线，见 [RELEASE_LOG](../RELEASE_LOG.md)。1.30.94 起 `.py` 作品运行入口统一到 `PythonTerminal.vue`（高版本浏览器本机 Pyodide，低版本走本服务端 `/run`），原实现保留为多入口共用的执行底座，无重复路径。

## 2026-11-23 只读审计与修复（随 1.30.108 发布）

- 权限/归属、配额释放、Judge0 参数、MIME/后缀、GBK/BOM 编码、错误回显不泄露路径均核查无问题。
- 修复：`PythonTerminal.vue` 的 `onBeforeUnmount` 未递增 `sequence` 票据，教师点运行后立刻切换学生作品，旧请求迟到回写 transcript；现卸载即作废票据。新增 `serverInteractive.test.js` 源码断言 1 项。
- 修复：`TeacherGradingController` 两个 `/python/run` 入口按 `String.length()`（UTF-16 码元）判 64 KiB，与服务层按 UTF-8 字节不一致；现统一按字节。
- 文档：`design.md` 并发配额由“2”更正为代码实际的 8。
- 未实测边界保持：真实 PY 上传→提交→教师运行完整链路。

- 已实现 PY 配置选项、上传MIME/文本/大小校验、TEXT 源码预览及教师隔离运行接口。
- 已实现输入、运行中、输出/错误、重复点击禁用、换作品/卸载丢弃迟到响应。
- 已通过后端格式、服务、入口角色定向测试及前端生产构建。
- 已用隔离接口模拟实操源码预览、stdin请求、输出、换到TXT隐藏运行，1440/390/320无横向溢出、无页面JS错误。证据 output/codebuddy-monitor-2025/py-ui-result.json。
- 130近期功能只读复核22项通过，包括课例/教材/页图/视频Range/HTML沙箱/下载/匿名拒绝/教师兼教研员/发布记录。证据 output/codebuddy-monitor-2025/online-audit.json。
- 尚未实测真实上传PY→提交→教师运行Judge0完整链路；未发布本功能，正式仍为1.30.71。
- 已从130连接真实Judge0验证中文输入输出成功及ZeroDivisionError回显，未生成平台提交或成绩。现场服务进程上限8，已修正新运行请求参数并加入回归断言。证据 output/codebuddy-monitor-2025/judge-live-result.json。
- 已知旧问题仍需治理，见 output/codebuddy-monitor-2025/复核返工.md。未宣称其已修复。
- 已随 1.30.72（2026-11-05，release `20261105_review_py_workbench_v2`）正式上线；真实 PY 上传→教师端运行完整链路仍待在正式环境补验。
