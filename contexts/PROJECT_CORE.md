# 信息科技学业测评平台：当前核心事实

> **v6.09 · 2026-12-23 正式 1.30.134（前后端 + 2 份幂等 DDL）。** `1.30.134` 已发布至 `10.52.1.130`（`releases/20261223_question_context_binding_v1`，MainPID 191970，产品更新 **212/PUBLISHED**）：① **班级题集稳定绑定**（`sql/lesson_class_question_binding_v1.sql`）：课程换题后已作答班级保留原题集和批改记录，未开始班跟随模板，当前有作答班禁止直接换题；② **三 Sheet 题库导入与判断题配图**：Excel 模板与导出拆分为「选择 / 判断 / 打字 / 填写说明」4 个工作表（向下兼容旧单表模板），开放判断题题干配图（最多 3 张，拦截选项图），打字 Sheet 补全「打字时长(分钟,留空自动算) / 第几课 / 年级 / 学期 / 是否公开」；③ **轻量情境分组绑定与随机出题**（`sql/question_context_binding_v1.sql`）：新增 `biz_question_context` 与两层编号隔离（Excel `S1` 仅作同表暗号，入库生成全局唯一 `context_id`），支持题库批量绑定/编辑共用情境、课程/抽测整组选入与移除、普通课/区域抽测随机排序不拆散及模式 2 区分抽取普通单题与同分情境组（0=全部必考），学生端用统一情境卡片包裹同组小题。本机后端定向 132 项、前端单测与 `npm run build:prod` 通过；130 整库备份 `/data/backups/xueyeceping/20261223_182400_20261223_question_context_binding_v1`（SHA-256 `6cb285a0f412843293e9daad566e5060abe94c2915863354aa3c833cf7fe2f24`），两份 DDL 与 `1.30.134/PUBLISHED` 均已回读核验，线上首页/验证码 200、哈希一致、`journalctl` ERROR 0、真实教师题库列表（2169 题）与 4 Sheet 模板下载通过；回退入口见[发布日志](RELEASE_LOG.md)。未提交 Git。

> **v6.08 · 2026-12-18 正式 1.30.133（前后端，无 DDL）。** `1.30.133` 已发布至 `10.52.1.130`（`releases/20261218_seat_guard_typing_v1`，MainPID 22406，产品更新 **211/PUBLISHED**）：① 机位保护只在助手报出私网内网 IP 时才比对授权设备，没装/离线/未关联的学生一律放行（新增 `ipObserved`）；② 助手心跳与学生关联有效期 75/90 秒 → 180 秒、配对领取 120 秒 → 300 秒；③ 打字输入框不再被服务端“历史最佳”旧答案静默覆盖，原文取不到不再自动交卷。本机全量打包与前端构建通过，线上首页/验证码 200、哈希一致、`journalctl` ERROR 0、真实教师接口可见；回退入口见[发布日志](RELEASE_LOG.md)。按用户要求带课堂活动发布（近 5 分钟 171 次提交），重启窗口约数十秒；真实机房与助手客户端心跳健壮性待现场跟踪；未提交 Git。

## 2026-12-23 班级题集稳定绑定（本机完成，未发布）

- **根因与规则**：课程只有一份全局模板题集，换题删除原 `biz_lesson_question` 关系后，教师批改、成绩和统计按新模板过滤，旧班答案被误判为无题可看。现以 `(lesson_id, dept_id, entry_year, class_code)` 保存 `biz_lesson_class_question`；答案、非未进入任务状态、课程作品或 Python 提交任一存在即锁定，空绑定班跟随模板。
- **链路与保护**：学生取题/交卷、教师批改/名单/评分项/期限、成绩/错题、打字榜、画程、Python、纸质导入、反馈和课堂统计均走绑定题集；课程与指派按固定顺序加锁，学生写事务复检；教师读取先校验任教班级；只被历史绑定的题和媒体禁止删除。
- **迁移**：`sql/lesson_class_question_binding_v1.sql` 合并稳定 scope 与遗留 assignment、统一源表班号、恢复 `lesson_question_removed` 归档并写完成标记，避免重跑追加。本机规范 126 名学生与 3 条教师班级记录（原 `01/03/04` → `1/3/4`），无规范化重复；连续重跑稳定：绑定 5,483 行、覆盖 225 课、锁定 5,146、可跟随 337、完成标记 891，四张源表非规范班号均为 0。修复前备份 `backups/20261223_103931_local_before_lesson_binding_harden/xueyeceping_server_20260729_before.sql`，SHA-256 `5f46ba644dccf8f5196e38af388ce0b3ea23921fa4540f9fc96cb1fbd9723265`。
- **边界与未验**：本专题只版本化题目关系、课程分值和时长覆盖，不冻结同一题后续正文/Python 测试点修改；存量迁移对“题先创建、后加入课程”只能保守还原；学生答案缺少提交时班级字段，转班后的旧班归属仍受限。正式迁移、备份、发布和线上真实课堂验收均未执行；工作区含大量其他在研改动，发布必须隔离制品。

## 2026-12-18 机位保护只锁有内网 IP 的电脑与打字输入防覆盖（正式 1.30.133，前后端，无 DDL）

