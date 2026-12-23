# 部署与回滚约定

## 2026-12-23 班级题集绑定（本机完成，未正式发布）

本专题包含 DDL、历史班号规范、历史答案恢复与前后端配套接口，正式环境尚未备份、迁移、构建发布或验收。发布前须整库备份并前检 `biz_lesson_class_scope`、`biz_lesson_assignment`、`biz_lesson_question`、孤儿归档和迁移标记现状，以及班号规范化后是否出现重复教师班级/指派/范围；脚本遇重复会回滚。再执行 `sql/lesson_class_question_binding_v1.sql`；后检绑定行、覆盖课程、锁定/可跟随行、完成标记、四张源表非规范班号和归档恢复数量，并将本机结果与目标库分别记录，不能用本机 5,483 行替代目标库核对。

迁移完成后再切新后端与匹配前端，探活学生当前取题、交卷和历史成绩、教师批改名单与成绩开关，并用一个隔离历史班验证“换题后旧题仍可见”、一个未开始班验证“跟随新题”、一个已作答当前班验证“禁止直接换题”。回滚应用时恢复上一 release；新增表可保留兼容，但迁移已恢复的在线答案和不被旧应用读取的绑定不会自动撤销。若必须整体数据回退，恢复发布前整库备份并同步切回旧应用；不能只删绑定表，否则历史班再次丢失旧题。迁移与验证边界见[专题任务](../../contexts/lesson-class-question-binding-20261223/tasks.md)。

## 2026-12-18 正式 1.30.133（机位保护只锁有内网 IP 的电脑与打字输入防覆盖修复，前后端，无 DDL）

130 前后端切至 `releases/20261218_seat_guard_typing_v1`。JAR 108,512,911 B、SHA-256 `4b02a412f317a53603bd1bac66c2de4c2833c59a107a15b7d94fac7e1b3ebbda`；前端归档 43,520,963 B、842 文件、SHA-256 `922f2ce6ea16152fca2086cb19aa273c75421c09b92b00d23da55a3c3312695a`，首页 `a3a920cb6195f86484c92bfcd240965ec4df306ee87268a52ee7076fc619f31d`。后端 MainPID 22406、NRestarts 0、active/running；产品更新 **211 / 1.30.133 / PUBLISHED**，真实教师接口可见。

发布入口 `scripts/deploy/deploy_seat_guard_typing_20261218_130.py`，制品目录 `output/release-20261218-seat-guard-typing-130/`，验收入口 `scripts/deploy/verify_seat_guard_typing_20261218_130.py`。发布前只读核对线上基线为 1.30.132；因用户明确要求“现在发布”且当时有真实课堂，按 `--allow-activity` 带活动发布（`county_open=0` 仍校验）。整库备份 `/data/backups/xueyeceping/20261218_113844_20261218_seat_guard_typing_v1`（`database.sql.gz` 76,381,454 B、SHA-256 `8c8650dbb51886ab618f65d3d605702dfa95bb84ada89b9a6d16cbff5291d7a5`）；无 DDL，仅执行 `sql/platform_update_1_30_133_20261218.sql`。验收：首页/验证码 200、首页/JAR 哈希与制品一致、线上前端含两处打字修复结构特征、真实教师平台更新接口可见、`journalctl` 近 5 分钟 ERROR 0。回退：`python -X utf8 scripts/deploy/deploy_seat_guard_typing_20261218_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261218_113844_20261218_seat_guard_typing_v1`，恢复 1.30.132 前后端配置并将 211 转 DRAFT，不整库回灌。

## 2026-12-16 正式 1.30.130（教师短信找回密码与安全手机号绑定，前后端 + DDL + 开关）

130 前后端切至 `releases/20261216_teacher_sms_v1`。JAR 108,501,280 B、SHA-256 `18900915800298b8b93e0794b20f147c6a7fa9c81e6f76e68fc3ccf3ef1fbbd1`；前端归档 43,513,886 B、844 文件、SHA-256 `618164c3ed514062b562f4d5c33ab1cf3432d9e16ff987254ea45a5f19f033df`，首页 `9dbf886576d833eb48dbe83be39fc2ff37dfdbd099aaeb366f1355bdcf9705b6`。后端 MainPID 4121050、NRestarts 0、active/running；产品更新 **208 / 1.30.130 / PUBLISHED**，真实教师接口可见。

发布入口 `scripts/deploy/deploy_teacher_sms_20261216_130.py`，制品目录 `output/release-20261216-teacher-sms-130/`。发布前整库备份 `/data/backups/xueyeceping/20261216_115604_20261216_teacher_sms_v1`（`database.sql.gz` 74,495,430 B、SHA-256 `c55c2bff877df8ebc330cd72e615d3f046cf94a0017ce7674aca4a94328076b7`）；执行 `sql/teacher_security_mobile_v1.sql` 为 `sys_user` 增加 `security_mobile`、`security_mobile_verified_at` 与唯一索引 `uk_user_security_mobile` 并回读，再执行 `sql/platform_update_1_30_130_20261216.sql`；`shared/xueyeceping-130.env` 写入 `TEACHER_SMS_ENABLED=true`，重启后以 `/proc/4121050/environ` 核验。验收：首页/验证码 200、首页/JAR 哈希与制品一致、真实教师 `/getInfo`、`/teacher/security/status` enabled=true、平台更新可见、journal ERROR 0。回退：`python -X utf8 scripts/deploy/deploy_teacher_sms_20261216_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261216_115604_20261216_teacher_sms_v1`，恢复 1.30.129 前后端配置与 `env.before`（移除开关）并将 208 转 DRAFT，不整库回灌，新增两列与唯一索引保留。

## 2026-12-15 正式 1.30.129（课堂本节机位保护、相同文件提醒与 Python 题库共享，前后端 + DDL）

130 前后端切至 `releases/20261215_classroom_security_v1`。JAR 108,486,250 B、SHA-256 `9237a67d87ae4e037daa62688914140edd5778525784d057f3e2fe677ccec01b`；前端归档 43,506,149 B、844 文件、SHA-256 `3193fbe1e8b74366354c811aec339531f757b5207193449539f94f10284397b7`，首页 `066fb49492cf50078ec75295b5411e263bab91bbc327187e1d684ea93d3af6c6`。后端 MainPID 4100019、NRestarts 0、active/running；产品更新 **207 / 1.30.129 / PUBLISHED**，真实教师接口可见。

发布入口 `scripts/deploy/deploy_classroom_security_20261215_130.py`，制品目录 `output/release-20261215-classroom-security-130/`。发布前整库备份 `/data/backups/xueyeceping/20261215_195602_20261215_classroom_security_v1`（`database.sql.gz` 74,225,673 B、SHA-256 `75b953dc301c131f353a1a0950a53ce2b9f648daf46831731c69699cd9cc24d8`）；执行 `sql/classroom_seat_guard_duplicates_v1.sql` 新增 5 张表并回读结构，再执行 `sql/platform_update_1_30_129_20261215.sql`。验收：全量后端 1296 项通过（4 跳过）、前端生产构建通过、130 首页/验证码 200、真实教师接口可见 1.30.129、无头 Edge 冒烟无 5xx/脚本错误。回退：`python -X utf8 scripts/deploy/deploy_classroom_security_20261215_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261215_195602_20261215_classroom_security_v1`，恢复 1.30.128 前后端并将 207 转 DRAFT，不整库回灌，新增 5 张表保留。

## 2026-12-09 正式 1.30.126（打字实时排行榜遮挡与布局优化，仅前端，无 DDL）

130 前端切至 `releases/20261209_typing_rank_board_layout_v1/frontend`。前端归档 43,491,086 B、841 文件、SHA-256 `0146f53d3833c72aaa023ab8e62e0b5ada59662712ca9aea72414c2f0ef97e00`，首页 `d79076fe7140741963131d04210b647dc17bd1ef8005607a0d9eaabd76d5d501`。后端继续使用 `releases/20261208_password_lock_label_v1/ruoyi-admin.jar`（JAR 108,448,655 B、SHA-256 `e38cb0e418b61aaec774f06de0612b61ddf4aead6fe84e5e6059ac2484f92a79`），MainPID 3927356、NRestarts 0、active/running；产品更新 **204 / 1.30.126 / PUBLISHED**，真实教师接口可见。

本次把打字实时排行榜从右上角悬浮层改为嵌入打字题左侧统计栏、提交打字成绩按钮下方，普通文档流不遮挡按钮和页面；整体宽高和字号缩小，打字开始自动展开、交卷或时间到后自动折叠，也可手动收起。发布入口 `scripts/deploy/deploy_typing_rank_board_layout_130.py`，制品在 `output/release-20261209-typing-rank-board-layout-130/`；仅执行 `sql/platform_update_1_30_126_20261209.sql`，无数据库结构变更、未重启后端。

验证：`npm run build:prod` 通过；本机真实学生页满榜测 1920×1080 / 1366×768 / 1024×600 / 390×844 四档，无重叠、无横向溢出、脚本异常 0、5xx 0，展开/手动收起/交卷后折叠均通过。130 首页与验证码 HTTP 200、首页哈希一致、新版排行榜脚本可访问；真实教师浏览器首页无脚本异常和 5xx，平台更新 1.30.126 可见；journal ERROR 无条目。

备份 `/data/backups/xueyeceping/20261209_121243_20261209_typing_rank_board_layout_v1`，整库 70,446,402 B、SHA-256 `c1b04683219a0f719fa9589c0430b52380aff9fab571f88f8535acdcd67e0662`。回退：`python -X utf8 scripts/deploy/deploy_typing_rank_board_layout_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261209_121243_20261209_typing_rank_board_layout_v1`，恢复 1.30.125 前端并将 204 转 DRAFT，不重启后端、不整库回灌。详见[发布日志](../../contexts/RELEASE_LOG.md)。

## 2026-12-08 正式 1.30.125（密码锁定文案与开关显示优化，前后端，无 DDL）

130 前后端切至 `releases/20261208_password_lock_label_v1`。JAR 108,448,655 B、SHA-256 `e38cb0e418b61aaec774f06de0612b61ddf4aead6fe84e5e6059ac2484f92a79`；前端归档 43,488,281 B、841 文件、SHA-256 `f1469f1e5b9bd1a220b657287f22e70eb781a09a3506b135ab45d7b76ffb0a43`，首页 `3ccaf6cddd1401ec723f86c78c00852c0497ee361b0de15085dd892d3bb10a2d`。后端 MainPID 3927356、NRestarts 0、active/running；产品更新 **203 / 1.30.125 / PUBLISHED**，平台更新页已增至 179 条。

本次将“自助改密锁”统一更名为“密码锁定”，表头悬浮“教师可限制学生修改密码”，开关显示“开/关”且默认关闭；确认、成功和审计文案统一为“开启密码锁定/关闭密码锁定”。只执行 `sql/platform_update_1_30_125_20261208.sql`，无表结构变更。发布前课堂活动、签到、判题和 AI 后台任务均为 0；真实教师页面显示 11 个班级默认全部关闭，悬浮提示正确，未实际切换真实班级策略。重启切换窗口 `21:08:20—21:08:40` 的 42 个 502 全在后端启动期，之后无新增 5xx；21:13 首页与验证码 HTTP 200，journal ERROR 查询无条目。

发布入口 `scripts/deploy/deploy_password_lock_label_130.py`，制品在 `output/release-20261208-password-lock-label-130/`。备份 `/data/backups/xueyeceping/20261208_210553_20261208_password_lock_label_v1`，整库 70,125,051 B、SHA-256 `a01a39169690ac7d8b2b52d5484f85a72249a7a5f7ccaf57c2935b305c305a91`。回退：`python -X utf8 scripts/deploy/deploy_password_lock_label_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261208_210553_20261208_password_lock_label_v1`，恢复 1.30.124 前后端并将 203 转 DRAFT，不整库回灌。详见[发布日志](../../contexts/RELEASE_LOG.md)。

## 2026-12-08 正式 1.30.124（教师端密码安全、自由分组、教研排序与打字榜，前后端 + 数据库/Nginx）

130 前后端切至 `releases/20261208_password_typing_rank_v1`。JAR 108,448,650 B、SHA-256 `0b6103d883e7a83f327dfaaf199b2538d2040af83b17781210a3f63d3a5df912`；前端归档 43,491,527 B、841 文件、SHA-256 `1b454b2ac50ead066488608bbc833a1408aeeda866067e4eb444e2d4366e058b`，首页 `142bb12bf3342f290384ff770c75c54b78305e3cc85bb36a2d6cb9c30a5d7fd7`。后端 MainPID 3925343、NRestarts 0、active/running；产品更新 **202 / 1.30.124 / PUBLISHED**，真实教师接口可见。

正式库已执行 `sql/student_password_security_v1.sql`、`sql/typing_rank_history_v1.sql`，并回读四张密码安全表、`biz_typing_submit_record` 和 `biz_lesson_assignment.typing_rank_enabled`。生产 Nginx 已配置：

```nginx
proxy_set_header X-Real-IP $remote_addr;
proxy_set_header X-Forwarded-For $remote_addr;
```

真实教师浏览器冒烟已通过：11 个任教班级锁默认未锁、拓展班 30 个重置按钮、教研 10 条置顶优先后按创建时间降序、课堂分组 8→9→8 组增删；HTTP 500 和页面脚本异常均为 0。真实学生答题场景的打字历史/实时榜、真实机房 NAT/多级代理和机位助手来源仍待补验。

备份 `/data/backups/xueyeceping/20261208_201612_20261208_password_typing_rank_v1`，整库 70,125,990 B、SHA-256 `807ed858f173b69df99de36cb46b571b8b887aecbf15510fe82ecf4e77744e72`。回退：`python -X utf8 scripts/deploy/deploy_password_typing_rank_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261208_201612_20261208_password_typing_rank_v1`，恢复 1.30.123 前后端配置并将 202 转 DRAFT，不整库回灌；新增表结构保留。专题见[任务与证据](../../contexts/password-security-typing-rank-20261208/tasks.md)、[设计](../../contexts/password-security-typing-rank-20261208/design.md)和[发布日志](../../contexts/RELEASE_LOG.md)。

## 2026-12-07 正式 1.30.122（智能学伴试点启用与回归修复，前后端）

130 前后端切至 `releases/20261207_companion_pilot_fix_v1`。JAR 108,407,357 B、SHA-256 `0f69af30c9d80ab53a33f01ef817a03133c5929a0948d2462a879c95419aceb9`；前端归档 43,470,196 B、841 文件、SHA-256 `8888c6cf6d615c20ac55329b8cd5e6c9e4b7fdb1f6fb9c7ef5d621daa16a60eb`，首页 `a26ddb7f52c435e8c2a00d878a50cf948d1b11b5a361a1259b4db57a05ad97e3`。后端 MainPID 3893248、NRestarts 0、active/running；入口 `scripts/deploy/deploy_companion_pilot_fix_130.py`，切换前完成整库备份、课堂/抽测活动门禁与制品校验。产品更新 **200 / 1.30.122 / PUBLISHED**，真实教师接口可见。

同版修复学伴目录返回空课次教材册，以及区域抽测旧本机草稿覆盖服务器已保存答案。学伴默认配置仍关闭，当前只为大目湾实验学校 2022 级 506 班启用；五上 5a 册 18 个课次接通，绑定 `lessonId=991204`、五上第 14 课。预览实例 8320/Nginx 3020、课堂实例 8321/Nginx 3021，两实例独立数据目录且均 active/running；教师口令只保存在本机私密文件，禁止写入发布文档或日志。

备份 `/data/backups/xueyeceping/20261207_202549_20261207_companion_pilot_fix_v1`（整库 68,825,486 B，SHA-256 `ad3dddd610aa9969ee822c10a82ec87c3e47dcf95668a24337e832e5292b14da`）。回滚必须按顺序做三件事：1）`python -X utf8 scripts/deploy/deploy_companion_pilot_fix_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261207_202549_20261207_companion_pilot_fix_v1` 恢复 1.30.121 前后端并将 200 转 DRAFT，不整库回灌；2）`python -X utf8 scripts/deploy/deploy_companion_pilot_130.py disable-platform` 备份并移除外置 `companion` 配置、重启平台以隐藏入口；3）如需彻底关闭外部实例，执行 `python -X utf8 scripts/deploy/deploy_companion_pilot_130.py rollback-runtime`。步骤 2/3 独立于代码回滚，不会自动连带执行。

验证：后端学伴/抽测专项 63 项、`ruoyi-business` 全量 1238 通过、0 失败、0 错误、4 跳过；前端生产构建通过。真实浏览器验通书架仅 book 5 显示学伴、阅读器 3020 游客预览、课堂监控 3021 教师页真实口令登录；页面脚本异常 0、5xx 0。双实例并行开课互不影响，课堂占用提示正确。三服务 journal ERROR 0；切换窗口 502 均在后端启动期，`20:31:18` 后 1817 次请求 5xx 0。详见[发布日志](../../contexts/RELEASE_LOG.md)。

