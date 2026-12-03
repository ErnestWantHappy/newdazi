# 信息科技学业测评平台：当前核心事实

> 上下文版本 **v5.80**，更新日期 **2026-12-03**。正式环境 **1.30.114**（课堂学号、Python 学情、题库引用与学生历史成绩分母，前后端，无 DDL，18:24 已上线 130）。逐项发布证据、备份与回退见[发布日志](RELEASE_LOG.md)。

## 2026-12-03 1.30.114：课堂学号、Python 学情、题库引用与成绩分母（已上线 130）

release `20261203_classroom_analytics_score_v1`，JAR `34a7aa49…`，首页 `63f55d91…`，MainPID 3800627、NRestarts 0；产品更新 **192/PUBLISHED** 真实教师可见；新学情接口真实命中 32 人 × 12 题 = 384 单元格。切换窗口 5xx 80 条全在 18:24 分钟内，18:25 后 0 条；journal ERROR 0。备份 `/data/backups/xueyeceping/20261203_182132_20261203_classroom_analytics_score_v1`（`a4e0c384…`）；回退命令见发布日志。后端全量 1224/0/4，前端门禁 100/100。**未实测**：真实学生历史成绩弹窗、真实拓展班入口浏览器验收、真实机位 IP/分组视图。源码未提交 Git。

### 学生历史成绩总分分母修复（随 1.30.114 上线）

- **学生反馈**：历史成绩弹窗“总分/得分”分母偏大，分项相加对不上总分（如分项 68/80 却显示 68/120）。
- **根因**：`BizStudentAnswerMapper.selectHistoryScores` 分子只累计学生有 `biz_student_answer` 行的题，分母 `lesson_total` 却累计 `biz_lesson_question` 全部题；分项分母（打字/理论/操作）同样只算有答案行的题，所以漏做题既不计分也不出现在任何分项里，只抬高总分满分。引入于 `2aaa949`（2026-08-17），非 12-02 批次。本机库只读复现：8,205 个（学生，课程）组合口径分裂、涉及 3,284 名学生，97% 的漏做题同课他人已作答，排除 DATA_LAB 与满分空值。
- **修复（方案 b）**：`lesson_total` 扩展为按题型/操作模式分列求和，分项分母统一从课程全部题取；`myScore` 与 `selected_lesson` 范围不变。漏做题显示 `0/40` 而不是 `0/0`，总分 `30/100`，与教师端“课程满分”直觉一致。
- **影响范围**：仅学生端 `/student` 历史成绩弹窗（`history-scores` 接口）；教师端成绩查询、学生档案、错题本不显示满分，不受影响。不改成绩数据，无 DDL，发布后立即生效，学生无需重新提交。
- **验证**：新增 `StudentHistoryScoresMapperTest`（MyBatis + SQLite 真实执行 XML，3 项：漏做题分母、三种操作模式拆分、学生隔离与空成绩单）；用 HEAD 旧 SQL 跑同一组测试 2 项失败且失败值正是截图现象，确认测试有效。修复后 3/3 + `PurgeMapperOrphanTablesTest` 4/4 通过；`mvn -pl ruoyi-admin -am clean package -DskipTests` 成功。
- **未验证**：真实学生账号浏览器验收；截图对应正式库的具体漏做题目需到 130 按 `biz_lesson_question` 减 `biz_student_answer` 查询。

### 课堂身份、拓展课 Python 学情与题库引用（随 1.30.114 上线）

- **课堂监控**：普通视图和分组视图统一以学号为主身份，卡片左上角显示学号，不再显示 `#学号`；机位名和内网 IP 放到第二行小字，不能再顶掉学号。无学号时显示“学号未登记”，不回退到机位名。后端课堂桌面接口未改，无 SQL。
- **拓展课入口**：教师首页拓展班操作行新增“Python 学情”，跳转 `/python-practice?extensionClassId=...&analytics=1`；只有已发布题单可选，唯一题单自动打开，多题单弹窗选择，无题单明确提示。
- **Python 学情**：新增 `GET /business/python-practice/teacher/analytics/student`，沿用 `business:pythonPractice:analytics` 权限。汇总接口扩展学生登录账号、真实行政班、当前拓展课座位号、逐题单元格、完成/通过口径和图表；个人接口最多返回 5 条正式提交。Python 以通过为完成，`DATA_LAB` 以正式提交为完成。
- **学情展示**：抽屉包含汇总卡、完成状态环图、每题通过率、完成题数分布、知识点通过率、近 14 天提交/通过趋势、学生×题目矩阵、学生明细和薄弱题目；矩阵学生列固定，点击学生或题目格打开个人明细。
- **学生口径**：`biz_python_practice_progress` 的 `passed_flag` 明确作为“曾通过”，不与最近一次提交混用；所有样例运行不计入，最近提交只取 `SUBMIT`。隐藏测试点的输入、答案和错误详情不进入学情响应。每题通过率与知识点通过率同用“曾通过”；题目比率分母以矩阵学生数为准；学情 `practical_mode` 只看 `biz_data_lab_snapshot`，与学生侧一致。
- **移除题单题目**：前端二次确认如实说明“移除需重新发布才生效；重新发布前学情仍按旧版本统计，重新发布后按新版本统计，历史提交、进度和测试点结果保留在库中”。服务端仍只删除题单关联（落在草稿版本），不删历史数据。
- **题库引用**：新增 `POST /business/question/{questionId}/reference`，仅支持 Python/画程，要求 `business:question:add`，原题公开或当前用户是创建者/管理员才可引用。新题创建者、ID、统计字段重新生成，默认 `is_public=N`。
- **引用复制边界**：他人公开 Python 题只复制公开测试点，不复制隐藏测试点、参考代码（`biz_question.answer`）和 `analysis`（与参考答案同级保护）；自己的题/管理员可完整复制。Python 引用题不带年级/学期/课次（题库更新 Python 题时会强制清空，避免“看得到、一保存就没”）；画程引用保留并复制基础图和标准答案，评分规则重新生成、编辑权限恢复默认；原题、原课程和原成绩不变。前端成功后打开返回的新 `questionId`，不会误打开原题。
- **2026-12-02 独立审查修复**：独立只读审查发现并修复 5 项——①薄弱题“常见问题”对真实判题码（`WRONG_ANSWER` 等）一律显示“未做”，`JUDGING` 被误计为失败原因；②移除确认文案与版本模型实际行为不符；③他人公开 Python 题引用时 `analysis` 被复制；④每题通过率与知识点通过率口径不一致；⑤学情 `practical_mode` 判定与学生侧不一致。新增 `PythonPracticeAnalyticsTest` 6 项固定学情状态机与口径（此前 `analyticsCell` 无单测）。
- **本机验证**：审查修复后后端定向 13/13（学情 6 + 引用 6 + SQL 文本 1）；前端课堂身份 13/13、Python 学情 8/8、题库工作台 34/34；`mvn -pl ruoyi-admin -am clean package -DskipTests` 成功（JAR 108,391,148 B）。此前真实本地接口已验证学情汇总、个人明细、Python/画程引用；浏览器已验课堂 43 人卡片、模拟机位/IP 第二行、普通题单学情抽屉和个人明细、移除确认框及引用新题编辑器。引用测试题 `1000286` 已精确删除，最大题号回到 `1000001`；原题 1882/2012 保留。
- **待验证**：本机没有真实拓展班数据，无法完成“成员管理 → Python 学情”浏览器验收；真实机位助手 IP、分组视图和真实 45/50 人课堂仍需现场验收。引用“其他教师公开题只复制公开内容”由单元测试覆盖，本机没有其他教师公开 Python/画程数据。
- **边界**：本轮无 DDL、无新配置、无生产修改、未提交 Git、未推送、未部署。审查修复后未重新做浏览器验收（改动仅后端口径与一处确认文案）。专题见[课堂身份、拓展课 Python 学情与题库引用](python-analytics-question-reference-20261202/tasks.md)。