- **现场事实**：大目湾 505 班（`dept_id=139`、2022 级 5 班、`lesson_id=991207`）本节保护开过两次又被教师关闭；15 条拦截日志的 `device_id`/`local_ip` 全为空，说明学生是“拿不到机位快照”被锁，不是坐错电脑；未装助手的学生连换机申请都提交不了。证据见 `output/seat-guard-505-20261218/`。
- **已上线改动**：`ClassroomGuardService.evaluate()` 只在本机助手报出私网内网 IPv4 时才按冻结名单比对设备，拿不到内网 IP 一律放行并返回 `ipObserved`；`SeatHelperService` 心跳 `live:` 与学生卡片 `student:` TTL 放宽到 180 秒；`SeatHelperPairService` 领取结果 TTL 改为 300 秒，修复“密钥已轮换、助手没领到就永久失联”。定向回归 61 项 0 失败（`.local/tmp/seat-guard-test.log`）。前端打字输入框在静默刷新时不再被服务端“历史最佳”旧答案覆盖（“打了一行被删半行”），并禁止原文取不到时按长度自动交卷；线上数据确认该现象长期存在（今日 25.76%，前 7 天 27.71%~33.85%），非 1.30.131/132 新引入，证据见 `output/typing-20261218/`。
- **发布与备份**：130 切至 `releases/20261218_seat_guard_typing_v1`，JAR 108,512,911 B（SHA-256 `4b02a412f317a53603bd1bac66c2de4c2833c59a107a15b7d94fac7e1b3ebbda`）、前端归档 43,520,963 B（842 文件，首页 `a3a920cb6195f86484c92bfcd240965ec4df306ee87268a52ee7076fc619f31d`）；MainPID 22406、NRestarts 0、产品更新 **211 / 1.30.133 / PUBLISHED**。前导整库备份 `/data/backups/xueyeceping/20261218_113844_20261218_seat_guard_typing_v1`（`database.sql.gz` 76,381,454 B，SHA-256 `8c8650dbb51886ab618f65d3d605702dfa95bb84ada89b9a6d16cbff5291d7a5`），仅执行 `sql/platform_update_1_30_133_20261218.sql`。
- **验收与回退**：130 首页/验证码 200、首页/JAR 哈希一致、`journalctl` 近 5 分钟 ERROR 0、真实教师接口可见 `1.30.133/PUBLISHED`，切换后机位拦截日志 0 条新增，证据见 `output/release-20261218-seat-guard-typing-130/online-verification.json`。回退：`python -X utf8 scripts/deploy/deploy_seat_guard_typing_20261218_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261218_113844_20261218_seat_guard_typing_v1`（恢复 `1.30.132` 并把 `211` 转 `DRAFT`）。
- **代价与待办**：退出机位助手即可绕过本节锁定；真实机房“助手离线/没装助手不再被锁”待现场确认（隔离测试学生账号已不可登录，未做线上学生冒烟）；助手客户端心跳健壮性（失败不重试、与取票共用锁、配对期间停发心跳）未改，需重新打包分发；505 机房改名遗留 5 台设备仍挂旧机房名。

## 2026-12-17 机房会话隔离、写操作重登提醒与打字防丢草稿（正式 1.30.132，前后端，无 DDL）

- **发布与备份**：130 前后端切至 `releases/20261217_session_typing_draft_v1`。JAR 108,512,800 B（SHA-256 `ff3c5ad629c5dda3c9c4fbf4f1f91bbf53412da3632c0dc1302a2f5d6e42a0ec`）、前端归档 43,523,824 B（842 文件，首页 `7aee663e12bc98bf5bc7a843746854d37218fee8fa92675b3d70d6693bf75f45`）；MainPID 5965、NRestarts 0、`/proc/5965/environ` 保留 `TEACHER_SMS_ENABLED=true`、产品更新 **210 / 1.30.132 / PUBLISHED**。前导整库备份 `/data/backups/xueyeceping/20261217_182225_20261217_session_typing_draft_v1`（`database.sql.gz` 76,153,953 B，SHA-256 `3183eb8c2060569f7d0e203eaa7ba14a51a38b287a072c18f7ca0704f6f3f2ca`），仅执行 `sql/platform_update_1_30_132_20261217.sql`。
- **验收与回退**：后端定向 17 项、`npm run build:prod` 与新旧 JAR 比对（`REMOVED=0/ADDED=0/MODIFIED=3`）通过；130 首页/验证码 200、真实教师同 `X-Login-Client` 双登互不踢出及 `1.30.132/PUBLISHED` 实测通过，证据见 `output/release-20261217-session-typing-draft-130/online-verification.json`。回退：`C:\Users\PC\AppData\Local\Programs\Python\Python310\python.exe scripts/deploy/deploy_session_typing_draft_20261217_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261217_182225_20261217_session_typing_draft_v1`（恢复 `1.30.131` 并把 `210` 转 `DRAFT`）。

> **v6.06 · 2026-12-17 正式 1.30.131（前后端，无 DDL）。** `1.30.131` 已发布至 `10.52.1.130`（`releases/20261217_seat_typing_perf_v1`，MainPID 3291，产品更新 **209/PUBLISHED**），合并上线今日三项修复优化：① [本节机位保护](classroom-security-20261215/design.md)全链路锁死与 `423` 拦截收口；② 打字自主重打择优、实时榜刷新与拼音模式配色对比优化；③ 系统诊断 5 项后端性能优化（页图主键快路径、改密用户会话索引与批量哈希复用、超页/加密 PDF 立即终态归入不可转、`DiagnosisAdvisor` 业务拦截归类、批改期限 `selectDeadline` 短路）。线上首页/验证码/真实教师接口与诊断接口均 200，`attachmentExhaustedCount` 64→10、`countyRecoverableCount` 3→0、`recoverableTotalCount` 70→13，`journalctl` ERROR 0。未提交 Git。

> **v6.04 · 2026-12-16 正式 1.30.130。** [教师短信找回](teacher-sms-20261216/tasks.md) 前后端发布并执行 `sql/teacher_security_mobile_v1.sql`（`sys_user.security_mobile`、`security_mobile_verified_at`、唯一索引 `uk_user_security_mobile`），130 外置环境 `TEACHER_SMS_ENABLED=true` 已生效，产品更新 **208/PUBLISHED**。首页/验证码/真实教师接口与 `/teacher/security/status` 均通过；真实短信整链路、短信服务商鉴权与验证码独立性仍待验证。

## 2026-12-17 机位锁定收口、打字重打排行与系统诊断性能优化（正式 1.30.131，前后端，无 DDL）

- **发布与备份**：130 前后端切至 `releases/20261217_seat_typing_perf_v1`。JAR 108,512,193 B（SHA-256 `dcd89eeea331b2162a5f6d71fa8df605315b01b2ddd4baeb7ef2bc4a76fb635b`）、前端归档 43,515,752 B（842 文件，首页 `f5dea681db74177732bb050e20516249a939f878545a905b6a9cccac48569eeb`）；MainPID 3291、NRestarts 0、`/proc/3291/environ` 保留 `TEACHER_SMS_ENABLED=true`、产品更新 **209 / 1.30.131 / PUBLISHED**。前导整库备份 `/data/backups/xueyeceping/20261217_161622_20261217_seat_typing_perf_v1`（`database.sql.gz` 76,067,084 B，SHA-256 `3c193b6156b8bf12727fc3a9bea38114ea52aa7e0a84a61f5559e21572575ab2`），仅执行 `sql/platform_update_1_30_131_20261217.sql`。
- **验收与回退**：后端定向回归与打包、前端 `npm run build:prod`（7/7）与新旧 JAR 比对（`REMOVED=0/ADDED=3/MODIFIED=38`）通过；130 首页/验证码/真实教师接口 200、前端功能标记齐全、`diagnosisSummary` 实测耗尽重试 64→10、不可转 66、区域抽测可恢复 0，证据见 `output/release-20261217-seat-typing-perf-130/online-verification.json`。回退：`C:\Users\PC\AppData\Local\Programs\Python\Python310\python.exe scripts/deploy/deploy_seat_typing_perf_20261217_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261217_161622_20261217_seat_typing_perf_v1`（恢复 1.30.130 前后端并将 209 转 DRAFT）。