## 2026-12-07 历史 1.30.121（智能学伴平台入口，前后端，默认关闭）

130 前后端切至 `releases/20261207_companion_entry_v1`。JAR 108,407,346 B、SHA-256 `0cd46d52…`；首页 `5f7fe3591641c93726179bef82506a1d702c1ea0f98b87652d03f093dbdcc991`；后端 MainPID 3882520、NRestarts 0。入口 `scripts/deploy/deploy_companion_entry_130.py`，与纯前端发布不同，本次会切换 JAR 并重启后端，切换前门禁确认无进行中区域抽测、无课堂活动和后台判题/AI 任务。线上未配置 `companion.*`，真实教师实测目录为空、预览被拒，四处入口隐藏；产品更新 **199/PUBLISHED**。备份 `/data/backups/xueyeceping/20261207_192417_20261207_companion_entry_v1`。回退：`python scripts/deploy/deploy_companion_entry_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261207_192417_20261207_companion_entry_v1`，恢复 1.30.120 前后端、重启后端并将 199 转 DRAFT，不整库回灌。详见[发布日志](../../contexts/RELEASE_LOG.md)。

## 2026-12-07 正式 1.30.120（电子导学单草稿归属判断修复，仅前端）

130 前端切至 `releases/20261207_guide_sheet_draft_owner_v1/frontend`，首页 `c024baf2ce033e78042c2ae4ba477ec89dd5870c97bdb9e4cf8a21ef2bcdf1cb`；后端仍为 `releases/20261207_county_exam_html_v1/ruoyi-admin.jar`（`5bbe8cfc…`），MainPID 3853488、NRestarts 0。入口 `scripts/deploy/deploy_guide_sheet_draft_owner_130.py`，仅上传前端归档、登记产品更新并平滑 reload Nginx，不切换或重启后端。发布前门禁确认无进行中区域抽测、1.30.119 已发布且 1.30.120 无冲突。发布后首页、验证码、导学单脚本均 200，真实教师可见 **198/PUBLISHED**。备份 `/data/backups/xueyeceping/20261207_175105_20261207_guide_sheet_draft_owner_v1`。回退：`python scripts/deploy/deploy_guide_sheet_draft_owner_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261207_175105_20261207_guide_sheet_draft_owner_v1`，恢复 1.30.119 前端并将 198 转 DRAFT，不重启后端、不整库回灌。详见[发布日志](../../contexts/RELEASE_LOG.md)。

## 2026-12-07 正式 1.30.119 全屏批改确认框修复

130 前端切至 `releases/20261207_grading_fullscreen_dialog_v1/frontend`，后端仍使用 `20261207_county_exam_html_v1/ruoyi-admin.jar`。发布脚本 `scripts/deploy/deploy_grading_fullscreen_dialog_130.py` 先备份整库和配置，再平滑重载 Nginx。产品更新 **197/PUBLISHED** 已经真实教师接口验证。前端回退恢复 1.30.118 的 Nginx 配置并撤下 1.30.119 公告，无需重启后端或回灌数据库。备份、哈希和回退命令见[发布日志](../../contexts/RELEASE_LOG.md)。

## 2026-12-07 正式 1.30.118（电子导学单旧草稿保存修复，仅前端）

130 前端切至 `releases/20261207_guide_sheet_draft_fix_v1/frontend`，首页 `488b5ded4a4dd979ba5361b21d6edb3ff22b4a6d7bd0faeeeab49d2d0bc56c63`；后端仍为 `releases/20261207_county_exam_html_v1/ruoyi-admin.jar`（`5bbe8cfc…`），MainPID 3853488、NRestarts 0。入口 `scripts/deploy/deploy_guide_sheet_draft_fix_130.py`，仅上传前端归档、登记产品更新并平滑 reload Nginx，不切换或重启后端。发布前门禁确认无进行中区域抽测、产品更新版本无冲突；切换后首页、验证码、后端进程和更新 **196/PUBLISHED** 均通过。备份 `/data/backups/xueyeceping/20261207_125831_20261207_guide_sheet_draft_fix_v1`。回退：`python scripts/deploy/deploy_guide_sheet_draft_fix_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261207_125831_20261207_guide_sheet_draft_fix_v1`，仅恢复旧前端并将 196 转 DRAFT，不重启后端、不整库回灌。详见[发布日志](../../contexts/RELEASE_LOG.md)。

## 2026-12-07 正式 1.30.117 区域抽测网页作品与小数评分

入口为 `scripts/deploy/deploy_county_exam_html_130.py`。核对 1.30.116、课堂活动及开启场次，整库备份并校验制品；执行 `sql/county_exam_decimal_grade_v1.sql` 后切换前后端并重启后端。回退恢复上一版服务并保留两处小数列，避免缩列造成评分精度丢失。发布、备份和回退命令见[发布日志](../../contexts/RELEASE_LOG.md)。

## 2026-12-04 正式 1.30.116（区域抽测交卷修复，前后端）

130 前后端切至 `releases/20261204_county_exam_fix_v1`（JAR `b9ac8c65…`，首页 `ec3e57a2…`），MainPID 3838278、NRestarts 0。入口 `scripts/deploy/deploy_county_exam_fix_130.py`（复用 1.30.99 骨架；线上基线是前端 `20261204_python_flush_fix_v1` + 后端 `20261203_classroom_analytics_score_v1` 的混搭，`OLD_FRONTEND` 与 `OLD_JAR` 分别指定），`inspect`→`package`→`check`→`deploy` 一次通过；整库备份后切换、后端 22:53:12 就绪，仅执行产品更新 SQL，产品更新 **194/PUBLISHED** 教师可见；课堂活动四项为 0 未用 `--allow-activity`，线上无开启中场次。切换窗口 502 共 27 个全在 22:53 分钟内，22:54 后 5xx 为 0；journal ERROR 0。备份 `/data/backups/xueyeceping/20261204_225003_20261204_county_exam_fix_v1`（整库 67,765,464 B，SHA-256 `5c2830e9…`）。回退：`python scripts/deploy/deploy_county_exam_fix_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261204_225003_20261204_county_exam_fix_v1`，恢复 1.30.115 前端与 1.30.114 后端并将 194 转 DRAFT，需重启后端，不整库回灌。详见[发布日志](../../contexts/RELEASE_LOG.md)。

## 2026-12-04 正式 1.30.115（批改页 Python 运行空白修复，仅前端）

130 前端切至 `releases/20261204_python_flush_fix_v1/frontend`，首页 `04c6df49f53948a02e366c267fe149133076ef55c81a99ba22b38e89be22aad2`；后端仍为 `releases/20261203_classroom_analytics_score_v1/ruoyi-admin.jar`（`34a7aa49…`），MainPID 3800627、NRestarts 0。入口 `scripts/deploy/deploy_python_flush_fix_130.py`，仅上传前端归档、登记产品更新并平滑 reload Nginx，不切换或重启后端。发布时课堂活动未归零，按用户“现在发布”使用 `--allow-activity`；基线、版本、首页哈希和 Nginx 语法门禁仍校验。切换后 Nginx 5xx 0、journal ERROR 0；产品更新 **193 / 1.30.115 / PUBLISHED**，黄老师 `675491` 在批改页对鲍俊凯 `鮑某某.py` 实测输出完整数字序列。备份 `/data/backups/xueyeceping/20261204_091521_20261204_python_flush_fix_v1`（整库 66,699,956 B，SHA-256 `08297ec1…`）。回退：`python scripts/deploy/deploy_python_flush_fix_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261204_091521_20261204_python_flush_fix_v1`，仅切回 1.30.114 前端并将 193 转 DRAFT，不重启后端、不整库回灌。旧首页缓存可能继续加载旧 worker，验收前需 `Ctrl+F5`。详见[发布日志](../../contexts/RELEASE_LOG.md)。

## 2026-12-03 正式 1.30.114（课堂学号、Python 学情、题库引用与学生成绩分母，前后端）

130 前后端切至 `releases/20261203_classroom_analytics_score_v1`（JAR `34a7aa49…`，首页 `63f55d91…`），MainPID 3800627、NRestarts 0。入口 `scripts/deploy/deploy_classroom_analytics_score_130.py`（复用 1.30.99 骨架；线上基线前后端同在 `20261201_research_publish_entries_v1`），`inspect`→`package`→`check`→`deploy` 一次通过；整库备份后切换、重启约 20 秒，仅执行产品更新 SQL，产品更新 **192/PUBLISHED** 真实教师可见；课堂活动四项为 0 未用 `--allow-activity`。切换窗口 5xx 80 条全在 18:24 分钟内，18:25 后 0 条；journal ERROR 0。备份 `/data/backups/xueyeceping/20261203_182132_20261203_classroom_analytics_score_v1`（整库 66,612,875 B，SHA-256 `a4e0c384…`）。回退：`python scripts/deploy/deploy_classroom_analytics_score_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261203_182132_20261203_classroom_analytics_score_v1`，恢复 1.30.113 前后端并将 192 转 DRAFT，不整库回灌。验证 `scripts/deploy/verify_classroom_analytics_score_130.py`。详见[发布日志](../../contexts/RELEASE_LOG.md)。

## 2026-12-01 历史 1.30.113（教研活动发布入口拆分，前后端）

130 前后端切至 `releases/20261201_research_publish_entries_v1`（JAR `06fb08db…`，首页 `45124736…`），MainPID 3748768、NRestarts 0。入口 `scripts/deploy/deploy_research_publish_entries_130.py`（复用 1.30.99 骨架；本次线上基线是前端 `20261130_class_average_v1` + 后端 `20261125_scoring_item_name_guard_v1` 的混搭，`OLD_FRONTEND` 与 `OLD_JAR/OLD_BACKEND` 分别指定），整库备份后切换、重启约 22 秒，仅执行产品更新 SQL，产品更新 **191/PUBLISHED** 真实教师可见。备份 `/data/backups/xueyeceping/20261201_193718_20261201_research_publish_entries_v1`（整库 64,507,018 B，SHA-256 `03819119…`）。回退：`python scripts/deploy/deploy_research_publish_entries_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261201_193718_20261201_research_publish_entries_v1`，恢复 1.30.112 前端与 1.30.110 后端并将 191 转 DRAFT，不整库回灌。详见[发布日志](../../contexts/RELEASE_LOG.md)。

## 2026-11-30 正式 1.30.112（成绩查询班级均分对比，仅前端）

130 前端切至 `releases/20261130_class_average_v1/frontend`，首页 `f872470a…`；后端仍为 `20261125_scoring_item_name_guard_v1/ruoyi-admin.jar`（`c4d8cd62…`），MainPID 3646245、NRestarts 0。入口 `output/release-20261130-class-average-130/deploy-score.py`，仅执行产品更新 SQL，产品更新 **190/PUBLISHED** 真实教师可见。备份 `/data/backups/xueyeceping/20261130_122954_20261130_class_average_v1`（整库 62,601,383 B，SHA-256 `30ff4467…`）。回退：`python output/release-20261130-class-average-130/deploy-score.py --mode rollback --backup-dir /data/backups/xueyeceping/20261130_122954_20261130_class_average_v1`，仅恢复旧前端并将 190 转 DRAFT，不重启后端、不回灌数据库。详见[发布日志](../../contexts/RELEASE_LOG.md)。

## 2026-11-30 正式 1.30.111（课例资源整理与压缩课件，仅数据）

`release/plan.json` 绑定 91 份制品：227 条课例资源基线、13 条课程指南基线、13 新增、195 更新、32 归并。执行入口 `output/teaching-resource-audit-20261130/publish_release.py apply`，真实教师核验 13 个新增原件的下载、预览和视频，产品更新 **189/PUBLISHED**。备份 `/data/backups/xueyeceping/20261130_121940_20261130_textbook_resources_cleanup`，整库 SHA-256 `37129563…`，同目录 `rollback.sql` 可精确恢复本批资源记录与更新状态。无 DDL、应用重启。

## 2026-11-23 正式 1.30.107（Excel 批改预览适应页宽，仅后端）

130 的后端 JAR 位于 `releases/20261123_excel_preview_fit_v1`，前端沿用 1.30.106。发布入口 `scripts/deploy/deploy_excel_preview_130.py`，产品更新 185/PUBLISHED。已定向重算四年级 1 班两份旧 Excel 预览。应用回退恢复旧 JAR 并撤下更新公告，无需整库回灌。备份、命令与验收证据见[发布日志](../../contexts/RELEASE_LOG.md)。

## 2026-11-23 正式1.30.106（Python 刷题判题悬浮提示与题单实时同步，前后端）

130 前后端切至 `releases/20261123_python_practice_ux_sync_v1`：JAR `caa8a91e6cbce1cd1e164653a3d60f7eebdfff0f5fa21ea5afa736a7811507c2`（108,372,545B）；首页 `4ae9e8639672338ef69e3da870ee15f5b15e472b4cd616e7787f2cbd724e2fec`，`frontend.tar.gz` 43,435,627B / SHA-256 `0c21175c…`，832 文件；MainPID `3600316`、NRestarts 0、active/running。产品更新 **184 / 1.30.106 / PUBLISHED**，真实教师 `19157727791` 接口可见。无 DDL 变更，仅执行 `sql/platform_update_1_30_106_20261123.sql`。备份 `/data/backups/xueyeceping/20261123_090932_20261123_python_practice_ux_sync_v1/`，整库 60,455,269B / SHA-256 `ab9dd24ede5fd187546bda9f5c662b72d2ea46ce293164ad1701aca1d2db8ada`。回退：`python scripts/deploy/deploy_python_practice_ux_sync_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261123_090932_20261123_python_practice_ux_sync_v1`。

## 2026-11-16 正式1.30.100（Python验题错误提示，仅前端热替换）

前端切至 `releases/20261116_python_validation_hint_v1/frontend`，首页SHA-256 `ecf709ba03627a62c4532b837f2afceeada1371e7aada59b38e94904552684d3`；后端仍为 `releases/20261113_flowchart_submit_fix_v1/ruoyi-admin.jar`，SHA `e5abdc7b…`、MainPID3396873、NRestarts0。只平滑reload Nginx，旧静态资源合并保留。前端制品825文件/43,392,940B，SHA `4f7ed001aa872e080a50b9acf35235be237b9bd9cc1d3b3457f4cbbf82b654af`。

入口 `scripts/deploy/deploy_python_validation_hint_130.py`，复用1.30.99制品/备份/基线与SQL登记，覆盖stage/switch/health/rollback以禁止上传、切换或重启后端；3项专项通过。流程package→inspect→check→deploy；用户明确要求热替换，近5分钟308次提交，使用 `--allow-activity`，其余门禁保持。仅执行 `sql/platform_update_1_30_100_20261116.sql`，更新178/PUBLISHED真实教师可见。无DDL、新配置、业务题目修改；72项前端回归与构建通过，线上首页/改动脚本匹配及真实教师题库查询通过；09:53–09:57后端ERROR与Nginx5xx均0。

备份 `/data/backups/xueyeceping/20261116_095359_20261116_python_validation_hint_v1/`，整库56,481,540B、SHA-256 `c11822c0105d731e1af9f7b091e6ef90f88bf5ee5adc8c66d488a2a2bb4f9e4d`，含旧unit/nginx/env/JAR/index及归属清单。回退：`python scripts/deploy/deploy_python_validation_hint_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261116_095359_20261116_python_validation_hint_v1`；仅切回1.30.99前端、更新178转DRAFT，不重启后端、不回灌数据库。证据 `output/release-20261116-python-validation-hint-130/`；未在正式环境创建错误题验证完整保存链。

## 2026-11-13 正式1.30.98（扩展服务监控 129 硬件探针稳定性修复，前后端）

130 前后端切至 `releases/20261113_extension_monitor_v1`：JAR `e5abdc7b946994a01aee6e52436941057ab6132d0bc0b162cb22e4aa5f59cef6`（108,323,266B）；首页 `4547eb60013fd513deed87de47495b51cbc84c0bde38da802292b895c0db74c0`，`frontend.tar.gz` 43,392,819B / SHA-256 `cad5003d…`，825 文件；MainPID `3321939`、NRestarts 0、active/running。产品更新 **176 / 1.30.98 / PUBLISHED**，真实教师 681108 可见。

内容：129 探针两跳 SSH 实测约 11 秒，health 原 8 秒等待导致缓存过期后闪“硬件信息暂缺”。后端改为成功快照优先（过期标 `stale` 后台刷新）、探针超时 18s、health 等待 21s、单飞；前端区分“探测中/暂缺”。无表结构变更，仅执行 `sql/platform_update_1_30_98_20261113.sql`。备份 `/data/backups/xueyeceping/20261113_093201_20261113_extension_monitor_v1/`，整库 SHA-256 `a5ecef6b…`；停机约 24 秒（Spring Boot 启动 19.5 秒）。