## 2026-12-01 教研活动发布入口拆分（正式 1.30.113，19:40 已上线 130）

- 郑琦老师反馈"上传有问题、听课反思和课程资源分不开"。详情页「发布留言」拆为三个独立入口「发课堂反思 / 发活动纪实 / 发课程资源」（课程资源为主按钮），同受 `business:researchActivity:add`，悬浮显示各自用途，≤600px 自动换行；弹窗删除"内容类型"切换，标题与保存按钮固定为入口类型（编辑时为「编辑××」），成功提示写明类型。不改保存接口语义、不改已发布数据。
- 课程资源增加前端必填校验（学段、年级、学期、课次类型、数字课次的课次号>0、课程标题、课后反思），滚动到第一个未填项且不发请求；后端校验保留。附件本次新增合计超 50 MB 的提示改为带具体 MB 数；顺带修复原有缺陷：被拒附件（扩展名/单文件超限/合计超限）此前被 el-upload 回传 v-model 覆盖而残留在列表并随保存提交，现改为回传完成后再剔除。
- 后端 `ResearchActivityUploadService` 的 rar MIME 白名单补充 `application/x-rar`、`application/x-compressed`、`application/x-compress`；RAR4/RAR5 文件头签名校验不变。无 DDL、无配置变更。
- 验证：后端全量 1209 项 0 失败/4 跳过 + `ruoyi-admin` 34 项；前端 8/8 与 `build:prod`；与线上逐条目比对 JAR 仅 1 个类、前端仅 5 个文件变化。本机浏览器实测三入口、空表单保存 0 请求、经 Bandizip 校验的真实 RAR4/RAR5 以三种新 MIME 上传成功、改名 `.rar` 的文本被拒、超限提示带 MB、三类编辑保存。生产只读复核：真实教师接口见 191/PUBLISHED、主题 18 三按钮与弹窗正确。**未实测**：真实教师手动选文件（生产不造测试留言）。
- 发布与回退：release `20261201_research_publish_entries_v1`，MainPID 3748768、NRestarts 0；重启窗口约 22 秒，5xx 仅窗口内 502；备份与回退命令见[发布日志](RELEASE_LOG.md)。
- 遗留：存量 3 位老师把课件挂成课堂反思附件（主题 18）要转成课程资源需补课程信息，待用户确认。

## 2026-11-30 成绩查询班级均分对比（正式 1.30.112）

- 年级视图单课显示班级均分，多课或全部课程显示班级课均分：先按有效学生计算课程均分，再对班内学生等权平均；图表纵轴固定 0–100。缺考、请假、未提交不计入，真实零分参与，操作待批按已有分计入。
- 悬浮提示显示计入人数、人均有效课次及操作待批条数。红榜、潜力榜仍按作业分排序，多课列名为「累计作业分」。
- 仅发布 Vue3 成绩查询三个文件，无数据库、API、SQL 或后端配置变更。真实教师 2021 级全部课程与单课对比、603–607 班、提示与榜单用语已验收；证据见[发布日志](RELEASE_LOG.md)。

## 2026-11-30 正式站课例资源整理 1.30.111

- 130 正式站 1.30.111 仅整理课例资源数据。六上第13课独立提供教案、课件、师生任务单和7段微课。新增 13 条资源，更新 195 条，归并 32 条展示记录。源包保留，希沃 ENBX 仍可下载，待原工具导出 PDF。
- 第13课 PPT 下载版从 18.0 MiB 降到 8.1 MiB，24 页均核对，原包原件保留。
- 核对 103 份至少 20 MiB 的已上架 PPT，切换 64 份通过逐页复核的压缩下载版，合计节省 2.23 GiB。原件继续保留，线上 PDF 预览沿用。
- 正式教师核验 13 个新增原件的下载和对应预览/视频端点，确认第12课重复包消失、第13课预览可打开、更新 189 / PUBLISHED 可见。仅数据与文件，无 DDL、应用重启。
- 核查证据在 `output/teaching-resource-audit-20261130/`。发布和回退见[发布日志](RELEASE_LOG.md)。

## 上一版：1.30.110 评分项保存校验已上线 130（2026-11-25 00:13，定时巡检首例自动修复）

- **来源**：每日 00:00 定时巡检（automation-2128ccd9）诊断时间线发现 11-24 10:43 汉章小学教师 683484 两次保存文件操作题 500：评分项名称为空时动态 SQL 跳过 `item_name` 列，该列非空无默认值直接 SQL 异常，教师只看到保存失败且无提示。
- **改动**：仅后端 `BizQuestionServiceImpl.insertScoringItems` 前置校验（含 null/空白），空则抛「评分项名称不能为空，请补全第 N 项评分项的名称后再保存」；新增/更新题目共用。无 DDL、无前端改动、无业务规则变更（非法输入从数据库拒绝改为友好拒绝）。
- **验证与发布**：新增 `BizQuestionScoringItemNameTest` 3 项 + 全量 **1207/0/0/4**；release `20261125_scoring_item_name_guard_v1`，JAR `c4d8cd62…`、首页 `bb5b7490…`（不变）、MainPID 3646245、NRestarts 0；部署后 journal ERROR 0；产品更新 **188/PUBLISHED** 真实教师可见。备份 `/data/backups/xueyeceping/20261125_001312_20261125_scoring_item_name_guard_v1`（`daa9fb10…`）。**未实测**：真实浏览器保存弹提示（靠单测覆盖）。
- **回退**：`python scripts/deploy/deploy_scoring_item_name_guard_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261125_001312_20261125_scoring_item_name_guard_v1`，恢复 1.30.109、更新 188 转 DRAFT，不整库回灌。
- **巡检背景**：11-19～11-24 定时触发未产出报告（仅 11-20 有半程产物），本轮恢复后一次性覆盖检查；巡检工具 `scripts/deploy/inspect_diagnosis_130.py` 未入库。诊断中心把业务校验拒绝记为 critical 的分类噪音改进建议仍待办。

## 上一版：1.30.109 阶段一审计修复 + 打字原文对齐（2026-11-24 18:58）

