# 课堂监控、拓展课 Python 学情与题库引用改造方案

## 2026-12-18 机位保护只锁有内网 IP 的电脑与打字输入防覆盖（已发布 1.30.133）

- **已完成内容** 线上只读排查大目湾 505 班机位保护误锁（15 条拦截日志无设备/无内网 IP）与打字“打了一行被删半行”根因；后端改为拿不到私网内网 IP 即放行并延长助手有效期，前端打字输入框不再被服务端历史最佳答案覆盖；完成打包、制品校验、130 发布与线上验收。
- **已修改文件** `ClassroomGuardService.java`、`SeatHelperService.java`、`SeatHelperPairService.java`、`ClassroomGuardServiceTest.java`、`RuoYi-Vue3/src/views/student/index.vue`、`RuoYi-Vue3/src/views/student/__tests__/typingBest.test.js`、`sql/platform_update_1_30_133_20261218.sql`、`scripts/deploy/deploy_seat_guard_typing_20261218_130.py`、`scripts/deploy/verify_seat_guard_typing_20261218_130.py`，以及 `contexts/PROJECT_CORE.md`、`contexts/RELEASE_LOG.md`、两个专题 `tasks.md`、`docs/architecture/{INDEX,DEPLOYMENT_RUNBOOK,BUSINESS_BOUNDARIES}.md`。
- **技术决策** 只锁“助手能报出私网内网 IPv4”的学生，其余一律放行（用 `ipObserved` 表达是否观测到 IP）；助手心跳/关联 180 秒、配对领取 300 秒；打字以学生输入框现有内容优先，服务端统计仍为准；沿用独立新 release + 整库备份 + 失败自动回滚的发布模式，无 DDL、不动环境变量与 Nginx 代理结构。
- **测试结果** 后端 `mvn -pl ruoyi-admin -am clean package -DforkCount=0` 通过（业务 1318 项 0 失败 4 跳过、`ruoyi-admin` 53 项 0 失败 2 跳过），机位保护定向 61 项 0 失败；前端 `npm run test:typing-rank` 8 项、`npm run build:prod` 退出码 0；130 首页/验证码 200、首页/JAR 哈希一致、`journalctl` 近 5 分钟 ERROR 0、真实教师接口可见 `1.30.133/PUBLISHED`、切换后机位拦截日志 0 条新增。
- **未解决问题** 退出机位助手即可绕过本节锁定；真实机房“没装助手不再被锁”未现场确认（隔离测试学生账号已不可登录，线上学生冒烟跳过）；助手客户端心跳健壮性（失败不重试、与取票共用锁、配对期间停发心跳）未改；505 机房改名遗留 5 台设备仍挂旧机房名；带课堂活动发布（近 5 分钟 171 次提交），重启窗口约数十秒；未提交 Git、未推送。
- **下一阶段任务** 请教师在真实机房确认“没装/离线助手的学生能正常进课、教师总览仍能看到未识别学生”；如仍频繁误判离线，再单独打包助手客户端修心跳；505 机房设备归属另行治理。

## 2026-12-08 教师端密码安全、自由分组与课堂打字榜（已发布 1.30.124）

> 状态：代码、本机迁移、定向测试、后端打包、前端生产构建、本机浏览器验收和 130 生产主体验收均已完成；产品更新 202/PUBLISHED。专题见[需求](contexts/password-security-typing-rank-20261208/requirements.md)、[设计](contexts/password-security-typing-rank-20261208/design.md)、[任务与证据](contexts/password-security-typing-rank-20261208/tasks.md)。

| 阶段 | 已完成内容 | 已修改文件 | 技术决策 | 测试结果 | 未解决问题 | 下一阶段 |
|---|---|---|---|---|---|---|
| 密码安全 | 拓展班单人重置为 `123456`、清失败次数、踢旧会话；行政班自助改密锁默认关闭，前端隐藏且后端拒绝；自助改密、教师重置、拓展班重置、锁开关全部审计；同校 10 分钟同设备/可信 IP 影响至少 2 名学生生成风险事件；教师首页提示、班级管理风险面板与审计明细 | `PasswordSecurityController/Service/Mapper`、`ExtensionClassService.java`、`ExtensionTeacherController.java`、`IpUtils.java`、`TokenService.java`、学生首页、班级管理、拓展班成员抽屉、`student_password_security_v1.sql` | 审计以业务库为主，Nginx 日志不作唯一真源；只信本机反代的转发头，同时保存 `request_ip/direct_ip/proxy_trusted`；设备优先、可信 IP 兜底；审计保留 180 天 | 定向自动化通过；真实接口验证锁、重置、旧 Token 401、风险事件与页面提示；生产锁默认状态和重置入口已冒烟 | 真实机房 NAT、多级代理和机位助手来源未验证 | 选真实班级观察风险告警噪声 |
| 教研排序 | 主题与课程资源改为置顶优先、创建时间降序；回复数、下载数、最后活动时间不再压过新内容；回复阅读顺序不变 | `ResearchActivityMapper.xml` | 只在默认列表排序生效，不删除原有统计字段 | 真实页面验证“新零互动 → 中间一般 → 旧高互动”；生产 10 条顺序已通过 | 无 | 已随 1.30.124 发布 |
| 自由分组 | 支持按每组人数或组数生成；至少 1 组、最多等于学生数；允许空组但空组不能有组长；每组可删除，左下可新增；删非空组时成员回未分配池；保存仍要求全员不重不漏 | `ClassGroupingService.java`、`classroomDesktop/index.vue`、`ClassGroupingServiceTest.java` | 保留旧组数口径兼容；分组方案与座位布局继续分离；学生选入新组自动从旧组移除 | 42 人分 9 组保存、刷新、增减空组通过 | 真实课堂大屏和触控操作未单独验收 | 真实班级试用后再决定是否调整交互密度 |
| 打字历史与实时榜 | 正式交卷后写 `biz_typing_submit_record`；同学生、同题、同题面比较历史最高；首轮显示个人基准，次轮显示快慢差；Redis 实时榜每 5 秒刷新，展示前三、自己附近与预估标记；教师可按课关闭；正式交卷覆盖估算 | `TypingHistoryService/Mapper`、`TypingRankService`、学生/教师 Controller、`TypingRankBoard`、学生首页、课堂监控、`typing_rank_history_v1.sql` | 历史入 MySQL，实时进度入 Redis TTL 12 小时；服务端重算，不采信前端自报；辅助链路异常不影响正式交卷 | 首轮基准、次轮历史对比、前三/附近/预估与开关页面均通过 | 只从上线后开始积累，不回填旧答卷；正式学生答题和整班并发轮询待补验 | 选一个真实班级观察课堂负载和告警噪声 |
| 本机验收与清理 | 本机库已备份并迁移；定向测试 32/0/0/0、后端打包、前端 `build:prod` 均通过；真实浏览器验拓展班/锁/审计/风险/分组/教研/打字榜；测试数据精确清理 | `.local/tmp/*` 证据；本机库 `xueyeceping_server_20260729` | 不跑全量回归，只做受影响定向测试；测试账号密码恢复；含 Token storage state 删除 | 页面脚本错误 0；清理后相关计数 0 | 未跑后端全量测试 | 提交前按文件白名单复核差异 |
| 正式发布 | 130 前后端切至 `releases/20261208_password_typing_rank_v1`；正式库执行两份迁移并回读；Nginx 配置可信转发头；产品更新 202/PUBLISHED | 发布脚本、SQL、JAR、前端归档和 Nginx/systemd 配置 | 先备份再迁移，切换前保留旧 release；失败只恢复配置并撤公告，不整库回灌 | 主体验收通过：11 个班级锁默认未锁、拓展班 30 个重置按钮、教研 10 条顺序正确、课堂 8→9→8 组增删；HTTP 500 与页面异常 0 | 真实学生打字榜/历史对比、真实机房 NAT/多级代理和机位助手来源待验 | 选一个真实班级观察打字榜负载和风险告警噪声 |

**本机备份**：`backups/20261208_184037_before_password_typing_rank/xueyeceping_server_20260729_before_password_typing_rank.sql`，108,108,109 B，SHA-256 `D632FBD01B59CBE8986E3EED9D55E65FD7B1404EB341211FE176DA96396D3508`。

**生产备份**：`/data/backups/xueyeceping/20261208_201612_20261208_password_typing_rank_v1`，整库 70,125,990 B，SHA-256 `807ed858f173b69df99de36cb46b571b8b887aecbf15510fe82ecf4e77744e72`。生产 Nginx 已加入 `X-Real-IP` 与 `X-Forwarded-For`，否则来源会退化为 127.0.0.1。

## 2026-12-07 模拟抽测准备

| 阶段 | 已完成内容 | 已修改文件 | 技术决策 | 测试结果 | 未解决问题 | 下一阶段 |
|---|---|---|---|---|---|---|
| 正式组卷 | 场次 4，40 分钟，42 题 100 分；塔山 808 共 44 人，大目湾初中部 806 共 47 人 | 正式题库与场次草稿 | 私有题；打字 6 分钟沿用原公式；一个 30 分网页大题附十项评分，按确认补齐第 7 小题字号和颜色 | 浏览器回读试卷、两班、草稿状态及教师候选 | 用户选评卷教师 | 用户手动开启与关闭 |
| 修复与隔离验收 | 私有素材鉴权、网页附件提交及下载、评卷一位小数 | 抽测上传、通用资源授权、答卷与评分服务、抽测学生和评卷页面、两列迁移 | HTML/HTM 不在站点内直接预览，原件鉴权下载；历史整分可读 | 后端 46 项、前端切卷 2 项、生产构建通过；隔离真实浏览器下载、交卷、关场和开评卷通过，1.5 分三处一致 | 真实机房整班未开考 | 130 切换与回读 |
| 正式上线 | 130 已切至 1.30.117 | 迁移两处评分列，发布记录 195 | 备份后切换，保留上一版和回退命令 | 校验两班、草稿、教师候选及正式更新 | 真实班级待开考，评卷人待用户选定 | 用户手动开关场、分配评卷 |

## 区域抽测混合卷修复

2026-12-04，**已随 1.30.116 上线 130（22:53），源码未提交 Git**。原课堂改造方案自下方标题开始。

| 阶段 | 已完成 | 已修改文件 | 技术决策 | 测试结果 | 未解决问题 | 下一阶段 |
|---|---|---|---|---|---|---|
| 核实 | 三份 AI 报告与源码、库表约束对照 | 只读 | 暂存、最终提交、超时补交、关场共用同一写答案入口 | 旧代码回归用例得到 null | 旧增量打包曾沿用旧主包 | 用完整构建制品复测 |
| 修复 | 重试次数全题型初始化；学生草稿恢复、上传两阶段锁交卷、取卷失败重试；组卷死控件、评卷人逐题核对、关场失败提示、候选班人数过滤、未发布导出标记 | `CountyExamServiceImpl.java`、`CountyExamServiceImplTest.java`、`student/countyExam.vue`、`countyExam/index.vue`、`countyExam/examDesigner.vue` | 沿用现有表、角色和计分规则，无 SQL、无配置变更 | 后端区域专项 27/27；前端门禁 100/100、切卷 2/2 | — | 隔离库真实浏览器验收 |
| 验收 | 隔离库 `county_fix_test_20261204_210327`，场次 8 与 11 | — | 沿用隔离环境与 `LabProcessGuard` | 见下方清单 | 学校查分、缺考口径待拍板 | 发布 130 |
| 发布 | 130 前后端切至 `20261204_county_exam_fix_v1`，产品更新 194/PUBLISHED | `scripts/deploy/deploy_county_exam_fix_130.py`、`sql/platform_update_1_30_116_20261204.sql` | 独立目录 `clean package`，包内业务类哈希与本机验收时比对一致后才上传 | 线上教师登录、更新可见、抽测接口 200、鉴权 403；502 仅在重启分钟内 | 线上真实班级未演练 | 下次正式抽测前用一个班演练 |