回退：确认当前仍为本 release 后，恢复备份 `service.before`/`nginx.before` 到 unit 与站点配置，`systemctl daemon-reload`、重启 `xueyeceping-130`、`nginx -t && systemctl reload nginx`，回到 1.30.97（JAR `9c1a9d30`、首页 `6faf1440`）；更新 176 转 DRAFT；不整库回灌。命令：`python scripts/deploy/deploy_extension_monitor_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261113_093201_20261113_extension_monitor_v1`。

## 2026-11-12 正式1.30.97（诊断中心升级与平台概览提速，前后端）

130 前后端切至 `releases/20261112_diagnosis_gov_v1`：JAR `9c1a9d30090b9c0f574c260a923c6a0b47901d6433c8653c8f1138703888313d`（108,322,607B）；首页 `6faf1440b64ce1eb174bb5b981d0f76da7d625ed413ea80384b8fb25b9e6d4a1`，`frontend.tar.gz` 43,392,861B / SHA-256 `5b703f79…`，825 文件；MainPID `3264464`、NRestarts 0、active/running。产品更新 **175 / 1.30.97 / PUBLISHED**，真实教师可见。

内容：4 处内网 HTTP 复制降级修复；诊断中心视觉重构与慢 SQL 来源治理（空用户名=来源未记录、critical 优先、用户名截断 64）；平台概览 SWR 快照（TTL 300s 共享后台构建、冷等待上限 15s、失败保旧 30s 退避、响应附数据时间与刷新状态）。无表结构变更，仅执行 `sql/platform_update_1_30_97_20261112.sql`。

发布前整库备份 `/data/backups/xueyeceping/20261112_204125_20261112_diagnosis_gov_v1/database.sql.gz`，55,381,091B，SHA-256 `3077d917…`，含 `service.before`、`nginx.before`、`env.before`、`jar.before`、`index.before.html` 和 `release.before.json`。本机后端全量 1114 通过/0 失败/4 跳过，前端 build:prod+67 门禁通过，本机冒烟（概览数据时间行、来源未记录、复制 toast）。发布脚本 `scripts/deploy/deploy_diagnosis_gov_130.py` 全流程一次通过；线上验收：首页哈希、验证码、概览 52/24ms 带 generatedAt、诊断汇总 200、真实教师更新可见；生产 SWR 实测：过期首请求 26ms 秒回旧值+后台约 9 秒刷新。证据 `output/release-20261112-diagnosis-gov-130/`。

回退：`python scripts/deploy/deploy_diagnosis_gov_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261112_204125_20261112_diagnosis_gov_v1`（校验备份归属后恢复 unit/站点配置、daemon-reload、重启后端、`nginx -t && reload`），回到 1.30.96（JAR `2cb253df`、首页 `1fde9972`）；更新 175 转 DRAFT；不整库回灌。

## 2026-11-11 正式1.30.96（Python运行与批改等22项缺陷修复，前后端）

130 前后端切至 `releases/20261111_bugfix_v1`：JAR `2cb253df9e7f703f429d6994317a36a5111309003715e87e4ab0042311928be5`（108,317,622B）；首页 `1fde9972c70b5a14698d734a9855bf2cfd867693ede974c264b10a34be6ab562`，`frontend.tar.gz` 43,392,889B / SHA-256 `15c1a391f1382c240912f14df1483353358d00510462c87cf74a8c903b682ff2`，825 文件；MainPID `3162268`、NRestarts 0、active/running、首页/验证码 200。产品更新 **174 / 1.30.96 / PUBLISHED**，真实教师接口可见。仅执行 `sql/platform_update_1_30_96_20261111.sql`，无表结构变更。

发布前整库备份 `/data/backups/xueyeceping/20261111_195021_20261111_bugfix_v1/database.sql.gz`，54,586,308B，SHA-256 `d9190f0b2a9220299321bb5176b8e68144b5daafd4919a7e23fc65a072f6acf7`，含 `service.before`、`nginx.before`、`env.before`、`jar.before`、`index.before.html` 和 `release.before.json`。本机后端全量1074通过/0失败/0错误/3跳过，前端门禁67项+批改刷新14+草稿补存3全过，生产构建通过。

发布异常：`deploy_bugfix_130.py --mode deploy` 在登记产品更新阶段 SSH 连接被重置，自动回滚也未建立连接；现场只读确认新 release 已完整切换且健康后，单独执行同一产品更新 SQL 并复核 PUBLISHED。未将本次记录为脚本全流程一次通过。线上验收真实教师更新列表、生成输出、匿名健康接口、批改页1440截图通过；不足输入专项因接口不收 stdin 未实测；正式学生凭据不可登录，线上学生403未实测（本机学生403已验证）。Nginx 5xx 仅重启窗口19:52:57–58，19:53后为0。

回退：确认仍指向 `20261111_bugfix_v1` 后，恢复备份 `service.before` 到 `/etc/systemd/system/xueyeceping-130.service`、`nginx.before` 到站点配置、核对 `env.before` 未漂移，`systemctl daemon-reload`、重启 `xueyeceping-130`、`nginx -t && systemctl reload nginx`，回到1.30.95；更新174转DRAFT；不整库回灌。

## 2026-11-11 正式1.30.95（打字题英文引号自动纠正，仅后端）

130 后端切至 `releases/20261111_typing_quote_v1`：JAR `741b595902488bd6446c74a5a8fbae1828694e4f49e22fa4cad538034f5d58b8`（108,315,711B）；前端未动，继续 `20261111_python_interactive_v1/frontend`。MainPID `3160006`、NRestarts 0、active、首页/验证码 200。产品更新 **173 / 1.30.95 / PUBLISHED**。

打字题保存时自动把英文单词之间的中文弯单引号（U+2018/U+2019）纠正为键盘可输入的英文撇：手工编辑/新增走 `QuestionSaveService`，Excel 导入走 `QuestionWorkbookReader`，规则见 `TypingContentNormalizer`；中文课文引号与中文标点练习题不受影响。同时数据修复两道存量题（991848、990812，U+2019→U+0027）。本 JAR 同时随附已验证的判题限流缺陷修复（用户知情确认保留）。备份：数据修复前 `biz_question` 单表 `20261111_172752_typing_quote_v1`；发布整库 `20261111_173215_20261111_typing_quote_v1`（含 `service.before`）。线上验收：真实教师 API 建弯撇打字题入库即直撇，测试题已清理。

回退：恢复 `service.before` 到 `/etc/systemd/system/xueyeceping-130.service`，`systemctl daemon-reload`、重启 `xueyeceping-130`，回到 1.30.94；更新 173 转 DRAFT。数据修复不随应用回滚，需撤销时按单表备份精确恢复两行，不整库回灌。

## 2026-11-11 正式1.30.94（Python 在线运行与判题全链路统一）

130 前后端为 `releases/20261111_python_interactive_v1`：JAR `44b937814598ce970f47b448f28200ae5c7cc74217b6754c9a9549c54419b24d`（108,314,033B），首页 `4239bdf9fb27d1fd1c509d070653826db0bd92d09395f41541a309ff3e85cd6d`；前端制品 `frontend.tar.gz` 43,385,478B / SHA-256 `9ff7cf1d262ce1901e8437b6c35ce8de5210719971b745079a350a7a1838c2e5`，825 文件；合并 1.30.93 旧静态后线上 3,219 文件。MainPID `3136003`、NRestarts 0、active/running、首页/验证码 200。产品更新 **172 / 1.30.94 / PUBLISHED**。

本次把教师批改“运行查看”、学生做题与刷题、作品 `.py` 运行统一到同一运行与判题规则：打开即运行，提示语按顺序显示，输入框紧跟提示语；课程与刷题按测试点权重计分，等待输入不再误判通过；教师建题可用 `input("提示文字")`，验证失败逐测试点显示期望与实际，可生成期望输出但需确认保存；历史题目两种期望输出写法均兼容。无表结构变更，仅执行 `sql/platform_update_1_30_94_20261111.sql` 登记产品更新。

发布前整库备份 `/data/backups/xueyeceping/20261111_085038_20261111_python_interactive_v1/database.sql.gz`，53,964,422B，SHA-256 `56412316a446a6ae80d05a7290340631ea089c5ec6b46c8732d1af074e10e344`，含 `service.before`、`nginx.before`、`env.before`、`jar.before`、`index.before.html`。验收：真实教师课程 295 连续两次等待输入并按提示语回放，最终输出投票结果；0 页面脚本错误、0 个 5xx、0 横向溢出；教师直接运行接口 `needInput=true` 后带 `stdin=17` 返回 `请输入你的年龄：17 / 购票`；生成输出仅计算不落库；学生运行接口匿名业务码 401。证据 `output/playwright/python-1.30.94-online/`、`output/release-20261111-python-interactive-130/remote-state.json`。

回退：确认当前仍为本 release 后，恢复备份 `service.before` 到 `/etc/systemd/system/xueyeceping-130.service`、`nginx.before` 到 `/etc/nginx/sites-available/xueyeceping-130`，`systemctl daemon-reload`、重启 `xueyeceping-130`、`nginx -t && systemctl reload nginx`，首页回 `447e7bc5…`、JAR 回 `a8162e41…`；更新 172 转 DRAFT。不整库回灌。

## 2026-11-11 正式1.30.93（教材资源面板可拖宽，仅前端）

130 Nginx 前端 root 为 `releases/20261111_case_panel_resize_v1/frontend`，首页 `447e7bc566034d7133eb4be32826989b76b6ae78c3bdcd758a007f9eb64c0396`；后端继续 `releases/20261110_python_manual_confirm_v1`（JAR `a8162e41`），MainPID `3107625`、NRestarts 0、三服务 active，未重启后端。制品 `frontend.tar.gz` 43,377,300B / SHA-256 `09be0cdf2845e380649fbf4efbdfd3c326449879d043b71117200376e7e45fc3`，821 文件；合并旧静态后线上 2,821 文件。

教材阅读页右侧教学资源面板增加左侧拖拽条，鼠标或键盘调宽，范围 290–720px 并按浏览器记忆；优秀课例与教研活动课例标题统一左对齐；手机和窄屏保持浮层并隐藏拖拽条。只备份产品更新表 `/data/backups/xueyeceping/20261111_082806_20261111_case_panel_resize_v1/platform_update.before.sql`（75,987B，SHA-256 `6db6f4c6a330b41a19a31d6249b9fccde0ca77733fc4082f5a34a062161ff540`）及 unit/nginx/index；仅执行 `sql/platform_update_1_30_93_20261111.sql` 登记产品更新 **171 / 1.30.93 / PUBLISHED**。

发布源码在临时目录由 `git archive HEAD` 加教材两文件构建；HEAD 中尚未上线的 Python 交互改动（教师运行终端、生成输出、学生本机运行提示）未进入本制品。验收：真实教研员 1440 拖拽 360→500px 并记忆、标题与面板内容左边界 1092px、无横向溢出；390 面板 380px、拖拽条不可见、无横向溢出；0 页面异常、0 个 5xx。证据 `output/playwright/case-panel-1.30.93-online-1440.png`、`-390.png`、`output/release-20261111-case-panel-resize/`。

回退：确认当前 root 仍为 `20261111_case_panel_resize_v1/frontend` 后，恢复备份 `nginx.before` 到 `/etc/nginx/sites-available/xueyeceping-130`，`nginx -t && systemctl reload nginx`，更新 171 转 DRAFT；不重启后端、不整库回灌。

## 2026-11-10 正式1.30.92（Python批改教师确认制与运行查看）

130 前后端为 `releases/20261110_python_manual_confirm_v1`：JAR `a8162e4135b5ca9d153f190c6245e064b67e6481c166538e27793f237b9e0a8e`（108,301,913B），首页 `d86ee446906b62db309733b9406fb420a1182cc78800052ab9f7ff5a3f49c45e`，前端制品821文件；MainPID `3107625`、NRestarts 0、首页/验证码200、启动错误0。产品更新 **170 / 1.30.92 / PUBLISHED**。

批改页新增“运行查看”，教师可对最高分提交输入测试数据并查看输出；运行不写判题、成绩或任务状态。Python开放五星/数字打分。系统判题分仅参考，学生提交不自动写正式成绩，教师确认或批量采用后才写分；已评分版本不为后续重交悄悄替换。

发布前整库备份 `/data/backups/xueyeceping/20261110_124146_20261110_python_manual_confirm_v1/database.sql.gz`，53,410,495B，SHA-256 `0178408250904a8d6aaab98f9bc576b754246042eec5b58283f3623754562cc3`。发布后精准恢复两门课系统0分误写记录：`990607/4506` 43条、`662/4268` 74条转待批，教师已评分记录未动。真实教师1440/390验收：运行查看、代码、系统分、批量按钮正常，0横向溢出、0页面脚本异常、0个5xx。证据 `output/playwright/python-manual-confirm-1.30.92-20261110/`、`output/release-20261110-python-manual-confirm/remote-state.json`。

回退：确认当前仍为本release后，恢复备份的 `service.before` 到 `/etc/systemd/system/xueyeceping-130.service`、`nginx.before` 到 `/etc/nginx/sites-available/xueyeceping-130`，daemon-reload、重启后端、`nginx -t && systemctl reload nginx`，更新170转DRAFT。数据修复不整库回灌，如需撤销按备份精确恢复两门课相关行。

## 2026-11-10 正式1.30.91（课例材料包说明精简，仅数据）

130 保持 `releases/20261110_python_grading_snapshot_v1` 不变：JAR `ec36df3f9118e5b711c6cb44e445b8d64bae303ccd495cf9df7b60bfb07fd440`，首页 `f66da562736e9c1faf6c920a9629f7c980ab2433856bf2f3eb073a7f52a084c0`；MainPID `3097248`、NRestarts 0、三服务 active、首页/验证码 200。仅修正顾意丽《返回成语现场》资源 `resource_id=2314` 的教师说明并登记产品更新 **169 / 1.30.91 / PUBLISHED**，不重启后端、不换前端、不改表结构。

原说明1045字，含SHA-256、完整目录、内部程序和未上架清单；现为91字，说明包内是成语连环画课堂工具、双击`启动课堂工具.bat`启动、教师端地址见启动窗口、需联网AI出图，并指引教学设计/课件从资源列表打开。同时修正导入说明生成规则，技术检查仍保留在后台报告。发布前整库备份 `/data/backups/xueyeceping/20261110_060850_20261110_case_summary_v1/database.sql.gz`，53,147,066B，SHA-256 `4ff6cf0ed05e74c85c8a908a429df5e6aa0fbaf9a2e3658a7a3ab79d58928d4c`。

验收：真实教师API与阅读器页面均为91字，1440/390无横向溢出、0页面脚本异常、0个5xx；正式库327课例/1,050资源前后不变。证据 `output/playwright/case-summary-1.30.91-20261110/`、`output/release-20261110-case-summary/remote-state.json`。回退：`python scripts/deploy/update_case_summary_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261110_060850_20261110_case_summary_v1`，资源恢复旧说明、更新169转DRAFT；不重启服务、不整库回灌。

## 2026-11-10 正式1.30.90（Python批量采用页面快照保护）

130 前后端为 `releases/20261110_python_grading_snapshot_v1`：JAR `ec36df3f9118e5b711c6cb44e445b8d64bae303ccd495cf9df7b60bfb07fd440`，108,301,513B；首页 `f66da562736e9c1faf6c920a9629f7c980ab2433856bf2f3eb073a7f52a084c0`；MainPID `3097248`、NRestarts 0、三服务 active、首页/验证码 200、启动错误 0。制品 `frontend.tar.gz` 43,377,956B / SHA-256 `c3c9c75b8167a9d3d2cbaa7b590ca7604219381620ff7b1cee643a169467417a`，820 文件；合并旧静态后线上 2,043 文件。

批改页批量采用系统分时提交页面学生快照，后端逐人比对 `answerId`、分数、答案内容、作品版本、系统提交 ID 和系统分；页面加载后学生重交或另一教师改分时跳过该生并计数。叠加在 1.30.88 行锁与最高分复核之上，不改表结构、课程、题库、既有成绩或权限。发布前整库备份 `/data/backups/xueyeceping/20261110_000343_20261110_python_grading_snapshot_v1/database.sql.gz`，53,200,609B / SHA-256 `2de6cf0240fbf731bc5626672cb59f3db09f20d5d8c0259f5f0d909f7b20d6cf`，含 `service.before`、`nginx.before`、`env.before`、`jar.before`、`index.before.html`、`release.before.json`。仅执行 `sql/platform_update_1_30_90_20261110.sql` 登记产品更新 **168 / 1.30.90 / PUBLISHED**，真实教师可见；后端全量 969 项、批量采用 4 项、前端生产构建通过，真实教师 1440/390 只读验收 0 横向溢出、0 页面脚本异常、0 个 5xx，未写正式成绩。证据 `output/playwright/python-grading-1.30.90-20261110/`、`output/release-20261110-python-grading-snapshot/remote-state.json`。