- 2026-11-24 按《专属深度 Bug 审查提示词》完成阶段一（成绩与课堂主链）只读审计，修复 5 项并连同另一会话的打字题原文对齐 CSS 修复发布为 **1.30.109**：release `20261124_stage1_audit_fix_v1`，JAR `d160befc…`，首页 `bb5b7490…`，MainPID 3643107、NRestarts 0、active/running；产品更新 **187/PUBLISHED** 真实教师接口可见。备份 `/data/backups/xueyeceping/20261124_185541_20261124_stage1_audit_fix_v1`（62,224,575 B，SHA-256 `fd5fd297…`）。无 DDL。回退：`python scripts/deploy/deploy_stage1_audit_fix_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261124_185541_20261124_stage1_audit_fix_v1`。本机后端全量 **1204 项 / 0 失败 / 4 跳过**，前端 86 项门禁 + `build:prod` 通过。**未实测**：真实浏览器批量采用弹窗、推进瞬间 Python 提交的真实并发、学生端打字长段落真实显示。
- **批量采用系统分跳过名单（P1）**：`TeacherGradingController.batchAdoptPythonSystemScores` 新增返回 `skippedStudents[{studentId,studentName,studentNo,reason}]`，7 种跳过原因各给教师可读文案；`grading.vue` 跳过时改为 `ElMessageBox.alert` 逐人列名+原因，不再只报数字。
- **打字原文对齐（前端 CSS）**：`student/index.vue` 原文字层与输入框共用同一套字体、盒模型、换行策略与 `scrollbar-gutter`，长段落不再错位；仅样式，`typingPinyin.test.js` 7 项通过。
- **保存课程重置自动推进计时（P2）**：`BizLessonServiceImpl.saveLessonDetails` 重建指派时经 `carryOverReadyTime` 保留 `auto_advance_ready_time`，`BizLessonAssignmentMapper.batchInsert` 补写该列；此前教师每保存一次课程，已达阈值等待中的班级要重新等一个完整窗口。
- **推进瞬间 Python 提交把旧课标"已提交"（P2）**：`StudentProgrammingController.submit` 在 `markSafely` 前用 `selectCurrentAssignment` 复核当前课，已非当前课则不写六态、不广播。
- **课程删除孤儿表（P2）**：`PurgeMapper` 新增 6 条删除（`biz_practical_ai_event`/`_apply_audit` 按 `job_id` 先于任务表删；`biz_lesson_group_snapshot_member`/`_group` 按 `snapshot_id` 先于父表删；`biz_theory_redo_history`/`biz_typing_redo_history` 按 `lesson_id`），真实 MyBatis + SQLite 回归 `PurgeMapperOrphanTablesTest` 4 项固定。改为子查询写法（MySQL/SQLite 通用）。
- **当前课判定口径统一（P3）**：`StudentHomeController` 的 `assertPracticalOpen`/`validateQuestionGates` 由无 `ORDER BY` 的 `selectBizLessonAssignmentList(...).get(0)` 改为 `selectCurrentAssignment`；`current-lesson` 按已确定的 `lessonId` 精确过滤指派行。`checkin`/`submitAnswers` 补 `@PreAuthorize("@studentSs.isStudent()")`。
- **审计定级更正**：审计曾把"教师可删有答案课程"定为 P0；经追查 `BUSINESS_BOUNDARIES.md` 2026-09-10 条目与 `contexts/unified-deletion-20260910/ADR-001`，这是**用户明确确认的既定设计**（普通删除即连同成绩清理，复用 `remove` 权限，前端两处确认框已说明不可恢复），不是缺陷，未改行为。`BizLessonController.purge` 注释"独立权限默认只给管理员"已过时（`purge` 权限无角色配置），待改文案。
- **未动的已知项**：判题学生锁 120s/班级桶 180s 不续期（文档已承认）、文件作品与画程可重交规则不一致（既定设计，`PracticalSubmissionPolicy` 类注释误导待改）、纯 Python 判题提交不计入期限触发（待决策）、`checkin` 当前课校验非锁定（毫秒级窗口）。
- **本轮纪律失误**：审计查本机库密码时误将 `secrets.local.md` 两行凭据回显到终端，建议轮换 130 MySQL/Redis 密码。

## 上一版：1.30.108 课程删除修复已上线 130

- **根因**：删除课程时 `PurgeMapper` 把 `biz_lesson_assignment_history.next_lesson_id` 置 NULL，但该列建表即 `NOT NULL`，整笔回滚 → **所有被课堂推进过（含自动推进）的课程都删不掉**。改为删行（与 `lesson_id` 一侧一致）。真实 MyBatis + SQLite 回归测试固定。
- **同版审计修复**：Excel 图片导入 v3 的图片列空白格式单元格不再撑出空题、全角数字表头可识别；`PythonTerminal.vue` 卸载作废在途票据；`/python/run` 控制器 64 KiB 校验统一按 UTF-8 字节。题库工作台 5 项修复审计无 bug（已随 1.30.72 上线，`INDEX.md`/专题“未发布”描述已更正）。
- 130 release `20261123_lesson_delete_fix_v1`，JAR `025e4e8a…`，首页 `2f4aa802…`，MainPID 3621986、NRestarts 0；产品更新 **186/PUBLISHED**。备份 `/data/backups/xueyeceping/20261123_175741_20261123_lesson_delete_fix_v1`（`2dad67b4…`）。无 DDL。回退命令见发布日志。
- **待办**：用户原诉求“删除 604临时（991066）”尚未在页面执行——发布后课程仍在（35 条学生答案、5 条推进历史），删除不可逆，需用户确认后操作。

## 上一版：1.30.107 Excel 批改预览适应页宽（2026-11-23 仅后端）

- `.xls/.xlsx` 仅在转 PDF 的临时副本上设为一页宽、高度自动；四年级 1 班《数据解读与分析》的同内容作业样本从两页变成一页，两张图表和 `47.8` 完整，原件字节校验一致。两种格式的 320 行双工作表样本各纵向生成 6 页，每页保留左右列；转换与页图相关 72 项测试通过。
- 130 仅发布后端并重启，无 SQL 结构迁移、配置或依赖变更。附件 83232、83250 已定向重算，正式教师桌面与 390px 窄屏均加载新版页图。原件、提交时间、版本与成绩一致。产品更新 185/PUBLISHED 已验证教师可见。其他旧预览按需重算。发布与回退见[发布日志](RELEASE_LOG.md)。

## 上一版：1.30.106 已于 2026-11-23 发布至 130