**已通过（真实 MySQL + 真实浏览器，2026-12-04 22:10–22:20）**

- 取卷业务错误显示"暂时无法读取"并可重试；真正无场次才显示"暂无区域抽测"。
- 选择后刷新恢复；理论提交后锁定；打字暂存失败留本机、恢复后可提交；单题计时归零时提交失败有提示，点"提交打字"重试成功。
- 作品上传中、上传完成但答卷未写入两个阶段，最终提交均不可点；写入后可交。
- 手动最终提交、刷新锁定、重复提交被拒（"已最终提交，不能再次修改"）。
- 超时自动交卷：页面明示"系统已自动交卷"，保留服务器最后成功保存的版本（A 自动补交，D 的 30 字草稿得 5 分）。
- 教研员真实页面关场、开评卷；未分配教师无任务；教师匿名评卷页可用。
- 未评完发布被拒（"还有 3 份操作题未完成评卷"）；评完后发布成功，评卷入口自动关闭，再评分被拒。
- 成绩对账：数据库、学生明细、学校汇总、Excel 导出四处一致。A 90（30+20+40）、B 75（30+20+25）、D 5、E 0，均分 42.5，及格率 50%。
- 发布前导出的工作表名为"区域抽测成绩（未发布，仅供核对）"，发布后为"区域抽测成绩"。
- 组卷页保存成功；题库时长只读；场次年级显示；83 个候选班人数与开考建名单口径一致。
- 同机换账号：B 看不到 A 的打字内容和计时。

**未覆盖**：带图客观题（本机无数据）、多评卷教师与 `targetCount>0` 均分、跨校分配、导出文件在 Excel/WPS 的实际排版、手机宽度。

**发布记录**：release `20261204_county_exam_fix_v1`，JAR `b9ac8c65…`，首页 `ec3e57a2…`，MainPID 3838278。整库备份 `/data/backups/xueyeceping/20261204_225003_20261204_county_exam_fix_v1`（`5c2830e9…`）。无增量 SQL、无配置变更、无数据回填。回退命令见 `contexts/RELEASE_LOG.md`。

**证据**：`output/county-repair-20261204/`（`check.log`、`designer.log`、`result.json`、`studentA-auto-submitted.png`、`published-summary.png`、`typing-zero-retry.png`）。

---

## 一、结论摘要

本方案建议分五个可独立验收的阶段实施：

| 阶段 | 目标 | 是否涉及后端 | 是否涉及 DDL |
| --- | --- | --- | --- |
| A | 课堂监控卡片始终把学号放在左上第一行，去掉 `#`；IP 放到下方小字 | 否 | 否 |
| B | 拓展课操作行增加“Python 学情”，进入对应题单的详细学情 | 是 | 否 |
| C | Python 学情增加学生×题目矩阵、逐题明细、身份字段和多组图表 | 是 | 否 |
| D | 明确题单移除题目后的历史成绩口径，默认不删除历史数据 | 否 | 否 |
| E | 题库 Python/画程题增加“引用”，复制成当前教师自己的新题 | 是 | 否 |

第一版建议坚持以下边界：

- 课堂监控以 **学号** 为主要身份，机位名只能作为次要小字，绝不再用机位名替代学号。
- 拓展课 Python 学情显示 **当前拓展班座位号**；该表没有“发布题单时的历史座位快照”，第一版不为此新增 DDL。
- 学生逐题状态同时区分“曾通过”和“最近一次提交”，不能把 `passed_flag=1` 直接说成“当前这次做对了”。
- 题单移除题目只移除关联，**不删除** 学生历史提交、进度和逐测试点结果。
- 题库“引用”只创建新题，不直接编辑原题；默认只复制引用者本来就能看到的公开内容，隐藏测试点和其他老师的参考代码不直接泄露。

### 1.1 需求与方案对照

| 用户需求 | 对应阶段 | 第一版交付结果 |
| --- | --- | --- |
| 课堂监控左上角显示学号，去掉 `#` | A | 学号/姓名在第一行，机位名和 IP 降到第二行小字 |
| 有内网 IP 时仍能看到学号，座位号不再顶掉学号 | A | 学号始终优先；IP 只做辅助定位信息 |
| 拓展课成员管理与 Python 题单旁增加“Python 学情” | B | 从拓展班直接进入该班 Python 题单的详细学情 |
| 学情要显示账号、年级班级、座位号 | C | 每个学生显示登录账号、当前年级班级、当前拓展课座位号 |
| 学情要显示第 1～12 题哪些对、哪些错 | C | 学生×题目矩阵、逐题状态、个人明细和最近提交 |
| 薄弱题目、图表和完成情况要更详细 | C | 至少 5 组图表，区分“曾通过/最近通过/未通过/未做/判题中” |
| 题单移除题目后历史成绩不能丢 | D | 只删题单关联，不删历史提交、进度和逐测试点结果 |
| Python 题库引用其他老师的题再修改 | E | 生成当前教师的新题，原题不变 |
| 画程题也能引用其他老师的流程图再修改 | E | 复制基础图和标准答案，规则走现有校验后重新生成 |

---

## 二、已核实的当前事实

### 2.1 课堂监控

文件：`RuoYi-Vue3/src/views/business/classroomDesktop/index.vue`

- 分组视图学生卡片身份区约在 `208-226` 行。
- 普通视图学生卡片身份区约在 `348-366` 行。
- 两套模板目前重复，且都把 `getStudentSeatName(student)` 放在顶部身份徽标中。
- `getStudentSeatName()` 约在 `735-739` 行：

  ```js
  if (displaySeatName(obs?.seatName)) return displaySeatName(obs.seatName)
  if (displaySeatName(obs?.expectedSeat)) return displaySeatName(obs.expectedSeat)
  return `#${student.studentNo || ''}`
  ```

  这就是“有 IP/机位后老师看不到学号”和“出现 # 号”的直接根因。
- `getStudentIpDisplay()` 约在 `743-746` 行，目前 IP 与身份信息在同一行。
- 课堂桌面接口已经返回学生 `studentNo`，现有后端 `ClassGroupingMapper.xml` 的 `selectDesktopStudents` 也返回 `studentNo`，**这一阶段不需要改后端**。
- 卡片样式在约 `2388-2424` 行，当前 `.seat-badge` 是顶部小徽标，`.student-ip-text` 也是顶部同一行的标签。

### 2.2 拓展课 Python 学情

前端：

- `RuoYi-Vue3/src/components/ExtensionClassPanel/index.vue`
  - 操作行约第 `12` 行，目前只有“新建签到课、成员管理、Python 题单、编辑、归档、签到情况”。
  - `python(row)` 约第 `160` 行，只把 `extensionClassId` 带到 `/python-practice`。
- `RuoYi-Vue3/src/views/business/pythonPractice/index.vue`
  - “查看学情”按钮约在第 `20-27` 行。
  - 学情抽屉约在 `120-126` 行，目前只有学生完成情况、提交次数和薄弱题目。
  - `openAnalytics()` 约在 `319` 行，`loadAnalytics()` 约在 `320` 行。
  - 当前只传 `planVersionId、entryYear、classCode`，没有学生账号、座位号和逐题矩阵。

后端：

- `RuoYi-Vue/ruoyi-business/src/main/java/com/ruoyi/business/service/PythonPracticeService.java`
  - `analytics()` 约在 `487-526` 行。
- `RuoYi-Vue/ruoyi-business/src/main/resources/mapper/business/PythonPracticeMapper.xml`
  - `selectPlanAnalyticsStudents` 约在 `206-231` 行。
  - `selectPlanAnalyticsQuestions` 约在 `232-256` 行。
  - 当前学生查询只返回 `student_id、student_no、student_name、entry_year、class_code`，没有登录账号、年级班级组合标签、拓展课座位号。
- `PythonPracticeTeacherController.java` 的 `/analytics` 接口约在 `112-119` 行，权限为 `business:pythonPractice:analytics`。

已有数据来源：

- `biz_python_practice_progress`：最高分、曾通过标记、提交次数、首次通过时间、最近练习时间。
- `biz_python_practice_submission`：每次提交历史、状态、分数、通过测试点数。
- `biz_python_practice_submission_case`：逐测试点结果。
- `biz_python_practice_question_snapshot`：题干、难度、知识点。
- `biz_python_practice_plan_question`：当前题单题目和顺序。
- `biz_python_practice_plan_class`：题单目标班级。
- `biz_extension_class_member.seat_no`：当前拓展班座位号。

关键边界：

- `biz_extension_plan_member` 只有 `plan_version_id、student_id、dept_id、create_time`，**没有保存 `seat_no`**。
- `seat_no` 只存在当前 `biz_extension_class_member` 表，因此第一版只能显示“当前拓展课座位号”，不能声称是发布时的历史座位号。
- `progress.passed_flag='1'` 是“曾经通过”，`upsertProgress` 不会因为后续提交未通过而清零，不能直接当作“最近一次正确”。
- 逐测试点表已经存在，足以支撑第一版学生×题目矩阵，不需要新增表。
- `selectSubmissionCases` 对隐藏测试点只返回状态和资源消耗，不返回输入、期望输出、程序输出和错误详情；教师学情中也不能泄露这些内容。

### 2.3 题单移除题目后的成绩

- `PythonPracticeService.removeQuestion()` 约在 `455-464` 行，只执行 `deletePlanQuestion`，不删除快照、提交或进度。
- 当前学情按已发布版本查询，所以题目从当前题单移除后，当前学情不再显示该题；历史数据仍在数据库。
- 重新发布新版本后，旧版本仍保留原题目和原数据，必要时可以通过历史版本追溯。

### 2.4 题库引用

前端：

- `RuoYi-Vue3/src/utils/questionWorkbench.js`
  - `cardActions()` 约在 `160-173` 行，目前动作只有 `preview`、`view`、`edit`、`remove`。
- `RuoYi-Vue3/src/views/business/question/components/QuestionCard.vue`
  - 按钮约在 `23-28` 行，没有“引用”。
- `RuoYi-Vue3/src/views/business/question/components/WorkbenchSection.vue`
  - `actionsOf(row)` 约在 `39-49` 行。
- `RuoYi-Vue3/src/views/business/question/index.vue`
  - “查看全部”列表约在 `208-216` 行直接使用 `actionsOf(row)`。
- `RuoYi-Vue3/src/utils/questionWorkbench.js`
  - 公开题列表过滤靠 `isPublic`；其他老师的私有题不会出现在普通教师列表中。

后端权限：

- `BizQuestionMapper.xml` 的 `selectBizQuestionList` 约在 `80-83` 行，非管理员只能看到公开题或自己的题。
- `BizQuestionServiceImpl.selectBizQuestionByQuestionId()` 约在 `74-96` 行，私有题详情只允许创建者或管理员。
- Python：
  - 完整配置读取/保存只允许创建者或管理员，见 `ProgrammingSubmissionService.getTeacherConfig()`、`saveTeacherConfig()`。
  - 公开预览只返回公开测试点，见 `ProgrammingQuestionController` 的 `/preview` 和 `getTeacherPreviewCases()`。
- 画程：
  - 公开预览允许教师看到基础图和标准答案，见 `FlowchartService.teacherPreview()` 约 `79-95` 行。
  - 完整规则、编辑权限和保存仍只允许创建者或管理员，见 `FlowchartService.teacherConfig()`、`saveTeacherConfig()`。
- `QuestionSaveService.save()` 负责普通新增/修改，包含幂等请求键、含图题分叉等复杂逻辑；**不应拿它伪装“引用”接口**，引用应单独实现复制服务。

---

## 三、阶段 A：课堂监控学号与 IP 布局

### A1. 目标

- 学生卡片左上第一行始终显示学号，例如 `01`，不再显示 `#01`。
- 学号后面继续显示姓名。
- IP 放到姓名下方，字体更小、颜色更淡。
- 机位名/期望座位只在有值时作为次要小字显示，不能替代学号。
- 没有学号时显示“学号未登记”，不能空白，也不能回退成机位名。
- 分组视图和普通视图必须完全一致。