> **v6.02 · 2026-12-15 正式 1.30.129。** 已完成并上线 B 本节机位保护、E2 相同文件提醒、修订版 P1 Python 题库、改密审计纠偏、教研活动详情第 2 页修复，以及题单选题答案/输入输出展示。用户明确纠正：**学生账号密码保持系统原逻辑统一为 `123456`，不做逐生临时密码、不弹强制改密框、不拦截业务；所有教师、教研员和管理员可查看 Python 参考答案，隐藏测试点仍只给创建者或管理员**。本节保护默认关闭，只对教师确认的当前普通课生效；确认、关闭、审批、日志和相同文件核实只允许管理员或本班管理教师；缺表时只读入口降级，保护有效性必须满足 `confirmedAt >= assignTime`；区域抽测已明确不接入。后端全量 1296 项测试 0 失败、0 错误、4 跳过，`ruoyi-admin` 打包通过；前端 `npm run build:prod` 通过。130 已执行 `sql/classroom_seat_guard_duplicates_v1.sql` 并回读 5 张表及索引，随后执行 `sql/platform_update_1_30_129_20261215.sql`，产品更新 **207/PUBLISHED**；线上首页、验证码、真实教师接口和无头浏览器冒烟均通过。发布与回退见[发布日志](RELEASE_LOG.md)、[交接与下一步](classroom-security-20261215/handoff.md)。正式机位换机和真实学生闭环仍待现场试点；本轮未提交 Git、未推送。

## 2026-12-16 教师短信找回密码与安全手机号绑定正式发布（1.30.130，前后端 + DDL + 开关）

- **发布**：130 前后端切至 `releases/20261216_teacher_sms_v1`。JAR 108,501,280 B、SHA-256 `18900915800298b8b93e0794b20f147c6a7fa9c81e6f76e68fc3ccf3ef1fbbd1`；前端归档 43,513,886 B、844 文件、SHA-256 `618164c3ed514062b562f4d5c33ab1cf3432d9e16ff987254ea45a5f19f033df`，首页 `9dbf886576d833eb48dbe83be39fc2ff37dfdbd099aaeb366f1355bdcf9705b6`。后端 MainPID 4121050、NRestarts 0、active/running；产品更新 **208 / 1.30.130 / PUBLISHED**，真实教师接口可见。
- **范围**：教师登录页真实密码错误后显示短信找回入口；登录后与个人中心可绑定/更换安全手机号，管理员核实后可解绑；仅教师角色（含兼任教研员）可用，学生流程不变。安全手机号独立存放且须短信验证，登录名和普通手机号不自动获得找回权限；验证码仅后端处理，Redis 5 分钟一次消费，多级限流，连错 5 次冷却 15 分钟，重置后旧会话失效。
- **迁移与备份**：发布前整库备份 `/data/backups/xueyeceping/20261216_115604_20261216_teacher_sms_v1`，`database.sql.gz` 74,495,430 B、SHA-256 `c55c2bff877df8ebc330cd72e615d3f046cf94a0017ce7674aca4a94328076b7`。执行 `sql/teacher_security_mobile_v1.sql` 新增两列与唯一索引并回读一致，未回填历史号码；环境文件写入 `TEACHER_SMS_ENABLED=true` 并由 `/proc/4121050/environ` 核验。
- **验收**：本机后端 9 项专项测试、后端打包与前端构建（115 项测试）通过；130 首页 `/` 与 `/prod-api/captchaImage` HTTP 200、首页/JAR 哈希一致、真实教师登录 `/getInfo`、`/teacher/security/status` 返回 enabled=true、平台更新接口 1.30.130/PUBLISHED；journal ERROR 0。证据见 `output/release-20261216-teacher-sms-130/online-verification.json`。
- **回退**：`scripts/deploy/deploy_teacher_sms_20261216_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261216_115604_20261216_teacher_sms_v1`，恢复 1.30.129 前后端配置与 `env.before`（关闭短信开关）并将 208 转 DRAFT，不整库回灌，新增两列与唯一索引保留。首次尝试的脚本校验缺陷与失败现场见[发布日志](RELEASE_LOG.md)。
- **待验证**：短信服务商鉴权、验证码独立随机生成及有效期内重复调用不复用、短信限额与日志脱敏未核实；真实短信绑定/换号/重置/旧设备失效/管理员解绑/选校/冷却整链路与全业务回归未补验。

## 2026-12-15 课堂安全与题库共享正式发布（1.30.129，前后端 + DDL）

- **发布**：130 前后端切至 `releases/20261215_classroom_security_v1`，JAR `9237a67d…c01b`、首页 `066fb494…6c6`，MainPID 4100019；产品更新 **207 / 1.30.129 / PUBLISHED**。
- **范围**：本节机位保护、E2 相同文件提醒、Python 题库共享与参考答案权限、学生密码恢复系统原逻辑、改密审计纠偏、教研分页修复；执行 `sql/classroom_seat_guard_duplicates_v1.sql` 新建 5 张表。
- **验证与回退**：真实教师接口与无头浏览器冒烟通过；回退恢复 1.30.128 前后端并将 207 转 DRAFT，新增表保留。详见[发布日志](RELEASE_LOG.md)与[交接](classroom-security-20261215/handoff.md)。

## 2026-12-14 区域抽测下载提速与防卡顿稳定性优化（正式 1.30.128，前后端，无 DDL）

- **发布**：130 前后端切至 `releases/20261214_county_exam_perf_resilience_v1`。JAR 108,448,807 B、SHA-256 `02bee841f92798208b7b8db23b32ec7ef0366e1aa741e46cd5da605c932b039b`；前端归档 43,493,320 B、842 文件、SHA-256 `b2c4171ffdaa1d410e697baf85d68559e692ae12a2eff16407e1a2da6123a045`，首页 `30d25c3ea9998aad2421b5c50dcc2494d4ff4c9d8decc0d2b3174d9337fcf2bd`。后端 MainPID 4052082、NRestarts 0、active/running；产品更新 **206/1.30.128/PUBLISHED**。
- **变更**：后端 `ResourceAccessService` 把 `selectStudentAnswerIdByResourceJson` 移至题目素材、区域抽测及免抽测等快速索引分支之后，且仅对 `.png`/`.jpg`/`.jpeg`/`.webp` 路径兜底；前端 `StudentLayout.vue` 与 `studentSession.js` 在 `/student/county-exam*` 暂停机位助手轮询；`countyExam.vue`、`countyExamSubmitHelpers.js` 与 `download.js` 增加下载防连点与“保留”提示、上传 30s 超时自动解锁、本地后缀预检（拦截 `.url`/`.txt`/无后缀）及关场自动刷新结束页。
- **验证**：后端定向 46 项 0 失败、打包通过；前端 `classroomRepair.test.js`（15/15）与 `npm run build:prod`（含 `test:county-exam` 10/10）通过；130 首页/验证码 HTTP 200、JAR/首页哈希一致、真实教师接口可见 `1.30.128/PUBLISHED`；真实下载场次 4 素材 `index_20261207091717A006.html`（783 B）跨网端到端耗时 151.2ms 且 `sys-error.log` 零新增 `select max(v.source_answer_id)` 慢 SQL。
- **SQL 与回退**：仅执行 `sql/platform_update_1_30_128_20261214.sql`，无 DDL。备份 `/data/backups/xueyeceping/20261214_222115_20261214_county_exam_perf_resilience_v1`，整库 73,013,627 B、SHA-256 `1484e5a4adb19b9c9d5069103d6484369e1b6c156dd0c4e0e8425e8a7fa1dec7`；回退入口 `scripts/deploy/deploy_county_exam_perf_resilience_130.py --mode rollback --backup-dir <上述备份目录>`。