- **题单题目不随题库更新根因与修复（方案 A，无 DDL）**：原 `PythonPracticeService.addQuestionToVersion` 发现 `reusableSnapshotId != null` 时直接跳过内容与测试点更新，且题库改题不会回刷 `biz_python_practice_question_snapshot` / `biz_python_practice_snapshot_case`，导致题目一旦进过题单，即使从题单移除重加也只显示旧标题和旧测试点，只能删整个题单。现新增 `PythonPracticeService.syncQuestionSnapshots(questionId)` 及 `PythonPracticeMapper.{updateSnapshot,upsertSnapshotCase,deleteExcessSnapshotCases,selectPythonSnapshotIdsByQuestion}`：教师在题库更新 Python 题面（`BizQuestionServiceImpl.updateBizQuestion`）、保存判题配置/测试点（`ProgrammingSubmissionService.saveTeacherConfig`）或验题通过（`validateTeacherQuestion`）时，以及在题单移除后重新加入时，均保持原 `snapshot_id` 与同序号 `snapshot_case_id` 原地刷新题面、配置与测试点，100% 保留学生草稿、历史提交和完成进度。
- **学生 Python 刷题判题结果悬浮弹窗（`RuoYi-Vue3/src/views/student/pythonPractice.vue`）**：主动点击“运行样例”或“提交”并判题进入终态时，在工作区顶部中央（兼容全屏模式）弹出悬浮结果提醒卡，区分 `ACCEPTED`（翠绿动态打勾勋章 SVG + 3.6s 自动消失 + 正式提交通过带「下一题 →」快捷按钮）、`PARTIAL`（琥珀闪电 SVG + 4.5s 自动消失）、错误未通过（珊瑚红叉号告警 SVG + 具体错误类型与首行报错原因 + 4.6s 自动消失），带底部倒计时进度条、鼠标悬停暂停和手动关闭。
- **1.30.106 发布与验证**：release `20261123_python_practice_ux_sync_v1`，JAR `caa8a91e6cbce1cd1e164653a3d60f7eebdfff0f5fa21ea5afa736a7811507c2`（`108,372,545B`）、首页 `4ae9e8639672338ef69e3da870ee15f5b15e472b4cd616e7787f2cbd724e2fec`（832 文件，归档 `0c21175c…`），MainPID `3600316`、NRestarts 0、`active/running`；备份 `/data/backups/xueyeceping/20261123_090932_20261123_python_practice_ux_sync_v1`（`60,455,269B`，SHA-256 `ab9dd24ede5fd187546bda9f5c662b72d2ea46ce293164ad1701aca1d2db8ada`）；产品更新 **184/1.30.106/PUBLISHED**。check 时 `answer5=248`（`checkin10=0, judging=0, ai=0`），按用户“现在发布替换”指令使用 `--allow-activity` 切换；切换窗口与切换后 Nginx 5xx 为 0、journal ERROR 为 0。本机后端 62 项、前端 6 项及 `build:prod` 通过；线上真实教师 `19157727791` 接口可见更新 184、题单列表 200（5 份）。回退：`python scripts/deploy/deploy_python_practice_ux_sync_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261123_090932_20261123_python_practice_ux_sync_v1`。

## 历史焦点：1.30.105（及同日 1.30.103/1.30.104）已于 2026-11-20 发布至 130

- **1.30.105（文档转换自愈加固与诊断中心升级，前后端，无 DDL）**：针对当日 `08:00–10:59` `jspawnhelper` 故障期间 109 份 `CURRENT` 学生作品耗尽 `retry_count=3` 被锁死及诊断面板信息缺失问题，完成全链路改造：① `FileConversionUtils` Linux 进程探测只查 `soffice.bin` 并保留 `lastProcessProbeError`+节流 `WARN`，重启后 10s 实证等待 `soffice` 存活，区分 `INFRA_FAILURE` 与 `DOCUMENT_FAILURE` 防误标不可转换，中断超时前避开探针错误，入口 `finally` 清 `Thread.interrupted()`，新增单飞 `runConversionSelfTest()`；② 旧通道过滤 `practical_version_id IS NULL`、新通道仅扫 `CURRENT`，队列满回滚重试计数，解锁 `retry>=3` 非不可转换与超时 `>=10min`（含 `OFFICE` `previewStatus`）的人工重转，`grading.vue` 左侧列表优先取主附件实时状态；③ 新增 `ConversionDiagnosisService` 与 `/monitor/diagnosis/libre-office/{self-test,recover}`，重做 `monitor/diagnosis/index.vue`（引擎健康/探针标识、`zombieBacklog` 告警、6 组核心指标卡、异常班级明细表、7 天失败分布表及带健康门禁的一键恢复弹窗）。
- **1.30.105 发布与线上恢复实证**：release `20261120_libreoffice_diagnosis_v1`，JAR `26eecde6ad248409c73e8e1fcd5d083140d60589851678ac805b1e53dbbfa93c`（`108,370,999B`）、首页 `9132ac9981e685d7795fc238db36b30f0017b6660de089a00f434097e77d861f`（832 文件，归档 `05dc6d83…`），MainPID `3578169`、NRestarts 0；备份 `/data/backups/xueyeceping/20261120_162700_20261120_libreoffice_diagnosis_v1`（`60,362,152B`，SHA-256 `75738f3b6b39a9d83e468f07dbbee8b39f1492fa755e290811915924e88028c1`）；产品更新 **183/1.30.105/PUBLISHED** 真实教师接口可见。切换约 15s（按用户“现在发布”指令 `--allow-activity` 跳过 `answer5=144` 门禁，5xx 252 条止于 `16:29:21`，`16:31` 后为 0）。线上 `/libre-office/self-test` 135ms 通过（PDF `10,465B`）；`/libre-office/recover?includeUnconvertible=true&recentHours=24` 触发 110 条后，**金姿月课 991029《云计算》1 班 42/42、丹城六小课 990885 4 班 33/33（含 3 份原误标不可转换）、丹城六小课 990934 3 班 30/30 共 105 份正常作品 100% 转换成功**；文峰学校课 991022 2 班 4 份 `3.5MB` 损坏/死循环 `.docx` 被自动隔离标为不可转换，池保持 `healthy=true/process=2/inFlight=0`。本机 `ruoyi-business` 1191 项（0 失败/4 跳过）、`ruoyi-admin` 专项 3 项、前端 20 项及 `build:prod` 全部通过。回退：`python scripts/deploy/deploy_libreoffice_diagnosis_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261120_162700_20261120_libreoffice_diagnosis_v1`。