### A2. 非目标

- 不改机位助手协议、不修改座位绑定逻辑、不改课堂桌面后端接口。
- 不把“机位名”误当成“学号”。
- 扩展课的“拓展课座位号”不在课堂监控里混用；它属于学情报告的字段。

### A3. 逐文件改动

1. `RuoYi-Vue3/src/views/business/classroomDesktop/index.vue`
   - 新增/改造纯展示函数：
     - `getStudentNumber(student)`：返回去空格后的 `student.studentNo`；空值返回 `学号未登记`。
     - `getStudentMachineLabel(student)`：只返回 `displaySeatName(obs?.seatName)` 或 `displaySeatName(obs?.expectedSeat)`；没有则返回空。
     - `getStudentIpDisplay(student)`：只返回 IP 文本，例如 `内网 IP：10.52.1.23`，不再拼接机位。
     - `getStudentIdentityTitle(student)`：悬浮提示中同时说明学号、姓名、机位和 IP。
   - 分组视图 `208-226` 行和普通视图 `348-366` 行同步改：

     ```text
     第一行：[在线灯] [学号] [姓名]
     第二行：[机位 3号机]（可选，小字） [内网 IP：10.52.1.23]（可选，小字）
     ```

   - 删除顶部 `seat-badge` 中以机位或 `#学号` 为内容的展示。
   - 第二行只有没有机位、没有 IP 时整行不渲染。
   - 第二行使用 `flex-wrap`，窄屏时不要挤压学号和姓名。

2. `RuoYi-Vue3/src/views/business/classroomDesktop/index.vue` 样式
   - 新增 `.student-number-badge`：蓝色/深色主身份标签，字号约 `11-12px`，最大宽度受控，超长省略。
   - 新增 `.student-card-meta`：小字、浅灰/浅绿、允许换行，字号约 `10-11px`。
   - `.student-ip-text` 改为更小的等宽字体和更淡背景，不能和学号争夺视觉层级。
   - 紧凑密度 `.card-compact` 下优先保证学号完整；机位名可省略，IP 保留一行。

3. 建议新增纯函数模块
   - `RuoYi-Vue3/src/views/business/classroomDesktop/studentIdentity.js`
   - 将学号、机位、IP、悬浮提示的格式化抽出来，页面只负责渲染，便于单元测试。

4. 测试
   - `RuoYi-Vue3/src/views/business/classroomDesktop/__tests__/studentIdentity.test.js`
   - 覆盖：
     - 有机位 + 有学号：学号为主，机位为次，不出现 `#`。
     - 有 IP + 有机位 + 有学号：学号仍然第一行，IP 在第二行。
     - 没有学号：显示“学号未登记”，不显示 `#`。
     - 没有机位、没有 IP：第二行不渲染。
     - 离线学生仍显示学号。

### A4. 验收清单

- 普通视图：左上有学号、无 `#`、姓名正常。
- 分组视图：与普通视图一致。
- 有内网 IP：IP 在第二行，字号更小。
- 有机位名：机位名只在第二行，不能盖住学号。
- 无 IP：不出现空标签。
- 无学号：显示“学号未登记”。
- 离线、紧凑列数、390px 左右窄屏都不溢出。
- 历史只读视图和正常课堂视图一致。

---

## 四、阶段 B：拓展课“Python 学情”入口

### B1. 目标

在教师首页的拓展课操作行中，在“成员管理”“Python 题单”旁边增加“Python 学情”，点击后直接进入该拓展班的 Python 题单学情。

### B2. 入口交互

1. 修改 `RuoYi-Vue3/src/components/ExtensionClassPanel/index.vue`
   - 在操作行增加：

     ```vue
     <el-button link type="primary" @click="pythonAnalytics(row)">Python 学情</el-button>
     ```

   - 新增函数：

     ```js
     function pythonAnalytics(row) {
       router.push({
         path: '/python-practice',
         query: {
           extensionClassId: row.extension_class_id,
           analytics: '1'
         }
       })
     }
     ```

   - 历史只读班仍保留“签到情况 → 历史 Python 题单 → 查看学情”的现有入口，不在顶部伪造可编辑入口。

2. 修改 `RuoYi-Vue3/src/views/business/pythonPractice/index.vue`
   - 读取 `extensionRoute.query.analytics`。
   - 当 `analytics=1` 时：
     - 如果该拓展班只有一份已发布题单：自动 `openAnalytics(plan)`。
     - 如果有多份已发布题单：打开一个“选择题单查看学情”的小弹窗，列出题单名称、发布状态、题数，避免自动猜错。
     - 如果没有已发布题单：提示“该拓展班还没有已发布的 Python 题单”，停留在列表页。
   - 若题单只有一个目标班级，打开后自动选班并加载学情，不再让老师重复点一次。
   - 自动打开后使用 `router.replace` 清掉一次性 query，避免刷新后重复弹窗。

3. 页面标题
   - 从拓展课进入时，学情抽屉标题应带拓展班名称，例如：

     ```text
     Python 学情分析 · 周三编程拓展班
     ```

   - 不改变普通课程 Python 题单的入口和权限。

### B3. 验收

- 拓展课操作行能看到“Python 学情”。
- 点击后只显示当前拓展班的题单，不混入其他拓展班或普通班。
- 只有一份已发布题单时一键进入；多份时出现题单选择。
- 无发布题单时有明确空状态，不显示空白抽屉。
- 历史只读班不出现误导性的编辑入口。

---

## 五、阶段 C：Python 学情后端详细数据

### C1. 统计口径

这是本方案最重要的业务口径，必须统一：

| 字段/状态 | 含义 |
| --- | --- |
| `attempted` | 至少有一次正式 `SUBMIT`，`RUN` 样例运行不算提交 |
| `ever_passed` | `progress.passed_flag='1'`，表示曾经通过 |
| `latest_status` | 最近一次正式提交的状态 |
| `latest_passed` | 最近一次正式提交为 `ACCEPTED` |
| `PASSED` | 最近一次正式提交通过 |
| `PASSED_BEFORE` | 曾经通过，但最近一次提交未通过 |
| `FAILED` | 已提交但从未通过 |
| `JUDGING` | 最近一次提交仍在等待/判题中 |
| `NOT_STARTED` | 没有任何正式提交 |

推荐在 UI 中显示：

- `已通过`：最近一次提交通过。
- `曾通过`：以前通过过，最近一次未通过；鼠标悬浮说明“曾通过，之后又提交了未通过版本”。
- `未通过`：提交过但从未通过。
- `未做`：没有正式提交。
- `判题中`：等待结果。

这样既不欺骗老师，也不会把“曾通过”误说成“当前正确”。

### C2. 接口方案

保留现有接口，避免破坏已有调用：

```http
GET /business/python-practice/teacher/analytics
    ?planVersionId={planVersionId}
    &entryYear={entryYear}
    &classCode={classCode}
```

在同一响应中扩展字段。建议新增：

```json
{
  "summary": {
    "targetStudents": 42,
    "startedStudents": 40,
    "completedStudents": 30,
    "completionRate": 71.4,
    "totalSubmissions": 318,
    "averagePassedQuestions": 8.6,
    "everPassedQuestionCount": 360,
    "latestPassedQuestionCount": 320
  },
  "plan": {
    "planId": 12,
    "planName": "拓展课第 3 周 Python 题单",
    "planScope": "extension",
    "extensionClassId": 3,
    "extensionClassName": "周三编程拓展班",
    "entryYear": "2024",
    "classCode": "3",
    "classLabel": "2024级3班",
    "versionNo": 2,
    "publishedAt": "2026-12-01 10:00:00",
    "questionCount": 12
  },
  "students": [
    {
      "student_id": 101,
      "student_no": "01",
      "student_name": "张三",
      "user_name": "20240101",
      "entry_year": "2024",
      "class_code": "3",
      "class_label": "2024级3班",
      "seat_no": 8,
      "extension_class_id": 3,
      "extension_class_name": "周三编程拓展班",
      "question_count": 12,
      "attempted_count": 12,
      "passed_count": 10,
      "completed_count": 10,
      "submit_count": 28,
      "last_practice_time": "2026-12-01 15:20:00",
      "cells": []
    }
  ],
  "questions": [
    {
      "question_id": 301,
      "sort_no": 1,
      "question_title": "两数之和",
      "difficulty": "SIMPLE",
      "knowledge_points": "输入,变量",
      "practical_mode": "PYTHON",
      "target_student_count": 42,
      "attempted_student_count": 40,
      "passed_student_count": 30,
      "failed_student_count": 10,
      "untouched_student_count": 2,
      "submit_count": 80,
      "passRate": 71.4,
      "attemptRate": 95.2,
      "average_attempts": 2.0,
      "average_best_score": 84.5,
      "common_failure": "WRONG_ANSWER"
    }
  ],
  "charts": {
    "completion": {
      "allPassed": 30,
      "partial": 10,
      "notStarted": 2
    },
    "studentCompletionBuckets": [
      { "label": "0题", "count": 2 },
      { "label": "1-3题", "count": 5 },
      { "label": "4-6题", "count": 9 },
      { "label": "7-9题", "count": 12 },
      { "label": "10-12题", "count": 14 }
    ],
    "knowledgePoints": [
      { "name": "输入", "attempted": 80, "passed": 55, "rate": 68.8 }
    ],
    "submissionTrend": [
      { "date": "2026-11-28", "submissions": 25, "passed": 18 }
    ]
  }
}
```

`cells` 每项建议为：

```json
{
  "question_id": 301,
  "sort_no": 1,
  "question_title": "两数之和",
  "difficulty": "SIMPLE",
  "knowledge_points": "输入,变量",
  "practical_mode": "PYTHON",
  "status": "PASSED",
  "attempted": true,
  "ever_passed": true,
  "latest_passed": true,
  "best_score": 100,
  "latest_score": 100,
  "submit_count": 3,
  "passed_case_count": 4,
  "total_case_count": 4,
  "first_pass_time": "2026-11-30 09:20:00",
  "last_practice_time": "2026-12-01 15:20:00",
  "recent_submissions": [
    {
      "submission_id": 9001,
      "submitted_at": "2026-12-01 15:20:00",
      "submit_type": "SUBMIT",
      "status_code": "ACCEPTED",
      "status_message": "通过",
      "score": 100,
      "passed_case_count": 4,
      "total_case_count": 4
    }
  ]
}
```