## 2026-12-14 区域抽测评卷支持网页作品在线预览（正式 1.30.127，仅前端）

- **发布**：130 前端切至 `releases/20261214_county_exam_html_preview_v1/frontend`，首页 `6605887a9b7c4973169fca21bc093a2bf1abe920d591d053481e540ed3a60e34`；前端归档 43,495,945 B、842 文件、SHA-256 `254e400dbe4a9b0bf353d0b5cb4116fa3380c5c9c5b6ca35d654814bef5fc2ce`。后端仍为 `releases/20261208_password_lock_label_v1/ruoyi-admin.jar`，JAR 108,448,655 B、SHA-256 `e38cb0e418b61aaec774f06de0612b61ddf4aead6fe84e5e6059ac2484f92a79`，MainPID 3927356、NRestarts 0、active/running；产品更新 **205/1.30.127/PUBLISHED**。
- **变更**：区域抽测匿名评卷页 `grading.vue` 新增 `.html`/`.htm` 作品在线预览：通过鉴权下载接口按字节拉取原件（`countyExamHtmlPreview.js` 支持 UTF-8/BOM/GBK 解码与 2 MiB/二进制控制字符拦截），复用 `buildPracticalHtmlPreview` 注入严格 CSP，在无同源权限 `sandbox="allow-scripts"` iframe 中渲染「网页效果」，并支持「源码」切换与放大查看；保留原「下载原文件」按钮。
- **验证**：`npm run test:county-exam` 6/6 通过、`npm run build:prod` 全量门禁通过；130 首页与验证码 HTTP 200、首页哈希一致、新版 `grading-BCo-8hDa.js` HTTP 200 且含新预览标记；真实教师接口返回 `1.30.127/PUBLISHED`；journal ERROR 为 0。本次未用真实学生/评卷教师账号在 130 场次 4 上实操评卷，避免干扰下午模拟场次。
- **SQL 与回退**：仅执行 `sql/platform_update_1_30_127_20261214.sql`，无 DDL、无后端重启。备份 `/data/backups/xueyeceping/20261214_101307_20261214_county_exam_html_preview_v1`，整库 72,094,754 B、SHA-256 `67a489b80cd1371b6cca11e4d69a0d71fcb5a64dc1fec12db2661466f88adba7`；回退入口 `scripts/deploy/deploy_county_exam_html_preview_130.py --mode rollback --backup-dir <上述备份目录>`，恢复 1.30.126 前端并将 205 转 DRAFT。

## 2026-12-09 打字实时排行榜遮挡与布局优化（正式 1.30.126，仅前端）

- **发布**：130 前端切至 `releases/20261209_typing_rank_board_layout_v1/frontend`，首页 `d79076fe7140741963131d04210b647dc17bd1ef8005607a0d9eaabd76d5d501`；前端归档 43,491,086 B、841 文件、SHA-256 `0146f53d3833c72aaa023ab8e62e0b5ada59662712ca9aea72414c2f0ef97e00`。后端仍为 `releases/20261208_password_lock_label_v1/ruoyi-admin.jar`，JAR 108,448,655 B、SHA-256 `e38cb0e418b61aaec774f06de0612b61ddf4aead6fe84e5e6059ac2484f92a79`，MainPID 3927356、NRestarts 0、active/running；产品更新 **204/1.30.126/PUBLISHED**。
- **变更**：打字实时排行榜不再 `position: fixed` 悬浮遮挡按钮和其他页面，改为嵌入本道打字题左侧 `.typing-stats` 统计栏、`提交打字成绩` 按钮下方；普通文档流，只在对应打字题卡片内渲染。桌面内容宽约 159px，手机整行约 311px；展开高度 314/272/194/245px（1920×1080 / 1366×768 / 1024×600 / 390×844），折叠 26px，字号 8–12px；高度按视口封顶，矮屏和窄屏自动再压缩。
- **交互**：点击「开始练习」自动展开；手动交卷成功、时间到自动交卷或 `submitted=true` 后自动折叠；点击榜头可手动展开/收起，“我附近的对手”最多 5 行且本人必在列。
- **验证**：前端 `npm run build:prod` 通过；本机真实学生页模拟满榜测 1920×1080 / 1366×768 / 1024×600 / 390×844 四档，均在统计栏内、提交按钮下方，展开/手动收起/交卷后折叠均通过，与按钮/输入框/原文区重叠 0、横向溢出 0、脚本异常 0、5xx 0。130 发布后首页与验证码 HTTP 200、首页哈希一致、新版排行榜脚本可访问；真实教师浏览器首页无脚本异常和 5xx，教师接口可见 1.30.126/PUBLISHED；journal ERROR 无条目。
- **SQL 与回退**：仅执行 `sql/platform_update_1_30_126_20261209.sql`，无 DDL、无后端重启。备份 `/data/backups/xueyeceping/20261209_121243_20261209_typing_rank_board_layout_v1`，整库 70,446,402 B、SHA-256 `c1b04683219a0f719fa9589c0430b52380aff9fab571f88f8535acdcd67e0662`；回退入口 `scripts/deploy/deploy_typing_rank_board_layout_130.py --mode rollback --backup-dir <上述备份目录>`，恢复 1.30.125 前端并将 204 转 DRAFT，不重启后端、不整库回灌。
- **待验证**：真实教室整班同时打字的观感、投影 1280×720 和不同浏览器字体缩放；未用真实学生账号在 130 学生页做交卷实测，避免干扰课堂数据。

## 2026-12-08 密码锁定文案与开关显示优化（正式 1.30.125，前后端，无 DDL）