- **教研图片/头像 404 根因**：`ResourceAccessMapper.selectQuestionOwnerByResource` 查询了不存在的 `biz_question.dept_id`；本机库原 SQL 直接报 `ERROR 1054`。无业务归属的通用资源（教研图片、头像）走到这里即抛异常，被 `CommonController` 通用 catch 转成 404；题库/区域抽测文件因提前命中归属分支不受影响。登录页图片走 `LoginPreviewService` 所以正常，证明文件未丢失。
- **1.30.103**：删除 `dept_id` 选择并新增 `ResourceAccessMapperSchemaTest`；同时修复 LibreOffice 不转换。release `20261120_resource_access_fix_v1`，JAR `984dfaa8e247a0a7cfa29c61e69cc5c4b8c4966b3bcbea7cc43582fa0e76d51f`、首页 `aabc71b2…`；备份 `/data/backups/xueyeceping/20261120_122044_20261120_resource_access_fix_v1`（59,556,026B，SHA-256 `b59422ea…`）；产品更新 **181/1.30.103/PUBLISHED**。发布时 5 分钟内有 13 条学生提交，按用户“现在部署”指令使用 `--allow-activity` 覆盖课堂活动门禁。
- **1.30.104**：补教师/教研员可读教研图片、已登录用户可读头像（学生仍不能读教研图片）。release `20261120_resource_access_role_fix_v1`，JAR `9262e376c26012778e238bbcd79c1ae07ba0af3d9aa47a8f931133b469b9e735`、首页同 `aabc71b2…`，MainPID `3549207`、NRestarts 0；备份 `/data/backups/xueyeceping/20261120_123115_20261120_resource_access_role_fix_v1`（59,556,803B，SHA-256 `64b05a93…`）；产品更新 **182/1.30.104/PUBLISHED**。发布前课堂活动已归零。
- **窗口影响**：1.30.103 切换约 90 秒（旧 JVM 卡死转换线程退出慢），5xx 4,001 条，最后 12:24:24；1.30.104 切换约 15 秒，5xx 857 条，最后 12:33:21；均为机房 seat-helper 轮询，之后 5xx 为 0。
- **LibreOffice 根因**：11-17 启动的旧 JVM 是 Java 21.0.13.0，11-18/20 系统包升级到 21.0.13.1 后，旧进程无法 spawn 新 `jspawnhelper`，日志报 `Cannot run program "ps"/"soffice.bin": Failed to exec spawn helper` / `Incorrect Java version`。后端重启后新 JVM 与 jspawnhelper 对齐，`ps` 可见 2 个 `soffice.bin`，诊断 `healthy=true/process=2`；手动触发预览重试完成任务 38 个并刷新 `lastSuccessAt`。未额外改系统包。
- **验证**：真实教师 681108、教研员 laoda、管理员请求教研图片/头像/题库 PDF 均 200；浏览器 1440 打开教研详情 6 张图全部 `naturalWidth>0`、0 个 `/common/resource/view` 失败；真实教师产品更新列表可见 1.30.104 与 1.30.103 PUBLISHED。
- **回退**：1.30.104 → `python scripts/deploy/deploy_resource_access_role_fix_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261120_123115_20261120_resource_access_role_fix_v1`；再回 1.30.102 → `python scripts/deploy/deploy_resource_access_fix_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261120_122044_20261120_resource_access_fix_v1`。回退只恢复应用配置，不整库回灌。

## 历史焦点：1.30.102 已于 2026-11-17 发布至 130

- 拓展课座位号（按工作簿序号复排）：`python2026` 当前29名有效成员已逐名匹配 `python编程-原始.xlsx` 序号并更新为对应座位号；第2号保留给身份/真实班级尚待学校核实的叶梓青。130只读复查发现其关联用户与学生档案仍存在（昵称“叶梓青（慢）”、账号 `2021715002`、`student_no=2`、`entry_year=2021`、`class_code=50`），但备注写“小学四年级(01)班”，与工作簿一致而与年级班级字段冲突；年级换算因此显示六年级50班。全库昵称包含“叶梓青”仅此一条，未发现昵称精确等于“叶梓青”的记录。不能据此认定真实学籍，未修改线上数据。生产成员API复核29人全部与序号吻合、座位号无重复；签到冻结名单另含历史快照叶梓青（慢），无座位号且未改写。变更前成员表备份 `/data/backups/xueyeceping/20261117_211631_python2026_seat_order_v1`（5,092B，SHA-256 `1d5b812a9429a6be3c4c0712490150ee72f79907b064ee15e89e7d4a240241f1`），执行报告 `output/python2026-seat-order-130/seat-order-result.json`。此前发布时按加入顺序回填的座位号已被工作簿正式序号替换。
- 电子教材：原页支持选字/复制，另有本页文字侧栏临时改字；130 `TEXTBOOK_ROOT=/data/apps/xueyeceping/shared/textbook` 已配置，16 册 1840 页文字 JSON 已部署，逐文件 SHA-256 全部匹配；页文字接口教师 200、匿名 401。学生端仍只限当前课绑定册，真实学生 UI 体验未验。
- 课程资源：公开画程答案只读预览、资源列表年级/学期/课次列；课程打字时长覆盖 1–30 分钟，仅影响本课，原题不改。正式表 `typing_duration_override` 已先于新后端创建，历史覆盖 0 条；真实教师读取既有课程详情仍返回题库默认时长。生产没有保存测试覆盖值。
- 发布：`releases/20261117_textbook_typing_seat_v1`，JAR `4078de9d…`、首页 `aabc71b2…`、MainPID `3500980`、NRestarts 0、active/running；产品更新 **180/1.30.102/PUBLISHED**，真实教师接口可见。发布前整库备份 `/data/backups/xueyeceping/20261117_183302_20261117_textbook_typing_seat_v1`（58,482,172B，SHA-256 `7772288d…`）。执行 `lesson_typing_duration_override_v1.sql` 与 `extension_member_seat_no_v1.sql` 后再重启。
- 验证：本机后端1173项0失败/错误（4跳过），前端单测及`build:prod`通过；线上文字接口200/匿名401、教师公开画程预览含`answerJson`且无规则字段；拓展班座位号已按工作簿序号完成生产更新并独立复核。**未验**：生产浏览器UI、学生端教材文字体验、实际保存课程时长覆盖。
- 回退：`python scripts/deploy/deploy_textbook_typing_seat_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261117_183302_20261117_textbook_typing_seat_v1`；回退应用不整库回灌，新增可空列及文字旁文件可保留。

## 历史焦点：拓展课 1.30.101 已上线（2026-11-17）

- 对象：130 大目湾小学部郑东旭 `python2026`（extension_class_id=4，30 人）。数据侧已先完成：29 个 `2021级50班` 占位账号硬删除、6 名正式账号补入并迁移当日 2 条签到与 6 条课时/投放快照；叶梓青不在有效拓展班成员表，但130存在账号 `2021715002` 及关联学生档案，`entry_year=2021/class_code=50`、备注“小学四年级(01)班”，字段与工作簿冲突，真实身份/学籍班级待学校核实。备份 `20261117_165501_20261117_python_class_datafix_v1`（58,582,252B，SHA-256 `af69f44b…`）。
- 代码：成员管理返回并展示登录账号、按当前学年换算的年级班级；Excel 导入/模板下载、手动添加按年级班级筛选；拓展班内 `display_name` 显示名（空值回退全局昵称，不改 `sys_user.nick_name`）；签到名单展示账号/班级并可把建课后加入的活跃成员补入当前课（`POST /classes/{id}/lessons/{lessonId}/members`，幂等）；导入姓名先去 `^[\d\s]+` 序号前缀。`managedClasses` 修复 teacher+researcher 双角色看不到拓展班；`GET /teacher/plans?extensionClassId=` 按拓展班过滤。
- 发布：`releases/20261117_extension_fix_v1`，JAR `73be7a80…`、首页 `872ef98c…`、MainPID `3496661`、NRestarts 0；先执行 `sql/extension_member_display_name_v1.sql`（加列，幂等）再切后端；产品更新 **179/1.30.101/PUBLISHED**。备份 `/data/backups/xueyeceping/20261117_172645_20261117_extension_fix_v1`（58,478,637B，SHA-256 `dfaa195d…`）。
- 验证：本机后端 1170 项、前端 21 项 + 构建、真实接口冒烟全通过；130 成员 30 人账号/年级班级齐全，签到同列，题单 29（extension/PUBLISHED）与目标班级「拓展班 · python2026」可见；6 名昵称带序号前缀的成员已写入班内显示名，其余姓名本身无前缀；教师端 Playwright 只读冒烟通过（`output/playwright/extension-fix-130/`）。
- 遗留：叶梓青账号/学生档案的真实身份和正确行政班待学校确认；确认前不改入学年份、班号、学籍号、账号或历史签到/学情快照。未重置任何学生密码；历史签到/学情按快照保留。