再增加一个按需加载的学生明细接口，避免主列表塞入过多提交历史：

```http
GET /business/python-practice/teacher/analytics/student
    ?planVersionId={planVersionId}
    &entryYear={entryYear}
    &classCode={classCode}
    &studentId={studentId}
```

权限继续保持 `business:pythonPractice:analytics`，服务端仍校验：

- 当前教师能访问该部门/题单/班级。
- 拓展课题单走 `extensionService.authorized(extensionClassId, false)`。
- 普通题单走现有 `ensureManagedClass`。
- 学生必须属于该题单的目标班级或冻结拓展名单。

### C3. Mapper/Service 改动

1. `PythonPracticeMapper.xml`
   - 扩展 `selectPlanAnalyticsStudents`：
     - 增加 `u.user_name`。
     - 增加 `pc.entry_year、pc.class_code` 和 `CONCAT(pc.entry_year,'级',pc.class_code,'班') AS class_label`。
     - 拓展课使用 `COALESCE(cm.display_name,u.nick_name) AS student_name`。
     - `LEFT JOIN biz_extension_class_member cm ON cm.student_id=s.student_id AND cm.extension_class_id=p.extension_class_id`。
     - `LEFT JOIN biz_extension_class e ON e.extension_class_id=p.extension_class_id`。
     - 返回 `cm.seat_no、e.class_name AS extension_class_name`。
   - 扩展 `selectPlanAnalyticsQuestions`：
     - 增加 `q.sort_no`。
     - 增加 `snap.practical_mode` 或通过 `biz_data_lab_snapshot` 判断。
     - 增加 `failed_student_count、untouched_student_count、average_attempts、average_best_score、common_failure`。
     - 保留原有 `passRate、attemptRate`，避免旧前端失效。
   - 新增 `selectPlanAnalyticsCells`：
     - 一条 SQL 返回学生×题目基础单元，不在 Java 里逐学生发查询。
     - `LEFT JOIN biz_python_practice_progress` 取 `passed_flag、best_score、submit_count、first_pass_time、last_practice_time`。
     - 用最近一次 `submit_type='SUBMIT'` 的提交补齐 `latest_status、latest_score、passed_case_count、total_case_count`。
     - `CUSTOM_RUN` 和 `RUN` 不作为正式提交计入“曾通过/完成率”。
   - 新增 `selectPlanAnalyticsSubmissionTrend`：
     - 按 `submitted_at` 日期分组，返回提交数和通过数，默认最近 14 天。
   - 若第一版要顺带支持普通题单中的 `DATA_LAB`：
     - `DATA_LAB` 单独映射为“已提交/已评分”，不要伪装成 Python 的 `ACCEPTED`。
     - 如果时间不够，第一版在 UI 中对 `DATA_LAB` 显示“实验题不参与 Python 逐题判分矩阵”，不让它影响 Python 通过率。

2. `PythonPracticeMapper.java`
   - 新增上述单元格查询、趋势查询的 Mapper 方法。
   - 原有方法签名保持不变。

3. `PythonPracticeService.java`
   - 保留 `analytics(...)` 入口和现有返回字段。
   - 增加 `plan` 头部信息。
   - 将学生和题目查询结果组织成 `cells`。
   - 在 Java 层统一计算状态，避免 SQL 和前端各写一套口径。
   - 增加 `studentAnalyticsDetail(...)`，按需返回单个学生的逐题历史和最近提交。
   - 所有“家长/教师可见”的状态文案只输出事实，不输出隐藏测试点的输入/答案/输出。

4. `PythonPracticeTeacherController.java`
   - 保留 `/analytics`。
   - 新增 `/analytics/student`。
   - 两个接口都保持 `@PreAuthorize("@ss.hasPermi('business:pythonPractice:analytics')")`。

### C4. 性能与安全

- 主学情用固定数量查询（学生、题目、单元格、趋势），不要按学生逐个请求。
- 默认最多返回 200 名学生；超过上限时只返回汇总并提示教师缩小班级，避免超大班级拖慢页面。
- 拓展课纯 Python 班级通常 50 人以内，单元格量很小。
- 隐藏测试点只显示“通过/未通过”和数量，不返回输入、期望输出、程序输出和错误详情。
- 学生登录账号只对具备学情权限的教师/教研员可见，不进入学生端接口。

---

## 六、阶段 C2：Python 学情前端

### C2.1 页面结构

修改 `RuoYi-Vue3/src/views/business/pythonPractice/index.vue`，把当前 `78%` 学情抽屉升级为详细分析抽屉：

```text
Python 学情分析 · 题单名称
├─ 题单信息：拓展班/目标班级/题数/版本/发布时间
├─ 汇总卡：目标学生、已开始、全部曾通过、完成率、提交次数、人均通过题数
├─ 图表区
│  ├─ 完成率环形图
│  ├─ 每题通过率横向柱状图
│  ├─ 学生完成题数分布
│  ├─ 知识点通过率
│  └─ 近14天提交/通过趋势
├─ Tab：学生×题目矩阵
├─ Tab：学生明细
└─ Tab：薄弱题目
```

### C2.2 学生×题目矩阵

- 行：学生。
- 列：按 `sort_no` 排序的第 1～12 题（题数动态，不写死 12）。
- 首列固定显示：
  - 学号
  - 姓名
  - 登录账号
  - 年级班级
  - 拓展课座位号（仅拓展班显示）
- 单元格状态：
  - `已通过`：绿色勾。
  - `曾通过`：琥珀色。
  - `未通过`：红色叉。
  - `未做`：灰色横线。
  - `判题中`：蓝色点。
- 鼠标悬浮显示：题号、题名、最好分、最近分、提交次数、最近练习时间。
- 点击学生行或单元格打开个人明细抽屉。
- 首列 `position: sticky; left: 0`，横向滚动时保持学生身份可见。
- 空状态明确显示“该班还没有正式提交”或“该题单没有题目”。

### C2.3 学生明细

个人抽屉显示：

- 姓名、学号、登录账号、年级班级、拓展课座位号。
- 已完成题数/总题数、曾通过题数、最近通过题数、总提交次数、最近练习。
- 第 1～12 题逐题卡片：
  - 题号、题名、知识点、难度。
  - 状态（已通过/曾通过/未通过/未做/判题中）。
  - 最好分、最近分、提交次数。
  - 最近一次提交时间、通过测试点数/总测试点数。
  - 最近 5 次提交的状态，不展示隐藏测试点详情。
- 如果后续要“查看学生代码”，复用已有教师端 Python 批改/提交权限接口，单独确认，不在本方案默认扩大代码可见范围。

### C2.4 图表

复用现有：

- `RuoYi-Vue3/src/views/business/teacher/components/InsightChart.vue`
- 已安装的 `echarts` 5.6.0。

建议至少 5 个图表：

1. 完成率环形图：全部曾通过 / 部分完成 / 未开始。
2. 每题通过率横向柱状图：按题号排序，低通过率用暖色。
3. 学生完成题数分布：0、1-3、4-6、7-9、10-12 动态分桶。
4. 知识点通过率：按题目知识点汇总，注明“按题目次数统计”。
5. 近 14 天提交/通过趋势折线图。

图表数据由后端 `charts` 字段或前端根据 `students/questions/cells` 计算；不要在图表里显示隐藏测试点内容。

### C2.5 前端测试

- 新增 `RuoYi-Vue3/src/utils/__tests__/pythonAnalytics.test.js` 或同目录纯函数测试：
  - 题号排序。
  - 状态计算（已通过/曾通过/未通过/未做/判题中）。
  - 完成率、通过率、分桶。
  - 拓展课身份字段映射。
- `RuoYi-Vue3/src/utils/__tests__/questionWorkbenchPage.test.js` 补充：
  - 新按钮不会影响原有查看/编辑/删除逻辑。
- 浏览器验收：
  - 普通题单学情。
  - 拓展课学情。
  - 有座位号/无座位号学生。
  - 多题、空提交、单题、窄屏。

---

## 七、阶段 D：题单移除题目后的成绩口径

### D1. 当前事实

移除题目只删 `biz_python_practice_plan_question` 关联：

- 不删 `biz_python_practice_submission`。
- 不删 `biz_python_practice_submission_case`。
- 不删 `biz_python_practice_progress`。
- 当前学情按当前发布版本查询，所以移除后当前报告不再显示该题。
- 重新发布新版本后，旧版本仍保留原题和历史数据，可用于追溯。

### D2. 推荐产品口径

默认采用“**数据保留，当前题单不展示**”：

- 这是合理且安全的行为：移除题目不应销毁学生历史学习记录。
- 当前学情的完成率、薄弱题、图表只统计当前题单题目，不把已移除题偷偷算进分母。
- 在题单设计器点击“移除”时增加确认提示：

  ```text
  移除后，当前题单学情将不再显示这道题；
  学生历史提交和进度仍会保留，不会被删除。
  ```

- 不在当前学情报告里默认展示“已移除题”，避免老师误以为它仍属于本次作业。

### D3. 可选的后续增强

如果老师确实需要查看“历史已移除题”，再单独增加：

- 学情抽屉中的“历史题（不计入当前统计）”折叠区。
- 或按历史题单版本打开报告，并明确标注“历史版本，不是当前题单”。

这需要额外确认产品口径和查询范围，第一版不做。

---

## 八、阶段 E：题库 Python/画程“引用”

### E1. 产品定义

“引用”不是编辑别人的题，而是：

```text
原题（老师 A） --复制--> 新题（当前老师 B，独立 ID、独立创建者）
```

- 原题、原测试点、原课程引用、原成绩完全不变。
- 新题创建者是当前老师。
- 新题默认不公开，由引用者确认后再公开。
- 引用成功后自动打开新题编辑器，老师可以直接修改并保存。

### E2. 显示条件

前端 `cardActions` 增加 `reference` 动作，只有同时满足才显示：

- 当前用户有 `business:question:add`。
- 题目是 `practical`。
- `practicalMode` 为 `PYTHON` 或 `FLOWCHART`。
- 当前用户是原题创建者/管理员，或原题是公开题。

其他题型第一期不显示“引用”，避免文件作品、选择题图片、评分项等复杂关联被误复制。

### E3. 后端接口

新增：

```http
POST /business/question/{questionId}/reference
```

控制器权限：

```java
@PreAuthorize("@ss.hasPermi('business:question:add')")
```

服务端再次校验（不能只靠前端）：

1. 当前用户有新增题目权限（控制器已校验）。
2. 原题存在。
3. 原题是 Python 或画程操作题。
4. 原题是公开题，或当前用户是创建者/管理员。
5. 不支持的类型直接拒绝，不返回部分复制结果。

建议返回：

```json
{
  "code": 200,
  "data": {
    "questionId": 4567,
    "sourceQuestionId": 1234,
    "copyMode": "PUBLIC_CONTENT",
    "warnings": [
      "已复制公开样例；隐藏测试点和原参考代码未复制，请由引用者自行补充。"
    ]
  }
}
```

### E4. 复制范围

默认策略：