回退：确认当前前后端仍指向 `20261110_python_grading_snapshot_v1` 后，恢复本备份 `service.before` 到 `/etc/systemd/system/xueyeceping-130.service`、`nginx.before` 到站点配置，`systemctl daemon-reload`、重启 `xueyeceping-130`、`nginx -t && systemctl reload nginx`，退回 1.30.89 前端与 1.30.88 后端；将更新168转 DRAFT。不删除新增答题行、不整库回灌。详见[1.30.90验收](../../contexts/python-grading/release-1.30.90.md)。

## 2026-11-09 正式1.30.89（Python批改页窄屏，仅前端）

130 Nginx 前 root 为 `releases/20261109_grading_mobile_v1/frontend`，首页 `db0e4c385b8172d5d7ab2b1f75223255bd04f1b188022150053053bd59214212`；后端继续 `releases/20261109_python_grading_fix_v1`（JAR `0cfb023c`），MainPID `3093098`、NRestarts 0、三服务 active，未重启后端。制品 `frontend.tar.gz` 43,441,015B / SHA-256 `3e4c9d4efcf899e4255e5748589a9904f7df9c97fb52ca2276c120088ed6fb84`，820 文件；合并旧静态后线上 1,660 文件。

窄屏改为学生名单、代码预览、打分区纵向排列，桌面三栏不变；只改两个前端文件和测试桩。发布前整库备份 `/data/backups/xueyeceping/20261109_234706_20261109_grading_mobile_v1/database.sql.gz`，53,200,867B / SHA-256 `095b6398fb338bb8ea59d00b25fc2f89c6eedc38c61c6e3f2afcb8f3a47347e5`，含 `nginx.before`、`service.before`、`env.before`、`jar.before`、`index.before.html`、`release.before.json`。产品更新 **167 / 1.30.89 / PUBLISHED**，真实教师可见；浏览器 1440/390 只读验收通过，0 横向溢出、0 页面脚本异常、0 个 5xx，未写正式成绩。证据 `output/playwright/python-grading-1.30.89-20261109/`。

回退：确认当前 root 仍为 `20261109_grading_mobile_v1/frontend` 后，恢复本备份 `nginx.before` 到站点配置，`nginx -t && systemctl reload nginx`，将更新167转 DRAFT；不重启后端、不整库回灌。

## 2026-11-09 正式1.30.88（Python批改稳定化与课例来源修复）

130 前后端为 `releases/20261109_python_grading_fix_v1`：JAR `0cfb023c559ec7e4c6b5490b90405240ccd6aba8dee62e437b4edeccbbcd5c13`，108,299,981B；首页 `27d47323c3216af7a45235a64000c1c55a8823d0d067c793293e00dd3bf623d7`，820 文件；MainPID `3093098`、NRestarts 0、三服务 active、启动错误 0。执行 `sql/python_grading_stability_20261109.sql` 新增最高分索引 `idx_programming_submission_best`，130 MySQL 8.0.46 `EXPLAIN` 命中该索引且 `using_filesort=false`；仅登记产品更新 **166 / 1.30.88 / PUBLISHED**，真实教师可见。

发布前整库备份 `/data/backups/xueyeceping/20261109_232033_20261109_python_grading_fix_v1/database.sql.gz`，53,200,539B，SHA-256 `f1f6d2609f4424df4468cf1849babd13774372db518b953d05d910d0ff5d51e9`；含 `service.before`、`nginx.before`、`env.before`、`jar.before`、`index.before.html`、`release.before.json`。正式验收：Python 范围 45 人、40 人有系统判题，最高分代码/分数/submissionId 40/40 一致；未在生产真实写分，未做并发改分、并发重交和整班 Judge0 压测。

回退：确认当前仍为 `20261109_python_grading_fix_v1` 后，恢复本备份 `service.before` 到 `/etc/systemd/system/xueyeceping-130.service`、`nginx.before` 到站点配置，`systemctl daemon-reload`、重启 `xueyeceping-130`、`nginx -t && systemctl reload nginx`，退至 1.30.87，更新166转 DRAFT。新增索引可保留；已补建的正式答题行不删除、不整库回灌。详见[1.30.88验收](../../contexts/python-grading/release-1.30.88.md)。

## 2026-11-09 正式1.30.87（高中教材与课程标准）

130 后端为 `releases/20261109_high_school_textbooks_v1`，Nginx 前端为 `releases/20261109_high_school_overview_guard_v1/frontend`：JAR `cbd0042c56b217662229e570192a58e6f94afe5e6e551e344bda72db6d41f1b8`（108,296,532B），首页 `246b85165a8273239073759646b92e7bab8548197551faed9b1d025edb82a458`（820文件）；MainPID `3089590`、NRestarts 0、三服务 active，首页/验证码 200。后端 release 基于 `20261109_research_python_grading_v1` 隔离构建，保留其他 AI 已上线的教研课例与 Python 批改，不覆盖线上共享资源。

数据库：执行幂等 `sql/high_school_textbooks_20261109.sql`，新增 `biz_textbook_standard` 并导入高中3册539页、2份课程标准；正式库由13册/1301页增至16册/1840页，高中 `book_id=14/15/16`、15单元/82目录条目、重复页0。旧327课例/1,050资源及 `research-post-15/60/70` PUBLISHED 保持不变。产品更新仅执行 `sql/platform_update_1_30_87_20261109.sql`，登记 **165/1.30.87/PUBLISHED**，真实教师 `/business/platform-update/list` 可见。

发布前整库备份 `/data/backups/xueyeceping/20261109_203740_20261109_high_school_textbooks_v1/database.sql.gz`，53,167,168B，SHA-256 `42ea3ea4b702d9850efa86ffc75afa875a74a1e54ca293ad0d3b09fc24263e99`；含 `service.before`、`nginx.before`、`env.before`、`jar.before`、`index.before.html`、`release.before.json` 和 SHA256SUMS。首发前端制品 43,529,068B/SHA-256 `ba96d17c…`；平台总览竞态热修包 `output/release-20261109-high-school-overview-guard/frontend.tar.gz` 43,339,772B/820文件/SHA-256 `acf9c8b8…`，热修 Nginx 切换前备份 `/data/backups/xueyeceping/20261109_210407_20261109_high_school_overview_guard_v1/`。`textbook-resources.tar.gz` 119,362,836B/544文件/SHA-256 `2d9bc3bf…`，JAR/SQL/manifest/SHA256SUMS 在 `output/release-20261109-high-school/`。页图在 `shared/textbook/xxkj-hs-*-2019`，课标在 `shared/textbook/cases/standards`，封面 `covers/14-16.jpg`；`shared/textbook/cases` 仍是指向 `releases/20261107_teaching_resources_v1/resources/cases` 的符号链接，禁止删除旧 release 或替换链接。

正式验收：API 19项通过（16册、高中3册目录/页图、2份课标预览/下载、整册PDF 44,409,670B、学生/匿名拒绝、教研课例未中断）；热修后真实教师浏览器连续两次完整复跑通过，1440/390/320无横向溢出、0个5xx、0页面脚本异常。首次运行的 `getAttribute` 空值异常已定位到平台总览页接口迟到竞态，页面卸载后仍初始化空图表容器；修复增加卸载保护和容器空值判断，未重启后端。证据 `output/playwright/high-school-textbook-online-20261109/`、`api-verification.json`、`browser-report.json`、`product-update-verification.json`。

回退：只撤销总览页热修时，将 Nginx 根切回 `releases/20261109_high_school_textbooks_v1/frontend` 并 reload，不重启后端、不动数据库；回退整轮高中功能时，再恢复原始备份 `service.before`/`nginx.before` 到 systemd/Nginx，`systemctl daemon-reload`、重启 `xueyeceping-130`、`nginx -t && systemctl reload nginx`，退回 `20261109_research_python_grading_v1`。如需暂时下线内容，可执行业务停用 SQL `UPDATE biz_textbook_book SET status='1' WHERE book_code LIKE 'xxkj-hs-%'; UPDATE biz_textbook_standard SET status='1';` 并把更新165转DRAFT。新增表、页图、课标和封面均为增量，优先保留；不整库回灌、不递归删除共享教材目录，尤其不要删 `20261107_teaching_resources_v1`。

## 2026-11-09 教研活动课例导入（随当前release保留）

三节课例（research-post-15/60/70）和26个来源文件已完成私密下载、压缩包检查、PDF预览、哈希复核与正式落位；`biz_textbook_case`现有327课例/1,050资源，source_key 均为 PUBLISHED。运行入口与复核规则见 `.agents/skills/research-to-textbook-cases/`；后续重跑必须显式确认低峰窗口并先整库备份，禁止递归删除共享课例目录。回退可按 `source_key` 转回 DRAFT 并恢复旧JAR/Nginx root，不整库回灌。

## 此前2026-11-09 1.30.86（首页品牌停留节奏微调，仅前端）

130 Nginx 前端 root 为 `/data/apps/xueyeceping/releases/20261109_brand_logo_hold12_v1/frontend`，首页 SHA-256 `be732a834ec7e589cc1cb9102e753e899d777079e5c9dd654efc2d501d6df30e`；后端继续 `releases/20261109_choice_media_v1`（JAR `2b9c65e9`），MainPID `3019157`、NRestarts 0、三服务 active，未重启后端。制品 `frontend.tar.gz` 43,340,491B / SHA-256 `66220d2c200367f4fba4c53e2bebbe3cfae134c14369be1370ca090e54f64a8d`，820 文件；合并旧 static 后线上 3,137 文件。

1.30.86 只把品牌 Logo 居中停留从约 2 秒缩短为约 1.2 秒；桌面220px、手机128px、起始遮罩隐藏首页内容、移动渐显、首次登录才播放均保持。实现上计时器由 `2200ms` 改为 `1400ms`，因为入场淡入约占0.2秒。只修改 `BrandLogoLanding/index.vue`；发布前整库备份 `/data/backups/xueyeceping/20261109_120529_20261109_brand_logo_hold12_v1/database.sql.gz`，70,925,485B，SHA-256 `9f307d75ccef89b4dcf5755673f47251672c363bd4327874d7bb5ef7c7a6d64a`；无业务迁移，仅执行 `sql/platform_update_1_30_86_20261109.sql`，更新 164/1.30.86/PUBLISHED 真实教师可见。

正式浏览器验收通过：桌面 `1440×900` Logo 220px、停留 1240ms；手机 `390×844` Logo 128px、停留 1260ms；两端遮罩停留时为1并在移动中连续渐隐，标题、透明大图、刷新不重播也通过，0 页面脚本异常、0 个 5xx。证据见[1.30.86验收](../../contexts/brand-logo-entry/release-1.30.86.md)与 `output/playwright/brand-logo-hold-12-20261109/`。

回退到 1.30.85：将 Nginx root 切至 `releases/20261109_brand_logo_entry_v2/frontend`，`nginx -t && systemctl reload nginx`，更新 164 转 DRAFT；1.30.85 release 保留。无需重启后端、不整库回灌。

## 此前2026-11-09 1.30.85（首页品牌入场优化，仅前端）

130 Nginx 前端 root 为 `/data/apps/xueyeceping/releases/20261109_brand_logo_entry_v2/frontend`，首页 SHA-256 `0e252cb6d8e319829173ea1c0fcc4f8aab274304c71ee54922c564982e7f7f52`；后端继续 `releases/20261109_choice_media_v1`（JAR `2b9c65e9`），MainPID `3019157`、NRestarts 0、三服务 active，未重启后端。制品 `frontend.tar.gz` 43,342,265B / SHA-256 `369c4dd07780196bfa16f90e8f77dc2d56cde12ed3723cfa2c9cc6a98c67c98a`，820 文件；合并旧 static 后线上 2,754 文件。

1.30.84 已上线标题统一、登录页/教师首页/学生首页 Logo 点击透明大图和首次登录约1秒动画；1.30.85 只在此基础上替换 `BrandLogoLanding/index.vue`：桌面220px/手机128px、居中停留约2秒、起始遮罩完全隐藏内容、左移时780ms渐隐，刷新/站内跳转不重播。发布前整库备份 `/data/backups/xueyeceping/20261109_111458_20261109_brand_logo_entry_v2/database.sql.gz`，70,878,487B，SHA-256 `30aea88da7e349d9fdb71a7d4ed46b0670203e52ded79d1b3122787e224548e2`；无业务迁移，仅执行 `sql/platform_update_1_30_85_20261109.sql`，更新 163/1.30.85/PUBLISHED 真实教师可见。

正式浏览器验收通过：桌面 `1440×900` Logo 220px、停留 2020ms；手机 `390×844` Logo 128px、停留 2060ms；两端遮罩停留时均为1并在移动中连续渐隐，标题与透明大图、刷新不重播也通过，0 页面脚本异常、0 个 5xx。证据见[1.30.85验收](../../contexts/brand-logo-entry/release-1.30.85.md)与 `output/playwright/brand-logo-entry-20261109/`。

第一次 `20261109_brand_logo_entry_v1` 实际仍为 1.30.84 首页 `6b1912eb`，不是本轮效果；已由 `entry_v2` 覆盖并完成验收，不能把 `entry_v1` 记为成功版本。回退到 1.30.84：确认当前仍为 `entry_v2` 后，将 Nginx root 切至 `releases/20261109_brand_logo_v1/frontend`，`nginx -t && systemctl reload nginx`，更新 163 转 DRAFT；如需回到 1.30.83，则切至 `releases/20261109_lesson_designer_layout_v2/frontend`，更新 162、163 转 DRAFT。无需重启后端、不整库回灌。

## 此前2026-11-09 1.30.83（课程设计页上下布局，仅前端）

130 前端切至 `releases/20261109_lesson_designer_layout_v2/frontend`，首页 `0d2aa2343758c62bf3c4d3db67331bb0a04ae2b26226de8d897122566c6246bc`；后端保持 `releases/20261109_choice_media_v1`（JAR `2b9c65e9`）未重启，MainPID 3019157、NRestarts 0，三服务 active。制品 `frontend.tar.gz` 43,334,389B / SHA-256 `8141371efa0321ff57aee52fb3403ffdd94c780e2664f1a74752a4949132f71f`，820 文件；合并旧 static 后线上 1,981 文件。

课程设计页改为课程内容设计在上、教学资源库在下，宽屏不再左右并排，手机端顺序一致；帮助教程文案同步为上下顺序。课程布局本身改 `business/lesson/designer.vue` 和 `help/tutorials.js`；同一包还含 `business/teacherTools/index.vue` 的动态卡片样式修复，合计三个前端文件，无后端、DDL 或业务数据变化。发布前整库备份 `/data/backups/xueyeceping/20261109_091504_20261109_lesson_designer_layout_v2/database.sql.gz`，70,575,490B，SHA-256 `ec91a843c9840435ca5165be3c76ed123a285ddfb4d63d34bf585499e142900f`；无业务 SQL，仅登记更新 161/1.30.83/PUBLISHED（`sql/platform_update_1_30_83_20261109.sql`，幂等）。

正式验收：首页/验证码 200，真实教师 1440/390 上下顺序、整行宽度、0 横向溢出、0 页面脚本异常、0 个 5xx，未保存课程；教师工具页真实教师 11/11 通过，65 张工具卡、44px 图标、6 组色调，1440/390/320 无横向溢出，0 脚本异常/0 控制台错误/0 个 5xx，证据见[教师工具样式验收](../../contexts/teacher-tools/release-20261109-style.md)。回退：恢复 `nginx.before` 将 root 切回 `releases/20261109_choice_media_v1/frontend` 并 `nginx -t && systemctl reload nginx`，更新 161 转 DRAFT；不重启后端、不整库回灌。帮助页旧截图仍为左右布局，不影响页面，后续可单独更新。

## 2026-11-09 正式1.30.82（选择题图片与Excel图文导入）

130前后端`releases/20261109_choice_media_v1`：JAR`2b9c65e9273a324ba42d5aec0f97f942aa81ada3f5bb0dd5ce9c3e1fa7d5161d`，首页`8e2d045be4427cc598acca22d5214bfe8f0e67c6487a7c92d7e641788bce0cf3`；三服务active、NRestarts0、启动0 ERROR，旧1.30.81 release保留。迁移前整库备份`/data/backups/xueyeceping/20261109_071529_20261109_choice_media_v1/database.sql.gz`，70,566,942B，SHA-256`464ac8a37b0c4edc4886af96d730c4e64c0ab7b327f5ff0415afe00e9cd34966`；已执行`sql/choice_question_media_v1.sql`并复核两列四表，题库4792/抽测4187前后不变。产品更新160/1.30.82/PUBLISHED真实教师可见。