## 1.30.102发布前电子教材验收证据（2026-11-16，本机）

- 用户最初确认原页鼠标选择/Ctrl+C/复制所选，加“提取本页文字”侧栏，支持临时改字后复制；当时先不部署，后续已明确要求并随1.30.102上线。
- 发布前基线：页文字接口沿用教材页图当前课绑定册权限；文字旁文件与页图 SHA-256、尺寸绑定，缺失/错位/损坏明确报错，不公开路径，无 SQL。原 PDF 文字层优先、扫描页离线 OCR；运行时仅按页读取，前端选字层随缩放，临时编辑不回写原件。正式同步 1840 文件并逐文件核验，线上教师页文字接口 code=200、匿名 code=401。

## 1.30.102课程资源与打字时长验收证据（2026-11-16，本机）

- 用户要求：教师在课程设计「教学资源库」选题时，可预览他人公开画程题的参考答案；列表显示年级/学期/课次；课程内可临时调整他人打字题时长。
- 流程图预览：`/business/flowchart/question/{id}/preview` 增加 `answerJson`，仅 `admin/teacher/researcher` + 公开题或本人题；学生、匿名、他人私有题拒绝；不返回规则/编辑配置，完整配置读写仍限创建者或管理员。前端移除 `canReadAnswer`，统一走只读预览。
- 资源库列表新增「年级/学期/课次」列，直接展示题目归属，空值显示“未设置”；无后端改动。
- 课程打字时长新增 `biz_lesson_question.typing_duration_override`（可空，1–30）；课程保存只写本课程覆盖，不改 `biz_question`；`COALESCE` 供教师设计、学生取题、交卷评分和批改读取。迁移先于后端执行，生产列已存在、历史覆盖0条。
- 验证：后端专项23项通过（含真实 MyBatis+SQLite 课程隔离）；本机业务全量1100项0失败/0错误/4跳过；线上真实教师读公开画程预览返回`answerJson`且不带规则字段，学生403已由本机真实接口验证；课程详情读取线上返回既有关联题库时长10分钟。没有在生产修改课程覆盖值；保存落库依赖服务专项和本机隔离测试覆盖。
- 上述发布后遗留：需在真实教师 UI 验证课程保存覆盖与学生读取；权限和上线事实见本节顶部、[发布日志](RELEASE_LOG.md)与[专题](course-resource-selection-20261116/tasks.md)。

## 历史：Python验题错误提示已随1.30.100前端热替换上线（2026-11-16）

- 陈艳蕾老师反馈题991887验证失败不知原因：旧参考代码第4行缺引号，另多输出“明文为：”；线上09:40由新保存版本纠正并验证VALID。本轮不改题目数据。
- 仅修复前端显示：代码异常优先展示中文原因及原错误详情，输入不足标记转可读说明，WRONG_ANSWER仍展示差异，空输出明确标示；保留换行/缩进，重置或再验清旧明细。
- 正式前端 `releases/20261116_python_validation_hint_v1/frontend`，首页 `ecf709ba…`，825个制品文件，旧静态资源合并保留；后端仍为 `20261113_flowchart_submit_fix_v1`，JAR `e5abdc7b…`、MainPID3396873、NRestarts0均不变，只reload Nginx。
- 验证：前端72项/0失败、生产构建与资源门禁通过；隔离真实表格模板5类模拟错误通过；热替换脚本3项通过。线上首页/变更脚本逐字节匹配，真实教师身份、题库查询和更新178/1.30.100/PUBLISHED可见。09:53–09:57后端ERROR及Nginx5xx均0；未在生产造错误题复跑保存链。
- 备份 `/data/backups/xueyeceping/20261116_095359_20261116_python_validation_hint_v1`，整库56,481,540B、SHA `c11822c0…`。仅执行产品更新SQL，无DDL/新配置/后端重启；用户要求热替换，check时308条近5分钟提交，使用allow-activity。
- 回退：`python scripts/deploy/deploy_python_validation_hint_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261116_095359_20261116_python_validation_hint_v1`，仅恢复旧Nginx根与更新178转DRAFT，不重启后端、不回灌数据库。无本轮阻断遗留。

## 历史：画程提交防吞修复已随1.30.99上线（2026-11-13）

- **根因**：童妮娜老师反馈学生订正画程并「提交」后教师仍见旧版。130 库实证（课 990859）：至少 4 名学生（屠建豪 rev16→24 无新提交等）草稿持续保存但无对应新提交；当天后端零提交报错，证明请求未到后端。根因是 `StudentFlowchartDialog.vue` submit()：自动保存 HTTP 在途或 flush 期间又有编辑时静默 `return`，无任何提示，学生误以为已交；「等两秒再交」恰撞 2 秒防抖的保存往返窗口，故时好时坏。教师端无缓存、`biz_student_answer` 唯一键完好无重复行，均已排除。
- **改动**：仅前端 `StudentFlowchartDialog.vue`——`waitForSaved()` 轮询等待在途/排队保存全部落地；独立 `flushing` 防重入且不关编辑监听；失败必弹提示；按钮 loading 含 flush。后端 JAR 与 1.30.98 逐字节一致（发布脚本强制校验）。
- **发布事实**：`releases/20261113_flowchart_submit_fix_v1`，首页 `1eba5a7d`（825 文件）、JAR 仍 `e5abdc7b`、MainPID 3396873、NRestarts 0；产品更新 **177/1.30.99/PUBLISHED**，真实教师 681108 实测可见；备份 `/data/backups/xueyeceping/20261113_151522_20261113_flowchart_submit_fix_v1`（整库 56,095,108B，SHA-256 `0a9dd12e…`）；无表结构变更。check 时 5 分钟内 299 条提交，按用户「现在发布」指令 `--allow-activity` 跳过活动门禁。
- **验证**：build:prod 通过；无头 Playwright 以 1.5s 人为保存延迟实测「保存中点提交→确认框→提交成功」等 8 项全 PASS（`output/diagnosis-resubmit-20261113/`）；线上首页 SHA 命中、服务健康。
- **回退**：`python scripts/deploy/deploy_flowchart_submit_fix_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261113_151522_20261113_flowchart_submit_fix_v1`，回到 1.30.98；更新 177 转 DRAFT；不整库回灌。
- **遗留**：990859 那 4 名学生的订正草稿仍在平台，重开画程再点一次「完成并提交」即可；教师端 grading.vue 正在批改学生重交后预览钉旧版（右侧黄条提示、预览区无标记）为既有次要问题，待后续专题。