| 内容 | 其他老师的公开题 | 自己的题/管理员 |
| --- | --- | --- |
| 题干、难度、知识点、说明、限制条件 | 复制 | 复制 |
| Python 起始代码、输入/输出说明、样例解释 | 复制 | 复制 |
| Python 公开测试点 | 复制 | 复制 |
| Python 隐藏测试点 | **不复制** | 可复制 |
| Python 参考代码 `answer` | **不复制** | 可复制 |
| 画程基础图 `starterJson` | 复制 | 复制 |
| 画程标准答案 `answerJson` | 复制（本来公开预览可见） | 复制 |
| 画程规则 `rulesJson` | 根据答案重新生成 | 可复制 |
| 画程编辑权限 `permissionsJson` | 使用默认值 | 可复制 |
| 原题创建者、创建时间、题目 ID | 不复制 | 不复制 |
| 统计、提交、课程引用 | 不复制 | 不复制 |

Python 复制后：

- `externalId` 置空，避免撞系统题号。
- `validationStatus='DRAFT'`。
- `contentVersion=1`。
- `validatedAt/validatedBy` 清空。
- `createBy/updateBy` 改为当前用户。
- 标题建议加“（引用）”，但不要在数据库层假设标题唯一。

画程复制后：

- `configRevision` 重置为初始版本。
- `permissionsJson` 使用默认编辑权限。
- `rulesJson` 通过现有画程规则生成/校验逻辑生成。
- 不直接裸插未校验 JSON，必须走 `FlowchartService` 的规范化与结构检查能力。

### E5. 前端改动

1. `RuoYi-Vue3/src/utils/questionWorkbench.js`
   - `cardActions()` 增加 `reference`。
   - 增加公开题判断辅助函数，兼容 `'Y'`、`'1'` 和小写值。

2. `RuoYi-Vue3/src/views/business/question/components/QuestionCard.vue`
   - 增加：

     ```vue
     <el-button v-if="actions.includes('reference')" link type="primary" @click="emit('reference')">引用</el-button>
     ```

   - `defineEmits` 增加 `reference`。

3. `RuoYi-Vue3/src/views/business/question/components/WorkbenchSection.vue`
   - 透传 `@reference` 事件。

4. `RuoYi-Vue3/src/views/business/question/index.vue`
   - 工作台四个模块和“查看全部”卡片都绑定 `@reference="handleReference"`。
   - `handleReference(row)`：
     - 先设置引用中状态，防重复点击。
     - 调 `referenceQuestion(row.questionId)`。
     - 成功后刷新四个模块/当前列表。
     - 用返回的新 `questionId` 调用现有 `handleUpdate({ questionId })` 打开编辑器。
     - 若返回 `warnings`，用 `ElMessageBox.alert` 明确告诉老师哪些内容没有复制。

5. `RuoYi-Vue3/src/api/business/question.js`
   - 增加：

     ```js
     export function referenceQuestion(questionId) {
       return request({ url: `/business/question/${questionId}/reference`, method: 'post' })
     }
     ```

### E6. 后端改动

1. 新增 `RuoYi-Vue/ruoyi-business/src/main/java/com/ruoyi/business/service/QuestionReferenceService.java`
   - 负责加载原题、权限判断、复制基础题、复制 Python/画程配置。
   - 使用 `@Transactional(rollbackFor = Exception.class)`，任何一步失败都不留下半道题。
   - 不使用 `QuestionSaveService` 的幂等键和含图题分叉逻辑，避免把“引用”与普通保存混在一起。

2. `BizQuestionController.java`
   - 增加 `reference` 接口。

3. Python 配置
   - 复用 `ProgrammingJudgeMapper.selectConfig`、`selectTestCases`。
   - 新题插入后写 `ProgrammingQuestionConfig`。
   - 只写允许复制的测试点；公开测试点保持 `isPublic='1'`。

4. 画程配置
   - 复用 `FlowchartMapper.selectQuestionConfig`。
   - 用 `FlowchartService` 的规范化/规则校验生成新配置。
   - 新题没有完整复制原规则时，使用答案重新生成，避免把“半套规则”写进去。

5. 基础题
   - 调用现有 `IBizQuestionService.insertBizQuestion(copy)`，让创建者自动落到当前用户。
   - 复制后清空 `questionId、creatorId、createBy、createTime、updateBy、updateTime` 等不应继承的字段。

### E7. 测试

后端新增 `QuestionReferenceServiceTest`：

- 公开 Python 题：能引用；新题创建者是当前用户；原题不变；公开测试点复制；隐藏测试点和参考代码不复制。
- 自己的 Python 题：可完整复制。
- 他人私有 Python 题：服务端拒绝。
- 公开画程题：基础图、标准答案复制；规则可生成/校验；原题不变。
- 非 Python/画程题：拒绝。
- 复制过程中配置写入失败：基础题回滚，不留半成品。

前端：

- `questionWorkbench.test.js` 增加：
  - 他人公开 Python 题有 `reference`。
  - 他人公开画程题有 `reference`。
  - 文件作品、选择题、判断题没有 `reference`。
  - 没有 `business:question:add` 不显示 `reference`。
  - 原题仍然没有“编辑/删除”越权按钮。
- 页面源码测试增加：
  - 工作台和“查看全部”都绑定 `reference`。
  - 引用成功后使用返回的 `questionId` 打开编辑器，不误用原题 ID。

浏览器验收：

- 教师 A 创建公开 Python 题；教师 B 引用，编辑器出现新题；保存后原题仍只有 A 能编辑。
- 教师 A 创建公开画程题；教师 B 引用，基础图/答案可在新题中修改；原题不变。
- 未授权账号看不到引用按钮，直接调接口被服务端拒绝。

---

## 九、实施顺序与文件清单

### 9.1 推荐顺序

1. **A：课堂学号/IP**  
   先改纯前端和测试，风险最低，先解决老师最直接的课堂定位问题。

2. **C 的后端数据层**  
   先补 `PythonPracticeService/Mapper` 的身份字段、逐题单元格和状态口径。

3. **B + C2：拓展课入口与学情前端**  
   后端稳定后再做矩阵、图表和拓展课入口，避免前端反复改字段。

4. **D：移除题目说明**  
   在题单设计器补确认文案；不删除历史数据。

5. **E：题库引用**  
   最后做复制服务，因为它涉及权限、敏感测试点和画程配置，单独验收。

### 9.2 前端文件

- `RuoYi-Vue3/src/views/business/classroomDesktop/index.vue`
- `RuoYi-Vue3/src/views/business/classroomDesktop/studentIdentity.js`（建议新增）
- `RuoYi-Vue3/src/views/business/classroomDesktop/__tests__/studentIdentity.test.js`（建议新增）
- `RuoYi-Vue3/src/components/ExtensionClassPanel/index.vue`
- `RuoYi-Vue3/src/views/business/pythonPractice/index.vue`
- `RuoYi-Vue3/src/utils/questionWorkbench.js`
- `RuoYi-Vue3/src/views/business/question/components/QuestionCard.vue`
- `RuoYi-Vue3/src/views/business/question/components/WorkbenchSection.vue`
- `RuoYi-Vue3/src/views/business/question/index.vue`
- `RuoYi-Vue3/src/api/business/question.js`
- 视需要新增 `RuoYi-Vue3/src/utils/__tests__/pythonAnalytics.test.js`

### 9.3 后端文件

- `RuoYi-Vue/ruoyi-business/src/main/java/com/ruoyi/business/service/PythonPracticeService.java`
- `RuoYi-Vue/ruoyi-business/src/main/java/com/ruoyi/business/mapper/PythonPracticeMapper.java`
- `RuoYi-Vue/ruoyi-business/src/main/resources/mapper/business/PythonPracticeMapper.xml`
- `RuoYi-Vue/ruoyi-business/src/main/java/com/ruoyi/business/controller/PythonPracticeTeacherController.java`
- `RuoYi-Vue/ruoyi-business/src/main/java/com/ruoyi/business/service/QuestionReferenceService.java`（新增）
- `RuoYi-Vue/ruoyi-business/src/main/java/com/ruoyi/business/controller/BizQuestionController.java`
- 视需要新增 `QuestionReferenceServiceTest.java`

### 9.4 文档与发布

正式实施完成后再更新：

- `contexts/PROJECT_CORE.md`：当前焦点、已验证状态、风险、下一步。
- `docs/architecture/`：如新增 Python 学情接口或题库引用服务，补系统/数据边界说明。
- 对应专题目录：建议新建
  - `contexts/python-analytics/requirements.md`
  - `contexts/python-analytics/design.md`
  - `contexts/python-analytics/tasks.md`
  - `contexts/question-reference/requirements.md`
  - `contexts/question-reference/design.md`
  - `contexts/question-reference/tasks.md`
- 正式发布时再登记 `contexts/RELEASE_LOG.md` 和 `biz_platform_update`；本轮不发布。

---

## 十、测试与验收

### 10.1 后端

在 `RuoYi-Vue` 目录执行定向测试：

```powershell
mvn -pl ruoyi-business -am test `
  "-Dtest=PythonPractice*Test,Programming*Test,Flowchart*Test,QuestionReferenceServiceTest" `
  "-Dsurefire.failIfNoSpecifiedTests=false" `
  "-DforkCount=0"
```

通过后再跑受影响模块全量，重点看：

- 现有普通班 Python 学情字段不丢。
- 拓展课/历史只读题单成员范围不混班。
- 逐题状态与 `passed_flag` 口径一致。
- 隐藏测试点没有进入学情响应。
- 引用失败能整笔回滚。

### 10.2 前端

```powershell
Set-Location RuoYi-Vue3
npm run test:seat-helper
npm run test:question-workbench
npm run build:prod
```

如果新增 Python 学情纯函数测试，需要把它加入 `package.json` 的测试入口或单独用 `node --test` 执行。

### 10.3 浏览器验收

前置：本机前后端已启动，使用本地联调账号，不碰生产环境。

至少验证：

1. 教师进入课堂监控：
   - 有 IP / 无 IP。
   - 有机位 / 无机位。
   - 无学号。
   - 离线学生。
   - 分组视图和普通视图。
   - 390px 左右窄屏。
2. 拓展课：
   - 成员管理、Python 题单、Python 学情三个入口都在。
   - 学情显示登录账号、年级班级、当前拓展课座位号。
   - 学生×题目矩阵列数、排序、颜色正确。
   - 个人明细能看到逐题状态和最近提交。
   - 图表在桌面和窄屏都能渲染。
3. 题库引用：
   - 公开 Python/画程题出现“引用”。
   - 引用后打开的是新题，不是原题。
   - 原题仍不能编辑/删除。
   - 新题默认私有。
   - 隐藏测试点和参考代码没有被默认复制。

---

## 十一、风险、回滚与边界

### 风险

1. **学号字段为空**  
   不能回退成机位名或 `#`，统一显示“学号未登记”；否则又会造成老师定位错误。

2. **“曾通过”口径误解**  
   如果 UI 只写“通过”，老师可能误以为最近一次提交通过。必须同时显示“曾通过/最近提交未通过”的说明。

3. **拓展课座位号不是历史快照**  
   当前只能 join 当前成员表。学生移出拓展班后，历史题单可能没有座位号；第一版显示“当前无座位号”，不伪造历史座位。

4. **大数据量**  
   学情矩阵按班级返回，不按学生逐个请求；设置 200 人上限和分页/缩小班级提示，避免大班卡死。

5. **引用泄露敏感判题数据**  
   其他老师的隐藏测试点和参考代码默认不复制；如果用户要求完整复制，需要单独确认并补权限/审计说明。

6. **画程配置复制不完整**  
   必须复用现有规范化和规则校验，不能直接把未经校验的 JSON 插入新题，否则新题可能打不开或结构检查失效。