私有原图目录为`/data/upload-question-images`，权限`admin2:admin2 750`，位于release外且不得加入Nginx公开根；后续发布、清理旧release和备份时必须保留。正式API 9项、浏览器9组（0页面异常/0个5xx、1440/390/320）通过；测试题、课程关联、答案、批次和图片已按清单清理，四表0行、目录为空。

回退：课堂空闲时把unit中`ExecStart`的JAR与Nginx站点root切回`releases/20261108_review_fixes_v1`，`systemctl daemon-reload`、重启`xueyeceping-130`、`nginx -t`后reload，并将更新160转DRAFT；空列/空表可保留，不整库回灌。**一旦已有正式含图题，不得直接回退不识图旧程序**，须先保留`media_json`、四表记录和私有原图，或维持当前版本只做局部热修。详细证据见[1.30.82验收](../../contexts/choice-question-media/release-1.30.82.md)。

## 2026-11-06 1.30.74仅前端题库预览

130前端20261106_question_preview_v1，后端1.30.73/PID2940410保持；Nginx平滑reload，旧763静态资源保留。更新152/PUBLISHED教师可见。备份、真实验收与仅前端回退见[正式记录](../../contexts/question-workbench/release-20261106.md)。

## 2026-11-05 1.30.72后端整包+前端全量

release `20261105_review_py_workbench_v2`：本机 clean 构建的业务 JAR 嵌入线上外层（仅内层 JAR 变化），前端首页 `06837bea`；三服务 active、NRestarts 0、env 未变。无结构 SQL，仅登记更新 150/PUBLISHED。备份 `/data/backups/xueyeceping/20261105_review_py_workbench_v2`，整库 gzip SHA256 `0350dfda788208a86aa6afb83c2c97248c2f59b7dc04bb38a9da39f03fb4e306`。回退入口 `python output/release-20261105/rollback.py`：确认当前仍为 v2 后恢复 unit/site、daemon-reload、重启后端、`nginx -t` + reload，更新 150 转 DRAFT，无全库回灌。[证据](../../contexts/RELEASE_LOG.md)。首发 v1 曾因成绩页与导出等级口径不一致在登记前回退，教训：**页面与导出的一致性必须在正式库真实数据上逐人比对**，本机或模拟数据通过不算数。

## 2026-11-03 1.30.70仅前端连续预览

前端20261103_case_scroll_v1，后端仍case_feedback_v2/PID2885391未重启；无业务迁移，仅登记更新148/PUBLISHED。备份/data/backups/xueyeceping/20261103_case_scroll_v1，数据库gzip SHA256 ef07bc1d3ff3d014ad74f8fab8ef51b53ae85060e00ba4eb26f91f4dff95cdc2。回退入口output/release-20261103-case-scroll/scroll_release.py rollback，仅恢复Nginx根并转DRAFT，无全库回灌。[证据](../../contexts/textbook-cases/release-scroll-20261103.md)。

## 2026-11-03 1.30.69课例评价与体验优化

后端20261103_case_feedback_v2、前端20261103_case_feedback_menu_v4；52/196、44包、307文件哈希通过，评价/菜单SQL和审核清单已执行，PUBLISHED且教师可见。备份/data/backups/xueyeceping/20261103_case_feedback_v2，数据库gzip SHA256 0b4091f264fbe7d5fced78776bcf0a7aa1c9d5609cbf719a0662af434b5a9f25。回退入口output/release-20261103-feedback/release.py rollback，恢复旧程序/元数据/菜单/软链并将更新转DRAFT；保留反馈，不回灌全库。[详细证据](../../contexts/textbook-cases/release-feedback-fix-20261103.md)。

## 2026-11-03 正式1.30.68：教师优秀课例

前后端已切`20261103_teacher_cases_v1`（JAR4fffdfb6、首页194b1af1），18:02:31后端启动/PID2882774，三服务active、env保持；52课例201资源、312文件校验、真实师生桌面/390px通过。更新146/PUBLISHED教师可见。旧版本/备份保留，回退不回灌业务库。[完整证据/回退](../../contexts/textbook-cases/release-20261103.md)。下方18:00候选段落为历史准备记录。

## 2026-11-03 教师优秀课例18:00候选准备（尚未上线）

用户已授权18:00切换，当前仅完成隔离制品、整库/配置备份、资源上传与312文件哈希核验。正式unit/site/env/首页/进程保持，SQL未执行。候选、迁移顺序、晚间复检与回退见[发布准备](../../contexts/textbook-cases/release-20261103.md)。不得将候选准备记为正式版本。

## 2026-11-02 正式1.30.67（仅前端：学生打字拼音提示）

130 前端切至 `/data/apps/xueyeceping/releases/20261102_typing_pinyin_v1/frontend`，首页 `95566dea3378776549920c19f47924b4a56b1ea08c6f8a00e2c50065058bad5d`；后端保持 1.30.66 JAR `a149fefa`、PID 2853051 未重启，助手/unit/env 保持。制品 `output/release-20261102-typing-pinyin/frontend.tar.gz` 43,241,613B / SHA-256 `a40deb88e2196c167b379de2a6a011bf773a4d3e493d739a833393afbf99f9a4`；源码相对 1.30.66 发布清单只改学生首页并新增拼音模块/单测。

备份 `/data/backups/xueyeceping/20261102_typing_pinyin_v1`：整库 `database.sql.gz` 52,109,426B / SHA-256 `c0b3a0c3ec1378f142c6b4c3ecb874c95223a71fab24719ce9f35ade4f4188c9`，Dump completed/gzip 通过；含 nginx.before/service.before/index.before.html/env.sha256/SHA256SUMS。新 release 解包后合并 1.30.66 及 1.30.64/62 的旧 static/assets，`static` 2,505 个文件；旧入口、新入口和拼音分包均 200，拼音分包未被 index.html 预加载，代理接口 200，三服务 active，PID/NRestarts 不变。更新 `145 / 1.30.67 / PUBLISHED`（20:13:41），真实教师可见。

正式学生首页浏览器冒烟通过（`2020710101`，0 pageerror，新学生分包含“显示拼音”）；真实教师平台概览页也 0 pageerror。该学生账号当前课只有选择题，未在生产点开拼音，真实打字课体验待观察。本机真实学生页桌面/390px、切换不误提交、粘贴拦截和失败重试已验收。

回退：恢复备份 `nginx.before` 到站点配置，`nginx -t && systemctl reload nginx`，前端回 1.30.66 首页 `4ede5fc0`；无后端重启和数据库回灌；更新 145 转 DRAFT。旧 release/static 保留。

## 2026-11-02 正式1.30.66（今日改动集中发布）

130前后端统一到 `20261102_all_updates_v1`（JAR `a149fefa`，首页 `4ede5fc0`），助手0.2.6/外置配置/29项env保持。只更新5个业务class、今日Vue3界面和13张封面，不执行结构或业务迁移；发布登记 `sql/all_updates_release_20261102.sql` 已将144/1.30.66设PUBLISHED，真实教师可见。

备份 `/data/backups/xueyeceping/20261102_all_updates_v1`：整库52,104,859B / `118839d5…cad4ef`、Dump completed/gzip通过，含旧unit/site/env/config/JAR/index与SHA256SUMS。最终18:23:58启动，PID2853051/NRestarts0，三服务active、启动期0 ERROR，真实师生、13封面、PDF和权限接口已复验。[完整证据及限制](../../contexts/release-20261102-all.md)。

Nginx reload是平滑生效：第一次请求可能仍由旧worker返回；必须新连接等待HTTP首页哈希命中新制品（本轮最多30秒），失败回退而非假报上线。首次因该窗口已自动回退，第二次成功。

回退：以0644恢复本次service.before/nginx.before到unit/站点配置，daemon-reload+重启后端、nginx -t+reload，回后端1.30.65/前端1.30.64，更新144转DRAFT。无需回灌业务库或删除封面；不能清理仍被引用的旧配置release。

## 2026-10-30 正式1.30.63（机位助手 0.2.6 客户端热替换）

已发布 `20261030_seat_helper_026_v1/seat-helper`：0.2.6 `SeatHelper.exe` 794,112B / SHA-256 `91EAC1198CDBEA7286B0C16CE875DBC25CB93024B906458C71F4C19E49034C5E`，默认安装 `C:\SchoolSeatHelper`，首次启动迁移 `D:\SchoolSeatHelper` 的配置与平台地址。活动下载路径 `.../20261028_fullstack_v1/seat-helper/SeatHelper.exe` 原子替换为 0.2.6，manifest/sha 同步；**未改 env、未重启后端、未改前端/库表**。

备份 `/data/backups/xueyeceping/20261030_seat_helper_026_v1`：0.2.5 `SeatHelper.exe.before` 792,576B / SHA-256 `2ddc1d55bfff9d686cf1384ed79b00b6883f494b067b4bba3f13764f3a7f8aec`，含旧 manifest/sha 与 env.before。客户端回归 53/53；真实学生 `2020710101` 下载 HTTP 200、总 794,236B，去掉尾部站点块后 EXE 哈希一致且含 `0.2.6`/`C:\SchoolSeatHelper`，站点块平台地址与 allowedOrigins 正确。更新 141/1.30.63/PUBLISHED（08:56:16）且教师可见。

使用：已装 0.2.5 的电脑需退出助手、重新下载安装 0.2.6 才会迁到 C 盘；网页端兼容 0.2.3+，无需再次更新网页。回退：把备份 `SeatHelper.exe.before`/`manifest.before.json`/`SeatHelper.exe.sha256.before` 安装回活动路径即可，无需重启或业务 SQL；更新 141 转 DRAFT。

## 2026-10-30 正式1.30.62（仅前端：电子教材阅读缩放）

已发布 `20261030_textbook_zoom_v1/frontend`：首页 `7d3730f481767333ef390e4d85a62d3faf0210517b6cce16243643537912c057`，`frontend.tar.gz` 43,341,838B / SHA-256 `19221634c496ee9a99f4237e4642e6e8ad38542f5b3a52118e31658f78a4e889`；后端保持 1.30.61 JAR `40a6e682`、PID 2784023，未重启；库表、教材图片、env、助手均未改。

备份 `/data/backups/xueyeceping/20261030_textbook_zoom_v1`：整库 `database.sql.gz` 50,210,080B / SHA-256 `833fbaa9ac420043fe02c92c1d359811404327160002d0a106d18c1d64b12c29`（Dump completed），`nginx.before`、`index.before.html`（`cbefc947`）。上传解包到新 release 后，Nginx root 指向该前端，`nginx -t` 通过后平滑 reload，首页磁盘/HTTP 哈希一致、`/prod-api/captchaImage` 200。更新 140/1.30.62/PUBLISHED（08:33:24），真实教师可见。

验收：130 Playwright 12/12 PASS——默认整页 465×679 完整落入 729px 视口；适应宽度 900px；125% 为 1125px；刷新记住 110%；打印仍 4 页；390px 页面 359×529 不横向溢出；0 pageerror / 0 4xx5xx。仅阅读器 chunk/CSS 与入口变化，未相关模块归一化内容一致。

回退：恢复本次备份 `nginx.before` 到 `/etc/nginx/sites-available/xueyeceping-130`，`nginx -t && systemctl reload nginx`，前端退 1.30.61（`cbefc947`）；更新 140 转 DRAFT。仅新增一条更新记录，无业务回滚 SQL；后端/助手不受影响。

## 2026-10-29 正式1.30.61（电子教材 + 机位识别）

已发布 release `20261029_textbook_seat_v1`：后端 JAR 108,153,336B / SHA-256 `40a6e682c6c99baace799e40247bd43e47789af5b30c864d7d958c50aa69a912`（基于线上 1.30.60 `05c966cd` 仅替换 `ruoyi-business-3.9.0.jar` 与 `application.yml`），前端首页 `cbefc947fd66df27275b42da5e26058613ecd9249f0385d5f7f9dfaf4badc7cb`，机位助手仍 0.2.5。

备份 `/data/backups/xueyeceping/20261029_textbook_seat_v1`：`database.sql.gz` 50,054,633B / SHA-256 `796d1117bcf8e48dfb628412c911549386adff8298cf28f24d2d036853e715d3`（Dump completed），含 service.before / nginx.before / env.before / config.before / jar.before / index.before。shared env 增 `TEXTBOOK_ROOT=/data/apps/xueyeceping/shared/textbook`（28→29 项，root:root 600）；教材 13 册 1301 张图片（255,685,333B）上传到该目录并逐张 `sha256sum -c` 通过。执行 `sql/textbook_v1.sql`、`sql/textbook_seed_20261029.sql`、`sql/textbook_release_20261029.sql`，复核 13 册 / 50 单元 / 334 条目 / 1301 页、`bad_range=0`、每册 1..N 连续、菜单 26100 三角色 3 行；后端 17:46:10 重启（MainPID 2784023 / NRestarts=0），Nginx root 切换后零停机 reload；更新 139/1.30.61/PUBLISHED，真实教师接口可见。

验收：教师 `/business/textbook/books` 13 册、`toc/1` 88 页、`page/1/1` `image/jpeg` + `private, no-cache` + `Vary: Authorization` + ETag、304，越界页业务 500；学生 403；教研员 13 册；教师 Playwright 9 项全 PASS（书架、七上 125 页、第 1 课第 11 页、打印 4 页、滚动第 60 页、0 pageerror / 0 4xx5xx）；学生 390px 无教材入口、无 JS 异常。三服务 active，日志无 textbook/ERROR/Exception。

回退：确认当前 release 后恢复本次备份 `service.before`/`nginx.before`/`env.before`，`daemon-reload`、重启后端、`nginx -t && systemctl reload nginx`，退 1.30.60（`05c966cd` / `3b1ecb12`）；更新 139 转 DRAFT。教材 4 表、菜单 26100 与图片为纯增量可保留；如需下线入口将菜单 `status=1`。助手路径未改，无需回退助手。**未验**：真实学生机器 + 实际助手 0.2.5 认领复验；0.2.6 助手包未发布；同传克隆共用指纹（B-1）仍为既有边界。

## 2026-10-25当前正式1.30.55（仅后端）

`20261025_practical_preview_perm_v1`已上线，前端仍`20261021_research_copy_fix_v1`、助手0.2.4及共享env保持。只替换`ruoyi-business-3.9.0.jar`内`PracticalAttachmentController.class`1个条目，修复无`student`角色学生本人HTML/TXT作品预览/下载403；教师/管理员保留，作品归属/班级校验不变。JAR 108,119,085B/SHA-256 `08DCE49FEEF2BB39BDCB19791833BEB73BC2AD3384CE0999EA4CF08C51A028AA`。

整库备份487,635,797B，SHA-256 `30ae9c022b45b3ae9e39ffc88dffb9cd15a63c2b41f4d5807dc5b4ef5c645dc4`，目录`/data/backups/xueyeceping/20261025_practical_preview_perm_v1`（service/nginx/env/config/jar.before）。12:51:41→12:52:05恢复（24秒），MainPID2664495/NRestarts=0、三服务active；管理员真实附件文本接口HTML/200，真实教师确认更新133/1.30.55/PUBLISHED可见。无结构/业务迁移或测试写分；无角色学生真实浏览器复验待有效账号。

回退：恢复备份`service.before`到`/etc/systemd/system/xueyeceping-130.service`，`systemctl daemon-reload && systemctl restart xueyeceping-130`，退至后端1.30.54；Nginx/env/config未改，旧release保留，撤更新133为DRAFT，不整库回灌。详细证据见[发布日志](../../contexts/RELEASE_LOG.md)。

## 2026-10-20正式1.30.53

双端`20261020_student_resubmit_v1`已上线，当前课文件作业支持有分自主重交、成功才清分。后端仅覆盖1.30.52作品服务2个class，前端仅学生页面；env、助手0.2.4及旧配置依赖保持。17:45:43→17:46:06恢复（23秒），三服务active，正式教师/教研员API及3组浏览器通过，学生真实重交待有效账号。更新131/PUBLISHED且教师可见，仅登记SQL，无结构/业务迁移。

整库备份450,706,074B，SHA-256 `6ced8dbb50c14c8e188fb80425f606298ec08e1ba72639beb2f974d4932df75c`，目录`/data/backups/xueyeceping/20261020_student_resubmit_v1`。回退先检查当前release及课堂空闲，再恢复该目录service.before/nginx.before、daemon-reload、重启后台、nginx -t/reload并探活，回到1.30.52；env保持，撤更新131为DRAFT，不恢复整库或回滚新增学生作品/成绩。隔离、哈希及待验边界见[正式验收](../../contexts/student-file-resubmit-20261020/release-verification.md)。