- **发布**：130 前后端切至 `releases/20261208_password_lock_label_v1`。JAR 108,448,655 B、SHA-256 `e38cb0e418b61aaec774f06de0612b61ddf4aead6fe84e5e6059ac2484f92a79`；前端归档 43,488,281 B、841 文件、SHA-256 `f1469f1e5b9bd1a220b657287f22e70eb781a09a3506b135ab45d7b76ffb0a43`，首页 `3ccaf6cddd1401ec723f86c78c00852c0497ee361b0de15085dd892d3bb10a2d`。后端 MainPID 3927356、NRestarts 0、active/running；产品更新 **203/PUBLISHED**。
- **变更**：表头“自助改密锁”改为“密码锁定”，悬浮提示“教师可限制学生修改密码”；开关内显示“开/关”，默认关；行内显示“学生可修改密码 / 学生不能修改密码”。确认框、成功提示、前端操作记录和后端审计原因统一为“开启密码锁定 / 关闭密码锁定”。自助改密权限、班级策略和风险审计逻辑未变。
- **验证**：后端 `PasswordSecurityServiceTest` 2 项通过；前端生产构建通过。真实教师 130 页面显示 11 个任教班级默认全部为“关”和“学生可修改密码”，悬浮提示、默认状态和平台更新 1.30.125 均已实测；未实际切换真实班级策略，避免影响学生。切换窗口 `21:08:20—21:08:40` 的 42 个 502 全在后端启动期，之后无新增，21:13 首页与验证码 200、journal ERROR 无条目。
- **SQL 与回退**：仅执行 `sql/platform_update_1_30_125_20261208.sql`，无数据库结构变更。备份 `/data/backups/xueyeceping/20261208_210553_20261208_password_lock_label_v1`，整库 70,125,051 B、SHA-256 `a01a39169690ac7d8b2b52d5484f85a72249a7a5f7ccaf57c2935b305c305a91`；回退入口 `scripts/deploy/deploy_password_lock_label_130.py --mode rollback --backup-dir <上述备份目录>`，恢复 1.30.124 并将 203 转 DRAFT。

## 2026-12-08 教师端密码安全、自由分组、教研排序与打字榜（正式 1.30.124，前后端 + 数据库/Nginx）

- **发布**：130 前后端已切至 `releases/20261208_password_typing_rank_v1`。JAR 108,448,650 B、SHA-256 `0b6103d883e7a83f327dfaaf199b2538d2040af83b17781210a3f63d3a5df912`；前端归档 43,491,527 B、841 文件、SHA-256 `1b454b2ac50ead066488608bbc833a1408aeeda866067e4eb444e2d4366e058b`，首页 `142bb12bf3342f290384ff770c75c54b78305e3cc85bb36a2d6cb9c30a5d7fd7`。后端 MainPID 3925343、NRestarts 0、active/running；产品更新 **202/PUBLISHED**。专题见[任务与证据](password-security-typing-rank-20261208/tasks.md)。
- **密码安全**：行政班自助改密锁按“学校 + 入学年份 + 班号”生效，默认不锁；锁开启后学生入口隐藏且后端拒绝自助改密，教师/拓展班重置不受影响。拓展班负责人可在成员管理单人重置成员为 `123456`，清失败次数并踢旧会话。自助改密、教师重置、拓展班重置和锁开关均写审计；同校 10 分钟内同一机位设备或同一可信来源 IP 成功影响至少 2 名学生时生成风险事件，教师首页与班级管理可见。
- **IP 真源**：审计保存 `request_ip`、`direct_ip`、`proxy_trusted` 和可用机位快照；只有直连地址是本机反代时才信任 `X-Real-IP/X-Forwarded-For`，防止学生伪造来源。生产 Nginx 已配置：
  `proxy_set_header X-Real-IP $remote_addr;`
  `proxy_set_header X-Forwarded-For $remote_addr;`
- **教研与分组**：主题和课程资源置顶优先，其后按 `create_time DESC`；回复、下载和最后活动时间不再影响普通排序。课堂分组支持按每组人数或组数生成、空组、新增组和删除组；至少 1 组、最多等于学生数，保存仍要求全员不重不漏。
- **打字**：正式交卷后写 `biz_typing_submit_record`，按同学生、同题、同题面内容哈希比较历史最高；首轮显示个人基准，次轮显示快慢差。实时榜用 Redis（TTL 12 小时）聚合当前课当前班，学生每 5 秒上报，只返回前三、自己附近和预估标记；普通课默认开启，教师可按课关闭，正式交卷覆盖正式成绩。
- **验证**：后端定向 **32 项 / 0 失败 / 0 错误 / 0 跳过**，`BUILD SUCCESS`；后端打包与前端生产构建通过；本机已完成拓展班重置、旧 Token 401、改密锁、风险提示、42 人 9 组增删、教研顺序、打字历史对比和实时榜的浏览器验证，页面脚本错误 0。130 真实教师冒烟显示 11 个班级锁默认未锁、拓展班 30 个重置按钮、教研 10 条置顶优先且组内创建时间降序、课堂 8→9→8 组增删，HTTP 500 和页面异常均为 0；未跑后端全量回归。
- **迁移与备份**：本机库 `xueyeceping_server_20260729` 与正式库均已执行 `sql/student_password_security_v1.sql` 与 `sql/typing_rank_history_v1.sql`，四张密码安全表、`biz_typing_submit_record` 和 `biz_lesson_assignment.typing_rank_enabled` 已回读存在。正式备份 `/data/backups/xueyeceping/20261208_201612_20261208_password_typing_rank_v1`，整库 70,125,990 B、SHA-256 `807ed858f173b69df99de36cb46b571b8b887aecbf15510fe82ecf4e77744e72`。
- **清理**：本轮分组方案、拓展班、教研主题、测试答卷、打字历史、密码审计/风险/已读/锁策略、Redis 实时榜键和测试数据均已按精确 ID 清理；两名测试学生密码恢复为 `123456`，含 Token 的浏览器 storage state 已删除。临时 `8081` 后端、`5174` Vite 和测试用 LibreOffice 已停止，`8080` 未触碰。

## 2026-12-08 智能学伴全校全 8 册同源反代上线（正式 1.30.123，前后端 + Nginx/学伴）