### 回滚

- 前端改动：保留上一版 release，可直接切回旧前端。
- Python 学情接口：保留原有字段，新增字段向后兼容；如前端异常，可先隐藏新入口，不影响原题单。
- 题库引用：引用是新增入口，不修改原题；回滚只需下掉按钮/接口，不涉及数据修复。
- 本地测试如需回滚数据库，只恢复本轮新增测试数据；不触碰其他会话未提交改动。

---

## 十二、需要用户确认的四个业务选择

> 下面是本方案推荐默认值。用户确认后再进入编码，避免实现到一半改口径。

### 1. 移除题单题目后，是否显示“历史已移除题”？

**推荐：第一版不显示，只保留数据。**

- 当前题单学情只统计当前题目。
- 不删除历史提交、进度和逐测试点结果。
- 如果以后要看历史题，再做“历史版本/历史已移除题”折叠区，并明确标注“不计入当前统计”。

可选方案：

- A（推荐）：当前不显示，历史数据保留。
- B：增加“历史已移除题”折叠区，但不计入完成率。
- C：彻底删除历史数据（不推荐，破坏审计和回滚）。

### 2. 引用其他老师的 Python/画程题，复制范围是什么？

**推荐：默认只复制公开内容。**

- Python：题干、配置、公开样例、起始代码；不复制隐藏测试点、参考代码。
- 画程：题干、基础图、标准答案；规则按答案重新生成，编辑权限用默认值。
- 自己的题或管理员：可以完整复制。

可选方案：

- A（推荐）：公开内容复制，敏感判题配置不复制。
- B：全部复制，包括隐藏测试点和参考代码（需要接受敏感内容可见风险）。

### 3. 拓展课学情显示“当前座位号”还是“发布时的历史座位号”？

**推荐：第一版显示当前拓展课座位号。**

原因：

- `biz_extension_plan_member` 没有保存 `seat_no`。
- 要保证历史快照，必须新增字段或新表，属于 DDL，需要单独备份、迁移和回滚方案。

可选方案：

- A（推荐）：显示当前座位号；无则显示“未设置/已移出”。
- B：新增历史座位快照字段/表，题单发布时冻结座位号。

### 4. 引用生成的新题默认公开还是私有？

**推荐：默认私有（不公开）。**

- 引用者先修改、补测试点、验证通过，再手动设为公开。
- 避免一引用就把别人的题目内容自动发布给全校。

可选方案：

- A（推荐）：默认私有。
- B：默认公开（需要引用者明确接受）。

### 另外两个建议一并确认

- 课堂卡片第二行是否保留“机位名”小字？  
  **建议保留**，但只能小字、次要显示；没有机位时不显示。
- 拓展课“Python 学情”入口是否采用“自动打开唯一题单，多题单时让老师选择”？  
  **建议采用**，避免猜错题单。

---

## 十三、本轮完成标准

本方案通过后，编码阶段按以下标准收口：

- 课堂监控两种视图都不再出现 `#学号`，学号始终优先。
- 拓展课有“Python 学情”入口，学情包含账号、年级班级、座位号。
- 学情有学生×题目矩阵、逐题状态、个人明细和至少 5 组图表。
- `passed_flag` 口径在 UI 和服务端一致，明确区分“曾通过”和“最近通过”。
- 移除题单题目不删除历史数据，当前学情不偷偷改变分母。
- 题库 Python/画程题可引用为当前教师的新题，原题不变。
- 后端定向测试、前端测试、`build:prod` 和浏览器验收通过。
- 未验证的内容不得写成已通过；正式发布前必须重新做目标环境备份、SQL 检查和发布登记。

---

## 2026-12-13 电影广告风格宣传片提案

本任务按用户「先生成一个方案」的要求停留在提案阶段。独立方案见 [《看见成长》电影广告方案](宣传片方案_电影广告版.md)。

- **已完成内容** 核对项目核心事实、架构入口、相关前端页面、已有宣传片工程与本机制作条件。形成 75 秒主片的创意、11 镜分镜、旁白、声音、代码路线、分阶段产物及验收要求。
- **已修改文件** 新增根目录 `宣传片方案_电影广告版.md`，在本文件追加本任务进度。原有 `promo/`、`宣传片/`、`宣传片方案.md` 与所有既有业务修改保持保留。
- **技术决策** 推荐独立 `promo-cinematic/` 工程，采用 Three.js / WebGL、自有时间轴、Playwright 逐帧采集与 FFmpeg 合成。当前仅记录方案，尚未安装依赖或创建制作工程。
- **测试结果** 完成文件及相关源码入口核对、Python 包导入检查、JavaScript 依赖解析和显卡枚举。时间线与文档交付核对见本轮终端记录。业务构建、登录验证、实际编码、浏览器 GPU、三维画面和声音质量均未测试。
- **未解决问题** 创意方向待用户确认，原生 4K 渲染速度、旧素材隐私与清晰度、配音和音乐质量及授权均待制作阶段验证。真实人物镜头尚无已落实的素材或生成渠道。
- **下一阶段任务** 创意通过后先完成 3 张风格关键帧、10—12 秒含真实 UI 的样片及渲染基准，再进入全片预演与精修。不改业务、数据库或正式环境，不提交或推送 Git。

### 《看见成长》制作准备 · 2026-12-13

- **已完成内容** 用户确认方案。核对本机渲染条件、原标识、界面和字体，安装独立工程依赖。
- **已修改文件** `promo-cinematic/` 下的依赖清单、时间线、准备脚本和限时运行脚本，以及本进度记录。
- **技术决策** 采用独立 Three.js 0.170.0 与本机 Chromium。教研截图仅保留顶部工具区，排除个人信息和网址。
- **测试结果** 独立安装成功。WebGL 2 报告 RTX 4060，试音返回 MP3，Noto 字体元数据标注 SIL OFL 1.1。
- **未解决问题** 尚未完成画面与成片验证，合成旁白公开投放权利待核实。
- **下一阶段任务** 制作键盘、显示器、纸船和三张风格帧，试渲 12 秒样片。

### 《看见成长》风格样片 · 2026-12-13

- **已完成内容** 完成键盘、纸船、显示器、教室模型，教材书架和品牌落版。修正笔筒穿模、焦点与晨光。
- **已修改文件** `promo-cinematic/desk.js`、`film.js`、`stage.html`、`scripts/render.mjs` 和本记录。
- **技术决策** 使用真实三维几何和景深，叠加品牌图与教材截屏。由浏览器逐帧渲染，独立编码每个镜头。
- **测试结果** 5 张静帧及 12 秒 1080p 无声样片成功，样片渲染约 18 秒，两段各 150 帧，已抽看 6 帧。
- **未解决问题** 全片配音、混音及正式 4K 画质待验。
- **下一阶段任务** 补齐教学主线、中文配音和原创音乐，完成全片预演。

### 《看见成长》全片预演 · 2026-12-13

- **已完成内容** 11 段画面、12 句中文合成旁白、原创程序配乐、轻音效和同步字幕。完成 960 × 540 全片分段预演，复查后调整书封与教研裁切、字幕底色。
- **已修改文件** `promo-cinematic/film.js`、`desk.js`、`scripts/audio.py`、`PLANS.md`。
- **技术决策** 教材和教研采用原页面局部，其余课堂操作采用显式标注的动态图形。帆船画作是原创示例。Python 执行同一段代码，输出为合计 54 分钟。
- **测试结果** 预演 1875 帧，25 帧/秒。已抽看每段构图，旁白、混音和无旁白底乐各 360 万采样帧，48 kHz 双声道。
- **未解决问题** 配音用于本地审看，公开使用权利未核定。实机试听、会场投影尚未验证。
- **下一阶段任务** 原生 4K 渲染，输出多规格文件、音轨、封面和可重建工程，核对成片技术指标。

### 《看见成长》成片交付 · 2026-12-13

- **已完成内容** 交付 75 秒 4K、1080p、540p 预览、12 秒样片、封面、关键帧、字幕、独立音轨、源码归档、说明及 SHA-256 清单。成片目录为 `宣传片_电影广告版/`。
- **已修改文件** 独立工程 `promo-cinematic/`、成片目录、方案状态及本记录。既有宣传片、业务源码、数据库和服务器保留原状。
- **技术决策** 3840 × 2160 原生逐帧渲染，25 帧/秒，H.264、BT.709、AAC。整片从同一主片缩制。教研和教材取自截图，题型、编程、流程图、打字、批改、学情采用标注的示意画面。
- **测试结果** 4K 渲染约 255 秒。已修正响度测量结果后附日志导致的解析失败。三版分别完整解码 1875 帧，黑帧 0，综合响度 −15.98 LUFS，真峰值 −1.58 dBTP，静止集中于片尾。另验收 300 帧样片、12 条字幕和双路 WAV，抽看 15 帧，归档完整性检查通过。详见 `宣传片_电影广告版/技术验收.md`。
- **未解决问题** 未人工全程试听，未做会场设备或电视台送播验收。公开使用合成配音、标识、截图及教材封面的权利待核定。
- **下一阶段任务** 建议用 1080p 在目标设备试听试看，再决定是否调整旁白、配乐或补录实际操作。没有提交、推送或部署。

### 《看见成长》第二版 · 只读核查 · 2026-12-13

- **已完成内容** 核查本机教学库、9 月迁移文件、课例入库凭证、现有影片与素材目录。
- **已修改文件** `promo-v2/local.py`、`archive.py`、`run.ps1`、`.gitignore` 和本记录。
- **技术决策** 本机事务只读后回滚，迁移文件只解析指定表，不执行、不还原。排除集中生成的教研回复、测试任务和未授权人像。
- **测试结果** 快照可解析 232 条流程图和 3977 条 Python 练习记录。此处为筛选前数量，不能作为宣传统计。
- **未解决问题** 本机附件与库指针并不全匹配，个人作品对外授权没有找到完整凭证。
- **下一阶段任务** 选取可复核的匿名片段、课堂汇总和已发布课例，离线采集真实组件操作。

### 《看见成长》第二版 · 筛选 · 2026-12-13

- **已完成内容** 取海龟绘图参数、五份流程图局部、一个自然班按分钟统计的提交数与批改项，核对教研帖与上架记录。
- **已修改文件** `promo-v2/collect.py`、`capture.mjs`、`run.ps1`、本记录。匿名素材留在独立目录。
- **技术决策** 保留不同课次和月份。仅还原几何路径，不运行学生代码。图中文字白名单，重新编号。仅在脱机浏览器挂载现有画程组件。
- **测试结果** 7 个可见节点，适应、放大两次均通过。课堂样本 45 份，每份两项批改，不推断满分率。课例 3 节，去重资源 17 项。
- **未解决问题** 不使用姓名、逐人分数、活动照片或未经授权的声音。未找到可以直接使用的完整学生实践附件。
- **下一阶段任务** 实现摄影、声音和小样，实看后修剪。

### 《看见成长》第二版 · 纪实来源复核 · 2026-12-13