2026-10-17历史正式1.30.52，双端`20261017_seat_score_v1`、助手0.2.4，机位浏览器优先与成绩/打字修复合并发布。无结构迁移，期限/PPTX和页图v4保持；真实教师/教研员通过，学生及机房待验。制品隔离、备份、重启、更新130/PUBLISHED和回退见[正式验收](../../contexts/seat-score-release-20261017.md)。

## 2026-10-15正式1.30.51

130双端`20261015_practical_pptx_v1`，助手及外置env保持，72项测试/双端构建通过。首次首页门禁回滚后，增加平滑重载等待，第二次19:25:17→19:25:40成功，三服务active。期限1233已校正并写1条审计，40份PPTX精确重算成功，原件/成绩/版本保持，真实反馈教师验证及更新129/PUBLISHED可见。

备份`/data/backups/xueyeceping/20261015_practical_pptx_v1`包含完整库、unit/Nginx/env/config、40份原件/派生预览及附件/期限快照。默认回退恢复`service.before`到`/etc/systemd/system/xueyeceping-130.service`、`nginx.before`到`/etc/nginx/sites-available/xueyeceping-130`，检查当前版本和课堂空闲后daemon-reload、重启后台、nginx -t/reload；回到1.30.50，撤更新129为DRAFT。保留已验证期限校正/正确缓存及新增成绩，无需回滚SQL或整库回灌。外置config/隔离env仍依赖20261008旧release，助手仍依赖20261014_seat_local_v1，均不可清理。详细哈希和特殊数据回退边界见[正式验收](../../contexts/zhu-teacher-feedback-20261015.md)。

> **2026-10-15目录清理更新**：用户授权删除130的20个9月无引用release，释放3.67GiB；当前 `20261014_seat_local_v1`、依赖 `20261008_seat_install_v1`、10月近期release及既有备份均保留。三服务PID/当前JAR与首页哈希保持、HTTP探活通过，无重启/SQL/新产品发布。下文9月历史记录中的旧release已删除，不能直接套用回切步骤；须先核验既有备份并恢复所需制品。具体清单与边界见[维护验收](../../contexts/server-cleanup-20261015.md)。

## 2026-10-14正式1.30.50

130双端`20261014_seat_local_v1`、助手0.2.3，17:27:01→17:27:24恢复探活，PID2346831/NRestarts=0，三服务active。后端仅叠加6个机位class、原v4渲染器保持，前端排除未上线预览样式并保留登录优化。整库备份404,586,706B/SHA-256 `064fd77565b5442727ed00f1889f205848a822dc4e5ec50f465c8368e59d1fef`，`seat_helper_local_claim_v2.sql`迁移两可空列并复跑，111设备/42基准保持；更新128/PUBLISHED且真实教师可见。

共享env只切助手路径，unit与Nginx切新release，外置config/隔离env仍依赖20261008旧release，不可删除。回退核对当前release及空闲后恢复本次备份service/nginx/env并重启后台/reload Nginx，保留新增列与已有新指纹/0.2.3客户端，不整库回灌；撤128为DRAFT。真实教师完整大屏/教研员首页通过；学生凭据失败、实际下载/认领与实体机房待验。完整哈希、门禁、旧指向及证据见[正式验收](../../contexts/seat-helper-local-20261014/release-verification.md)。

## 2026-10-14正式1.30.49

后端 `20261014_seat_logo_overflow_v2`、助手0.2.2，前端保持1.30.48。页框扩展与Logo已发布；反馈班级44份success/v4且原件成绩版本保持，但样本内部A4整页clip仍截断底部，尚未解决。常量升级必须同步两处编译期内联消费者，不能只换渲染器class；外置config与隔离env仍引用20261008旧release。制品差异、两次短暂重启、备份哈希、下载/教师验收与回滚见[正式记录](../../contexts/seat-logo-overflow-release-20261014.md)。


## 2026-10-14 130正式1.30.48（仅前端）

前端20261014_login_input_v1，后端仍20261013_python_v3_full_v1、PID2308320不变，仅Nginx reload。备份 `/data/backups/xueyeceping/20261014_login_input_v1`，整库403,011,220B、SHA-256 `cce4bc53999777fd77b7e55dfd23ee3f27d6b0675ddceb36b957be85426f5e34`；更新126/1.30.48 PUBLISHED且真实教师可见，无结构迁移。详见[验收](../../contexts/login-input-fix-20261014.md)。

回滚：确认当前root，恢复本次nginx.before到 `/etc/nginx/sites-available/xueyeceping-130`，nginx -t后reload，退到保留的20261014_grading_ui_v5/frontend，更新1.30.48撤DRAFT，不回灌整库。助手0.2.1和启动环境仍引用20261008_seat_install_v1，不可删除；迁至共享目录配合正常后端发布。