- **发布**：130 前后端切至 `releases/20261208_companion_proxy_v1`。JAR 108,408,751 B、SHA-256 `702aeca5df23de0b0c7ce3a4d6fd06fc558692310ae363b2f2e7f4d3f6b8d135`；前端归档 43,473,030 B / 841 文件、SHA-256 `323693f894e4fa0257021fda1a803fb7fa2f0c13b5c2621fdeb793c17f01bb41`，首页 `a9aed2332c34d1e1c35a57959ae11249ff86c92b06e06c8d535c9598f92eaa1d`。后端 MainPID 3912947、NRestarts 0、active/running。
- **同源反代与子路径**：130 Nginx 80 端口增加 `/zhinengxueban/`（→ `127.0.0.1:8320/`）与 `/zhinengxueban-class/`（→ `127.0.0.1:8321/`），彻底解决信息中心未放行 3020/3021 端口的问题。学伴 `server.js` 注入 `BASE_PATH` 路径前缀适配，平台后端 `StudyCompanionService`/`StudyCompanionProbe` 支持子路径基地址。
- **全校全 8 册与前端改造**：130 外置 `application.yml` 开启 `all-schools-preview: true`、`all-primary-lessons: true`、`student-direct-preview: true`。书架小学分区新增同级「小学信息智能学伴」卡片；阅读器顶部改为「打开本课智能学伴 / 打开本册智能学伴」主按钮；教师首页小学课程卡片「教材」下方新增「学伴」按钮（未绑定提示跳转课程设计）；学生端绑有小学教材课次时顶部直接显示「打开智能学伴」（走自主学习预览模式）。
- **测试与线上实测**：后端学伴专项 **17 项通过**；`npm run build:prod` 与后端打包通过；真实教师接口 `/business/companion/catalog` 返回小学 8 册各 18 课；Playwright 实测 `/zhinengxueban/`、`/zhinengxueban/5a/?guest=1&lesson=14`、书架小学卡片及阅读器按钮均正常，页面异常 0、失败请求 0；journal ERROR 0。
- **备份与回退**：数据库备份 `/data/backups/xueyeceping/20261208_131020_20261208_companion_proxy_v1`（69,170,118 B，SHA-256 `b604e1bcc8a48a0fac99c26f468d59d2cf5027957ab5ce3454b3f34b44abb58c`）；Nginx/systemd/server.js/application.yml 备份在 130 `/data/backups/companion_proxy_20261208/`。回退：`python -X utf8 scripts/deploy/deploy_companion_proxy_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261208_131020_20261208_companion_proxy_v1`，恢复 1.30.122 并将 201 转 DRAFT。
- **待补充验证**：小学教师首页「学伴」按钮（已绑定/未绑定跳转课程设计）和真实小学学生账号顶部「打开智能学伴」点击待实际教学抽检。

## 2026-12-07 智能学伴试点启用与回归修复（正式 1.30.122，前后端）

- **发布**：130 前后端切至 `releases/20261207_companion_pilot_fix_v1`。JAR 108,407,357 B、SHA-256 `0f69af30c9d80ab53a33f01ef817a03133c5929a0948d2462a879c95419aceb9`；前端归档 43,470,196 B / 841 文件、SHA-256 `8888c6cf6d615c20ac55329b8cd5e6c9e4b7fdb1f6fb9c7ef5d621daa16a60eb`，首页 `a26ddb7f52c435e8c2a00d878a50cf948d1b11b5a361a1259b4db57a05ad97e3`。后端 MainPID 3893248、NRestarts 0、active/running。
- **学伴空册修复**：`StudyCompanionService.catalog()` 不再返回未映射、无课次的教材册；书架只有有完整映射的册显示“学伴”按钮。当前五上 5a 册 18 个课次接通，book 5 只显示 1 个学伴按钮。
- **区域抽测修复**：`countyExam.vue` 改为服务器答案优先，旧本机草稿只补服务器尚未作答的题，不再覆盖服务器已保存答案；新增 `test:county-exam` 并纳入生产构建门禁。
- **试点配置**：大目湾实验学校 2022 级 506 班已启用，当前在用学生 44 人；绑定 `lessonId=991204`、五上第 14 课《模型的建立》。默认配置仍关闭，只对该试点学校、学年、班级和已映射课次显示入口；其他学校、未映射课次和 66 号座位保持排除。
- **实例隔离**：备课预览 `127.0.0.1:8320`（Nginx 3020，MainPID 3891625），课堂 `127.0.0.1:8321`（Nginx 3021，MainPID 3891622）；两实例独立数据目录、均 active/running、NRestarts 0，不使用平台单点登录。教师口令只在本机私密文件，文档/日志/截图不得回显。
- **测试**：后端学伴与区域抽测专项 **63 项通过**；`ruoyi-business` 全量 **1238 通过、0 失败、0 错误、4 跳过**；前端 `npm run build:prod` 全部门禁和 Vite 构建通过；后端打包成功。
- **真实浏览器**：正式平台教师 Cookie 连接真实 3020/3021。书架只有 book 5 显示“学伴”（按钮数 1）；阅读器“本课备课预览 / 本册导航 / 学伴看板”正常并打开 `3020/5a/?guest=1&lesson=14`；课堂监控打开 `3021/teacher.html` 并显示 506 班、五上第 14 课；教师页真实口令登录成功，后台数据加载完成，游客预览呈现第 14 课。页面脚本异常 0、5xx 0，截图在 `output/companion-20261207/browser/`。
- **双实例与占用**：预览实例和课堂实例可同时开同一课次且互不影响；课堂实例占用时平台拒绝重复进入并提示“学伴正在供506班使用，请返回原上课标签页或等当前课堂结束”。测试后两实例活动课堂均已清空。验证见 `output/companion-20261207/isolation_verify_130.py`。
- **线上日志**：`xueyeceping-130`、`companion-preview`、`companion-classroom` journal ERROR 均为 0；31 个 502 全在 20:29:19—20:29:37 后端启动窗口；`20:31:18` 后 1817 次请求 5xx 为 0。
- **备份与回退**：`/data/backups/xueyeceping/20261207_202549_20261207_companion_pilot_fix_v1`，整库 68,825,486 B、SHA-256 `ad3dddd610aa9969ee822c10a82ec87c3e47dcf95668a24337e832e5292b14da`。回退：`python -X utf8 scripts/deploy/deploy_companion_pilot_fix_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261207_202549_20261207_companion_pilot_fix_v1`，恢复上一版并将 200 转 DRAFT，不整库回灌。
- **安全收口（2026-12-08）**：外置 `application.yml` 权限已由 0664 收紧为 0640，平台仍 active、MainPID 3893248 未变、验证码 200。本机教师口令和 506 名单 ACL 已改为仅当前用户、Administrators、SYSTEM。回滚拆为三步：先恢复 1.30.121 代码，再执行 `scripts/deploy/deploy_companion_pilot_130.py disable-platform` 隐藏入口，最后按需 `rollback-runtime` 关闭 3020/3021。
- **仍待验证**：真实学生机、真实机房 NAT/座位识别、奖励语音与作品预览全链路、全 144 课映射。当前只对 506 班与已核验课次开放；未提交 Git、未推送。