## 扩展服务监控 129 硬件探针稳定性修复已随 1.30.98 上线（2026-11-13 09:34）

- **根因**：129 探针经 130→123→129 两跳 SSH，实测 10.8–11.3 秒（130→123 约 0.28s，123→129 约 8.5s）；后端 health 原只等 8 秒、探针超时 12 秒，60 秒缓存过期后的第一轮必然返回 `available=false`/“硬件探针未在 8 秒内返回”，页面闪“129 硬件信息暂缺”；前端首轮无数据时也直接按缺失渲染。
- **改动**：后端改为成功快照优先（有快照立即返回，过期标 `stale` 并后台刷新；首次无快照才同步探测），探针超时 12s→18s、health 等待 8s→21s、单飞、失败保留旧数据并 15 秒退避；前端区分“正在探测/确认暂缺”，过期数据标“后台刷新中”。
- **发布事实**：`releases/20261113_extension_monitor_v1`，JAR `e5abdc7b`（108,323,266B）、首页 `4547eb60`（825 文件）、MainPID 3321939、NRestarts 0；产品更新 **176/1.30.98/PUBLISHED**，真实教师 681108 可见；备份 `/data/backups/xueyeceping/20261113_093201_20261113_extension_monitor_v1`（整库 55,440,416B，SHA-256 `a5ecef6b…`）；无表结构变更。
- **验证**：后端全量 1114/0/4（无新增用例），前端 build:prod 通过；线上停轮询 65 秒后两次请求 29/33ms 返回 `stale=true`（旧 `fetchedAt` 09:37:23），13 秒后 34ms 返回 `stale=false`、`fetchedAt` 09:39:43；页面连续 90 秒未再出现“暂缺”。
- **发布窗口**：09:32 仍有 1 条 5 分钟内提交（09:28:08，判题/签到/AI 均为 0），按用户“尽快发布、停机尽量 15 秒内”指令以 `--allow-activity` 跳过课堂活动门禁；停机 09:33:49→09:34:13 约 24 秒（Spring Boot 19.5 秒），略超 15 秒目标。
- **回退**：`python scripts/deploy/deploy_extension_monitor_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261113_093201_20261113_extension_monitor_v1`，回到 1.30.97；更新 176 转 DRAFT；不整库回灌。
- 下一步：无既定在研任务；若后续强要求 15 秒内停机，需评估双实例/预热切换，不属于本轮。

## 同日数据库层优化（2026-11-13 09:19，无代码发布，随 1.30.98 基线保留）

- **已完成**：`biz_student_answer`（67.2 万行）时间索引三列→四列（追加 `score`，INPLACE 在线执行，EXPLAIN 变 range+Using index），脚本 `sql/platform_overview_index_score_20261113.sql`；MySQL `tmp_table_size`/`max_heap_table_size` 16M→64M、`innodb_buffer_pool_size` 128M→2G（SET GLOBAL 在线生效 + `mysqld.cnf` 持久化，原文件备份 `.bak.20261113_091940`）。
- **实测收益**：概览趋势 4875→2656ms（-46%）、学校聚合 2318→1744ms（-25%），均低于诊断 3 秒阈值；MySQL 与应用零重启。
- **备份**：`/data/backups/xueyeceping/20261113_091330_overview_index_score_v1/database.sql.gz`（55,435,764B，SHA-256 `88d76b24…bdd01`）。**回退**：索引按 SQL 末尾注释 ALTER 回三列；参数恢复 16777216/16777216/134217728 并删除 `mysqld.cnf` 追加段。
- 下一步：观察 1-2 天诊断中心 slow_sql 是否回落到正常水位；11-12 的 6 条业务异常（学生管理/课程设计与指派）仍待按服务器错误日志定位。

## 正式基线：1.30.114（2026-12-03 18:24 发布后已线上核对）

- 130 前后端 `releases/20261203_classroom_analytics_score_v1`（JAR `34a7aa49…`，首页 `63f55d91…`），MainPID 3800627、NRestarts 0、active/running。更新 192/PUBLISHED。回退命令及整库备份见上方当前焦点和[发布日志](RELEASE_LOG.md)。
- 上一版：1.30.113（`20261201_research_publish_entries_v1`，JAR `06fb08db…`，首页 `45124736…`，更新 191）。
- 前几版：1.30.112（仅前端 `20261130_class_average_v1`，首页 `f872470a…`）、1.30.110（仅后端 `20261125_scoring_item_name_guard_v1`，JAR `c4d8cd62…`）、1.30.109（`20261124_stage1_audit_fix_v1`，JAR `d160befc…`，首页 `bb5b7490…`）。

### 历史基线：1.30.105（2026-11-20）

- 130 为 Linux/systemd/Nginx 正式主站；当前前后端 `releases/20261120_libreoffice_diagnosis_v1`（JAR `26eecde6…`，前端首页 `9132ac99…`），MainPID `3578169`、NRestarts 0、active/running。更新 183/PUBLISHED 真实教师可见。回退命令及整库备份见上方当前焦点和[发布日志](RELEASE_LOG.md)。
- 同日历史版本：1.30.104（`20261120_resource_access_role_fix_v1`，JAR `9262e376…`）、1.30.103（`20261120_resource_access_fix_v1`，JAR `984dfaa8…`）、1.30.102（JAR `4078de9d…`，首页 `aabc71b2…`）。
- `biz_lesson_question.typing_duration_override INT NULL` 与 `biz_extension_class_member.seat_no INT NULL` 已按先迁移、后切换执行；生产座位号无空值/班内重复，`python2026` 29名有学籍成员为1–29号；打字覆盖初始0条。
- `TEXTBOOK_ROOT` 在线上环境文件中原已指向 `/data/apps/xueyeceping/shared/textbook`；教材页图未替换，仅按册增加 `text/*.json`。16册1840文件SHA逐一一致。
- 1.30.101的拓展课成员、1.30.100的Python验题提示、1.30.98扩展监控、1.30.97诊断中心等为历史基线，证据见[发布日志](RELEASE_LOG.md)。电子教材16册1840页、课例327/资源1050保持。

## 稳定业务边界