五个无引用旧release已归档到本轮备份obsolete-releases后删除；历史段落相应旧路径需先恢复归档，不能直接切换。当前/回滚/运行依赖及旧哈希静态资源分别保留。唯一源码入口是当前RuoYi-Vue3/src；npm run build:prod强制跑登录测试和资源检查，禁止从output/*/build直接覆盖或绕过检查发布。

## 2026-10-13 130正式1.30.46（Python V3与作业预览全量发布）

前后端 release `20261013_python_v3_full_v1`，上一后端 `20261013_connector_fix_v1`、上一前端 `20261012_audit_fix_v1`。正式整库备份 `/data/backups/xueyeceping/20261013_python_v3_full_v1/database.sql` 为 397,887,415 bytes，SHA-256 `36f941f43c51b7312920dfbb6e5e5789f1b8b21754ff4739ffa674da52acb9fb`；同目录保留旧 unit、Nginx、env、Quartz env、config、JAR 与首页。JAR SHA-256 `e13e39e6720d8e1df772e5c2584d51524522ff9f99630aa5f63eaeb217ca4825`，首页 SHA-256 `b92c0b266c231be2b48d7d3154982a43db5e3939ffe4fe422d8dcee1ca36e5aa`。无结构迁移，题包不重复导入；更新124/1.30.46 PUBLISHED且真实教师可见。回滚恢复 `service.before` 与 `nginx-site.before`，重启后端并校验/reload Nginx，将 1.30.46 撤回 DRAFT；保留 V3 数据，不回灌整库。

## 2026-10-09 130正式1.30.40（首页加载性能与运行稳定性优化）

前后端 release `20261009_slowness_fix_v1`（前端零停机切 Nginx 根；后端 jar 内仅 1 个嵌套 Mapper 条目不同，需重启）。上一版前端 `20261008_login_input_latency_v1`、后端 `20261008_login_preview_compress_v1`。完整改动、验证与未解决项见 [发布登记](../../contexts/RELEASE_LOG.md) 与 `output/130-opt-20261009/`。

- Nginx：`/etc/nginx/nginx.conf` 启用 gzip 全套并加 `gzip_static`；站点配置新增 `location ^~ /static/` immutable 与 `try_files`。修改前副本 `nginx.conf.before`(`b659a333…`)、`nginx-site.before`(`102e94ad…`)。切换后 `nginx -t && systemctl reload nginx`，实测入口 JS 957,772 B、CSS 71,292 B。
- systemd：`WorkingDirectory` 与 `ExecStart` 指向 `20261009_slowness_fix_v1/backend`；`--spring.config.additional-location` 仍为 `20261008_seat_install_v1/config/`（未改动）。原件备份为 `service.before.newbackend`。
- shared env：新增 `IOT_MQTT_CLIENT_ID=dazi-platform-iot-130`、`LOG_PATH=/data/logs/app`（新建目录并 chown admin2）；原件 `env.before`(`36530188…`)。
- logrotate：`/etc/logrotate.d/xueyeceping` 的 `su admin2 admin2` → `su root root`；原件 `logrotate.before`(`8fbd96b7…`)。
- 数据库：无结构迁移。仅执行 2 条数据修正（`answer_id` 150004、184413 的 `preview_status` 由 `converting` 改 `failed`，回退语句见发布登记）；曾试加 `idx_answer_latest` 覆盖索引但实测计划未变（InnoDB 二级索引已隐含主键），已 `DROP`，净索引变化为零。发布登记 `sql/slowness_fix_release_20261009.sql` 写 118/1.30.40 = PUBLISHED。慢 SQL 修复说明另见 `sql/biz_student_answer_latest_index_20261009.sql`。
- 备份：`/data/backups/xueyeceping/20261009_slowness_fix_v1`，`database.sql` 362,841,290 bytes SHA-256 `3086521a0eb1f9aab487193d5349737da5643a4e53be1b2eeed2bc3f7d16ef82`，含上述 5 份配置副本。
- 回滚：确认当前 release 后 `cp -a <备份>/service.before.newbackend /etc/systemd/system/xueyeceping-130.service`、`cp -a <备份>/nginx.conf.before /etc/nginx/nginx.conf`、`cp -a <备份>/nginx-site.before /etc/nginx/sites-available/xueyeceping-130`、`cp -a <备份>/env.before /data/apps/xueyeceping/shared/xueyeceping-130.env`、`cp -a <备份>/logrotate.before /etc/logrotate.d/xueyeceping`，随后 `systemctl daemon-reload && systemctl restart xueyeceping-130`、`nginx -t && systemctl reload nginx`；数据修正按发布登记中的 UPDATE 反向执行；撤回更新 118 为 DRAFT。**不恢复整库**覆盖期间新增成绩。
- 重启纪律（本次教训）：课堂高峰在线连接可达 576，重启 21 秒会造成该分钟约 2,327 次 502（均为轮询客户端重试，下一分钟自动恢复，未见数据丢失）。后端重启必须安排在非课堂时段。
- 123 侧：NSSM `NewDaziBackend3009` 的 `Parameters\AppEnvironmentExtra` 增加 `IOT_MQTT_ENABLED=false` 并移除 4 个 MQTT 连接项（原件 `D:\program\3009dazipingtai\backups\20261009_mqtt_stop\nssm-env.before.txt`），重启后 `1883` 连接为 0、`3010` 前端与 API 均 200。回滚：恢复该注册表多字符串并重启服务。

## 2026-10-07 130正式1.30.35（三份AI报告复核修复）

双端release `20261007_bug_review_v1`，上一版`20261007_login_align_v1`。发布任务COMPLETED，三服务active，JAR与首页哈希、整库备份及教师/学生/浏览器验收见[正式验收](../../contexts/bug-review-release-verification-20261007.md)。无结构迁移，仅执行`sql/bug_review_release_20261007.sql`登记更新113/1.30.35为PUBLISHED并确认教师可见。回退前先核对当前release和活动任务，恢复本次备份的service/Nginx配置，重启后台和reload Nginx，撤回更新113；不整库回灌覆盖新增成绩。

## 2026-10-06 130正式1.30.31（双端）

前后端 20261006_login_redesign_v1，上一版为 20261006_login_preview_fast_v1（后台）和 20261005_login_showrooms_v1（前端）。独立systemd任务COMPLETED，三服务active，首页SHA-256 e64822b5afb8e0b29239dac96b21748dc29411e043cccdd7ac9f0984273b754。备份目录 /data/backups/xueyeceping/20261006_login_redesign_v1，database.sql 325760497 bytes，SHA-256 9e9038ed7faae3e81ad691c0ec941ad1ca2d7d900e26b4f98fcdbcf098176a5d。无业务表迁移，更新109/1.30.31为PUBLISHED且真实教师更新列表可见。回退恢复service.before与nginx.before，daemon-reload、重启后台并reload Nginx，退回1.30.30。

## 2026-10-06 130正式1.30.30（仅后台）

后台`20261006_login_preview_fast_v1`，前端仍`20261005_login_showrooms_v1`，Nginx及shared env哈希保持。COMPLETED、三服务active；无结构迁移，仅登记产品更新。备份`/data/backups/xueyeceping/20261006_login_preview_fast_v1`，整库SHA-256 `9f9f1c0060db6cb43241872051bea701a595898b307c061d40aa3b54d66c83bd`。回退核对当前后台及活动任务后只恢复本次service.before、daemon-reload和restart后台，退1.30.28并撤本次更新；不改前端/env，不整库回灌。执行入口`output/login-perf-20261006/`，具体证据见[性能验收](../../contexts/login-showrooms-20261005/performance-verification-20261006.md)。

## 2026-10-05 130正式1.30.28登录双展厅

最新双端release `20261005_login_showrooms_v1`，上一版 `20261005_seat_helper_auto_v2`（1.30.27）；独立systemd任务COMPLETED，后台/Nginx/aiot-lamp active。共享env字节及外置配置保持，助手0.2.0下载仍指向已验证旧release。只新增登录摘要接口，原内部详情鉴权保持。无结构迁移，产品更新107 PUBLISHED且真实教师可见。

备份 `/data/backups/xueyeceping/20261005_login_showrooms_v1`，database.sql 313994316 bytes，SHA-256 `1bec3cab2e18adb41ef73ff711c9475b51ba7f4229c09d7b0e7b0c6e3489429e`；同目录service.before/nginx.before/env.before/config.before。回退核对当前版本和活动任务后恢复这三份配置、重启后台并校验/reload Nginx，退回1.30.27，撤更新107；不恢复整库覆盖新数据。执行脚本和清单 `output/login-release-20261005/`，具体证据、首页哈希及剩余事项见[正式验收](../../contexts/login-showrooms-20261005/release-verification.md)。

## 2026-10-03 正式1.30.26机位助手HTTP启用

用户授权开启；当前前后端root为 `/data/apps/xueyeceping/releases/20261003_seat_helper_http_v1`。完整库备份SHA-256 `9ed2bbdeac148985b54e85835df3f812f73f5273a5c5f7d4d8071c0d7e772f84`，目录 `/data/backups/xueyeceping/20261003_seat_helper_http_v1`。共享env仅新增 `SEAT_HELPER_ENABLED=true` 和 `SEAT_HELPER_CLIENT_PATH=/data/apps/xueyeceping/releases/20261003_seat_helper_http_v1/clients/SeatHelper.exe`；旧AI主密钥、数据库及外置配置保持。无表结构迁移，启用学校脚本仅改助手配置，当前61校启用。网页根 `http://10.52.1.130`，客户端接口 `http://10.52.1.130/prod-api`。

新release制品上传/哈希/候选配置校验后，由独立systemd任务切换并自动回滚，最终COMPLETED。后台/Nginx/aiot-lamp active，真实下载EXE/教师学生关联及正常教学通过，更新105 PUBLISHED。详见 [验收与具体回退](../../contexts/classroom-experience-20261002/seat-helper-release-verification-20261003.md)。回退恢复本次service.before/nginx.before/env.before后重启后台、检查及reload Nginx，撤回更新；前端回1.30.25、后台回1.30.24。不回灌全库，不删期间注册的设备。助手全局关闭即停用，正常网页保留。

## 2026-10-03 130正式1.30.25（仅前端）

前端root=`/data/apps/xueyeceping/releases/20261003_classroom_score_count_v1/frontend`，后端继续下文1.30.24的 `20261003_classroom_experience_repair_v1`，PID1271670保持且未重启；后台unit/JAR及shared env哈希保持，Nginx仅平滑reload，原静态资源保留。独立systemd任务 `release-20261003_classroom_score_count_v1-front` COMPLETED，三服务active，首页SHA-256 `313046925be328df236e954eac46916006418f67740ddb4a6baad7080e2e13a1`，代理探活通过。

备份=`/data/backups/xueyeceping/20261003_classroom_score_count_v1`，含nginx.before/service.before和完整database.sql；313974965 bytes，SHA-256 `26c5d6fe242de018ecba5fe44d529cf8cdc6b386b58050d182aca42da40e83eb`。无业务迁移，仅验收后执行 `sql/classroom_score_count_release_20261003.sql`：更新104/1.30.25 PUBLISHED，真实教师list可见。

制品与上一版清单匹配，实际语义差异只有班级弹窗模块；沿用已通过的前端构建及六项模拟组件检查，并完成真实教师候选和正式浏览器复核。课程629/12班42/42有成绩，成绩弹窗一致、课堂路由正常，页面异常/HTTP500为0。证据 `output/class-selection-release-20261003/`（manifest、candidate-browser、online-browser、deploy-result、registration、teacher-version及截图）。

回滚前确认Nginx root仍指向本release，将本次备份nginx.before恢复到 `/etc/nginx/sites-available/xueyeceping-130`，执行 `nginx -t` 和 `systemctl reload nginx`，核对首页回到1.30.24哈希 `7970429b4cfdf1ff61718a6a6703a26cb870b2b949d1b98f22bbf236423169d1` 及代理可用，并将更新104撤回DRAFT。无需后端重启或业务回滚SQL，不回灌整库覆盖发布期间成绩。

## 2026-10-03 130正式1.30.24

当前release=`/data/apps/xueyeceping/releases/20261003_classroom_experience_repair_v1`，旧1.30.23=`20260921_full_datalab_classroom_v1`。备份=`/data/backups/xueyeceping/20261003_classroom_experience_repair_v1`，database.sql 313920460 bytes，SHA-256 `e9c3e1b809cf20d8126c59fc261dd2decd820af91e20f184f7b3038a0ad3d247`。原config/env保持、三服务active、系统任务COMPLETED；四份课堂体验SQL及operation_ai_multi_provider_keys_v1依赖已执行，发布103/1.30.24教师可见。

后续发布前必须核对厂商密钥表依赖；本次首次浏览器发现该表缺失，补迁后原5份配置/主密钥保持，正式页面9组重新通过。助手仍关闭，EXE在新release/clients；启用必须配置实际绝对路径及HTTPS，不把本机loopback配置搬到正式。

回滚前确认当前release和活动AI任务，恢复备份service.before/nginx.before/env.before到原systemd/Nginx/shared env路径；daemon-reload、restart xueyeceping-130、nginx -t、reload nginx并探活，更新103撤DRAFT。保留新增表列、密文及全部新作品/成绩，禁止整库回灌覆盖期间写入。完整哈希、SQL、真实验证和剩余范围见 [正式验收](../../contexts/classroom-experience-20261002/release-verification-20261003.md)，本机发布证据`output/classroom-release-20261003/`。

## 2026-09-22 130正式1.30.23

用户授权全量汇总发布，release=`/data/apps/xueyeceping/releases/20260921_full_datalab_classroom_v1`，原1.30.22=`20260921_monitor129_v1`。JAR SHA-256 `1f03f4073301d56f9f602311e08e0c976e642484e19f020de55eb3171185aa34`，index SHA-256 `f4aabaf47ec7cbca3beb412a9508a0fdcf7a9daf8a44e12ad0ca94fab7e19074`。部署任务COMPLETED，三服务active；保留原正式外置config/migration-isolation.env，shared env哈希不变。123只作SSH跳板。

备份目录`/data/backups/xueyeceping/20260921_full_datalab_classroom_v1`，database.sql为240480272字节，SHA-256 `46068ca2a4fc7fb3c08790e86f6a9785a206d8c7d9d43dcbdf8a39fcf745a7c9`；同目录有service.before/nginx.before/env.before/config.before/原jar。先完整备份再执行data_lab_v1/v2，4表及非空来源/评分版本后检通过；未执行seed。验收后执行full_datalab_classroom_release_20260922.sql，update_id102为PUBLISHED，真实教师可见。

现场修复Nginx默认mjs返回application/octet-stream：仅`location ~ ^/pyodide/.*\.mjs$`设置`types { application/javascript mjs; }`并try_files=404，nginx -t后reload；补改前另存nginx.before-mjs。最终Nginx SHA-256 `2a52a8121729bea9cfa76017c5f1b50e8d15fffad657d8a647b0b0bf0f78f47d`。`/profile/`代理后端，不能改为实验目录静态alias。后续部署需保留此MIME规则及public/pyodide、public/datalab资产。

回滚：先核对活动AI任务和当前版本，恢复本次service.before/nginx.before到原systemd/Nginx文件，daemon-reload、重启xueyeceping-130、nginx -t后reload，检查captcha与旧index哈希，退1.30.22。保留DATA_LAB新增表/列/上传及所有新成绩，**不恢复整库**，无业务回滚SQL；撤回更新记录102为DRAFT。证据`output/full-release-20260921/`。正式师生写入流程未代操作，已在专用克隆库验证；正式教师页面和线上Excel/中文PNG/超时恢复已通过。

## 2026-09-21 130正式1.30.21

release=/data/apps/xueyeceping/releases/20260921_share_grading_v1，08:51:01 COMPLETED。备份=/data/backups/xueyeceping/20260921_share_grading_v1，database.sql为221147539字节，SHA-256 ca1c16b2624f47fb82209620501bac68b823c821df8443147c3e67a26db5f2e7。备份后执行research_activity_public_share_ciphertext_v2.sql并核验varchar(512)。主密钥及环境文件不变，三服务active；JAR SHA-256 8fa2ad28bfda016d6e108cfe4e022b6f20c6f159b2dec51235c24d004df8585d，index SHA-256 7858e3f9a80a59c294910617d0803409ccc91cd38c8aed77b5af464cfd1c54b6。

回滚先检查活动AI任务，再恢复备份service.before和nginx.before到原systemd/nginx配置路径，daemon-reload、重启后端、nginx -t成功后reload，退回20260921_research_ai_full_v1/1.30.20。保留新增列、所有release和新成绩；不恢复整库、不旋转主密钥。撤回时将1.30.21更新记录转DRAFT。当前update_id100为PUBLISHED且真实教师可见。正式批改模拟回归通过；分享跨设备真实操作待补验，证据output/share-grading-release/。


## 2026-09-20晚130学情与整班PDF发布（09-21验收收口）

正式版本1.30.19，release为`/data/apps/xueyeceping/releases/20260920_insight_batch_pdf_v2`，09-20 23:58:06 COMPLETED。基于130原1.30.17隔离移植11个后端源码对应35个class和3个前端模块，未混入其他本机改动；123的1.30.18未动。v1先验证36份报告，完成后v2补轮询主键更新与真实updatedAt；两次切换前均确认AI批改/学情活动任务为0。

最终JAR SHA-256 `b7c1167a11aef6ce0f7a13b0e9d824ca03c1ada1119a7c4394bd2eaf00216b51`，index SHA-256 `4e416e4fc5a5b4f365963c9396b61983650a193a270f3fa305a7fc68a9ada048`。后端/Nginx/aiot-lamp均active，环境文件哈希保持；无业务迁移/新配置/密钥变更，已重启后端。仅SQL `sql/insight_batch_pdf_release_20260920.sql`登记1.30.19/update_id98为PUBLISHED，真实教师list接口可见。

v2整库备份`/data/backups/xueyeceping/20260920_insight_batch_pdf_v2/database.sql`，217403433字节，SHA-256 `c5e39d8f4a2c956756c62d5b622c6bb5be73b4a76a210109d201b1f36a9c48c8`。同目录保留service.before/nginx.before/env.before/config.before及原jar。v1之前备份`/data/backups/xueyeceping/20260920_insight_batch_pdf_v1/database.sql`，216422743字节，SHA-256 `b11e0e914a2830778bd108c096bf78092e7cd4e13004dfa9da2ac49f1bae90fa`。

回滚须先检查并结束当前活动任务。恢复v2备份的service.before到`/etc/systemd/system/xueyeceping-130.service`及nginx.before到`/etc/nginx/sites-available/xueyeceping-130`，daemon-reload、重启后端、nginx -t后reload，可退回v1；v1仍有旧轮询死锁缺陷。若需完整退回本轮之前的1.30.17，同样恢复v1备份内两个配置，指向20260920_redo_export_fixes_v1。保留所有release和新报告，不恢复整库覆盖新成绩，无业务回滚SQL；撤回功能时只把对应1.30.19更新记录转DRAFT。

证据`output/yueling-insight-release-v2/deploy-result.json`、`final-read-result.json`、`input-comparison.json`、`teacher-version.json`及原目录online-result.json/pdf-online-result.json。正式报告4完整715秒、36有效/0失败、覆盖85.71%，仍PARTIAL（21人局部待核对）；成绩未变。72页拆36份测试未提交学生作品。不能把全班运行完成当作人工准确率验收。

## 2026-09-20 123路由开机自动维护（当前方案）

整机重启后接口编号33→44，旧123/32路由缺失，学校/24持久项仍在。现在由SYSTEM任务 `Codex-123-WireGuard-Route` 在开机和每分钟执行 `C:/ProgramData/CodexNetwork/123WireGuard/Ensure-123WireGuard.ps1`，按名称jiaoyuju及WireGuard类型动态识别接口，补ActiveStore的123/32、NextHop=0.0.0.0路由。该目录ACL仅SYSTEM和Administrators可写，Users只读执行；不能改成执行用户可写脚本。

备份及任务配置在同目录 `routes-before.json`、`task.xml`，当前结果 `status.json`。16:54:43重启WireGuard服务后123主机路由消失，16:55:39任务记录repaired=true，随后普通连接收到SSH-2.0-OpenSSH_for_Windows_7.7。初始restart-test.json只记录了重启开始，不能单凭该文件声称整个测试完成；完成依据为status.json和随后普通TCP复核。整机再重启尚未实测，启动触发器已配置；隧道启动后约一分钟恢复。未设置隧道关闭时禁止直连的防火墙。

仅维护123主机路由，学校10.52.1/2/3三个/24、DNS、NRPT和WireGuard配置保持。无服务端变更或产品版本。安装/检查脚本位于 `output/full-release-20260919/Install-123WireGuard.ps1`、`Ensure-123WireGuard.ps1`。回滚以管理员执行同目录 `Uninstall-123WireGuard.ps1`，先禁用/停止/注销该任务，再删除当前WireGuard的123直连主机路由；保留备份目录，不删除学校路由。下文固定IF33持久路由为历史，勿再次按旧编号执行。

## 正式发布更新记录门禁（2026-09-20修正）

130正式部署验收成功后，必须自动登记 `contexts/RELEASE_LOG.md` 并发布对应 `biz_platform_update` 记录为PUBLISHED，再以真实教师身份调用 `/business/platform-update/list` 验证版本可见。已授权部署无需另行询问更新记录发布；只有用户明确要求暂不公开才可保留DRAFT。失败或回滚候选不得标成已上线。

本轮经123跳转130，备份表后执行 `sql/publish_verified_release_notes_20260920.sql`，仅将92～96对应1.30.12～1.30.16从DRAFT改为PUBLISHED，保留内容和原发布时间。教师接口及页面验证通过；无需打包或重启。其他历史草稿不变。

表备份 `/data/backups/xueyeceping/20260920_publish_release_notes/platform-update.sql`，33581字节，SHA-256 `28b297313ace411e38cd10fde4b1a32c9447aae2ff8690bc444e53b6aeb32018`。需撤回时仅精确恢复上述五条的原状态及审计字段，不整表覆盖后续新增记录。证据 `output/full-release-20260919/published-notes.json`、`published-notes.png`。

## 2026-09-20 本机访问123默认走WireGuard

当日后续复查：此前123/32活动和持久项均缺失，原因未定。再次管理员执行下述route命令后，两表均存在且普通未绑定接口TCP连接源地址10.99.1.8，收到123的SSH握手；指定校园网仍超时。不得只凭脚本COMPLETED判断成功，必须现场检查两表及普通连接。未重启隧道/电脑验证，未新增定时任务或修改WireGuard配置，不能把本次恢复视为丢失根因已修复。

用户授权修改全局网络配置，已通过管理员 `route.exe -p ADD 10.52.1.123 MASK 255.255.255.255 10.99.1.8 METRIC 1 IF 33` 添加持久主机路由。活动表显示123/32在jiaoyuju接口33上On-link，持久表网关10.99.1.8。普通未绑接口TcpClient源地址为10.99.1.8，成功收到123 SSH响应。其他校园网路由、NRPT及WireGuard配置未改，访问其他服务器仍按123跳转约束执行。

该状态取代下文“仅为发布连接指定隧道”的本机配置现状。WireGuard需开启；未通过重启电脑或隧道验证持久项恢复，若隧道地址变化须重新核对。未设置隧道断开时阻止校园网回落的防火墙规则。

回滚：管理员执行 `route.exe DELETE 10.52.1.123 MASK 255.255.255.255 10.99.1.8`，再检查活动及持久路由表，确保只删除本次123/32项。操作脚本及状态在 `output/full-release-20260919/set-123-route.ps1`、`route-123-status.txt`。本轮无线上应用发布、SQL或服务器重启。

## 2026-09-19 1.30.16全量发布

当前130前后端统一为 `/data/apps/xueyeceping/releases/20260919_full_insight_fixes_v1`。独立完整构建包含课堂五项修复、学情V3.3.1及已核查的既有热修；不是class替换包。用户已明确授权全量上线。执行入口 `output/full-release-20260919/deploy_release.py`，独立systemd任务完成，`status.py`可只读查询；不得重复执行创建同名release。

正式外置config复制旧后端版本，服务使用 `--spring.config.additional-location`，正式库仍ry-vue、上传仍/data/upload。保留migration-isolation.env及共享env，后者仅新增PRACTICAL_INSIGHT_ENABLED=true，原主密钥及其他值比对不变。SQL只执行practical_insight_v3.sql、restore_typing_statistics_permission_20260919.sql及版本登记full_insight_fixes_release_20260919.sql；废弃paper_scan_v1.sql未执行。

备份目录 `/data/backups/xueyeceping/20260919_full_insight_fixes_v1`，整库203301601字节，SHA-256 `f3a24b70b5b67bfbafe5c9fc8ece82a786a8a54ad042d5cb5cf8c2d38fd45b4f`，已核对dump完成标记。保留旧JAR、config、unit、Nginx及env。新前端额外保留旧static文件供已打开页面加载。

回滚前确认当前仍是本release并取消正在执行的学情任务，恢复service.before至 `/etc/systemd/system/xueyeceping-130.service`、nginx.before至 `/etc/nginx/sites-available/xueyeceping-130`、env.before至 `/data/apps/xueyeceping/shared/xueyeceping-130.env`，然后daemon-reload、restart xueyeceping-130、nginx -t、reload nginx，检查3009/captchaImage和/prod-api/captchaImage。后端回到20260917_ai_apply_home_fix_v1，前端回到20260918_classroom_gate_fix_v1。保留诊断三表与权限，无需回滚SQL，不用整库恢复覆盖新成绩。切换脚本在失败时执行同样回退并探活。

网络：09-18 WorkBuddy新增10.52.1.0/24→10.52.27.254校园网持久路由后，默认及网卡21连接123:22超时；09-19 socket指定WireGuard网卡33并bind10.99.1.8成功。`transport.py`仅为该SSH连接选择隧道并核验123/130固定主机指纹，严格123跳转130，不直连130。未改系统路由、NRPT或WireGuard配置；网卡编号或地址变化时应重新核对，不能盲用常量。

正式三角色页面和API通过；真实学情报告1完成1份，前后正式成绩不变；版本1.30.16已写DRAFT/update_id96。证据、构建日志、manifest、截图及SQL后检位于output/full-release-20260919。真实登录故障接口及37/13原班级未定位，不能把部署完成等同现场根因已查清。

## 2026-09-18 1.30.15课堂开关显示热修

正式130前端root已切 `/data/apps/xueyeceping/releases/20260918_classroom_gate_fix_v1/frontend`，后端仍使用20260917_ai_apply_home_fix_v1，unit/JAR哈希和PID252438保持不变。仅平滑reload Nginx。原域名真实郑老师课程574和郑东旭课程575分别观察约70秒、3次状态查询保持开启，无pageerror。前端5项、推进服务5项测试及Vue3构建通过；真实业务班级未执行推进或关闭操作。正式原JAR推进SQL已在MySQL临时表验证双开及范围隔离。

制品基于下载的活动前端，仅替换课堂开关读取/旧请求保护函数。为避免浏览器缓存，JS模块加gate0918后缀并同步模块引用和gzip文件，旧资源保留；本机AI学情V3未打入正式包。制品清单及脚本位于 `output/gate-fix-20260918/`，首页SHA-256 `d528fd675bd6baca7a5147c82084aa17ba5ccca0d96f49920770d1c1dc80fb63`。

整库备份 `/data/backups/xueyeceping/20260918_classroom_gate_fix_v1/database.sql`，196418043字节，SHA-256 `ec908ae46a551d59d5002b3ddb0c35acbe5842d92f63af5f009387aea748795f`；同目录保留nginx.before/service.before，status=COMPLETED。仅执行发布登记 `sql/classroom_gate_fix_release_20260918.sql`，1.30.15草稿95，无业务迁移。

回滚：先确认当前root仍是本release，再将该备份nginx.before恢复到 `/etc/nginx/sites-available/xueyeceping-130`，执行 `nginx -t` 和 `systemctl reload nginx`。无需切后端、恢复整库或跑回滚SQL。已打开的页面需刷新加载修复版；学生/教研员页面未专项重测。

## 2026-09-17 1.30.14采用与首页热修

当前130为 `20260917_ai_apply_home_fix_v1`，原 `20260917_paper_ai_v2` 保留。前轮线上JAR仍有待核对拦截；本轮只替换已测服务及其匿名内部类两个class，并核验包内字节等于target/classes，不能只比外层JAR哈希。前端批改页恢复单根节点并修正0采用提示。14项测试、构建和真实教师页面通过，任务28唯一建议正式写入52分且审计完整。

备份目录 `/data/backups/xueyeceping/20260917_ai_apply_home_fix_v1`，database.sql为193967886字节，SHA-256 `754e3c8a222419712c7d8ec0ff4c508a9fb5bddf684c83b1644541fb2aa32fe3`。状态COMPLETED；三服务active；JAR `1c799176984647b61e07681992c0d24188ed85bf0ab2dc4887753505bdb77836`，首页 `a08cb534a49f1fe03be8010c3195b9fe5189e5ff67cf0a7c0c5e865afbe0503f`。证据output/ai-apply-fix-20260917。

回滚：确认当前仍为本release，恢复该备份service.before到/etc/systemd/system/xueyeceping-130.service、nginx.before到/etc/nginx/sites-available/xueyeceping-130；执行systemctl daemon-reload、restart xueyeceping-130，nginx -t后reload nginx并探活。无表结构变更和业务回滚SQL，不恢复整库覆盖采用后的成绩。登记SQL为sql/ai_apply_home_fix_release_20260917.sql，1.30.14草稿update_id94。

## 2026-09-17 纸质AI发布1.30.13

当前130 release为 `/data/apps/xueyeceping/releases/20260917_paper_ai_v2`，旧版 `20260916_iot_subscribe_fix_v1` 保留。沿用130的固定SSH指纹、systemd独立发布任务及失败自动回滚；根scripts/deploy.py仍针对123 Windows，不可直接用于130。执行证据在 `output/ai-paper-release-20260917/`。

状态COMPLETED，后端、Nginx、aiot-lamp均active。JAR SHA-256 `b5dedf9df98875a04e4dc8ce50892542bf5a11b8abe2ac01699753bd0898dff3`；首页 `d591f192f2374e61697c6a6390ffc8d8be6bd2bff399ca5e8fa64d4e27700a16`。Nginx重载后需重试首页哈希，等待worker切换；v1曾在后端已启动后校验失败并自动回滚，精确失败步骤当时未记录。

备份 `/data/backups/xueyeceping/20260917_paper_ai_v2` 含整库database.sql（193937386字节，SHA-256 `4a15eb4ff0d67cb45a2964882f3d56bb0672fa3d0ac7a217b804daf805dae365`）、service.before、nginx.before、env.before、原JAR和config.before。未变更shared环境或业务表；仅运行发布登记SQL，1.30.13 DRAFT/update_id93。不得为应用回滚恢复整库覆盖发布后的成绩。

需回滚时，在130确认当前仍为v2后恢复本次备份的unit与Nginx配置，再执行以下命令（需sudo）：

```bash
cp -a /data/backups/xueyeceping/20260917_paper_ai_v2/service.before /etc/systemd/system/xueyeceping-130.service
cp -a /data/backups/xueyeceping/20260917_paper_ai_v2/nginx.before /etc/nginx/sites-available/xueyeceping-130
systemctl daemon-reload
systemctl restart xueyeceping-130
nginx -t && systemctl reload nginx
```

等待后端启动后验证3009及80/prod-api/captchaImage、旧首页哈希及三服务状态；无需业务回滚SQL，保留更新草稿用于审计。禁止轮换AI主密钥。

> 2026-09-16 19:10：130当前release为 `20260916_iot_subscribe_fix_v1`，基于线上JAR仅替换两个物联类、移除废弃Decision类。data订阅补齐、平台自动下发取消。service/nginx/env/整库备份在 `/data/backups/xueyeceping/20260916_iot_subscribe_fix_v1`；回滚命令见 `contexts/junior-iot-poc/ADR-004-original-data-subscription.md`。ACL独立回滚，不应因应用回滚再次取消data订阅。详见PROJECT_CORE.md v3.65。


## 拓扑

```mermaid
flowchart TB
    Client[校内浏览器] --> Nav[123 Nginx :3010 导航页]
    Nav -->|新开标签| WEB80[130 Nginx :80 Vue3]
    Client --> WEB80
    Client --> GW[130 Nginx :3018/:3019]
    WEB80 --> API[xueyeceping-130 :3009]
    API --> Judge0[129 Judge0 :2358]
    API --> EmqxSub[129 EMQX :1883 订阅]
    GW --> CryptPad[129 CryptPad :80]
    Device[实验板] --> Emqx[129 EMQX :1883]
    Client --> Tools[123 Nginx :80 教师工具导航]
```

2026-09-09 21:05：学业测评入口是 `http://10.52.1.130/`。协作大门已改到 `10.52.1.130:3018/3019`（反代 129 CryptPad）。123 的 `NewDaziBackend3009` 已停止；3010 为导航页；123:3018/3019 暂留回滚。物联网接收器在 130，设备仍连 129:1883。`xxkj.xsedu.net.cn` 尚未切到 130。

## 发布不变量

1. 先读取真实服务器配置、服务状态和目标库状态；历史文档只作线索。
2. 先备份目标库及相关 Nginx/NSSM/外置配置，记录非敏感校验信息。
3. SQL 仅执行仓库 `sql/` 中通过前检的相关脚本；完成后做存在性和重复数据复核。
4. 后端、前端必须发布到新的 release 目录，保留旧 release；不得直接覆盖活动版本。
5. 切换后执行构建/单测、服务探活、关键 API，UI/权限变更再做 Playwright 冒烟。
6. 汇报必须注明当前 release、回滚路径、是否需回滚 SQL、未完成门禁；不得输出凭据。

## 一键发布执行器（2026-09-07）

统一入口为仓库 `scripts/deploy.py`，远端执行引擎为 `scripts/release-engine.ps1`。入口先用固定 SSH 指纹连接 10.52.1.123，再在服务器创建 SYSTEM 计划任务，因此本地 SSH 断开不会中断发布。任务状态写在 `D:/program/3009dazipingtai/deploy-jobs/<jobId>/state.json`，远端不会记录密码、Token 或原始异常。

执行顺序固定为：inspect → check → deploy。deploy 会校验新 release 清单，复制外置 config，备份整库、Nginx 配置、NSSM 参数与 SHA-256，然后先切后端并通过数据库登录、协作健康、共享网关检查，再切 3010 前端并复核首页哈希。后端停止采用服务级 WaitForStatus，超时直接失败，不按名称强杀 Java；任一切换后的健康检查失败会自动恢复旧 AppDirectory、日志路径、Nginx 配置并再次探活。`rollback` 只接受备份目录位于正式 backups 下且当前 release 匹配的请求。

调用示例和制品清单要求写在根目录 `AGENTS.md` 第 9.1 节；本机回归 `python scripts/test_release.py` 覆盖成功、哈希不匹配、备份失败和健康失败四条路径。该执行器不会主动执行业务 SQL；需要迁移时仍按本 runbook 的前检、备份、增量脚本和后检顺序单独操作。

## 当前正式基线（2026-09-02）

- 版本：`1.28.3`，后端继续使用 `releases/20260901_scheme2_score_numeric_v1/backend`，3010 前端切换至 `releases/20260902_student_entry_year_grade_v1/frontend`；学生管理入学年份会按当前校区学部自动显示当前年级备注。
- 1.28.3 为前端精确发布：小学显示 `x年级`、初中显示 `初x`、高中显示 `高x`，筛选和保存值保持纯入学年份。无后端或表结构变更。发布前整库备份：`D:/program/3009dazipingtai/backups/20260902_student_entry_year_grade_v1_before/ry-vue_before.sql`，SHA-256 `9661D33CF475A2C67A80F08CB60AC257059FA95A29DF17659FE63F81106EDC3C`；平台更新 `1.28.3` 已登记为 `PUBLISHED`（update_id=68）。3009、3010、`/prod-api`、80、3012 均 HTTP 200，`UnifiedNginx` 为 Running。回滚：将 Nginx 3010 root 切回 `releases/20260902_student_correction_upload_hotfix_v1/frontend` 并重启 `UnifiedNginx`；无需后端或结构 SQL 回滚。
- 1.28.2 为前端精确热修：线上学生模块重命名为 `student-correction-upload-hotfix-20260902.js` 并替换 6 处引用；后端未重启、无业务数据或结构变更，正式上传大小限制仍为 10MB。
- 发布前整库备份：`D:/program/3009dazipingtai/backups/20260902_student_correction_upload_hotfix_v1_before_retry/ry-vue_before.sql`，SHA-256 `7CBBD9CF7BF6BB06C9EB63E2063B0E3CE817D7FB201A1DB70F12CF4887C7B8E9`；NSSM/Nginx 配置、前端包与 SQL 同目录保留。
- 平台更新 `1.28.2` 已登记为 `PUBLISHED`（update_id=67）；3009、3010、`/prod-api`、80、3012 均 HTTP 200，`UnifiedNginx` 最终为 Running。
- 回滚：将 Nginx 3010 root 切回 `releases/20260901_score_numeric_sort_hotfix_v1/frontend` 并重启 `UnifiedNginx`；数据库无结构 SQL，仅按版本精确撤销平台更新记录。
- 1.28.1 为前端热修：修复 Element Plus `sort-method` 回调参数误用，课程成绩列改用 `sort-by`；后端未重启、无业务数据变更。
- 发布前整库备份：`D:/program/3009dazipingtai/backups/20260901_scheme2_score_numeric_v1_before/ry-vue_before.sql`，SHA-256 `61BDC6848D01CADC46BB0672CF453FBBC3DD67AEC6AD9220AC7D4F34993D6364`；NSSM/Nginx 配置同目录保留。
- 本轮执行 `sql/lesson_archive_status_v1.sql` 与 `sql/platform_update_scheme2_score_numeric_v1.sql`；`biz_lesson.status` 存在，平台更新 `1.28.0` 为 `PUBLISHED`（update_id=65）。
- 正式库已新增普通索引 `idx_sys_user_name_del_flag(user_name, del_flag)`；正向和回滚脚本分别为 `sql/student_import_governance_v1.sql`、`sql/student_import_governance_v1_rollback.sql`。
- 回滚：导入备份中的 `nssm-before.reg`、恢复 `nginx.conf.before`，重启 `NewDaziBackend3009` 并重启/重载 `UnifiedNginx`；数据库新增归档字段可兼容保留，平台更新按版本精确改为草稿或删除，禁止物理删除历史成绩。
- 小学实验板 MQTT 精确 ACL 和同步状态已在 v1.27.2 完成；v1.27.3 将学生端 Python 页签设为默认，v1.27.4 将复制代码修正为 N17 的 `npython + oled.print` 格式。初中 Mind+ 兼容入口保持不变。
- 对应发布证据、备份哈希和正式验收见 `contexts/PROJECT_CORE.md` 第 26 至 31 节与 `contexts/RELEASE_LOG.md`。

## 外部服务注意事项

- Judge0、CryptPad、EMQX 是独立部署单元，不能因部署其中一个而重启或改写另一个的卷、网络、端口。
- Judge0 当前容量基线：123 `ruoyi.judge.core-pool-size=10`、`max-pool-size=10`、`queue-capacity=1000`、`judge0.class-concurrency=60`；129 `COUNT=10`、`MAX_QUEUE_SIZE=512`，server 2 CPU/2GiB，worker 10 CPU/16GiB。配置变更必须按 50/100/200/400 阶梯验收。
- 129 回滚只恢复 `/srv/judge0-python/backups/<批次>/` 中的 compose/conf 并重建 Judge0 server/workers；不得顺带停止 PostgreSQL、Redis、CryptPad 或 EMQX，更不得删除卷。
- 123 本机实测 `nssm restart NewDaziBackend3009` 可能停在 `SERVICE_STOP_PENDING` 后留下 `Stopped`。发布脚本应显式 `stop` → 等待状态变为 `SERVICE_STOPPED` → `start`，并在 3009 探活 200 后再继续；NSSM 路径统一用正斜杠，避免 PowerShell/Python 反斜杠转义破坏参数。
- CryptPad 当前内网 HTTP 状态不是正式安全验收；必须明确标识。
- EMQX 与平台 MQTT 接收器的启用是两个独立步骤，均需实测后记录。

## 教师工具统一网关（2026-08-31）

正式主机 `10.52.1.123` 的教师工具入口统一由 D 盘 Nginx 服务 `UnifiedNginx` 提供。活动配置唯一入口为 `D:/programsoftware/nginx/nginx-1.29.4/conf/nginx.conf`；该服务自动启动并监听 80、3010、3012。C 盘 `OpenResty` 已停止并禁用，旧 D 盘 Nginx 计划任务已禁用，禁止再向 C 盘配置或旧计划任务写入变更。

| 外部路径 | 内部目标 |
| --- | --- |
| `/tools/mail/` | `127.0.0.1:3002`（HTTP.sys） |
| `/tools/primary-lab/` | `127.0.0.1:3003` |
| `/tools/network/` | `127.0.0.1:3020` |
| `/tools/iot-data/` | `127.0.0.1:3006` |
| `/tools/image-recognition/` | `127.0.0.1:3001` |

3006 由 NSSM 服务 `TeacherToolIotData3006` 管理，自动启动并配置异常自动重启。教师工具数据库地址必须使用上述 80 端口路径，不应要求教师直接访问 3001/3002/3003/3006/3020。修改网关时先备份并在 D 盘 `conf` 目录生成候选文件做 `nginx -t`，切换后确认 80/3010/3012 均由 `UnifiedNginx` 同一进程树监听。

## 2026-09-07 登录恢复候选（未发布）

用户要求先修本地，再由用户重启服务器，收到完成消息后代理部署。候选和逐类差异位于 `output/online-recovery-20260907/`；后端基于活动JAR定向替换，前端完整构建。必须重新核对活动基线SHA，复制外置config并保留旧release；无业务SQL，不清空Redis。发布后真实角色验收，并登记RELEASE_LOG及平台更新记录。不要将冷重启后的恢复误认为14:17前的连接重置、LibreOffice故障已根治。

2026-09-07本轮最新状态：候选已上传至20260907_online_recovery_v1，用户选择手动执行该目录switch-release.ps1（管理员PowerShell），可加-Rollback切回旧版。新旧Nginx候选及哈希已验，尚未切换。代理不得因上传完成宣称已发布，发布后再登记版本与正式验收。


2026-09-14：当前 full_local_v1/config/application.yml 已补 MQTT 管理配置，备份 /data/backups/xueyeceping/iot-config-20260914_105340/application.yml.before。未重启，PID/探活正常；用户允许空闲窗口后仅重启 xueyeceping-130，再重试班级同步。切 release 必须携带配置。回滚恢复该文件，无 SQL。


2026-09-14 后续状态：用户授权后已仅重启 xueyeceping-130，PID168090，首页/API/代理均200，EMQX管理API及授权源正常。外置配置已随启动加载，取代此前待重启状态；失败班级重试同步与硬件收数仍待验证。未打包部署或Git推送。见 PROJECT_CORE.md v3.60。
## 2026-09-21 1.30.20 正式发布

130 已切换至 `20260921_research_ai_full_v1`，原版本为 `20260920_insight_batch_pdf_v2`。发布无业务 SQL，保留外置配置与共享环境哈希。备份位于 `/data/backups/xueyeceping/20260921_research_ai_full_v1/`，数据库备份 SHA-256 为 `ab0cb2417d72f98239adebaa20dc4b1ffdf01714c5315adba64e7250728fffd9`。

回滚：确认无活动 AI 任务后恢复该目录的 `service.before`、`nginx.before`、`env.before`、`config.before` 和旧 JAR，执行 daemon-reload、重启后端、`nginx -t` 后 reload，回到 1.30.19；不覆盖新成绩、不执行业务 SQL 回滚，1.30.20 更新记录转 DRAFT。


## 2026-10-05 机位助手自动关联（正式1.30.27）

正式release `20261005_seat_helper_auto_v2`，后台/Nginx/aiot-lamp均active。完整备份v1 `96bb5a487976da96a6b49a70b1d552bba0540c8ef451f6a5399de627b84dc954`、v2 `bc3bbe1981059f4566cc67e5e3c2f384a5e02d7e2b692bd55c5be77776deb77d`，目录分别 `/data/backups/xueyeceping/20261005_seat_helper_auto_v1`、`..._v2`。无结构SQL，更新106 PUBLISHED且教师可见。回退到1.30.26须恢复v1初始backup的service.before/nginx.before/env.before并重启/探活，不用v2的未验收v1基线；不回灌整库，更新106撤DRAFT。共享其他env保持；client-path改为新release。 证据、限制与下一步见 [正式验收](../../contexts/classroom-experience-20261002/seat-helper-auto-verification-20261005.md) 和 [ADR-004](../../contexts/classroom-experience-20261002/adr/ADR-004-student-zero-config-seat-helper.md)。


## 2026-10-08正式1.30.37机位显示与助手0.2.1

上方同日“本机待发布/正式仍0.2.0”已由此次发布取代。130 release `20261008_seat_install_v1`，JAR字节不变，助手下载路径切换并重启后台，三服务active；只执行产品更新SQL，更新115 PUBLISHED且教师可见。教师课堂/学生首页和实际下载通过；机房自启及还原基线仍需现场重启验收。备份哈希及恢复service/nginx/env的回滚步骤见 [正式验收](../../contexts/seat-install-release-verification-20261008.md)。