## 今日其他正式版本

| 版本 | 状态与主要改动 |
| --- | --- |
| 1.30.121 | 学伴平台入口与独立实例/无单点登录边界上线；当时默认关闭、未配置试点。现已被 1.30.122 的完整制品取代。产品更新 199/PUBLISHED。 |
| 1.30.120 | 修复导学单跨模板旧草稿恢复错归属；5 项测试、批改刷新 14 项与生产构建通过。产品更新 198/PUBLISHED，机房跨模板草稿点击仍待人工复验。 |
| 1.30.119 | 全屏批改确认框和退回提示改挂当前全屏元素；批改专项 20/20 通过。产品更新 197/PUBLISHED，全屏按钮待机房实点复验。 |
| 1.30.118 | 修复旧草稿新建导学单误更新原模板并反复 CAS 冲突；正式站用黄老师账号隔离复验，只发 1 次 POST，原模板内容未变。产品更新 196/PUBLISHED。 |
| 1.30.117 | 区域抽测支持 HTML/HTM 作品、私有素材鉴权下载和一位小数评分；执行 `sql/county_exam_decimal_grade_v1.sql`。产品更新 195/PUBLISHED，正式场次 4 仍为草稿。 |

## 近期稳定能力

- 1.30.116 修复选择、判断、打字题答卷向 `normalized_retry_count` 写 NULL 导致暂存、交卷、补交、关场失败；线上真实班级混合卷全流程仍待演练。
- 1.30.115 修复本机 Pyodide 执行末尾无换行输出丢失；教师批改页实测通过，学生做题页和 Python 刷题页复用同一 worker 但未单独浏览器复验。
- 1.30.114 上线课堂学号主身份、拓展课 Python 学情、题库引用与学生历史成绩分母；真实拓展班入口、机位助手 IP/分组视图、跨教师公开题引用和学生历史成绩弹窗仍需目标环境补验。
- 1.30.113 拆分教研活动课堂反思/活动纪实/课程资源入口并修复附件残留；历史存量课程资源归属待用户确认。
- 更早的发布、精确哈希、备份与回退见[发布日志](RELEASE_LOG.md)和[修复前完整归档](PROJECT_HISTORY_20261111_before_13096.md)。

## 稳定业务边界

- 后端 `RuoYi-Vue/` 为 Java8/RuoYi/Spring Boot/MyBatis；唯一维护前端 `RuoYi-Vue3/` 为 Vue3/Vite/Element Plus；不改旧 Vue2。
- 服务端权限与数据范围是最终边界。历史学生可能没有 `sys_role` 学生角色，学生入口按 `studentSs.isStudent()` 含 `biz_student` 档案兜底，不能退回严格角色判断。
- 班级推进后旧课学生写入立即拒绝；教师退回和学生重交只限当前课，旧作品和成绩仍可查看批改。
- 普通课已有作答班级按 `(lesson_id, dept_id, entry_year, class_code)` 稳定绑定原题集，换题后历史作业、成绩和统计继续按原题；未开始班跟随新模板，当前有作答班须先推进/解除才能换题。
- 文件作品已有 0 分或非零分可自主重交；暂存、取消、失败保留旧作旧分，成功同事务归档旧版并转待批。流程图有正式分仍须退回；AI 建议须教师采用才写正式成绩。
- Python 正式判题事实取 `SUBMIT`、非空 score、已知终态，排序 `score DESC, judged_at DESC, submission_id DESC`；代码、分数和用例指标同源，同分采用最新代码。
- Python 学生提交保存系统参考分，课程答案 score 保持 NULL 待教师确认；已评分代码版本不随重交静默替换。无答案行可事务内补建再加锁；人工/批量评分复核页面快照、当前最高分及退回状态。
- 答案/版本指针、成绩与课堂状态需事务一致；推送提交后发、REST 校准。在线 Presence 与提交/评分是不同事实；独立 Python 练习不写课程答案、成绩或推进。
- 21 天操作题期限按当前有效操作提交的学生去重达半班起算，历史期限不自动重算；本轮不改变期限业务口径。
- 普通课已批操作、打字和理论可计已知分；NULL 待批不冒充 0，未提交排除均分但保留全体排名，展示与导出同口径。
- 拓展班保留行政班，每学生最多一个活跃拓展班；课时/题单冻结名单不因移出缩历史。负责人限 teacher 或当前校 admin，常规入口拒绝非 regular/legacy 课。座位号班内唯一、成员表可空，旧历史学号保留作学籍字段，拓展课 UI 以座位号为准。
- 密码锁定（内部语义为行政班自助改密锁）按行政班共享，默认不锁；开启后前后端同时拒绝自助改密，教师重置和拓展班成员重置不受影响。拓展班重置统一为 `123456`、清失败次数、踢旧会话并写审计，不保存任何密码或 Token。
- 改密风险只由学生自助改密成功触发：同校 10 分钟内同一机位设备或同一可信来源 IP 影响至少 2 名不同学生才生成事件。审计以业务库为真源，同时保留直连 IP、可信代理标记和可用机位快照；无设备时不能伪造设备归因。
- 课堂分组允许空组和自由组数，但至少 1 组、最多等于学生数，保存仍要求全员不重不漏；分组方案与座位布局分离。教研列表置顶优先后按创建时间降序，回复/下载/最后活动不压过新内容。
- 打字历史只在正式交卷后写库并只从上线后积累；实时榜是 Redis 短时激励数据，不是成绩真源，正式交卷覆盖预估，辅助链路异常不得影响交卷。
- 课堂监控学生身份以学号为主，机位名/IP 只作辅助定位；拓展课 Python 学情显示当前成员表座位号，不伪造历史座位快照。
- 题库引用只生成当前教师的新题；他人公开 Python 题不复制隐藏测试点和参考代码，画程规则重新生成并恢复默认权限。
- 教材页图限教师侧或当前课绑定学生，教师侧资源/课标/PDF 学生不可读；原图和课例不放无鉴权 profile。HTML 课例独立 CSP 沙箱且无 `allow-same-origin`。
- 智能学伴是外部独立应用：平台只从后端配置根地址跳转，备课预览与课堂使用不同实例；不并库、不传平台 Token/管理员口令/学生姓名学号、不自动开关课堂。默认关闭，只显示已验收映射课次；当前 506 试点按外置配置启用。
- 通用 `/profile` 资源：头像对已登录用户可读；教研活动图片限管理员/教师/教研员，学生不可读；题库、区域抽测、答案和附件仍按业务归属校验；其它无归属通用上传仍只管理员可读。
- TXT/HTML ≤2 MiB、显式允许后上传；压缩包只下载不解压，不进入 Office 或 AI 图片评分。作品本人访问仍需归属验证。
- 课例评价含 teacher 即可写（兼 researcher 允许），纯管理员/教研员/学生不写；理由 null 保留、空串清空、撤票清空，身份不随匿名理由返回。
- 教师 AI Key 按教师/厂商加密，任务冻结厂商模型价格；未知价格不能按 0 估价，接口通过不代表真实评分准确。