- 后端 `RuoYi-Vue/` 为Java8/RuoYi/Spring Boot/MyBatis；唯一维护前端 `RuoYi-Vue3/` 为Vue3/Vite/Element Plus；不改旧Vue2。
- 服务端权限与数据范围是最终边界。历史学生可能没有sys_role学生角色，学生入口按 `studentSs.isStudent()` 含biz_student档案兜底，不能退回严格角色判断。
- 班级推进后旧课学生写入立即拒绝；教师退回和学生重交只限当前课，旧作品和成绩仍可查看批改。
- 文件作品已有0分或非零分可自主重交；暂存、取消、失败保留旧作旧分，成功同事务归档旧版并转待批。流程图有正式分仍须退回；AI建议须教师采用才写正式成绩。
- Python正式判题事实取 `SUBMIT`、非空score、已知终态，排序 `score DESC, judged_at DESC, submission_id DESC`；代码、分数和用例指标同源。同分采用最新代码。
- Python学生提交保存系统参考分，课程答案score保持NULL待教师确认；已评分代码版本不随重交静默替换。无答案行可事务内补建再加锁；人工/批量评分复核页面快照、当前最高分及退回状态。
- 答案/版本指针、成绩与课堂状态需事务一致；推送提交后发，REST校准。在线Presence与提交/评分是不同事实；独立Python练习不写课程答案、成绩或推进。
- 21天操作题期限按当前有效操作提交的学生去重达半班起算，历史期限不自动重算；本轮不改变期限业务口径。
- 普通课已批操作、打字和理论可计已知分；NULL待批不冒充0，未提交排除均分但保留全体排名，展示与导出同口径。
- 拓展班保留行政班、每学生最多一个活跃拓展班，课时/题单冻结名单不因移出缩历史；负责人限teacher或当前校admin，常规入口拒绝非regular/legacy课。座位号班内唯一、成员表可空，旧历史学号仍保留作学籍字段但拓展课 UI 以座位号为准。
- 课堂监控学生身份以学号为主，机位名/IP 只作辅助定位；拓展课 Python 学情显示当前成员表座位号，不伪造历史座位快照。
- 题库引用只生成当前教师的新题；他人公开 Python 题不复制隐藏测试点和参考代码，画程规则重新生成并恢复默认权限。
- 教材页图限教师侧或当前课绑定学生，教师侧资源/课标/PDF学生不可读；原图和课例不放无鉴权profile。HTML课例独立CSP沙箱无allow-same-origin。
- 通用 `/profile` 资源：头像对已登录用户可读；教研活动图片限管理员/教师/教研员，学生不可读；题库、区域抽测、答案和附件仍按业务归属校验；其它无归属通用上传仍只管理员可读。
- TXT/HTML≤2MiB、显式允许后上传；压缩包只下载不解压，不进入Office或AI图片评分。作品本人访问仍需归属验证。
- 课例评价含teacher即可写（兼researcher允许），纯管理员/教研员/学生不写；理由null保留、空串清空、撤票清空，身份不随匿名理由返回。
- 教师AI Key按教师/厂商加密，任务冻结厂商模型价格；未知价格不能按0估价，接口通过不代表真实评分准确。

## 本机与正式运维

- 默认本机后端8080、前端80；启动必须显式 `-Dserver.port=8080`，教材需 `TEXTBOOK_ROOT=output/textbook-pack-20261029/pages`。启动入口优先复用scripts。
- 本机库 `xueyeceping_server_20260729`；监管/免抽测本机基线不能代表130具备相同表列。课程打字时长列已于2026-11-17上线130，覆盖初始0条。2026-12-01 本机库已补执行教研公开分享两份幂等迁移（四列），此前教研主题详情在本机直接 500，详见 AGENTS.md 3.5。
- 指定Maven测试加 `-DforkCount=0 -Dsurefire.failIfNoSpecifiedTests=false`；配置/资源改动打包使用clean。当前工具Git Bash已实际验证可用，AGENTS旧Bash不可用记录不套用当前环境。
- 130 API3009、站点80，经123跳板；123为旧Windows/NSSM栈，禁止混用发布命令。凭据只在secrets.local或环境，禁止日志/截图/文档/提交泄露。
- 130外置配置依赖 `20261008_seat_install_v1/config`，新release工作目录须可写logs/MQTT；不删除该依赖release，不删旧release和备份。
- `shared/textbook/cases`仍依赖 `20261107_teaching_resources_v1/resources/cases`，不得替换/删除；私有题图目录 `/data/upload-question-images`须保持鉴权和持久化。
- 备份必须完整并校验SHA-256，新release独立落位；基线漂移停止核查，失败立即回滚。成功需RELEASE_LOG登记、产品更新PUBLISHED、真实教师接口可见。
- 本地Git提交只暂存相关文件，不 `git add -A`，不push；本轮提交保留用户指定Co-Authored-By尾注。

## 未闭环风险与待决策

1. **21天期限与纯Python提交**：未建答案行导致补批中途锁定、监管/免抽测/首页漏计纯判题提交，属于期限计算业务规则，待用户/教研决策，本轮不改。
2. **学生转班后的期限归属**：按提交时班级还是当前班级，待决策，本轮不改。
3. 真实机房45/50人Judge0并发、旧浏览器/低配设备、Safari/Firefox/iOS仍缺完整运行证据；提交班级桶180秒TTL在超长判题可能短暂低估并发。F09取消后模型抛异常的失败事件仍记 FAILED（数据库结果已丢弃，仅事件文案未区分）；F12提交刚入库即被取消的极端路径仍可能把课堂任务标成已提交。以上均非阻断，未在真实环境复现。
4. 保留既定边界：lesson_scope NULL、提交锁认主、8许可容量、刷题无限流、理论重做原子性；AI暂停取消PROCESSING扩展、导学单、免抽测唯一键、清理孤儿、物联/DataLab权限不顺手修改。
5. 跨校教师首页第二学校缺课需权限专题；账号651666跨校监控、旧50班映射与冻结、机位同传和真实250机验证仍待补。
6. 固定A4截底、Linux字体分页、历史空作品和旧数据/课程时间归属冲突未治理，不用当前日期伪造历史时间。
7. Excel图片专用列v3已随1.30.108上线（含审计修复：空白格式单元格不撑空题、全角表头识别）；真实WPS/Excel不同版本样本、整班导入、TEMP七天清理仍待验。
8. 其他既有专题、精确回滚点和未验边界见[修复前完整归档](PROJECT_HISTORY_20261111_before_13096.md)，不能因本轮修复或文档精简改写历史结论。
9. 2026-11-16课程级打字时长与流程图答案预览已随1.30.102上线；生产尚未实际保存课程覆盖值、验证学生读取该覆盖值或完成浏览器UI验收。正式表已迁移且服务健康，详细证据与剩余验证见[专题](course-resource-selection-20261116/tasks.md)。
10. 1.30.114 已上线课堂身份、Python 学情、题库引用与学生成绩分母；真实拓展班浏览器入口、真实机位助手IP/分组视图、跨教师公开题真实引用和学生历史成绩弹窗仍需在目标环境补验。学情是否按 `plan_id` 聚合历史版本进度待决策。

## 接管入口

按 `AGENTS.md` → 本文 → [架构索引](../docs/architecture/INDEX.md) → 任务相关专题读取。历史 `context.md`只按需关键词查证；AOCI已卸载，不恢复。源码及现场可复核证据优先。文档只写已验证事实，未实测明确标注；本页保持约150行，详细测试、发布、哈希放专题和发布日志。
