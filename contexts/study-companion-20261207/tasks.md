# 智能学伴平台入口：任务与验证

> 2026-12-07。状态：**1.30.122 已上线 130**；默认配置仍关闭，大目湾 2022 级 506 班试点已启用并绑定五上第 14 课。未改平台数据库、未提交 Git。

## 已完成

- 后端配置、目录/预览/看板/学生/课堂五类接口与上游探针。
- 独立备课实例与课堂实例的地址隔离；未映射课次、跨校、过期学年、重复映射全部关闭。
- 教师课堂入口复核真实教师角色、`business:teacherClass:list`、班级管理权和当前课程指派。
- 学生入口复核学生档案、当前普通课、教材映射、抽测状态和学伴活动课堂匹配；保留演示班与 66 号座位排除。
- 书架、阅读器、学生首页、课堂监控四处入口；新标签页 `opener=null`、`no-referrer`，失败关闭空白标签并提示。
- 已写 `StudyCompanionServiceTest` 10 项、`StudyCompanionProbeTest` 2 项；借用教材访问、区域抽测、学年工具回归。
- 修复 `catalog()` 返回空课次教材册的问题；书架现在只显示有完整映射的册，当前 book 5 显示 1 个“学伴”按钮。
- 已部署独立预览实例（8320/3020）与课堂实例（8321/3021），两实例 active/running、NRestarts 0。
- 已启用 506 班试点：当前在用 44 人、`lessonId=991204`、五上第 14 课；5a 册 18 个课次映射接通。

## 验证证据

- 后端专项：`mvn -f RuoYi-Vue/pom.xml -pl ruoyi-business -am test '-Dtest=StudyCompanion*Test,TextbookStudentAccessServiceTest,CountyExamServiceImplTest,AcademicYearUtilsTest' -Dsurefire.failIfNoSpecifiedTests=false -DforkCount=0`，**48 项 / 0 失败 / 0 错误 / 0 跳过**。
- 学伴与区域抽测专项合计 **63 项通过**；`ruoyi-business` 全量 **1238 通过 / 0 失败 / 0 错误 / 4 跳过**。
- 前端生产构建：`npm --prefix RuoYi-Vue3 run build:prod`，全部门禁和 Vite 构建通过。
- 本机浏览器（Vite 夹具 + Playwright，非真实学伴）：
  - 书架显示“学伴总览/学伴看板”，仅三上卡片显示“学伴”。
  - 阅读器选中课次后下拉出现“本课备课预览/本册导航/学伴看板”，请求带 `bookId=1&sectionKey=lesson-1&open=true`，新标签打开。
  - 学生首页显示“电子教材/本课学伴”，点击请求 `companion/student?...&open=true` 后新标签打开；新标签 `window.opener=null`。
  - 抽测激活时跳转 `/student/county-exam` 且不显示入口；学伴关闭时书架不显示入口；学伴离线时提示“智能学伴暂不可用，请继续使用平台原有课堂功能”并关闭空白标签。
  - 课堂页显示“学伴上课”，确认页显示“301班 · 三上第1课 / 打开教师看板”；占用时提示“学伴正在供302班使用，请返回原上课标签页或等当前课堂结束”；历史只读时隐藏。
  - 1366×768 四页截图：`output/playwright/study-companion-shelf-1366.png`、`-reader-`、`-student-`、`-classroom-`。
- 夹具脚本：`output/playwright/study-companion-fixture.mjs`（本机模拟接口，不代表真实学伴）。
- 正式站真实浏览器（`output/companion-20261207/browser_verify_130.py`）：书架仅 book 5 显示学伴按钮；阅读器打开 3020 游客预览；课堂监控打开 3021 教师页并真实口令登录成功；页面脚本异常 0、5xx 0。截图在 `output/companion-20261207/browser/`。
- 双实例隔离（`output/companion-20261207/isolation_verify_130.py`）：预览实例与课堂实例可并行开课且互不影响；课堂占用时平台拒绝并给出返回原上课标签页的提示；测试后活动课堂均已清空。
- 线上日志：三个服务 journal ERROR 均为 0；切换窗口 502 仅在后端启动期间，`20:31:18` 后 1817 次请求 5xx 为 0。

## 仍待验证

- 奖励播报与作品预览全链路。
- 真实机房来源 IP 与座位对应；跨校 NAT 或反向代理下的原版 IP 识别。
- 真实 1366×768 学生机、低配设备、Safari/Firefox。
- 全 144 课逐课映射；当前只有人工核验过的课次可进入。

## 下一步

1. 在 506 班真实学生机完成进入、登录、课堂互动、奖励播报和作品预览。
2. 核验机房网络、座位 IP、跨校 NAT 和课堂并发；异常回滚按顺序执行三步：`deploy_companion_pilot_fix_130.py --mode rollback` 恢复代码并把更新 200 转 DRAFT；`deploy_companion_pilot_130.py disable-platform` 备份并移除外置 `companion` 配置、重启平台以隐藏入口；如需彻底关闭 3020/3021，再执行 `deploy_companion_pilot_130.py rollback-runtime`。
3. 按人工验收结果继续补齐其余教材册与课次映射，不一次性放开未验收课次。
4. 单点登录和成绩回传仍不属于一期范围。