- **已完成内容** 按当次授权只读核验 130 纪实、附件和授权字段。取 8 主题下 76 张有效纪实原图，按原文件摘要去重，移除照片元数据。
- **已修改文件** `promo-v2/audit_photos.py`、`photos.py`、`prepare.py`、本记录。未改业务文件。
- **技术决策** 仅从有效纪实帖解析受限图片路径，按本机审看片范围处理。当前代码已支持同主题可见留言图片的令牌分享，分享开关不能替代外宣许可。
- **测试结果** 76 图均可解码，原件共 147312872 字节，76 个独立摘要。35 项教研附件信息未命中授权关键词。重新验证课堂样本同课次、45 位不同学生及重试分布通过。
- **未解决问题** 没有找到可核验的对外传播或肖像许可，不能确认校方线下是否另有文件。未把原始内容送外部识别。
- **下一阶段任务** 本机遮蔽人脸与文字，制作空间矩阵、标志汇聚及声音，完成双项复审。

### 《看见成长》第二版 · 初剪与口径复核 · 2026-12-13

- **已完成内容** 独立内容与视觉初审，13 段预览，51 张选片，重核 130 和历史迁移归档。
- **已修改文件** `promo-v2` 内的 `film.js`、`matrix.js`、`optics.js`、`timeline.json`、`practice.py`、`verify130.py`、渲染和脱敏工具、本记录。
- **技术决策** 八月绘图仅以历史归档标注。重试改用 9 月 1 日至 12 月 11 日同题首次未通过、后续通过的去重群体。保留原始数据在本机私有目录。
- **测试结果** 归档代码匹配 4 条，130 匹配 5 份流程图、59 人重试通过（32 人第二次通过）、45 份分项批改与分钟分布、3 节课例和 17 项资源。新旁白生成通过。
- **未解决问题** 编辑器局部被裁，课例翻页过快，照片段字幕对比度不足。外宣许可仍缺凭证。
- **下一阶段任务** 修改运镜、排查照片风险，配乐混音后渲染与验收。

### 《看见成长》第二版 · 声音和原生 4K 制作 · 2026-12-13

- **已完成内容** 调整画程编辑器放大和复位、字幕底色、课例侧转、原创配乐和对白避让。
- **已修改文件** `promo-v2/film.js`、`matrix.js`、`score.py`、`render.mjs`、`package.json`、`requirements.txt` 和本记录。
- **技术决策** 浏览器累计图片导致第七段报错，改为逐帧传输和分段完成后更名，保留前六段。照片先整体移动，接近轮廓时再细分。
- **测试结果** 31 秒抽帧可见两侧分支，高潮对白相对配乐从 5.9 提高到 10.2 分贝。第七和第八段已完成编码。
- **未解决问题** 仍待对照新版标志汇聚、完整解码和授权确认。
- **下一阶段任务** 渲染新片尾并合成两档内部审片，独立复核内容和画面。

### 《看见成长》第二版 · 双档初片和独立复审 · 2026-12-13

- **已完成内容** 初片两档合成、完整解码，独立内容和视觉复审已收回。
- **已修改文件** `promo-v2/build`、`promo-v2/delivery` 下的初片和检验记录、本记录。
- **技术决策** 以审片标识保留两档，平台分享状态不代替外宣授权。修正点按实际时间码定位。
- **测试结果** 两档各 2925 帧，未检测到空帧。内容核对一致，视觉复审发现照片墙拉远急、标志边缘破碎、字幕与数据标签靠近。
- **未解决问题** 轨迹需注明示意，资源与画面需要对齐，授权材料不完整，声音缺少主观试听。
- **下一阶段任务** 重做受影响镜头，抽帧复看，验收修正后的两档文件并打包。

### 《看见成长》第二版 · 修订成片复核 · 2026-12-13

- **已完成内容** 修正同题五图、示意轨迹注释、数据字幕间距、课例和资源分类、教研拉远与帆船轮廓。第二次独立内容和视觉复核已收回。
- **已修改文件** `promo-v2/film.js`、`matrix.js`、`select_photos.py`、`photos.py`、`master.py`、`check_voice.py`、两档成片和本记录。
- **技术决策** 只恢复屏幕内误遮的插画，人物仍遮蔽。两档同源。用本机离线语音识别比对成片和独立旁白。
- **测试结果** 两档各 117 秒、2925 帧，逐帧解码无空帧。27 句的两种音轨共 54 次转写，数字展开后按不含声调的拼音逐句相符，含同音字。两档响度均为 −16.08 LUFS。
- **未解决问题** 约 102 秒快速拉远仍有运动模糊，五图全景较短。外宣授权凭证和会场主观试听待核对。
- **下一阶段任务** 整理分主题的选片索引，验证本机播放和离线解包复现，交付审片与简明报告。

### 《看见成长》第二版 · 内部审片交付 · 2026-12-13

- **已完成内容** 交付两档 MP4、教研影像墙封面、离线审片与选片索引、工程压缩包、简明验收报告和 SHA256 清单。独立工程在 `promo-v2`，交付目录为 `promo-v2/delivery`。
- **已修改文件** `promo-v2/README.md`、`deliver.py`、`playback.mjs`、`screening.py`、`screening.html`、`run.ps1`、本机交付物及本记录。
- **技术决策** 按白名单打包 97 个文件，仅包含离线制作所需的代码、脱敏素材、汇总、字体、音轨与核验资料。按教研主题编号组织 51 张选片。没有部署、改库或改动原业务系统。
- **测试结果** 两档各按原速静音通播 2925 帧，均无掉帧。浏览器实测 7 个章节、清晰度切换、主题筛选、特写、放大、刷新和窄屏宽度。解包后复现审片页和 10 帧画面。最终 6 个交付文件摘要、压缩包完整性和第一版 3 份 MP4 摘要全部核对通过。
- **未解决问题** 已有项目数据和图片使用授权。尚无可覆盖全部肖像、摄影、学生作品、课件和插画的外宣凭证。主观听感、会场设备和投影待验证。
- **下一阶段任务** 校方核对对外使用范围后，根据授权范围决定保留或替换素材，正式放映前在会场试播。

## 2026-12-15 改密来源、Python 题目共享和课堂作业保护（仅方案审核）

### 阶段一　范围与证据

- **已完成内容** 对照四张反馈截图、项目当前版本记录和机位设计，区分登录账号、密码被改的账号、来源电脑、实际操作人。
- **已修改文件** 仅本进度文档。
- **技术决策** 只读分析。以现有机位助手、班级密码锁和题库权限为起点，保留不同管理强度供审核。
- **测试结果** 已核对项目文档与截图。无代码改动，未跑程序或接触正式环境。
- **未解决问题** 学校网络是否共用出口、当时各终端的机位关联及实际操作人，无法单凭截图确定。
- **下一阶段任务** 沿改密、出题导入与作品读写路径核实已有实现及适用边界。

### 阶段二　现有行为核查

- **已完成内容** 已核查密码审计及风险统计、当前机位关联和常用机位、Python 单题与批量导入、课程和题单选题、文件预览下载及交卷路径。
- **已修改文件** 仅本进度文档，保留工作区已有修改。
- **技术决策** 建议一次操作取一次来源，单独记录当时的座位安排。区分题库共享、测试点和学生投放。作业保护覆盖读取和写入。
- **测试结果** 静态核对确认，图中三次学生自助改密仅隔 467 秒，满足现有同来源时间条件。教师重置不参与计数。发现 Python 编辑强制公开，导入仅部分输入会被认作私有。
- **未解决问题** 尚无该现场请求与设备一一对应的独立证据。未运行代码、数据库或机房实验。
- **下一阶段任务** 提供按管理强度和题库共享方式分别选择的开发方案，列出试点与回退条件。

### 阶段三　提交方案审核

- **已完成内容** 形成[改密来源、课堂作业保护与 Python 题目共享审核稿](contexts/classroom-source-review-20261215.md)，给出四种课堂方案、两种共享默认设置、两个可选补强项及验收和回退条件。
- **已修改文件** 本轮仅新增上述审核稿并追加本进度记录。业务源码、数据库和线上环境均未改动。
- **技术决策** 建议先修正告警和题目默认私有，再以教师确认的本节机位做小范围试点。共用出口不得代替单台电脑身份。
- **测试结果** 已核对截图时间、关键代码、14 个本地资料链接和行号。审核稿未列真实学生姓名、学号或凭据。未运行构建、业务测试或现场验证。
- **未解决问题** 真实机房能否区分终端、助手覆盖率、历史证据完整度和保护强度尚待核实或选择。
- **下一阶段任务** 等用户选定课堂保护方式和 Python 题目默认选项，再按授权范围安排本机开发及定向验收。

### 2026-12-15 开发阶段一　接管

- **已完成内容** 确认用户选择 B、E1、E2 和修订后的 P1。已定位当前会话两项额度及旧工作区差异。
- **已修改文件** 本记录及 [对话交接](contexts/classroom-security-20261215/handoff.md)。
- **技术决策** Python 默认公开，私有选择不丢失。按本机增量开发，先做可独立验收的题库功能。
- **测试结果** 本机 MySQL、Redis 端口监听。未运行应用。
- **未解决问题** 周额度开始时余 15%，任一窗口剩余低于 10% 须停止并交接。
- **下一阶段任务** 完成 Python 公开设置、导入预检及选题权限，定向验证。

### 开发阶段二　Python 题库

- **已完成内容** 新建默认公开、编辑保留、导入范围切换和统计、课程与练习题单新增选题权限。
- **已修改文件** PythonQuestionVisibility、PythonQuestionImportService、BizQuestionServiceImpl、BizLessonServiceImpl、BizLessonQuestionServiceImpl、PythonPracticeService、题库 index.vue、pythonVisibility.js、Java 与前端测试及本记录、交接。
- **技术决策** 复用既有字段。预检变更需重新确认，课程既有引用保留。未改表。
- **测试结果** Java 定向 66 项、前端题库 36 项均通过。
- **未解决问题** 前端构建、真实浏览器与权限联调待验。
- **下一阶段任务** 修改密码审计，避免同出口误报及从目标账号取错机位。

### 开发阶段三上　纠正改密提醒

- **已完成内容** 改密按请求会话核实机位。无机位仅留痕，常用机位与账号只作核查线索。旧 IP 事件保留，不增加未读提醒。
- **已修改文件** PasswordSecurityService、SeatHelperService、SeatHelperMapper、PasswordSecurityMapper.xml、PasswordSecurityPanel、PasswordSecurityAlert、两项后端测试及进度、交接。
- **技术决策** 复用现有字段，教师重置不取学生机位，教师可见名单按任教班级过滤。
- **测试结果** 修正测试模拟后 70 项通过，前端生产构建通过。操作说明列标题随后微调。
- **未解决问题** 待验浏览器与真实网络。本节机位保护、作业保护、独立凭证和同文件提示未完成。
- **下一阶段任务** 先做页面验证，再按额度推进本节保护。

### 2026-12-15 15:02　按额度停止并交接

- **已完成内容** 补充模拟页面验证和[对话交接](contexts/classroom-security-20261215/handoff.md)。五小时余 48%，周余 9%，按用户要求停止开发。
- **已修改文件** contexts/classroom-security-20261215/、contexts/PROJECT_CORE.md、docs/architecture/ 下的 INDEX、BUSINESS_BOUNDARIES、DATA_MODEL 和本进度文档。模拟服务脚本仅在 .local/tmp。
- **技术决策** P1 新题默认公开，B 未完成。仅使用模拟数据验界面，不影响真实账号。
- **测试结果** 看到默认空白公开，整批仅自己切换成功。历史 IP 提示及机房和内网 IP 已显示。完整联调待验。
- **未解决问题** 额度已低于 10%。尚未完成本节机位锁、作品保护、独立凭证和同文件提醒。没有上线。
- **下一阶段任务** 额度恢复后先读交接，延续已授权本机开发。