## 本机与正式运维

- 默认本机后端 8080、前端 80；启动必须显式 `-Dserver.port=8080`，教材需 `TEXTBOOK_ROOT=output/textbook-pack-20261029/pages`，入口优先复用 scripts。
- 本机库 `xueyeceping_server_20260729`；监管/免抽测本机基线不代表 130 具备相同表列。课程打字时长列已于 2026-11-17 上线 130，覆盖初始 0 条；2026-12-01 本机已补教研公开分享四列幂等迁移，详见 AGENTS.md 3.5。
- 2026-12-08 本机与 130 正式库均已执行密码安全四表与打字历史/实时榜两脚本，见上方备份与 SHA-256。生产 Nginx 已配置可信转发头；真实机房 NAT、多级代理和机位助手来源仍需现场核验，不能把本机结果直接外推。
- 指定 Maven 测试加 `-DforkCount=0 -Dsurefire.failIfNoSpecifiedTests=false`；配置/资源改动打包使用 `clean`。当前 Git Bash 可用，旧环境“Bash 不可用”记录不套用。
- 130 API 3009、站点 80，经 123 跳板；123 为旧 Windows/NSSM 栈，禁止混用发布命令。凭据只在 `secrets.local` 或环境，禁止日志/截图/文档/提交泄露。
- 130 外置配置依赖 `20261008_seat_install_v1/config`，新 release 工作目录须可写 `logs`/MQTT；不删除该依赖 release，不删旧 release 和备份。
- `shared/textbook/cases` 仍依赖 `20261107_teaching_resources_v1/resources/cases`，不得替换/删除；私有题图目录 `/data/upload-question-images` 须保持鉴权和持久化。
- 备份必须完整并校验 SHA-256，新 release 独立落位；基线漂移停止核查，失败立即回滚。成功需 `RELEASE_LOG` 登记、产品更新 `PUBLISHED`、真实教师接口可见。
- 本地 Git 提交只暂存相关文件，不 `git add -A`，不 push；本轮正式发布使用当前工作区制品，未提交 Git、未推送。后续提交保留用户指定 Co-Authored-By 尾注。

## 未闭环风险与待决策

1. **智能学伴试点**：真实学生机、真实机房 NAT/座位识别、奖励语音/作品预览全链路和全 144 课映射仍未验证。异常时先用 1.30.122 发布脚本回退代码；若要立即隐藏入口，须另行移除 `companion` 外置配置并重启平台；若要关闭外部实例，再执行 `deploy_companion_pilot_130.py rollback-runtime`。不要混成一步，也不要把未映射课次或非试点班放开。
2. **21 天期限与纯 Python 提交**：未建答案行导致补批中途锁定、监管/免抽测/首页漏计纯判题提交，属于期限计算业务规则，待用户/教研决策。
3. **学生转班后的期限与题集归属**：按提交时班级还是当前班级，待决策；当前答案表缺少提交时班级字段，转班后回看旧班题集仍受现有模型限制。
4. 真实机房 45/50 人 Judge0 并发、旧浏览器/低配设备、Safari/Firefox/iOS 仍缺完整运行证据；提交班级桶 180 秒 TTL 在超长判题可能短暂低估并发。F09 取消后模型抛异常的失败事件仍记 FAILED（数据库结果已丢弃，仅事件文案未区分）；F12 提交刚入库即被取消的极端路径仍可能把课堂任务标成已提交。以上均非阻断，未在真实环境复现。
5. 保留既定边界：`lesson_scope NULL`、提交锁认主、8 许可容量、刷题无限流、理论重做原子性；AI 暂停取消 PROCESSING 扩展、导学单、免抽测唯一键、清理孤儿、物联/DataLab 权限不顺手修改。
6. 跨校教师首页第二学校缺课需权限专题；账号 651666 跨校监控、旧 50 班映射与冻结、机位同传和真实 250 机验证仍待补。
7. 固定 A4 截底、Linux 字体分页、历史空作品和旧数据/课程时间归属冲突未治理，不用当前日期伪造历史时间。
8. Excel 图片专用列 v3 已随 1.30.108 上线；真实 WPS/Excel 不同版本样本、整班导入、TEMP 七天清理仍待验。
9. 课程级打字时长与流程图答案预览已随 1.30.102 上线；生产尚未实际保存课程覆盖值、验证学生读取该覆盖值或完成浏览器 UI 验收。详细证据见[专题](course-resource-selection-20261116/tasks.md)。
10. **密码安全与打字榜（已随 1.30.131 上线，真实课堂待复验）**：130 已升级至 `1.30.131`（含打字同分更快择优、自主重打保底+超越更新、交卷防倒灌、重做清榜与拼音模式对比度优化），尚未在真实学生课堂浏览器复验重打升速上榜与多题展示。专题见[任务](password-security-typing-rank-20261208/tasks.md)与[ADR-002](password-security-typing-rank-20261208/ADR-002-typing-history-and-realtime-rank.md)。
11. **1.30.129 课堂安全与题库共享 + 1.30.131 机位全链路锁死收口（已上线，待机房实测）**：130 已包含完整锁定态顶部收口、子路由防绕过、改资料/头像与子模块 `423` 拦截及助手认领自动重检；真实机房学生浏览器锁定态与助手认领仍待现场试点闭环。专题见[任务](classroom-security-20261215/tasks.md)与[设计](classroom-security-20261215/design.md)。
12. **系统诊断 5 项性能优化（已随 1.30.131 上线，零 DDL）**：上线后实测 `/monitor/diagnosis/summary` `attachmentExhaustedCount` 已由 64 降至 10、`countyRecoverableCount` 降至 0、`recoverableTotalCount` 由 70 降至 13；真实高峰下页图慢 SQL 消除、全班改密提速（前 125 分钟保留单次兜底扫）及 `selectClassMetrics` 降频仍待继续观察诊断中心看板。

## 接管入口

按 `AGENTS.md` → 本文 → [架构索引](../docs/architecture/INDEX.md) → 任务相关专题读取。历史 `context.md` 只按需关键词查证；AOCI 已卸载，不恢复。源码及现场可复核证据优先；文档只写已验证事实，未实测明确标注。详细测试、发布、哈希放专题和[发布日志](RELEASE_LOG.md)。