### 2026-12-15 续作收口　课堂保护、独立凭证、同文件提醒与教研分页

- **已完成内容** 完成 B 本节机位冻结、换机和作品读写保护，接入理论交卷、文件作品、Python 编程题、画程题、导学单、历史成绩、错题和自助改密；完成 E1 独立临时密码与首次改密拦截、E2 相同文件提醒；修复教研活动详情第 2 页报错；补齐模拟页面、截图和交接文档。
- **已修改文件** 后端新增 `ClassroomGuardService`、`StudentCredentialService`、`PracticalDuplicateService`、`StudentCredentialInterceptor`、`ClassroomSecurityMapper` 及对应控制器/测试，修改 `ResourceAccessService`、学生/教师控制器、密码服务和教研控制器/服务；前端新增课堂机位面板、凭证列表和首次改密弹窗，修改教师批改、学生首页、课堂桌面、密码安全和题库页面；新增 `sql/classroom_seat_guard_credentials_duplicates_v1.sql`；同步更新专题文档、核心上下文、架构文档和本记录。
- **技术决策** 本节授权只来自教师确认的当前课冻结名单，不把最近登录或常用机位当授权；换机批准后旧设备失效。临时密码只显示一次、不落明文和日志，首次改密前只放行必要接口。相同文件按同班同课同题附件 SHA-256 提醒且只提示不扣分。教研留言在业务校验后再启动 PageHelper。区域抽测等模块本期不接入。
- **测试结果** 后端受影响定向回归 167 项，0 失败、0 错误、0 跳过；前端 `npm run build:prod` 通过，Node 测试 10/10；本机临时 `8081` 真实接口验证教研分页 3/3/1 条、总数 7，测试留言已清理；Edge 模拟接口验证教研第 2 页、学生机位拦截/换机申请、首次强制改密均通过。
- **未解决问题** 新 SQL 尚未在任何数据库执行；真实机房机位助手、共用出口、多端登录、换机和掉线待现场验证；真实教师/学生跨角色闭环、Excel 实际写入、教师处理换机和相同文件提醒待补验；区域抽测、独立 Python 练习、AIoT、数据实验室未接入。
- **下一阶段任务** 备份本机开发库后执行迁移并做跨角色联调；随后由用户确认 Git 提交、正式库迁移、发布和真实机房试点。

### 2026-12-15 用户纠正　恢复统一密码 123456 与题单答案展示

- **已完成内容** 按用户要求恢复学生账号系统原密码逻辑：新增、导入、教师重置、拓展班重置统一为 `123456`；删除逐生临时密码、一次性密码列表、首次改密拦截器和强制改密弹窗。Python 题单选题新增“正确答案 / 输入输出”列，列表直接显示答案、输入和输出说明；题库、题单选题和课程设计器共用预览组件。所有教师、教研员和管理员可查看 Python 参考答案；隐藏测试点仍仅创建者或管理员可见。
- **已修改文件** 恢复 `BizStudentController`、`BizStudentServiceImpl`、`PasswordSecurityService`、`ExtensionClassService`、`ExtensionTeacherController`、前端学生管理/拓展班成员管理/教程；删除 `StudentCredentialService`、`StudentCredentialInterceptor`、`StudentPasswordResetDialog`、`CredentialListDialog` 和相应测试；调整 `BizQuestion`、`BizQuestionMapper.xml`、`QuestionReferenceAnswerPolicy`、`BizQuestionController`、`PythonQuestionPreviewDialog`、`pythonPractice/index.vue`、`lesson/designer.vue`、`question/index.vue`；迁移改名为 `sql/classroom_seat_guard_duplicates_v1.sql`（5 张表）。
- **技术决策** 学生密码不做升级改造，避免改变学校现有发密码流程；不强制首次改密，保留原班级密码锁定和自愿改密。Python 参考答案与隐藏测试点分开授权：教师可看参考代码，隐藏测试点仍限创建者/管理员。题单选题列表补充输入输出说明列，预览统一复用既有组件。
- **测试结果** 后端定向回归 172 项通过；`ruoyi-admin` 打包通过；前端 `npm run build:prod` 通过，Node 测试 11/11；Edge 模拟页面验证题单选题显示答案/输入输出、所有教师预览参考答案、其他教师隐藏测试点保护、学生无强制改密弹窗。
- **未解决问题** 新 SQL 尚未执行；真实机房、真实跨角色闭环和真实 Excel 导入待验；未提交、未推送、未部署。
- **下一阶段任务** 复核工作区改动，备份本机开发库后执行迁移并做真实账号联调；由用户确认后再提交、发布和试点。

### 2026-12-15 参考答案权限与文档收尾

- **已完成内容** 核对所有教师查看 Python 参考答案的链路；补齐管理员角色的后端识别；题单选题无答案时区分“尚未设置正确答案”；在业务边界历史段落前注明已被当前规则覆盖。
- **已修改文件** `BizQuestionController.java`、`pythonPractice/index.vue`、`docs/architecture/BUSINESS_BOUNDARIES.md`、本记录及专题交接文档。
- **技术决策** 教师、教研员和管理员可读参考答案；隐藏测试点和题目编辑权限不变，学生等非教学身份仍不可读。保留旧文档原文并加当前覆盖说明，避免误读历史。
- **测试结果** 题库权限定向 8 项通过（0 失败、0 错误、0 跳过）；前端生产构建通过，日志 `.local/tmp/final-admin-answer-tests.log`、`.local/tmp/final-admin-answer-vue.log`。
- **未解决问题** 新 SQL 尚未执行，真实机房、真实双教师/学生跨角色和真实 Excel 导入待验；未提交、未推送、未部署。
- **下一阶段任务** 备份本机开发库后执行迁移并做真实账号联调；经用户确认后再提交、发布和试点。

### 2026-12-15 安全审计修复收口与复验

- **已完成内容** 补齐机位管理权限收紧、缺表降级和迁移提示、`confirmedAt >= assignTime` 失效判断、换机审批实时复核与同设备/同 IP 去重、相同文件核实权限和重复组复核；分页查询统一在 `finally` 清理 PageHelper；SQL 统一排序规则并补授权表内网 IP 唯一索引的幂等补建逻辑；修复前端测试夹具，并完成定向回归和前后端构建复验。
- **已修改文件** `ClassroomGuardService`、`GuideSheetAccessService`、`PracticalDuplicateService`、`ResearchActivityService`、`ResearchActivityController`、`ClassroomSecurityMapper.xml`、`sql/classroom_seat_guard_duplicates_v1.sql`、相关后端测试、`gradingRefresh.test.js`、专题文档与 `contexts/PROJECT_CORE.md`。
- **技术决策** 新表未迁移时只读入口不阻断正常教学，主动管理操作给出可读迁移提示；历史确认以指派时间判断失效；换机审批固定先锁指派再锁申请行并复核实时机位；不修改既有 12-09～12-14 旧工作区改动，不碰数据库和远程环境。
- **测试结果** 后端受影响测试集合 151 项全部通过；`mvn -pl ruoyi-admin -am clean package -DskipTests` 通过；前端补充 Node 测试 52/52 通过，`npm run build:prod` 与发布检查通过。全量后端测试跑到 1296 项，仍有既有 `TypingBestSubmissionTest` 4 个参数用例缺少 `TypingHistoryService` 模拟对象报空指针，本轮未扩大范围修既有坏用例。
- **未解决问题** 新 SQL 仍未在任何数据库执行，幂等补索引逻辑未在真实 MySQL 验证；真实机房、真实账号跨角色流程、真实 Excel 导入仍待联调；全量后端测试仍有上述既有错误；未提交、未推送、未部署。
- **下一阶段任务** 经用户确认后，先备份本机开发库并做重复 `local_ip` 前检，再执行迁移；用真实教师/学生账号验证机位换机、相同文件提醒和 Python 答案权限；确认是否单独立项修既有打字测试后，再安排 Git 提交和发布。

### 2026-12-15 正式发布 1.30.129

- **已完成内容** 修复 `TypingBestSubmissionTest` 测试夹具并跑通全量后端测试；生成并校验 `20261215_classroom_security_v1` 制品；在 130 先整库备份，再执行 `classroom_seat_guard_duplicates_v1.sql` 创建并回读 5 张表和索引，随后切换前后端、执行产品更新 SQL 并完成线上验收。
- **已修改文件** 新增 `sql/platform_update_1_30_129_20261215.sql`、`scripts/deploy/deploy_classroom_security_20261215_130.py`、`scripts/deploy/verify_classroom_security_20261215_130.py`，修复 `TypingBestSubmissionTest.java`，同步发布日志、核心上下文、部署手册、架构索引和专题交接文档。
- **技术决策** 发布使用独立新 release 目录，先备份、后迁移、再切换；迁移脚本幂等且只新增独立表，回退只恢复应用配置并撤下产品更新，不整库回灌、不删除新表；全部通过固定 SSH 指纹经 123 跳板连接 130。
- **测试结果** 后端全量 1296 项 0 失败、0 错误、4 跳过，`ruoyi-admin` 模块 34 项通过，打包通过；前端 `npm run build:prod` 通过；130 首页、验证码、真实教师登录和平台更新接口通过，无头 Edge 冒烟 5xx 0、页面异常 0、控制台错误 0；5 张新表结构回读通过。
- **未解决问题** 真实机房机位助手在线/掉线、多端登录、真实教师批准换机和真实学生换机闭环仍待现场试点；真实 Excel 导入和相同文件真实操作待验证；本机开发库未另做迁移；工作区未提交 Git、未推送。
- **下一阶段任务** 选真实班级做机位保护试点，重点验证机位确认、换机审批、旧设备失效、相同文件提醒和学生端页面；由用户明确授权后再安排 Git 提交或推送。


## 2026-12-16 教师短信重置前期核查
- 完成 130 正式库只读统计、单次短信调用与方案确认记录。
- 文件为 PLANS.md 和 contexts/teacher-sms-20261216/ 下的 README.md、response.example.json。
- 决策采用独立安全手机号方案 B，详情见上述 README。
- 验证正式库 124 名启用教师联系方式全空，短信 HTTP 200，脱敏示例分层解析通过。
- 待确认 3 名兼任教研员的权限范围、短信接口可信来源及实际收信。
- 下一步确认边界后开发，未改业务代码或数据库。

## 2026-12-16 教师短信找回本机开发
- 已完成本机迁移、教师错密找回、绑定换号、管理员解绑和验证。兼任教研员按教师处理。
- 修改 sql/teacher_security_mobile_v1.sql、SysPasswordService、SysLoginController、TeacherMobileController、TeacherRecoveryAccounts、TeacherSmsCodes、TeacherSmsGateway 及两项测试类。前端修改 App、用户仓库、请求处理、登录、个人中心、管理页，新增 TeacherMobile。同步 PROJECT_CORE、架构索引、数据与集成文档和 contexts/teacher-sms-20261216 专题。
- 决策独立唯一安全号码，短信仅后端处理，默认关闭。未授权发布。
- 测试 9 项后端、115 项前端通过，构建通过，本机三角色接口和浏览器模拟交互通过。证据见专题 tasks.md。
- 风险为短信服务鉴权与验证码独立性待核实，真实整链路、跨设备失效待验。
- 下一阶段授权测试环境实测后再决定上线，未提交或推送。
