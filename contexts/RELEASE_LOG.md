# AI 发布登记单（Agent Release Log）

## 2026-12-23 · 1.30.134 班级题集稳定绑定、三表题库导入与情境选择题随机出题（前后端 + 2 份 DDL）

- 130 前后端切至 `releases/20261223_question_context_binding_v1`。JAR 108,564,254 B、SHA-256 `a475fe18e15fb50effb70a1e0bd4a930c685ecc95c80d621eeae718958f3a0d3`；前端归档 43,532,561 B、845 文件、SHA-256 `231433c20b14ba8d012006672f96eb8de77c3ac0c83930dd7aeb5eac42770b8e`，首页 `f5a7153a2949b2ad4157bfa4ed5e6a176b7bd3a7e4892172569bc694ed246b08`。后端 MainPID 191970、NRestarts 0、active/running；产品更新 **212 / 1.30.134 / PUBLISHED**，真实教师接口可见。
- **变更**：
  1. **班级题集稳定绑定**：按 `(lesson_id, dept_id, entry_year, class_code)` 保存 `biz_lesson_class_question`；已有作答/作品/Python 提交的班级锁定原题集，换题后历史班作业批改与成绩继续按原题，未开始班跟随模板，当前有作答班禁止直接换题；
  2. **三 Sheet 题库导入与判断题配图**：Excel 导入模板与导出拆分为「选择 / 判断 / 打字 / 填写说明」4 个工作表（向下兼容旧单表模板），打字 Sheet 补全「打字时长(分钟,留空自动算) / 第几课 / 年级 / 学期 / 是否公开」并附示例数据，开放判断题题干配图（最多 3 张，拦截选项图）；
  3. **轻量情境分组绑定与随机出题**：新增 `biz_question_context` 与两层编号隔离（Excel 内 `S1` 仅作同表分组暗号，入库生成全局唯一 `context_id`，防漏改组号报错），支持题库批量绑定/编辑共用情境、课程/抽测整组联动选入与移除、普通课与区域抽测随机排序不拆散及模式 2 区分抽取普通单题与同分情境组（0=全部必考），学生端用统一情境卡片包裹同组小题。
- **备份与迁移**：发布前线上零活跃门禁全零通过（`county_open=0`、`answer5=0`、`checkin10=0`、`judging=0`、`ai=0`）。前导整库备份 `/data/backups/xueyeceping/20261223_182400_20261223_question_context_binding_v1`（`database.sql.gz` 80,250,633 B、SHA-256 `6cb285a0f412843293e9daad566e5060abe94c2915863354aa3c833cf7fe2f24`）。依次执行 `sql/lesson_class_question_binding_v1.sql`、`sql/question_context_binding_v1.sql`（两份均幂等，新增表与列回读校验通过）及 `sql/platform_update_1_30_134_20261223.sql`。
- **测试与验收**：本机后端定向回归 132 项（0 失败）、前端 `questionGroupShuffle.test.js`（4/4）与 `npm run build:prod` 通过；130 线上首页与验证码 HTTP 200、首页/JAR 哈希一致、`TEACHER_SMS_ENABLED=true` 保留、`journalctl` 近 5 分钟 ERROR 0；真实教师登录可见 `1.30.134 / PUBLISHED`、题库列表接口 200（`total=2169`）、下载模板接口返回有效 4 Sheet `.xlsx`。证据见 `output/release-20261223-question-context-binding-130/online-verification.json`。
- **回退与待验证**：回退入口：`C:\Users\PC\AppData\Local\Programs\Python\Python310\python.exe -X utf8 scripts/deploy/deploy_question_context_binding_20261223_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261223_182400_20261223_question_context_binding_v1`，恢复 `1.30.133` 前后端配置并将 `212` 转 `DRAFT`，不整库回灌（新增表列保留）。发布入口 `scripts/deploy/deploy_question_context_binding_20261223_130.py`，验收入口 `scripts/deploy/verify_question_context_binding_20261223_130.py`。真实课堂导入 4 Sheet 模板、绑定情境与学生作答随机抽题待现场使用验证；未提交 Git、未推送。

## 2026-12-18 · 1.30.133 机位保护只锁有内网 IP 的电脑与打字输入防覆盖修复（前后端，无 DDL）

- 130 前后端切至 `releases/20261218_seat_guard_typing_v1`。JAR 108,512,911 B、SHA-256 `4b02a412f317a53603bd1bac66c2de4c2833c59a107a15b7d94fac7e1b3ebbda`；前端归档 43,520,963 B、842 文件、SHA-256 `922f2ce6ea16152fca2086cb19aa273c75421c09b92b00d23da55a3c3312695a`，首页 `a3a920cb6195f86484c92bfcd240965ec4df306ee87268a52ee7076fc619f31d`。后端 MainPID 22406、NRestarts 0、active/running；产品更新 **211 / 1.30.133 / PUBLISHED**，真实教师接口可见。
- **变更**：
  1. `ClassroomGuardService.evaluate()` 只有本机助手报出私网内网 IPv4 时才按冻结名单比对设备；拿不到内网 IP（没装助手、助手离线、未关联）一律放行并返回 `ipObserved`，不再出现“没装助手就永远进不去”；
  2. `SeatHelperService` 心跳 `live:` 与学生卡片 `student:` 有效期 75/90 秒 → 180 秒，`SeatHelperPairService` 配对领取结果 `pair-result:` 120 秒 → 300 秒，修复“密钥轮换后助手没领到就永久失联”；
  3. 前端 `RuoYi-Vue3/src/views/student/index.vue`：已提交题目在输入框已有内容时不再被服务端“历史最佳”旧答案覆盖（即“打了一行突然被删半行”），题目原文取不到时不再按长度自动交卷。
- **备份与门禁**：发布前只读核对线上基线为 1.30.132（首页/JAR 哈希一致、active/running、NRestarts 0），`county_open=0`；因用户明确要求“现在发布”，且当时确有真实课堂（近 5 分钟 171 次提交、近 30 分钟 185 名学生），按 `--allow-activity` 带活动发布，后端重启窗口约数十秒。发布前整库备份 `/data/backups/xueyeceping/20261218_113844_20261218_seat_guard_typing_v1`，`database.sql.gz` 76,381,454 B、SHA-256 `8c8650dbb51886ab618f65d3d605702dfa95bb84ada89b9a6d16cbff5291d7a5`；无 DDL，仅执行 `sql/platform_update_1_30_133_20261218.sql`。
- **测试与验收**：本机后端 `mvn -pl ruoyi-admin -am clean package -DforkCount=0` 通过（业务模块 1318 项 0 失败 4 跳过、`ruoyi-admin` 53 项 0 失败 2 跳过），机位保护定向 61 项 0 失败；前端 `npm run test:typing-rank` 8 项与 `npm run build:prod` 退出码 0；制品校验确认新 JAR 含 `ipObserved` 与 180/300 秒常量、新前端含两处打字修复结构特征。130 上线后首页与验证码 HTTP 200、首页/JAR 哈希一致、`journalctl` 近 5 分钟 ERROR 0、真实教师接口可见 `1.30.133 / PUBLISHED`；线上 `biz_lesson_seat_access_log` 在切换后 0 条新拦截（今日 09:29 那批“无内网 IP 被拦”正是本次修复对象）。证据见 `output/release-20261218-seat-guard-typing-130/online-verification.json`。
- **回退与待验证**：回退入口：`python -X utf8 scripts/deploy/deploy_seat_guard_typing_20261218_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261218_113844_20261218_seat_guard_typing_v1`，恢复 `1.30.132` 前后端配置并将 `211` 转 `DRAFT`，不整库回灌。发布入口 `scripts/deploy/deploy_seat_guard_typing_20261218_130.py`，验收入口 `scripts/deploy/verify_seat_guard_typing_20261218_130.py`。待现场验证：真实机房“助手离线/没装助手”的学生不再被锁（隔离测试学生账号已不可登录，未做线上学生冒烟）；退出机位助手即可绕过本节锁定；机位助手客户端心跳健壮性（失败不重试、与取票共用锁、配对期间停发心跳）未改，需重新打包分发；505 机房改名遗留 5 台设备仍挂旧机房名；未提交 Git、未推送。

## 2026-12-17 · 1.30.132 机房会话隔离、写操作重登提醒与打字防丢草稿（前后端，无 DDL）

- 130 前后端切至 `releases/20261217_session_typing_draft_v1`。JAR 108,512,800 B、SHA-256 `ff3c5ad629c5dda3c9c4fbf4f1f91bbf53412da3632c0dc1302a2f5d6e42a0ec`；前端归档 43,523,824 B、842 文件、SHA-256 `29fd0e141acdef13bad5628145c8649404096823b3fb1602b2cd8f23ad151f00`，首页 `7aee663e12bc98bf5bc7a843746854d37218fee8fa92675b3d70d6693bf75f45`。后端 MainPID 5965、NRestarts 0、active/running；产品更新 **210 / 1.30.132 / PUBLISHED**，真实教师接口可见。
- **变更**：
  1. 彻底取消基于 `X-Login-Client` 的跨机 Token UUID 复用（前端同步清理旧 `platform-login-client` 缓存），避免同传机房共享浏览器编号导致他机退出误杀正在上课机器的会话；将活跃令牌滑动续期阈值配置为 `token.refreshThreshold: 60`（校验 `1 <= refreshThreshold < expireTime`），配合 Redis `login_token_refresh_lock:` 60 秒短租约抑制并发重复续期；
  2. 前端 `session.js`/`request.js` 对写操作（POST/PUT/DELETE/PATCH）与下载 401 传 `forcePrompt: true`，绕过“留在当前页”静音开关强提醒重登；独立抽出 `practicalUploadAuth.js`，覆盖操作题 `el-upload` 的 HTTP 401、返回体 `code === 401` 与异常 JSON 401；
  3. 常规课打字题接入按学生账号、课程、题目与重做轮次隔离的 `localStorage` 草稿（`typingLocalDraft.js`），服务端已提交记录优先防竞态、单调递增计时（单次宽限 45s、每轮最多 2 次、累计上限 90s）防刷分，交卷撞掉线重登后进入只读待补交态一键补交；区域抽测页同步区分 401 失效提示。
- **备份与门禁**：发布前门禁全零通过（`county_open=0`、`answer5=0`、`checkin10=0`、`judging=0`、`ai=0`）。发布前整库备份 `/data/backups/xueyeceping/20261217_182225_20261217_session_typing_draft_v1`，`database.sql.gz` 76,153,953 B、SHA-256 `3183eb8c2060569f7d0e203eaa7ba14a51a38b287a072c18f7ca0704f6f3f2ca`；无 DDL，仅执行 `sql/platform_update_1_30_132_20261217.sql`。
- **测试与验收**：本机后端定向 17 项、前端专项及 `npm run build:prod`（含 `verify_frontend_release.mjs`）全过，后端全量 `clean package` 与新旧 JAR 逐类比对（`REMOVED=0 / ADDED=0 / MODIFIED=3`，仅 `application.yml`、`CacheConstants.class`、`TokenService.class`）通过。130 上线后首页与验证码 HTTP 200、首页/JAR 哈希一致、`/proc/5965/environ` 保留 `TEACHER_SMS_ENABLED=true`、`journalctl` 近 5 分钟 ERROR 为 0；真实教师账号实测携带相同 `X-Login-Client` 连续两次登录获得独立 Token 且第二端 `/logout` 后第一端 `/getInfo` 仍 200 正常，`/teacher/security/status` 与 `platform-update/list` 均 200 且可见 `1.30.132 / PUBLISHED`。证据见 `output/release-20261217-session-typing-draft-130/online-verification.json`。
- **回退与待验证**：回退入口：`C:\Users\PC\AppData\Local\Programs\Python\Python310\python.exe scripts/deploy/deploy_session_typing_draft_20261217_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261217_182225_20261217_session_typing_draft_v1`，恢复 `1.30.131` 前后端配置并将 `210` 转 `DRAFT`，不整库回灌。发布入口 `scripts/deploy/deploy_session_typing_draft_20261217_130.py`，验收入口 `scripts/deploy/verify_session_typing_draft_20261217_130.py`。真实课堂学生掉线后打字草稿恢复补交及操作题上传遇 401 弹窗仍待现场教学观察；未提交 Git、未推送。

## 2026-12-17 · 1.30.131 机位锁定收口、打字重打排行与系统诊断性能优化（前后端，无 DDL）

- 130 前后端切至 `releases/20261217_seat_typing_perf_v1`。JAR 108,512,193 B、SHA-256 `dcd89eeea331b2162a5f6d71fa8df605315b01b2ddd4baeb7ef2bc4a76fb635b`；前端归档 43,515,752 B、842 文件、SHA-256 `663322f8d546c4ad21d7ce1cb57106ca004008b8bfe3137e6cfe3eac9cc3feb1`，首页 `f5dea681db74177732bb050e20516249a939f878545a905b6a9cccac48569eeb`。后端 MainPID 3291、NRestarts 0、active/running；产品更新 **209 / 1.30.131 / PUBLISHED**，真实教师接口可见。
- **变更**：
  1. 本节机位锁定全链路收口：锁定态禁用学生端顶部导航、菜单与个人资料/改密入口，路由防绕过，后端 `ClassroomSeatGuardInterceptor` 与 `SysProfileController` 补齐 `423` 拦截，助手认领自动重检；
  2. 打字重打与实时榜修复：后端“分数优先→速度优先→正确率优先”择优落库、自主重打保底+超越更新、`markFinal` 清空计时防倒灌、重做清榜与配置开关下发；前端常驻每题榜、计时重开后再上报、交卷后立刻刷新（保留自动收起），优化拼音模式已打/未打字符配色对比度；
  3. 系统诊断 5 项后端性能优化（零 DDL）：作品页图含 `-attachment-<id>-` 时按主键快路径校验并保留全表兜底；`TokenService` 新增 `login_user_tokens:{userId}` 二级索引与重启后 125 分钟过渡期单次 SCAN 兜底，批量重置复用密码哈希并统一踢出旧会话；“作品页数必须在1至50页之间”“加密 PDF 无法生成页图”立即终态并归入不可转；`DiagnosisAdvisor` 补齐学生撞号与删题保护业务提示分类；`PracticalGradingDeadlineService` 已建期限先查 `selectDeadline` 短路跳过重型人数统计。
- **备份与门禁**：经用户已知活跃（近 5 分钟 241 条提交，区域抽测 0）后带 `--allow-activity` 强制窗口发布。发布前整库备份 `/data/backups/xueyeceping/20261217_161622_20261217_seat_typing_perf_v1`，`database.sql.gz` 76,067,084 B、SHA-256 `3c193b6156b8bf12727fc3a9bea38114ea52aa7e0a84a61f5559e21572575ab2`；无 DDL，仅执行 `sql/platform_update_1_30_131_20261217.sql`。
- **测试与验收**：本机前端 `npm run build:prod`（7/7 门禁全过）与后端 `mvn clean package` 通过，新旧 JAR 逐类比对 `REMOVED=0 / ADDED=3 / MODIFIED=38`。130 上线后首页与验证码 HTTP 200、首页/JAR 哈希一致、`/proc/3291/environ` 保留 `TEACHER_SMS_ENABLED=true`、`journalctl` 近 5 分钟 ERROR 为 0；真实教师登录 `/getInfo`、`/teacher/security/status`、`platform-update/list` 均 200 且可见 `1.30.131 / PUBLISHED`；线上 `/monitor/diagnosis/summary?hours=168` 实测 `attachmentExhaustedCount` 从 64 降至 10、`attachmentUnconvertibleCount` 增至 66、`countyRecoverableCount` 降至 0、`recoverableTotalCount` 从 70 降至 13。证据见 `output/release-20261217-seat-typing-perf-130/online-verification.json`。
- **回退与待验证**：回退入口：`C:\Users\PC\AppData\Local\Programs\Python\Python310\python.exe scripts/deploy/deploy_seat_typing_perf_20261217_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261217_161622_20261217_seat_typing_perf_v1`，恢复 1.30.130 前后端配置并将 209 转 DRAFT，不整库回灌。发布入口 `scripts/deploy/deploy_seat_typing_perf_20261217_130.py`，验收入口 `scripts/deploy/verify_seat_typing_perf_20261217_130.py`。真实课堂学生机位锁定交互、打字重打排行及上线后一段时间的慢 SQL/批量改密耗时回落仍待真实教学跟踪；未提交 Git、未推送。

## 2026-12-16 · 1.30.130 教师短信找回密码与安全手机号绑定（前后端 + DDL + 开关）

- 130 前后端切至 `releases/20261216_teacher_sms_v1`。JAR 108,501,280 B、SHA-256 `18900915800298b8b93e0794b20f147c6a7fa9c81e6f76e68fc3ccf3ef1fbbd1`；前端归档 43,513,886 B、844 文件、SHA-256 `618164c3ed514062b562f4d5c33ab1cf3432d9e16ff987254ea45a5f19f033df`，首页 `9dbf886576d833eb48dbe83be39fc2ff37dfdbd099aaeb366f1355bdcf9705b6`。后端 MainPID 4121050、NRestarts 0、active/running；产品更新 **208 / 1.30.130 / PUBLISHED**，真实教师接口可见。
- **变更**：教师账号新增安全手机号绑定、换号与短信找回密码；登录页真实密码错误后显示找回入口，登录后与个人中心可绑定/更换安全手机号，管理员核实后可解绑；支持教师角色（含兼任教研员），学生流程不变。安全手机号单独存放并要求短信验证，登录名与普通手机号不自动获得找回权限；验证码仅后端处理，Redis 5 分钟一次消费，账号/号码/来源 IP 多级限流，连续错 5 次冷却 15 分钟，重置后旧会话失效。外置环境写入 `TEACHER_SMS_ENABLED=true` 并已用 `/proc/4121050/environ` 核验，教师端 `/teacher/security/status` 返回 enabled=true。
- **迁移与备份**：发布前整库备份 `/data/backups/xueyeceping/20261216_115604_20261216_teacher_sms_v1`，`database.sql.gz` 74,495,430 B、SHA-256 `c55c2bff877df8ebc330cd72e615d3f046cf94a0017ce7674aca4a94328076b7`。执行 `sql/teacher_security_mobile_v1.sql` 为 `sys_user` 增加可空 `security_mobile` VARCHAR(20)、`security_mobile_verified_at` DATETIME 与唯一索引 `uk_user_security_mobile`，回读列与索引一致，未回填历史号码；随后执行 `sql/platform_update_1_30_130_20261216.sql`。
- **验证**：本机后端 LoginAttemptGuardTest、TeacherMobileFlowTest、TeacherSmsTest 共 9 项通过，后端打包与前端 `npm run build:prod`（115 项测试）通过（本机验证记录见专题 tasks）。130 发布后首页与验证码 HTTP 200、首页/JAR 哈希与制品一致、进程环境变量生效、真实教师登录 `/getInfo` 与 `/teacher/security/status`、平台更新接口均通过；journal ERROR 0。证据见 `output/release-20261216-teacher-sms-130/online-verification.json`。
- **发布过程说明**：首次尝试因发布脚本对 DATETIME 列长度与索引元数据的校验条件写错，在迁移执行后、切换前中止；线上保持 1.30.129 可用，自动回滚已恢复旧配置，但回滚后状态文件因同脚本的 `wait_healthy` 参数签名错误未写出。修正脚本后重新备份并完成发布，旧 1.30.129 配置与备份保留。
- **SQL 与回退**：回退入口：`C:\Users\PC\AppData\Local\Programs\Python\Python310\python.exe scripts/deploy/deploy_teacher_sms_20261216_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261216_115604_20261216_teacher_sms_v1`，恢复 1.30.129 前后端配置与 `env.before`（移除 `TEACHER_SMS_ENABLED`）并将 208 转 DRAFT，不整库回灌，新增两列与唯一索引保留。发布入口 `scripts/deploy/deploy_teacher_sms_20261216_130.py`，制品目录 `output/release-20261216-teacher-sms-130/`。
- **待验证**：短信服务提供方鉴权、验证码是否独立随机生成及有效期内重复调用不复用、限额与日志脱敏未核实；真实短信绑定、换号、重置、旧设备失效、管理员解绑、选校与冷却时间整链路未在真实账号完成，全业务回归未补跑。

## 2026-12-15 · 1.30.129 课堂本节机位保护、相同文件提醒与 Python 题库共享更新（前后端 + DDL）

- 130 前后端切至 `releases/20261215_classroom_security_v1`。JAR 108,486,250 B、SHA-256 `9237a67d87ae4e037daa62688914140edd5778525784d057f3e2fe677ccec01b`；前端归档 43,506,149 B、844 文件、SHA-256 `3193fbe1e8b74366354c811aec339531f757b5207193449539f94f10284397b7`，首页 `066fb49492cf50078ec75295b5411e263bab91bbc327187e1d684ea93d3af6c6`。后端 MainPID 4100019、NRestarts 0、active/running；产品更新 **207 / 1.30.129 / PUBLISHED**，真实教师接口可见。
- **变更**：
  1. B 本节机位保护：教师对当前普通课显式确认冻结名单，学生换机申请须教师批准，批准后旧设备立即失效；覆盖理论交卷、操作题文件读写/提交/删除、Python 编程题、画程题、电子导学单与附件、历史成绩、错题和学生自助改密，默认关闭，区域抽测不接入；
  2. E2 相同作业文件提醒：同校同班同课同题按 SHA-256 聚合，至少两名学生命中时在批改页提示，可标记已核实，不自动扣分，加载失败不阻断批改；
  3. 修订版 P1 Python 题库共享：新题和导入留空默认公开、允许私有、旧题保留原值；所有教师、教研员和管理员可查看参考答案，隐藏测试点仍只对创建者或管理员开放，学生不可读参考答案；
  4. 学生密码恢复系统原逻辑：新增、导入、教师重置和拓展班重置统一为系统原密码，不强制首次改密；
  5. 改密风险审计按本次登录会话核验机位，共用出口 IP 只留明细，教师重置不借用学生机位；教研活动详情第 2 页分页修复，并清理 PageHelper 线程变量。
- **测试与验收**：后端 `ruoyi-admin` 全量测试 1296 项 0 失败、0 错误、4 跳过，模块 34 项 0 失败；后端打包和前端 `npm run build:prod` 通过。130 线上 5 张新表和索引回读通过，首页、验证码、`/prod-api/captchaImage` HTTP 200，真实教师登录、`/getInfo` 和平台更新接口通过；无头 Edge 冒烟登录、教师首页、班级管理、教研活动页均 200，5xx 0、页面异常 0、控制台错误 0。证据见 `output/release-20261215-classroom-security-130/online-verification.json`、`browser-smoke.json`、`teacher-online-smoke.png`。
- **SQL 与回退**：发布前整库备份 `/data/backups/xueyeceping/20261215_195602_20261215_classroom_security_v1`，`database.sql.gz` 74,225,673 B、SHA-256 `75b953dc301c131f353a1a0950a53ce2b9f648daf46831731c69699cd9cc24d8`。执行 `sql/classroom_seat_guard_duplicates_v1.sql` 创建 5 张独立表并校验主键/唯一索引/查询索引，随后执行 `sql/platform_update_1_30_129_20261215.sql`。回退入口：`C:\Users\PC\AppData\Local\Programs\Python\Python310\python.exe scripts/deploy/deploy_classroom_security_20261215_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261215_195602_20261215_classroom_security_v1`，恢复 1.30.128 前后端配置并将 207 转 DRAFT，不整库回灌，5 张新表保留。发布入口 `scripts/deploy/deploy_classroom_security_20261215_130.py`，制品目录 `output/release-20261215-classroom-security-130/`。
- **待验证**：真实机房机位助手在线/掉线、多端登录、换机审批、共用出口和真实学生跨角色闭环尚未实机验收；区域抽测、独立 Python 练习、AIoT、数据实验室未接入本期机位保护。

## 2026-12-14 · 1.30.128 区域抽测下载提速与防卡顿稳定性优化（前后端，无 DDL）

- 130 前后端切至 `releases/20261214_county_exam_perf_resilience_v1`。JAR 108,448,807 B、SHA-256 `02bee841f92798208b7b8db23b32ec7ef0366e1aa741e46cd5da605c932b039b`；前端归档 43,493,320 B、842 文件、SHA-256 `b2c4171ffdaa1d410e697baf85d68559e692ae12a2eff16407e1a2da6123a045`，首页 `30d25c3ea9998aad2421b5c50dcc2494d4ff4c9d8decc0d2b3174d9337fcf2bd`。后端 MainPID 4052082、NRestarts 0、active/running；产品更新 **206 / 1.30.128 / PUBLISHED**，真实教师接口可见。
- **变更**：
  1. 后端 `ResourceAccessService` 把 `selectStudentAnswerIdByResourceJson`（`JSON_CONTAINS` 全表扫描）后置到题目素材、区域抽测及免抽测等快速索引分支之后，且仅对 `.png`/`.jpg`/`.jpeg`/`.webp` 路径兜底，彻底消除下载题目/抽测素材时的 1s+ 慢 SQL；
  2. 前端 `StudentLayout.vue` 与 `studentSession.js` 在 `/student/county-exam*` 路径自动暂停机位助手端口探测与轮询；
  3. 前端 `countyExam.vue`、`countyExamSubmitHelpers.js` 与 `download.js` 为「下载素材」增加防连点、25s 超时保护与浏览器“保留”提示，为「上传作品」增加 30s 超时自动解锁、本地扩展名预检（拦截 `.url`/`.txt`/无后缀）及关场提示自动切结束页。
- **验证**：后端定向测试（`ResourceAccess*Test,CountyExam*Test,PasswordSecurity*Test`）46 项 0 失败、`ruoyi-admin` 打包通过；前端 `classroomRepair.test.js`（15/15）与 `npm run build:prod` 全量门禁（含 `test:county-exam` 10/10）通过。130 线上首页与验证码 HTTP 200、JAR/首页哈希一致、真实教师接口可见 `1.30.128 / PUBLISHED`；真实下载场次 4 素材 `index_20261207091717A006.html`（783 B）跨网端到端耗时 151.2ms、HTTP 200 且 `sys-error.log` 零新增 `select max(v.source_answer_id)` 慢 SQL。
- **备份与回退**：整库和配置备份 `/data/backups/xueyeceping/20261214_222115_20261214_county_exam_perf_resilience_v1`，整库 73,013,627 B、SHA-256 `1484e5a4adb19b9c9d5069103d6484369e1b6c156dd0c4e0e8425e8a7fa1dec7`。回退：`C:\Users\PC\AppData\Local\Programs\Python\Python310\python.exe scripts/deploy/deploy_county_exam_perf_resilience_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261214_222115_20261214_county_exam_perf_resilience_v1`，恢复 1.30.127 前后端配置并将 206 转 DRAFT，不整库回灌。

## 2026-12-14 · 1.30.127 区域抽测评卷支持网页作品在线预览（仅前端，无 DDL）

- 130 前端切至 `releases/20261214_county_exam_html_preview_v1/frontend`，首页 `6605887a9b7c4973169fca21bc093a2bf1abe920d591d053481e540ed3a60e34`；前端归档 43,495,945 B、842 文件、SHA-256 `254e400dbe4a9b0bf353d0b5cb4116fa3380c5c9c5b6ca35d654814bef5fc2ce`。后端继续使用 `releases/20261208_password_lock_label_v1/ruoyi-admin.jar`，JAR 108,448,655 B、SHA-256 `e38cb0e418b61aaec774f06de0612b61ddf4aead6fe84e5e6059ac2484f92a79`，MainPID 3927356、NRestarts 0、active/running；产品更新 **205 / 1.30.127 / PUBLISHED**，真实教师接口可见。
- **变更**：在区域抽测匿名评卷页（`RuoYi-Vue3/src/views/business/countyExam/grading.vue`）新增 `.html`/`.htm` 网页作品在线预览，复用普通课同款无同源权限安全沙箱（`sandbox="allow-scripts"`，严禁 `allow-same-origin`）与 CSP 策略，支持「网页效果」与「源码」一键切换及放大查看（Esc 退出）；新增 `countyExamHtmlPreview.js` 支持 UTF-8/BOM/GBK 解码与 2 MiB/二进制控制字符拦截；保留原「下载原文件」按钮与失败重试兜底。
- **验证**：`npm run test:county-exam` 6/6 通过；`npm run build:prod` 全量门禁测试、Vite 构建与发布检查通过。130 发布后首页与验证码 HTTP 200、首页哈希与制品一致、新版 `grading-BCo-8hDa.js` HTTP 200 且含 `html-work-frame`/`html-source-work`/`网页效果`；真实教师接口 `/business/platform-update/list` 返回 `1.30.127 / PUBLISHED`；后端 `MainPID=3927356` 未重启、`NRestarts=0`、近 15 分钟 journal ERROR 为 0。
- **发布方式**：仅替换前端静态资源并平滑 reload Nginx（经用户明确确认在课堂答题期间带 `--allow-activity` 执行，保留旧版静态分片，无业务中断），不重启后端、不改数据库结构；仅执行 `sql/platform_update_1_30_127_20261214.sql` 登记产品更新。发布入口 `scripts/deploy/deploy_county_exam_html_preview_130.py`，制品 `output/release-20261214-county-exam-html-preview-130/`。
- **备份与回退**：整库和配置备份 `/data/backups/xueyeceping/20261214_101307_20261214_county_exam_html_preview_v1`，整库 72,094,754 B、SHA-256 `67a489b80cd1371b6cca11e4d69a0d71fcb5a64dc1fec12db2661466f88adba7`。回退：`C:\Users\PC\AppData\Local\Programs\Python\Python310\python.exe scripts/deploy/deploy_county_exam_html_preview_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261214_101307_20261214_county_exam_html_preview_v1`，恢复 1.30.126 前端并将 205 转 DRAFT，不重启后端、不整库回灌。

## 2026-12-09 · 1.30.126 打字实时排行榜遮挡与布局优化（仅前端，无 DDL）

- 130 前端切至 `releases/20261209_typing_rank_board_layout_v1/frontend`，首页 `d79076fe7140741963131d04210b647dc17bd1ef8005607a0d9eaabd76d5d501`；前端归档 43,491,086 B、841 文件、SHA-256 `0146f53d3833c72aaa023ab8e62e0b5ada59662712ca9aea72414c2f0ef97e00`。后端继续使用 `releases/20261208_password_lock_label_v1/ruoyi-admin.jar`，JAR 108,448,655 B、SHA-256 `e38cb0e418b61aaec774f06de0612b61ddf4aead6fe84e5e6059ac2484f92a79`，MainPID 3927356、NRestarts 0、active/running；产品更新 **204 / 1.30.126 / PUBLISHED**，真实教师接口可见。
- **变更**：打字实时排行榜从右上角 `position: fixed` 悬浮层改为嵌入打字题左侧统计栏、提交打字成绩按钮正下方，普通文档流不遮挡按钮和页面；整体宽高、字号缩小，支持 1920×1080 / 1366×768 / 1024×600 / 390×844 等不同宽高比例。打字开始自动展开，手动交卷、时间到自动交卷后自动折叠，也可手动收起。
- **验证**：前端 `npm run build:prod` 通过并显示“前端发布检查通过”；本机真实学生页模拟满榜测 4 档，均在统计栏内、按钮下方，展开/手动收起/交卷后折叠通过，与按钮/输入框/原文区重叠 0、横向溢出 0、脚本异常 0、5xx 0。130 发布后首页与验证码 HTTP 200、首页哈希一致、新版排行榜脚本可访问；真实教师浏览器首页无脚本异常和 5xx，平台更新接口返回 1.30.126/PUBLISHED。
- **发布方式**：仅替换前端静态资源并平滑 reload Nginx，不重启后端、不改数据库结构；仅执行 `sql/platform_update_1_30_126_20261209.sql` 登记产品更新。发布入口 `scripts/deploy/deploy_typing_rank_board_layout_130.py`，制品 `output/release-20261209-typing-rank-board-layout-130/`。
- **备份与回退**：整库和配置备份 `/data/backups/xueyeceping/20261209_121243_20261209_typing_rank_board_layout_v1`，整库 70,446,402 B、SHA-256 `c1b04683219a0f719fa9589c0430b52380aff9fab571f88f8535acdcd67e0662`。回退：`python -X utf8 scripts/deploy/deploy_typing_rank_board_layout_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261209_121243_20261209_typing_rank_board_layout_v1`，恢复 1.30.125 前端并将 204 转 DRAFT，不重启后端、不整库回灌。

## 2026-12-08 · 1.30.125 密码锁定文案与开关显示优化（前后端，无 DDL）

- 130 前后端切至 `releases/20261208_password_lock_label_v1`。JAR 108,448,655 B、SHA-256 `e38cb0e418b61aaec774f06de0612b61ddf4aead6fe84e5e6059ac2484f92a79`；前端归档 43,488,281 B、841 文件、SHA-256 `f1469f1e5b9bd1a220b657287f22e70eb781a09a3506b135ab45d7b76ffb0a43`，首页 `3ccaf6cddd1401ec723f86c78c00852c0497ee361b0de15085dd892d3bb10a2d`。后端 MainPID 3927356、NRestarts 0、active/running；产品更新 **203 / 1.30.125 / PUBLISHED**，平台更新页已增至 179 条。
- **变更**：班级管理表头“自助改密锁”统一改为“密码锁定”，带悬浮说明“教师可限制学生修改密码”；开关明确显示“开/关”，默认关闭。行内状态改为“学生可修改密码 / 学生不能修改密码”，开启确认、成功提示、前端操作记录和后端改密审计原因统一为“开启密码锁定 / 关闭密码锁定”。自助改密的权限与数据逻辑未变，仍以班级密码策略为真源，无策略记录即默认不锁定。
- **验证**：后端 `PasswordSecurityServiceTest` 2 项通过；前端 `npm run build:prod` 通过；真实教师 130 页面显示 11 个任教班级默认全部为“关”和“学生可修改密码”，表头悬浮实测出现“教师可限制学生修改密码”；平台更新页真实可见 1.30.125。发布前课堂活动、签到、判题和 AI 后台任务均为 0，未实际切换真实班级策略，避免影响学生。重启切换窗口 `21:08:20—21:08:40` 出现 42 个 502，集中在后端启动期间，之后无新增 5xx；21:13 首页和验证码均 HTTP 200，journal ERROR 查询无条目。
- **发布方式**：本次同时更换前后端，因为后端审计原因文案也有修改；仅执行 `sql/platform_update_1_30_125_20261208.sql`，无数据库结构变更。发布入口 `scripts/deploy/deploy_password_lock_label_130.py`，制品 `output/release-20261208-password-lock-label-130/`。
- **备份与回退**：整库和配置备份 `/data/backups/xueyeceping/20261208_210553_20261208_password_lock_label_v1`，整库 70,125,051 B、SHA-256 `a01a39169690ac7d8b2b52d5484f85a72249a7a5f7ccaf57c2935b305c305a91`。回退：`python -X utf8 scripts/deploy/deploy_password_lock_label_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261208_210553_20261208_password_lock_label_v1`，恢复 1.30.124 前后端并将 203 转 DRAFT，不整库回灌。

## 2026-12-08 · 1.30.124 教师端密码安全、自由分组、教研排序与课堂打字榜上线（前后端 + 数据库/Nginx）

- 130 前后端切至 `releases/20261208_password_typing_rank_v1`。JAR 108,448,650 B、SHA-256 `0b6103d883e7a83f327dfaaf199b2538d2040af83b17781210a3f63d3a5df912`；前端归档 43,491,527 B、841 文件、SHA-256 `1b454b2ac50ead066488608bbc833a1408aeeda866067e4eb444e2d4366e058b`，首页 `142bb12bf3342f290384ff770c75c54b78305e3cc85bb36a2d6cb9c30a5d7fd7`。后端 MainPID 3925343、NRestarts 0、active/running；产品更新 **202 / 1.30.124 / PUBLISHED**，真实教师接口可见。
- **密码安全**：拓展班成员可单人重置密码，统一为 `123456`、清失败次数、踢旧会话并写审计；行政班自助改密锁按“学校 + 入学年份 + 班号”共享，默认不锁，开启后前端隐藏入口且后端拒绝自助改密，教师和拓展班负责人重置不受影响。改密审计记录操作人、目标学生、动作、结果和 `request_ip/direct_ip/proxy_trusted`，不保存密码或 Token；同校 10 分钟内同一机位设备或同一可信来源 IP 影响至少 2 名学生时生成风险事件，教师首页和班级管理可见。
- **可信来源与 Nginx**：生产 Nginx 已配置 `X-Real-IP $remote_addr` 与 `X-Forwarded-For $remote_addr`。后端只在本机反向代理直连时信任转发头，避免学生伪造来源；真实机房 NAT、多级代理和机位助手上报仍待现场核验。
- **教研与分组**：教研主题和课程资源置顶优先，其后严格按 `create_time DESC`，回复数、下载数和最后活动时间不再压过新内容；课堂分组支持按人数或组数生成、空组、新增组和删除组，至少 1 组、最多等于学生数，保存仍要求全员不重不漏。
- **打字历史与实时榜**：正式交卷后写 `biz_typing_submit_record`，按同学生、同题、同题面内容哈希比较历史最高；首轮显示个人基准，次轮显示快慢差。实时榜用 Redis TTL 12 小时聚合当前课当前班，学生每 5 秒上报，只返回前三、自己附近名次和预估标记；普通课默认开启，教师可按课关闭，正式交卷覆盖正式成绩。
- **发布验收**：后端定向 **32 项 / 0 失败 / 0 错误 / 0 跳过**，后端打包与前端 `build:prod` 通过。真实教师浏览器冒烟显示 11 个任教班级自助改密锁默认全部未锁定；拓展班成员管理显示 30 个“重置密码”按钮，确认框包含初始密码和强制下线提示，实际未点击重置真实学生；教研 10 条主题置顶优先且组内按创建时间降序；课堂分组实测 8 组新增到 9 组、删除恢复 8 组，删除按钮可见；HTTP 500 0、页面脚本异常 0、控制台异常 0。
- **边界**：真实学生答题场景的打字历史对比和实时榜学生端尚未在正式课堂安全验证；本次没有重置真实学生密码、没有伪造学生登录。教师直接访问 `/platform-update` 页面显示 404 是菜单未授权，教师登录态接口 `/prod-api/business/platform-update/list` 已返回 200 并可见 1.30.124/PUBLISHED，不能据此判定发布失败。
- **备份与回退**：数据库备份 `/data/backups/xueyeceping/20261208_201612_20261208_password_typing_rank_v1`，整库 70,125,990 B、SHA-256 `807ed858f173b69df99de36cb46b571b8b887aecbf15510fe82ecf4e77744e72`。回退：`python -X utf8 scripts/deploy/deploy_password_typing_rank_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261208_201612_20261208_password_typing_rank_v1`，恢复 1.30.123 前后端配置并将 202 转 DRAFT，不整库回灌；新增表结构保留。

## 2026-12-08 · 1.30.123 小学信息智能学伴全校全 8 册同源反代上线（前后端 + Nginx/学伴）

- 130 前后端切至 `releases/20261208_companion_proxy_v1`。JAR 108,408,751 B、SHA-256 `702aeca5df23de0b0c7ce3a4d6fd06fc558692310ae363b2f2e7f4d3f6b8d135`；前端归档 43,473,030 B、841 文件、SHA-256 `323693f894e4fa0257021fda1a803fb7fa2f0c13b5c2621fdeb793c17f01bb41`，首页 `a9aed2332c34d1e1c35a57959ae11249ff86c92b06e06c8d535c9598f92eaa1d`。后端 MainPID 3912947、NRestarts 0、active/running；产品更新 **201 / 1.30.123 / PUBLISHED**，真实教师接口可见。
- **80 端口同源反代与子路径适配**：130 Nginx 80 端口主站配置新增 `/zhinengxueban/`（反代 `127.0.0.1:8320/`）与 `/zhinengxueban-class/`（反代 `127.0.0.1:8321/`），不再依赖外网未放行的 3020/3021 端口。学伴 `server.js` 新增 `BASE_PATH` 环境变量及 HTML 路径前缀注入脚本，无需修改原版 93 个 JS 文件。`StudyCompanionProperties`、`StudyCompanionService`、`StudyCompanionProbe` 支持子路径 URI 解析与相对路径探活。
- **全平台小学全 8 册开放与直达入口**：130 外置 `application.yml` 开启 `all-schools-preview: true`、`all-primary-lessons: true`、`student-direct-preview: true`。平台面向全平台小学教师与学生开放三上～六下全 8 册全部 144 课，学生端绑有小学教材课次时顶部直接显示「打开智能学伴」并以自主学习/预览模式打开对应课次。
- **前端 4 处页面改造**：书架页小学分区新增与各册教材同级的「小学信息智能学伴」卡片（点击进 `/zhinengxueban/` 总导航）；教材阅读器顶部改为显眼的「打开本课智能学伴 / 打开本册智能学伴」按钮；教师首页小学课程卡片「教材」下方新增「学伴」按钮（已绑定直达本课，未绑定弹窗引导跳转课程设计）；学生端顶部按钮统一为「打开智能学伴」。
- **测试与真实浏览器验收**：后端学伴专项 **17 项通过**（`StudyCompanionServiceTest` 14 项 + `StudyCompanionProbeTest` 3 项）；前端 `npm run build:prod` 全门禁通过；真实教师接口 `/business/companion/catalog` 返回 `preview=true` 及全 8 册各 18 课，`/preview` 返回 `http://10.52.1.130/zhinengxueban/...`。Playwright 实测 `/zhinengxueban/`、`/zhinengxueban/5a/?guest=1&lesson=14`、书架小学卡片及阅读器顶部「打开本课智能学伴」均正常加载，页面脚本异常 0、失败请求 0；`xueyeceping-130`、`companion-preview`、`companion-classroom`、`nginx` 均 active/running、journal ERROR 0。
- **备份与回退**：数据库备份 `/data/backups/xueyeceping/20261208_131020_20261208_companion_proxy_v1`（69,170,118 B，SHA-256 `b604e1bcc8a48a0fac99c26f468d59d2cf5027957ab5ce3454b3f34b44abb58c`）；Nginx/systemd/server.js/application.yml 修改前备份位于 130 `/data/backups/companion_proxy_20261208/`。代码回退：`python -X utf8 scripts/deploy/deploy_companion_proxy_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261208_131020_20261208_companion_proxy_v1`（恢复 1.30.122 并将 201 转 DRAFT，不整库回灌）。
- **待补充验收**：小学教师首页「学伴」按钮（已绑定/未绑定跳转课程设计）与真实小学学生账号顶部「打开智能学伴」的浏览器端点击待机房/教师端实际抽检。

## 2026-12-07 · 1.30.122 智能学伴试点启用与两处回归修复（前后端）

- 130 前后端切至 `releases/20261207_companion_pilot_fix_v1`。JAR 108,407,357 B、SHA-256 `0f69af30c9d80ab53a33f01ef817a03133c5929a0948d2462a879c95419aceb9`；前端归档 43,470,196 B、841 文件、SHA-256 `8888c6cf6d615c20ac55329b8cd5e6c9e4b7fdb1f6fb9c7ef5d621daa16a60eb`，首页 `a26ddb7f52c435e8c2a00d878a50cf948d1b11b5a361a1259b4db57a05ad97e3`。后端 MainPID 3893248、NRestarts 0、active/running；产品更新 **200 / 1.30.122 / PUBLISHED**，真实教师接口可见。
- **学伴目录修复**：`StudyCompanionService.catalog()` 不再把未映射、无课次的教材册加入书架目录；现在只有已完成课次映射的册显示“学伴”按钮，避免教师进入空课次或不可用总览。当前五上 5a 册 18 个课次映射已接通。
- **区域抽测恢复修复**：`countyExam.vue` 改为服务器答案优先；旧本机草稿只补服务器尚未作答的题，不再用本机旧答案覆盖已保存答案。新增 `test:county-exam` 回归并纳入生产构建门禁。
- **试点配置**：大目湾实验学校 2022 级 506 班已启用，当前在用学生 44 人；绑定 `lessonId=991204`、五上第 14 课《模型的建立》。默认配置仍为关闭，只有该试点学校、学年、班级和已映射课次显示入口；教师口令只保存在本机私密文件，不进入文档、日志或截图。
- **实例运行**：备课预览实例 `127.0.0.1:8320`（Nginx 3020，MainPID 3891625），课堂实例 `127.0.0.1:8321`（Nginx 3021，MainPID 3891622）；两实例均 active/running、NRestarts 0。两套实例独立数据目录和端口，不使用平台单点登录。
- **测试**：后端学伴与区域抽测专项 **63 项通过**；`ruoyi-business` 全量 **1238 通过、0 失败、0 错误、4 跳过**；`npm run build:prod` 全部门禁和 Vite 构建通过；后端打包成功。
- **真实浏览器验收**：正式平台教师 Cookie 连接真实 3020/3021 实例。书架只有 book 5 显示“学伴”按钮（1 个）；阅读器“本课备课预览 / 本册导航 / 学伴看板”正常并打开 `3020/5a/?guest=1&lesson=14`；课堂监控打开 `3021/teacher.html`，显示 506 班、五上第 14 课；教师页真实口令登录成功，后台数据加载完成，游客预览呈现第 14 课。页面脚本异常 0、5xx 0，截图在 `output/companion-20261207/browser/`。
- **隔离与占用**：双实例并行开课时互不影响；课堂实例占用时平台明确拒绝并提示“学伴正在供506班使用，请返回原上课标签页或等当前课堂结束”。测试后两实例活动课堂均已清空。平台验证与双实例验证串行重跑通过，详情在 `output/companion-20261207/isolation_verify_130.py` 和 `.local/tmp/companion-isolation-130.log`。
- **线上日志**：`xueyeceping-130`、`companion-preview`、`companion-classroom` 的 journal ERROR 均为 0；31 个 502 全部落在 20:29:19—20:29:37 的后端启动窗口，`20:31:18` 后 1817 次请求 5xx 为 0。
- **备份与回退**：`/data/backups/xueyeceping/20261207_202549_20261207_companion_pilot_fix_v1`，整库 68,825,486 B、SHA-256 `ad3dddd610aa9969ee822c10a82ec87c3e47dcf95668a24337e832e5292b14da`。代码回退：`python -X utf8 scripts/deploy/deploy_companion_pilot_fix_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261207_202549_20261207_companion_pilot_fix_v1`，恢复上一版前后端并将 200 转 DRAFT，不整库回灌。该脚本不会主动删除学伴外置配置；若需立即隐藏入口，另行移除 `companion` 配置块并重启平台；若需关闭 3020/3021 外部实例，再执行 `python -X utf8 scripts/deploy/deploy_companion_pilot_130.py rollback-runtime`。
- **边界与待验证**：真实学生机、真实机房 NAT/座位识别、奖励语音与作品预览全链路、全 144 课映射仍未验证；当前只对 506 班与已核验的 5a 册课次开放。未提交 Git、未推送。

## 2026-12-07 · 1.30.121 智能学伴平台入口（前后端，默认关闭）

- 130 前后端切至 `releases/20261207_companion_entry_v1`。JAR 108,407,346 B、SHA-256 `0cd46d5226e6b0998736bf5a673e3f34e087b472d8678ecccb7b78f7a5d446e8`；前端归档 43,466,943 B、841 文件、SHA-256 `5a07072a7ec058acf51f6ab8f98e640fbe77ba6c6655fc6c4b62429a64837c9a`，首页 `5f7fe3591641c93726179bef82506a1d702c1ea0f98b87652d03f093dbdcc991`。后端 MainPID 3882520、NRestarts 0、active/running。
- **范围**：教师从书架、阅读器、课堂监控进入学伴备课预览/本册导航/教师看板；学生在有当前课与教材映射时进入本课学伴。平台只跳转独立学伴站点，不代理页面、不共享会话、不并库、不传平台身份或学生身份、不自动开关课堂。
- **默认关闭**：`companion.enabled` 默认 `false`，线上 130 未配置 `companion.*`。真实教师实测 `/business/companion/catalog` 返回 `preview=false`、`dashboard=false`、`books={}`，`/preview` 拒绝返回地址；四处页面入口按空目录隐藏，现有教材、课堂和学生首页行为不变。启用需改后端外置配置并重启，字段见[学伴设计](../contexts/study-companion-20261207/design.md)。
- **验证**：后端 `StudyCompanionServiceTest` 10 项、`StudyCompanionProbeTest` 2 项与区域抽测 23 项共 **35 项通过**；`npm run build:prod` 全部门禁通过（入口 gzip 562,927 B）。制品与线上旧 JAR 逐条比对，后端仅新增 6 个学伴类，无其他业务代码变化；新包同时含 1.30.119 全屏批改修复和 1.30.120 导学单归属修复。线上真实教师更新列表可见 **199 / 1.30.121 / PUBLISHED**，首页、验证码、学伴脚本 HTTP 200 且脚本 SHA 与制品一致。
- **切换窗口**：19:27:08 后端启动，19:27:28–29 有 36 条 502（重启瞬间），19:27:30 起 Nginx 5xx 为 0；`journalctl -p err` 实际无条目，首页与验证码持续 200。
- **备份与回退**：`/data/backups/xueyeceping/20261207_192417_20261207_companion_entry_v1`，整库 68,824,688 B、SHA-256 `f1c20b0e33e51675b7a1283c027e0df30baec7c9708cf7a1e8ab79e1764c3824`。回退：`python scripts/deploy/deploy_companion_entry_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261207_192417_20261207_companion_entry_v1`，恢复 1.30.120 前后端并将 199 转 DRAFT，不整库回灌。
- **边界与待验证**：真实学伴实例的游客直达、教师看板登录、开课并发与课堂占用、真实机房 NAT/座位 IP、Linux 写入与语音/作品预览、全 144 课映射均未验证；`previewOrigin` 与 `classroomOrigin` 是否指向同一后端须在启用时核实。未配置前不显示任何学伴入口。

## 2026-12-07 · 1.30.120 电子导学单草稿归属判断修复（仅前端）

- 130 前端切至 `releases/20261207_guide_sheet_draft_owner_v1/frontend`，后端仍为 `20261207_county_exam_html_v1/ruoyi-admin.jar`。前端归档 43,462,682 B、836 文件、SHA-256 `04cf938feec986bfd04ed7da20a8733c8f70a3b70cdd4dbb3e69362335975131`，首页 `c024baf2ce033e78042c2ae4ba477ec89dd5870c97bdb9e4cf8a21ef2bcdf1cb`。制品核对不含任何学伴代码，批改页全屏修复与导学单归属修复均在包内。
- **根因**：1.30.118 的 `draftMatchesActiveSheet` 只读 `draft.sheetId` 和 `draft.content.metadata.sheetId`，但自动保存回传的恢复参数是 `{metadata, formJson}`，模板 ID 实际在草稿记录顶层的 `sheetId`。编辑已有模板时判断永远拿不到 ID，跨模板草稿仍可能被恢复。现有测试用 `{sheetId: 19}` 的假结构，因此测试假通过。
- **修复**：`BeginnerGuideWizard.vue` 的 `restoreDraft(payload, draftRecord)` 接收第二个参数并用草稿记录判断归属；`draftRecovery.js` 兼容 `sheetId`、`metadata.sheetId`、`content.metadata.sheetId` 三种来源。`draftRecovery.test.js` 增加真实草稿记录结构用例。
- **验证**：`npm run test:guide-sheet` 5/5、`node --test src/views/business/teacher/__tests__/gradingRefresh.test.js` 14/14、`npm run build:prod` 全部前端门禁通过（入口 gzip 562,875 B）。构建前临时移除学伴入口，构建后已恢复工作区，制品确认不含 `companion` 文件。
- **线上验收**：首页、验证码、导学单脚本均 HTTP 200，首页与脚本 SHA 同制品一致；真实教师 `/business/platform-update/list` 可见 **198 / 1.30.120 / PUBLISHED**；后端 MainPID 3853488、NRestarts 0、active/running。
- **备份与回退**：`/data/backups/xueyeceping/20261207_175105_20261207_guide_sheet_draft_owner_v1`，整库 68,824,735 B、SHA-256 `f418fad12b84ef8d0ad0df920b9ebee6c500307d95279e56d5acd2ba5eb17729`。回退：`python scripts/deploy/deploy_guide_sheet_draft_owner_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261207_175105_20261207_guide_sheet_draft_owner_v1`，恢复 1.30.119 前端并将 198 转 DRAFT，不重启后端、不整库回灌。
- **边界与待验证**：只改前端草稿归属判断，不改后端接口、表结构、权限、模板内容或成绩。真实教师浏览器跨模板草稿恢复未做现场点击验证，建议下次编辑模板前用 `Ctrl+F5` 后复验一次。

## 2026-12-07 · 1.30.119 全屏批改确认框修复

- 130 发布 `20261207_grading_fullscreen_dialog_v1`，仅切换前端。Element Plus 确认框默认挂在 `body`，原生全屏时处于可见区域外。批改页的确认框和退回结果提示改挂当前全屏元素。制品比对只有批改页脚本和样式有变化，前端归档 43,460,104 B、836 文件、SHA-256 `78f40f82cd716a6905c549b732de9e64033055086b49127ae229229711486a05`，首页 `4c37249e448282e1ae1866a06ca808c5c282ddbddde9d6d1e1e1404958a58fe7`。首页、验证码、批改脚本均 HTTP 200，后端 MainPID 3853488、NRestarts 0，切换窗口 Nginx 5xx 和后端 journal ERROR 均为 0，真实教师更新列表可见 **197/PUBLISHED**。`vite build` 与批改专项 20/20 通过，机房浏览器全屏按钮待人工复验。备份 `/data/backups/xueyeceping/20261207_173428_20261207_grading_fullscreen_dialog_v1`，整库 68,824,115 B、SHA-256 `dfddce4c594e029d5892a4581a3a3ec77ec88f598bce478c3e05d01c1b0bbef7`。回退命令 `python scripts/deploy/deploy_grading_fullscreen_dialog_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261207_173428_20261207_grading_fullscreen_dialog_v1`，恢复 1.30.118 前端并将 197 转为 DRAFT，后端无需重启或回灌数据库。

## 2026-12-07 · 1.30.118：电子导学单旧草稿保存修复（仅前端，无 DDL）

- **来源与根因**：黄颖颖老师（教师账号 `675491`，丹城六小）反馈新建电子导学单恢复旧草稿后无法保存，页面反复提示“导学单已被其他页面修改，请刷新后重试”，连点再触发“数据正在处理，请勿重复提交”。旧草稿 `user-1911-new-mtux2o4a-bqy212`（draft 37，revision 230）的 `metadata.sheetId=19` 被恢复进新建页表单；新建页没有 `versionNo`，保存因此走 `PUT` 更新旧模板“身边的数据”，后端 CAS 版本校验冲突。重复点击被全局防重复提交拦截。
- **改动与验证**：新增 `draftRecovery.js`，保存/恢复草稿时剥离模板身份，编辑页只恢复同一模板草稿；`BeginnerGuideWizard.vue` 改用当前表单 `sheetId` 判断；`designer.vue` 增加保存锁和版本冲突后的版本同步；保存接口关闭全局重复提示。`npm run test:guide-sheet` 4/4，`npm run build:prod` 通过。本机隔离回归走生产接口只发 1 次 `POST`，新模板成功，旧模板 19 保持版本 5。130 正式站黄老师账号复验：临时旧草稿场景只发 1 次 `POST`，新模板 `81` 保存为版本 1 后归档，模板 19 内容 SHA 未变；截图 `output/playwright/guide-sheet-regression-20261207050003.png`。黄老师原草稿仍为 revision 230，未代其改动。
- **发布**：release `20261207_guide_sheet_draft_fix_v1`，仅切换 Nginx 前端目录，不重启后端。前端归档 43,462,944 B / SHA-256 `67ff701f23b559bc71b3ff42584c82285864770d5c5d73ec49467ca7b320e0c4`，836 文件，首页 SHA-256 `488b5ded4a4dd979ba5361b21d6edb3ff22b4a6d7bd0faeeeab49d2d0bc56c63`；JAR 仍为 `releases/20261207_county_exam_html_v1/ruoyi-admin.jar`（108,392,035 B，`5bbe8cfc588ac99e61dbb236e991a2d9183a8993db2fbaa3512b640e5c9c4ddf`），MainPID 3853488、NRestarts 0、active/running。产品更新 **196 / 1.30.118 / PUBLISHED**，真实教师 `/business/platform-update/list` 可见。
- **备份与回退**：`/data/backups/xueyeceping/20261207_125831_20261207_guide_sheet_draft_fix_v1`，含 Nginx、service、env、旧首页和 `biz_platform_update` 表备份；旧首页 SHA-256 `e1ad3f72…`。回退：`python scripts/deploy/deploy_guide_sheet_draft_fix_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261207_125831_20261207_guide_sheet_draft_fix_v1`，只恢复 1.30.117 前端并将 196 转 DRAFT，不重启后端、不整库回灌。
- **边界**：只改前端草稿恢复与保存交互，不改后端接口、表结构、权限、模板内容或既有成绩。旧浏览器缓存需 `Ctrl+F5` 后加载新脚本。黄老师原草稿保存后会新建模板并完成草稿，符合用户预期。

## 2026-12-07 · 1.30.117 区域抽测网页作品与小数评分

- 抽测支持私有素材下载、HTML/HTM 作品提交和评卷老师鉴权下载原件，评分支持一位小数。整库备份后执行 `sql/county_exam_decimal_grade_v1.sql`，核对答卷和评卷明细的得分列均为 `DECIMAL(11,1)`。
- 130 前后端切至 `20261207_county_exam_html_v1`。JAR 108,392,035 B，SHA-256 `5bbe8cfc588ac99e61dbb236e991a2d9183a8993db2fbaa3512b640e5c9c4ddf`。前端归档 43,459,870 B、836 文件，首页 SHA-256 `e1ad3f7250672f6746aea59688e7b8ae1c6a736d3625de3a8be3228695de95a1`。MainPID 3853488，NRestarts 0。
- 切换前进行中抽测与课堂活动计数均为 0。Nginx 在 09:28–09:29 切换时有 585 条 502，09:30 起复核时 5xx 为 0，服务 journal 错误 0。真实教师登录、更新 **195/PUBLISHED**、场次 4 草稿、班级范围和评卷入口已复核。隔离环境已走通网页作品与 1.5 分评分，真实机房尚未开考。
- 备份 `/data/backups/xueyeceping/20261207_092541_20261207_county_exam_html_v1`，整库 67,826,764 B，SHA-256 `cf15cff8ffe101540ec43c7762945ffb6d0e3b9f5a446f7e0698ef26fca40627`。回退命令 `python scripts/deploy/deploy_county_exam_html_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261207_092541_20261207_county_exam_html_v1`。恢复上一版前后端并撤下本次更新，保留小数列和作答数据。

## 2026-12-04 · 1.30.116：区域抽测混合卷交卷修复（前后端，无 DDL）

- **来源与根因**：三家 AI 独立实测均复现“含选择、判断或打字题的抽测场次学生无法保存答案、无法交卷，教研员无法关场”。`CountyExamServiceImpl.buildAnswer` 只给操作题填 `normalized_retry_count=0`，其他题型写 NULL，而该列为 `INT NOT NULL DEFAULT 0`，MySQL 严格模式拒写；暂存、最终提交、超时补交、关场共用这一入口，所以全部失败。发布前只读核对 130 正式库该列约束与 `sql_mode` 和本机完全一致，正式环境同样会触发。
- **改动**：所有题型在构造答案时初始化重试次数（后端 1 处）；学生页取卷失败可重试、选项刷新恢复、打字同步失败提示、作品上传与写入答卷两阶段锁住最终提交、默认打字时长对齐后端 5 分钟；组卷页移除不落库的年级/学期/打字时长控件；管理页逐题核对评卷人、关场失败弹窗保留错误、随机抽题题池满分提示；候选班人数过滤停用账号；发布前导出的工作表名带“未发布，仅供核对”。不改表结构、权限、既有成绩。
- **本机验证**：回归用例在旧代码得到 `expected:<0> but was:<null>`，修复后后端区域专项 27/27；前端门禁 100/100、切卷 2/2。隔离库真实浏览器：4 名学生走完超时自动交卷、手动交卷、只暂存未交、未进入四条路径，关场→开评卷→未评完发布被拒→评完发布→锁分；成绩在数据库、明细、汇总、Excel 四处一致（90/75/5/0，均分 42.5）。制品包内业务类 SHA 与本机验收运行时一致（`406f9790…`）。
- **发布**：release `20261204_county_exam_fix_v1`，JAR `b9ac8c655c0d3e0cfbf3a4deeb2c54242ebaea6ce61ea708d9afbbfbe90cedd0`（108,391,309 B），前端归档 `41942be7…`（43,457,427 B，836 文件），首页 `ec3e57a228d31429ff3263844741fed42afe989abd4f1f0086c32474c3f5895c`；MainPID 3838278、NRestarts 0、active/running。发布前课堂活动四项为 0，未用 `--allow-activity`；线上无开启中场次。`inspect→package→check→deploy` 一次通过，后端 22:53:12 就绪。切换窗口 Nginx 502 共 27 个，全部在 22:53 重启分钟内，22:54 后 5xx 为 0；journal ERROR 0；`sys-error.log` 5 条均为启动期慢 SQL 与本次验证触发的教师 403。
- **线上验证**：教师账号（兼 researcher）登录 200；产品更新 **194 / 1.30.116 / PUBLISHED** 真实接口可见；抽测列表、候选班、评卷入口接口 200；教师访问学生接口 403（鉴权边界正确）；首页与验证码 200。**未实测**：线上真实班级的抽测全流程（线上当前无开启场次，且不应在正式库造测试场次）、带图客观题、多评卷教师均分、Excel 在 WPS 的排版。建议下次正式抽测前用一个班做一次演练。
- **备份与回退**：`/data/backups/xueyeceping/20261204_225003_20261204_county_exam_fix_v1`，整库 67,765,464 B，SHA-256 `5c2830e927a741914fdfaa38217ce52c36554d198f83a8a09d974f973c6d71fb`。回退：`python scripts/deploy/deploy_county_exam_fix_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261204_225003_20261204_county_exam_fix_v1`，恢复前端 1.30.115 与后端 1.30.114 并将 194 转 DRAFT，需重启后端，不整库回灌。
- **发布脚本与制品**：`scripts/deploy/deploy_county_exam_fix_130.py`；制品 `output/release-20261204-county-exam-fix-130/`。**教训**：本机增量 `mvn package` 曾报成功但主包仍是旧代码（嵌套 jar 未刷新），本次在独立目录 `clean package` 并以包内业务类哈希与本机验收时比对后才发布。

## 2026-12-04 · 1.30.115：批改页 Python 运行末尾无换行输出丢失（仅前端，无 DDL）

- **来源与根因**：黄颖颖老师（教师账号 `675491`，丹城六小）在批改页运行鲍俊凯的 `鮑某某.py`，状态显示“运行结束”但结果区空白。批改页高版本浏览器走本机 Pyodide，`interactiveWorker.js` 执行完学生代码后直接上报完成，没有刷新 `sys.stdout/sys.stderr`；`print(..., end=" ")` 等末尾没有换行的输出留在 Python 缓冲区。同一份代码走服务器运行可正常返回 `1003 1010 … 1094`，排除题目、后端与判题问题。
- **改动**：`RuoYi-Vue3/src/components/StudentProgrammingQuestion/interactiveWorker.js` 在 Python 执行包装增加 `finally: sys.stdout.flush(); sys.stderr.flush()`。批改页、学生做题页、Python 刷题页共用该 worker；只改调试运行输出，不改判题、提交、成绩、权限或数据库。
- **验证**：同一份代码直接跑 Pyodide，刷新前捕获为空、刷新后完整输出；修复后真实 worker 探针与线上批改页均返回完整 `1003 … 1094`。`npm run test:python-runner` 24/24，`npm run build:prod` 前端门禁 100/100 且构建通过。
- **发布**：release `20261204_python_flush_fix_v1`，前端归档 43,455,317 B / SHA-256 `c4316ac89a2934d0223d05920ca3bde26d645b910636e3d6242010a0b435e490`，836 文件，首页 `04c6df49f53948a02e366c267fe149133076ef55c81a99ba22b38e89be22aad2`；后端 JAR 保持 `20261203_classroom_analytics_score_v1/ruoyi-admin.jar`（108,391,232 B，`34a7aa4952db409fcb224975837d58632fc129e3fe46977d6977144d7329645f`），MainPID 3800627、NRestarts 0、active/running。发布时课堂活动未归零，按用户“现在发布”使用 `--allow-activity`，仅做 Nginx 前端目录热切换；切换后 Nginx 5xx 0、journal ERROR 0。
- **现场复核**：黄老师账号 `675491` 在批改页运行鲍俊凯同一份作品，终端输出 `1003 1010 1017 1024 1031 1038 1045 1052 1059 1066 1073 1080 1087 1094`；实际加载 `interactiveWorker-BqddcLrG.js`。旧首页缓存仍会加载旧 worker，需 `Ctrl+F5` 强制刷新。产品更新 **193 / 1.30.115 / PUBLISHED**，真实教师 `/business/platform-update/list` 可见。
- **备份与回退**：`/data/backups/xueyeceping/20261204_091521_20261204_python_flush_fix_v1`，整库 66,699,956 B，SHA-256 `08297ec1eadef81a5cab8462075c4b3629cb1402928a779a570f994fbd0b1bdb`。回退：`python scripts/deploy/deploy_python_flush_fix_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261204_091521_20261204_python_flush_fix_v1`，仅切回 1.30.114 前端并将 193 转 DRAFT，不重启后端、不整库回灌。
- **发布脚本与制品**：`scripts/deploy/deploy_python_flush_fix_130.py`；制品 `output/release-20261204-python-flush-fix-130/`（含 `manifest.json`、`frontend.tar.gz`、产品更新 SQL）。**未单独实测**：真实学生做题页与 Python 刷题页浏览器复验；两处复用同一 worker。

## 2026-12-03 · 1.30.114：课堂学号、Python 学情、题库引用与学生历史成绩分母（前后端，无 DDL）

- **来源与改动**：按用户要求把 12-02、12-03 两批本机改动一起发布。①课堂监控普通/分组视图学生卡片统一以学号为主身份、不带 `#`，机位/IP 移到第二行小字，无学号显示“学号未登记”；②拓展课操作行新增“Python 学情”，新增 `GET /business/python-practice/teacher/analytics/student`，汇总接口扩展账号、真实班级、座位号、学生×题目矩阵、完成/通过口径与 5 组图表；③题库 Python/画程题新增 `POST /business/question/{id}/reference`，他人公开 Python 题不复制隐藏测试点、参考代码与 `analysis`，Python 引用题不带年级/学期；④移除题单题目确认文案改为如实说明版本机制；⑤学生历史成绩 `selectHistoryScores` 分母与分项满分统一按课程全部题计算，漏做题显示 `0/满分`（根因引入于 `2aaa949`，本机库复现 8,205 个口径分裂组合）。
- **独立审查修复**：12-02 两名子代理只读审计后修复薄弱题“常见问题”对真实判题码显示“未做”、知识点通过率口径不一致、学情 `practical_mode` 判定与学生侧不一致、题目比率分母信任独立 SQL 聚合 4 项；新增 `PythonPracticeAnalyticsTest` 6 项、`StudentHistoryScoresMapperTest` 3 项（真实 MyBatis + SQLite 执行，旧 SQL 下 2 项失败且失败值即截图现象）、`QuestionReferenceServiceTest` 补 `analysis`/年级学期断言。
- **范围**：后端 `PythonPracticeService`、`PythonPracticeMapper(.xml)`、`QuestionReferenceService`（新）、`PythonPracticeTeacherController`、`BizQuestionController`、`BizStudentAnswerMapper.xml`；前端 `classroomDesktop/index.vue`、`studentIdentity.js`（新）、`ExtensionClassPanel`、`pythonPractice/index.vue`、`analytics.js`（新）、`PythonAnalyticsDrawer.vue`（新）、`question/index.vue` 及三个子组件、`questionWorkbench.js`。工作区同时含 1.30.111–113 已上线源码，本次制品为当前工作区全量，无夹带未复核改动。
- **本地验证**：后端全量 **1224 项 0 失败/4 跳过**；前端 `build:prod` 7 组门禁 **100/100**（登录 9、课堂身份 13、题库 34、学情 8、Python 运行 24、教材 12）+ 构建通过；`mvn clean package` 成功。
- **发布**：release `20261203_classroom_analytics_score_v1`，JAR 108,391,232 B，SHA-256 `34a7aa4952db409fcb224975837d58632fc129e3fe46977d6977144d7329645f`；前端归档 43,461,410 B，SHA-256 `0c82cd9268a72fdd6916f3c1393510c77794ad5fe8b74f83919ea73562d503cf`，836 文件，首页 `63f55d911fbd16b00212ac37e928a587e0ca44c0a31b559cfa9be653f753e07b`；MainPID 3800627、NRestarts 0、active/running。发布时课堂活动四项均为 0，未用 `--allow-activity`。systemd 18:24:15 Started；切换窗口 Nginx 5xx 80 条全部在 18:24 分钟内（后端启动约 20 秒），**18:25:00 之后 0 条**；journal ERROR 0；`sys-error.log` 4 条均为重启后 Druid 冷缓存慢 SQL（1.1–4.0 s），无业务异常。产品更新 **192 / 1.30.114 / PUBLISHED**（18:24:36）。
- **现场复核**：`inspect` 前后端均指向新 release，JAR/首页 SHA 与制品一致；首页 200、验证码 200；真实教师 `getInfo` 200、`platform-update/list` 见 192/1.30.114/PUBLISHED、`teacher/plans` 200（5 份）、**新学情接口真实命中**（已发布题单 32 名学生 × 12 题 = 384 个单元格，200）。**未实测**：真实学生账号历史成绩弹窗、真实拓展班“Python 学情”入口浏览器验收、真实机位助手 IP/分组视图。
- **备份与回退**：`/data/backups/xueyeceping/20261203_182132_20261203_classroom_analytics_score_v1`，整库 66,612,875 B，SHA-256 `a4e0c3845286ad4c931a10a282d8d08eecb0960b3b16f5e298652f958dc8d6d0`。回退：`python scripts/deploy/deploy_classroom_analytics_score_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261203_182132_20261203_classroom_analytics_score_v1`，恢复 1.30.113 前后端并将更新 192 转 DRAFT，不整库回灌。
- **发布脚本**：`scripts/deploy/deploy_classroom_analytics_score_130.py`（复用 1.30.99 骨架）；验证 `scripts/deploy/verify_classroom_analytics_score_130.py`；制品 `output/release-20261203-classroom-analytics-score-130-v1/`。
- **遗留**：学情是否按 `plan_id` 聚合历史版本进度（方案 b）待用户决策；本批源码仍未提交 Git。

## 2026-12-01 · 1.30.113：教研活动发布入口拆分（前后端，无 DDL）

- **来源与改动**：郑琦老师反馈"上传有问题、听课反思和课程资源分不开"。详情页「发布留言」拆为「发课堂反思 / 发活动纪实 / 发课程资源」三个独立入口（悬浮说明，课程资源为主按钮，≤600px 换行）；弹窗删除"内容类型"切换，标题/保存按钮/成功提示固定为入口类型。课程资源前端必填校验（含数字课次的课次号>0）并定位到第一个未填项；附件合计超 50 MB 提示带具体 MB；修复原有缺陷——被拒附件因 el-upload 在 `ElMessage.error` 渲染时回传 v-model 而残留并随保存提交，现改为回传完成后再剔除。后端仅 `ResearchActivityUploadService` 的 rar MIME 白名单补 `application/x-rar`、`application/x-compressed`、`application/x-compress`，RAR4/RAR5 文件头校验不变。
- **范围**：前端 `researchActivity/detail.vue`、`components/PostComposer.vue`、`components/AttachmentFields.vue`；后端 1 个类 + 新增单测 2 项。与线上逐条目比对：JAR 仅 `ResearchActivityUploadService.class`（及其内部类的行号表）不同；前端 505 文件中仅 5 个变化（上述三组件的 js/css），无夹带。证据 `output/jar-diff-20261201/{comparison.json,frontend-comparison.json}`。
- **本地验证**：后端全量 **1209 项 0 失败/0 错误/4 跳过** + `ruoyi-admin` 34 项；前端 8/8 与 `build:prod` 通过；本机浏览器实测三入口、空表单保存 0 请求、经 Bandizip 校验的真实 RAR4/RAR5 以三种新 MIME 上传成功、改名 `.rar` 的文本被拒、超限提示带 MB、三类编辑保存。**未实测**：真实教师手动选文件（生产不造测试留言）。
- **发布**：release `20261201_research_publish_entries_v1`，JAR 108,377,603 B，SHA-256 `06fb08dbd3887cfc43b29c41d78ce7ba30ecbf3ec6da9e64494793e5ec99e91a`；前端归档 43,440,555 B，SHA-256 `394cdd16c7d8e1e4452fcdd58c41aa332a08903dbd60ae2cb1841ebdec72173f`，832 文件，首页 `45124736b5f468569f5d286273d9eae9dcf89ca599b6ee05184866542046305a`；MainPID 3748768、NRestarts 0、active/running。发布时课堂活动四项均为 0，未用 `--allow-activity`。systemd 19:40:20 重启，切换窗口 Nginx 5xx 47 条（全部 502：座位助手轮询 32、验证码 7、在线状态 6、心跳 1、会话 1），19:40:46 后为 0；journal ERROR 0；`sys-error.log` 仅 4 条 Druid 慢 SQL 提示（3 条为重启后冷缓存 1.9–3.9 s，无异常）。产品更新 **191 / 1.30.113 / PUBLISHED**（19:40:45）。
- **现场复核**：真实教师 681108 `getInfo` 200、平台更新列表可见 191/1.30.113/PUBLISHED、教研主题列表 200（10 条）；生产首页 SHA 与发布清单一致；浏览器只读打开主题 18（12 条留言），三按钮、悬浮文案、「发布课程资源」弹窗标题与无类型选项均正确，弹窗取消未保存。
- **备份与回退**：`/data/backups/xueyeceping/20261201_193718_20261201_research_publish_entries_v1`，整库 64,507,018 B，SHA-256 `03819119332ddb6d1af4e33749a876955b06e2f7de0d3a9d30cfb642dc9ca5b4`。回退：`python scripts/deploy/deploy_research_publish_entries_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261201_193718_20261201_research_publish_entries_v1`，恢复 1.30.112 前端与 1.30.110 后端、更新 191 转 DRAFT，不整库回灌。
- **发布脚本**：`scripts/deploy/deploy_research_publish_entries_130.py`（复用 1.30.99 骨架；线上基线为前端 `20261130_class_average_v1` + 后端 `20261125_scoring_item_name_guard_v1` 的混搭状态，OLD_* 分别指定）；验证 `scripts/deploy/verify_research_publish_entries_130.py`；制品 `output/release-20261201-research-publish-130-v1/`。
- **遗留**：存量 3 位老师把课件挂成课堂反思附件（主题 18），转成课程资源需补课程信息，待用户确认后再处理。

## 2026-11-30 · 1.30.112：成绩查询班级均分对比（仅前端，无 DDL）

- **改动**：年级视图单课显示班级均分，多课或全部课程显示班级课均分。先算每名有效学生的课程均分，再对班内学生等权平均；纵轴固定 0–100。缺考、请假、未提交排除，真实零分参与，操作待批按已有分计入并显示待批条数。红榜、潜力榜仍按作业分排序，多课列名为「累计作业分」。
- **范围**：仅 `RuoYi-Vue3/src/views/business/score/index.vue`、`components/charts/ClassScoreChart.vue`、`components/GradeOverview/StudentRankList.vue`。后端 JAR 不变，仅执行 `sql/platform_update_1_30_112_20261130.sql`；无表结构、API、配置或缓存变更。
- **本地验证**：源码基线 `fb42a9b` 隔离重建；成绩与排名 **19/19** Node 测试通过，`npm run build:prod` 通过。与线上 832 文件前端相比，去哈希和样式作用域后仅 `ClassScoreChart.js`、`StudentRankList.js`、`index.js` 三个模块有差异，无夹带。证据 `output/release-20261130-class-average-130/`。
- **发布**：release `20261130_class_average_v1`，前端归档 43,438,683 B，SHA-256 `e39a156bd137c278ec449372c3eab3520c26be585ae3f01e4d831b5f0b14321e`，832 文件，首页 `f872470a43a589280ee6ce40d0d486a4eae453313bf5ff3b1e64b5967dd544af`；后端仍为 `20261125_scoring_item_name_guard_v1/ruoyi-admin.jar`（`c4d8cd62…`），MainPID 3646245、NRestarts 0、active/running。真实教师登录后核对 2021 级全部课程和单课两种模式，603–607 班图表均为 0–100，人数/有效课次/待批提示和榜单列名正确，390px 可打开，页面脚本错误 0、业务 5xx 0。
- **现场复核**：首页与验证码均 200；发布后 journal ERROR 0、Nginx 5xx 0。教师接口同时看到更新 **190 / 1.30.112 / PUBLISHED** 与 **189 / 1.30.111 / PUBLISHED**。教材第13课 13 条资源、第12课重复包归并、压缩课件样本及下载/预览/视频再次通过。
- **备份与回退**：`/data/backups/xueyeceping/20261130_122954_20261130_class_average_v1`，整库 62,601,383 B，SHA-256 `30ff4467738af5cc33854f42713b27ee254c0ee99178fb425b66c7980dbe8051`。回退：`python output/release-20261130-class-average-130/deploy-score.py --mode rollback --backup-dir /data/backups/xueyeceping/20261130_122954_20261130_class_average_v1`，仅切回 1.30.110 前端并将 190 转 DRAFT；后端不重启、不整库回灌。
- **证据**：`output/release-20261130-class-average-130/{teacher-verification.json,teacher-all.png,teacher-single.png,artifacts/remote-state.json,frontend-comparison.json}`；发布脚本 `output/release-20261130-class-average-130/deploy-score.py`。

## 2026-11-30 · 1.30.111：电子教材课例资源整理（仅数据）

- 130 正式站 1.30.111 仅整理课例资源数据。六上第13课独立提供教案、课件、师生任务单和7段微课。新增 13 条资源，更新 195 条，归并 32 条展示记录。源包保留，希沃 ENBX 仍可下载，待原工具导出 PDF。
- 第13课 PPT 下载版从 18.0 MiB 降到 8.1 MiB，24 页均核对，原包原件保留。
- 核对 103 份至少 20 MiB 的已上架 PPT，切换 64 份通过逐页复核的压缩下载版，合计节省 2.23 GiB。原件继续保留，线上 PDF 预览沿用。
- 正式教师核验 13 个新增原件的下载和对应预览/视频端点，确认第12课重复包消失、第13课预览可打开、更新 189 / PUBLISHED 可见。仅数据与文件，无 DDL、应用重启。
- 数据库备份 `/data/backups/xueyeceping/20261130_121940_20261130_textbook_resources_cleanup`，SHA-256 `37129563bdb14137ce6261dab0d8b6ed769babec21410960973c05538ef1b3e1`。回退用备份中的 `rollback.sql` 恢复本次资源记录及产品更新状态。


## 2026-11-25 · 1.30.110：题库评分项空名称保存失败修复（仅后端，无 DDL）

- **来源**：每日 00:00 定时巡检（automation-2128ccd9）诊断时间线定位——11-24 10:43 汉章小学教师 683484 两次保存文件操作题 500：`BizScoringItemMapper.insertBizScoringItem` 动态 SQL 对空 `item_name` 跳列，`biz_scoring_item.item_name` 非空无默认值直接 SQL 异常，教师只看到保存失败。
- **改动（后端）**：`BizQuestionServiceImpl.insertScoringItems` 前置校验评分项名称（含 null/空白），空则抛 `ServiceException`「评分项名称不能为空，请补全第 N 项评分项的名称后再保存」；新增/更新题目两条路径共用。前端与 1.30.109 逐字节一致，无表结构变更。
- **验证**：新增 `BizQuestionScoringItemNameTest` 3 项（空白/null 拒绝+序号提示、合法双项正常插入）+ 相邻既有 `BizQuestionPracticalImageMaxCountTest` 5 项全过；后端全量 **1207 项 0 失败/0 错误/4 跳过**；fat jar 打包通过。**未实测**：真实浏览器保存文件操作题弹提示（无生产环境复现条件，靠单测与逻辑审查）。
- **发布**：release `20261125_scoring_item_name_guard_v1`，JAR 108,377,556 B，SHA-256 `c4d8cd625c4d9c79593b4499b622f6bfeecae8854b600c5eb86127d28132980c`；前端归档与 1.30.109 相同（首页 `bb5b7490…` 不变，832 文件）。MainPID 3646245、NRestarts 0、active/running；部署后 journal ERROR 0；真实教师登录 OK、产品更新 **188 / 1.30.110 / PUBLISHED** 可见、诊断接口 200。发布时课堂活动 4 项均为 0，未用 `--allow-activity`。
- **备份与回退**：`/data/backups/xueyeceping/20261125_001312_20261125_scoring_item_name_guard_v1`，整库 62,226,389 B，SHA-256 `daa9fb108c7264f9de5268fb57d9ebcf0d25140ae14fe042eed128e042dc8ebe`。回退：`python scripts/deploy/deploy_scoring_item_name_guard_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261125_001312_20261125_scoring_item_name_guard_v1`，恢复 1.30.109 并将更新 188 转 DRAFT，不整库回灌。
- **发布脚本**：`scripts/deploy/deploy_scoring_item_name_guard_130.py`（复用 1.30.99 骨架）。巡检报告：`output/daily-inspection/2026-11-25.md`。

## 2026-11-24 · 1.30.109：阶段一审计修复 + 打字原文对齐（前后端，无 DDL）

- **来源**：按《专属深度 Bug 审查提示词》完成阶段一（成绩与课堂主链）只读审计，修复 5 项；同时纳入另一会话的打字题原文与输入框对齐 CSS 修复（`student/index.vue`，仅样式，`typingPinyin.test.js` 7 项通过）。审计曾把"教师可删有答案课程"定为 P0，经追查 `BUSINESS_BOUNDARIES.md` 2026-09-10 条目与 `contexts/unified-deletion-20260910/ADR-001` 确认为用户既定设计，未改行为。
- **改动（后端）**：①`TeacherGradingController.batchAdoptPythonSystemScores` 返回 `skippedStudents[{studentId,studentName,studentNo,reason}]`，7 种跳过原因各给教师可读文案；②`BizLessonServiceImpl.saveLessonDetails` 经 `carryOverReadyTime` 保留 `auto_advance_ready_time`，`BizLessonAssignmentMapper.batchInsert` 补写该列；③`StudentProgrammingController.submit` 在 `markSafely` 前用 `selectCurrentAssignment` 复核当前课；④`PurgeMapper` 新增 6 条删除（AI 事件/采用审计按 `job_id` 先于任务表、分组快照成员/组按 `snapshot_id` 先于父表、理论/打字重做历史按 `lesson_id`），子查询写法 MySQL/SQLite 通用；⑤`StudentHomeController` 三处当前课判定改用 `selectCurrentAssignment`，`checkin`/`submitAnswers` 补 `@PreAuthorize`。`BizLessonServiceImpl` 删除链路抽为 `purgeInternal` 供普通删除与旧 purge 接口共用，纯重构。
- **改动（前端）**：`grading.vue` 批量采用跳过时改为 `ElMessageBox.alert` 逐人列名+原因；`student/index.vue` 原文字层与输入框共用同一套字体、盒模型、换行策略与 `scrollbar-gutter`，长段落不再错位。
- **验证**：本机后端全量 **1204 项 0 失败/4 跳过**（新增 `PurgeMapperOrphanTablesTest` 4 项真实 MyBatis + SQLite、`carryOverReadyTime` 1 项；`BugReviewRegressionTest` mock 同步改为 `selectCurrentAssignment`）；前端 `build:prod` 通过（登录 9、机位 9、工作台 32、Python 运行 24、教材 12），`gradingRefresh.test.js` 14 项、`typingPinyin.test.js` 7 项；新 JAR 内 `PurgeMapper.xml` 6 条新语句与 `batchInsert` 新列逐项核对就位；dist 内含打字对齐 CSS。**未实测**：真实浏览器批量采用弹窗、推进瞬间 Python 提交的真实并发、学生端打字长段落真实显示。
- **发布**：release `20261124_stage1_audit_fix_v1`，JAR 108,377,424 B，SHA-256 `d160befc896c6cb03b25de4c220d58db20deb62b437dddc37ebae1df487ac9bc`；前端归档 43,436,837 B，SHA-256 `69f742de02293b2519883339edc4bb77180d513110987f7c76b13b7299a4c8c8`（832 文件，首页 `bb5b7490ad002ce8725a35f1a379c72d8dab68bd29f29c6212ab832fcf53bdf0`）。18:58:01 CST systemd Started，MainPID 3643107、NRestarts 0，首页/API 均 200；journal ERROR 0，`sys-error.log` 启动后 3 条均为 Druid 概览页 `slow sql`（已知，每次重启首刷都有）。发布时课堂活动 4 项均为 0，未用 `--allow-activity`。切换窗口 Nginx 5xx 30 条，最后一条 18:58:20，之后归零。产品更新 **187 / 1.30.109 / PUBLISHED**，真实教师 `/business/platform-update/list` 可见。
- **备份与回退**：`/data/backups/xueyeceping/20261124_185541_20261124_stage1_audit_fix_v1`，整库 62,224,575 B，SHA-256 `fd5fd297b0063c76122d0422e46c224dd4fff1a762544381a00e998beb563787`。回退：`python scripts/deploy/deploy_stage1_audit_fix_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261124_185541_20261124_stage1_audit_fix_v1`，恢复 1.30.108 前后端并将更新 187 转 DRAFT，不整库回灌。
- **发布脚本**：`scripts/deploy/deploy_stage1_audit_fix_130.py`（复用 1.30.99 骨架）、`scripts/deploy/verify_stage1_audit_fix_130.py`（服务/日志/5xx/哈希/产品更新/真实教师只读验证）。
- **纪律记录**：审计阶段查本机库密码时误将 `secrets.local.md` 两行凭据回显到终端，已建议用户轮换 130 MySQL/Redis 密码。

## 2026-11-23 · 1.30.108：课程删除修复 + Excel 图片导入 / Python 运行审计修复（前后端，无 DDL）

- **根因**：教师删除“604临时”（课程 991066）报“数据处理失败”。130 日志 12:59:10 `/business/lesson/991066`：`UPDATE biz_lesson_assignment_history SET next_lesson_id = NULL` 触发 `Column 'next_lesson_id' cannot be null`。建表 `sql/lesson_auto_advance.sql` 即 `NOT NULL`，删除链路却要置空，整笔回滚。**所有被课堂推进过（含自动推进）的课程都删不掉**；该课未被推进过（`lesson_id` 侧 0 行），只是被推进到（`next_lesson_id` 侧 3 行，发布时已增至 5 行）。
- **改动（后端）**：`PurgeMapper.xml` `clearAssignmentNextPointersByLessons` 改为 `deleteAssignmentHistoryRowsByNextLessonIds`（与同文件删 `lesson_id` 一侧一致，删行不置空）；`BizLessonServiceImpl` 调用同步；新增 `PurgeMapperAssignmentHistoryTest`（真实 MyBatis XML + SQLite `NOT NULL` 表，复现 990846→991066）。无表结构变更；下游免抽测查询均 `INNER JOIN biz_lesson`，课程删除后历史行自然不再被选中。
- **审计修复（后端）**：`QuestionWorkbookReader` ①图片专用列“存在单元格对象”就算有图 → 改为仅公式/错误格（DISPIMG）才算，否则复制模板行/整列刷格式会把预览撑出几十条空题；②表头匹配前全角→半角、去空白、小写归一化，`题干图片１` 等变体不再静默丢图。新增 2 项测试（修改前 1 道被撑成 60 道、全角表头图 0 张）。`TeacherGradingController` 两个 `/python/run` 入口 64 KiB 校验由 `String.length()` 改为 UTF-8 字节，与服务层一致。
- **审计修复（前端）**：`PythonTerminal.vue` `onBeforeUnmount` 未递增 `sequence` 票据，教师点运行后立刻切换学生作品，旧请求迟到回写 transcript；现卸载即作废。`serverInteractive.test.js` 新增源码断言 1 项。
- **审计结论（无改动）**：题库工作台 5 项修复逐条核查无 bug，已随 1.30.72 稳定运行；3 处无害冗余未动。PY 运行的权限/配额/Judge0 参数/MIME/GBK 编码/错误回显均无问题。Excel v3 的 OneCellAnchor、TwoCellAnchor 跨行 off-by-one、合并单元格、DISPIMG、导出回导经 POI 4.1.2 真实 Workbook 实证正确。
- **验证**：本机后端全量 1199 项 0 失败/4 跳过；前端 `build:prod` 通过（登录 9、机位 9、工作台 32、Python 运行 24、教材 12）；新 JAR 与线上 1.30.107 逐 class 比对，业务代码差异仅本次改动；前端归档去哈希归一化后差异仅 `PythonTerminal` 及引用链，无夹带。
- **发布**：release `20261123_lesson_delete_fix_v1`，JAR 108,376,225 B，SHA-256 `025e4e8a42b8afe6b38feba5de97b26ca59ef05cdf6733547e9f80009d879834`；前端归档 43,438,363 B，SHA-256 `6195d3049ecc12c243b315be22a08bddd41150d51fa38cbf21bce3650540f757`（832 文件，首页 `2f4aa802e0932b2c56d251bc9fa3616dabf3a86a16bd52d3303f4f71356b7cca`）。17:59:45 CST 启动就绪，MainPID 3621986、NRestarts 0，首页/API 均 200，journal ERROR 0，`sys-error.log` 启动后 3 条均为 Druid 概览页 `slow sql`（已知，每次重启首刷都有）。发布时课堂活动 4 项均为 0，未用 `--allow-activity`。产品更新 **186 / 1.30.108 / PUBLISHED**。
- **备份与回退**：`/data/backups/xueyeceping/20261123_175741_20261123_lesson_delete_fix_v1`，整库 61,404,097 B，SHA-256 `2dad67b4e33acf81105deb13000e076c303fec57375604e16c0d23512a8082ae`。回退：`python scripts/deploy/deploy_lesson_delete_fix_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261123_175741_20261123_lesson_delete_fix_v1`，恢复 1.30.107 前后端并将更新 186 转 DRAFT，不整库回灌。
- **未实测**：教师真实在页面删除 991066（发布后课程仍在，35 条学生答案、5 条推进历史；删除不可逆，待用户确认后再执行）；Excel v3 真实 WPS/Excel 多版本样本；真实 PY 上传→提交→教师运行完整链路。

## 2026-11-23 · 1.30.107：Excel 作业批改预览适应页宽（仅后端）

- **改动**：`.xls/.xlsx` 在转换副本上设为一页宽、纵向按需分页。课堂 Excel 页图使用 `page-jpeg-v4-excel1`。基于正式 1.30.106 JAR 替换 3 个类并新增 1 个类，无 DDL、前端、依赖或外置配置变更。
- **发布**：130 release `20261123_excel_preview_fit_v1`，JAR 108,376,327 B，SHA-256 `81fdf188f459bb7bdbd3f4c7acc131a2a318b98e8c6fae32eadce166d00ad38e`。后端 12:08:57 CST 就绪，端口 3009、MainPID 3606946、NRestarts 0。重启期间一次登录探测返回 502，就绪后恢复，后端 journal 错误数 0。
- **验收**：本机 72 项通过。正式四年级 1 班的附件 83232、83250 已定向重算，PDF 和批改页图均从两页变为一页，两张图表和 `47.8` 完整。原件哈希、提交时间、版本和分数复核一致。真实教师桌面 1440px、窄屏 390px 验证通过，产品更新 **185 / 1.30.107 / PUBLISHED** 可见。其他历史预览未批量重算。
- **备份与回退**：`/data/backups/xueyeceping/20261123_120645_20261123_excel_preview_fit_v1`，整库 60,646,478 B，SHA-256 `fd2532dd49768aa6a45d3a75f968b2c3f4b85adc9a15e259085d9fe18676f326`，另含两份旧 PDF 和预览路径快照。执行 `python scripts/deploy/deploy_excel_preview_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261123_120645_20261123_excel_preview_fit_v1` 可回到 1.30.106，并将更新 185 转为 DRAFT。回退保留已生成的新预览，恢复旧布局须另用定向备份，无需整库回灌。验证证据 `output/release-20261123-excel-preview-130/`。

## 2026-11-23 · 1.30.106：Python 刷题判题悬浮提示与题单实时同步（前后端，无 DDL）

**根因与背景**：① 学生在 Python 刷题页（`RuoYi-Vue3/src/views/student/pythonPractice.vue`）点击“运行样例”或“提交”后，判题完成仅在右下角控制台顶部刷新一行小字，无明显弹窗提示，学生在代码区难以察觉判题已完成及通过/错误状态；② 教师在题库修改已加入题单的 Python 题（标题、题干、输入输出说明或测试点）后，由于题单读取快照表（`biz_python_practice_question_snapshot` / `biz_python_practice_snapshot_case`）且原 `PythonPracticeService.addQuestionToVersion` 在 `reusableSnapshotId != null` 时直接复用旧快照跳过内容更新，导致即使把题从题单移除再重新加入仍是旧标题和旧测试点，只能删除整个题单重建。

**改动**：
- **后端题单快照原地实时同步（`PythonPracticeMapper(.xml)`、`PythonPracticeService`、`ProgrammingSubmissionService`、`BizQuestionServiceImpl`）**：新增 `PythonPracticeService.syncQuestionSnapshots(questionId)` 及 `PythonPracticeMapper.{updateSnapshot,upsertSnapshotCase,deleteExcessSnapshotCases,selectPythonSnapshotIdsByQuestion}`。教师在题库更新 Python 题面（`updateBizQuestion`）、保存判题配置与测试点（`saveTeacherConfig`）或验证参考代码通过（`validateTeacherQuestion`）时，以及在题单移除题目后重新加入时，均保持原 `snapshot_id` 与同序号 `snapshot_case_id` 不变，原地刷新题面、配置与测试点（并清理多余旧序号测试点），100% 保留学生草稿、历史提交和刷题进度。无 DDL 变更。
- **前端 Python 刷题判题结果悬浮弹窗（`RuoYi-Vue3/src/views/student/pythonPractice.vue`、`RuoYi-Vue3/src/views/business/pythonPractice/index.vue`）**：学生主动点击“运行样例”或“提交”并判题进入终态时，在工作区中上方（兼容全屏模式）弹出悬浮结果提醒卡，区分 `ACCEPTED`（翠绿动态打勾勋章 SVG + 3.6s 自动消失 + 正式提交通过带「下一题 →」快捷跳转按钮）、`PARTIAL`（琥珀闪电 SVG + 4.5s 自动消失）、未通过/报错（珊瑚红摇晃叉号告警 SVG + 具体错误类型与首行报错原因 + 4.6s 自动消失），底部带倒计时进度条，支持鼠标悬停暂停和手动关闭；同时更新题单设计页提示文案。

**制品与发布**：release `20261123_python_practice_ux_sync_v1`；JAR `108,372,545B` / SHA-256 `caa8a91e6cbce1cd1e164653a3d60f7eebdfff0f5fa21ea5afa736a7811507c2`；前端 832 文件，归档 `43,435,627B` / SHA-256 `0c21175cf8c400a3e5185ab50b294c7cf75d76f337d3d715b0815e2fad760e87`，首页 SHA-256 `4ae9e8639672338ef69e3da870ee15f5b15e472b4cd616e7787f2cbd724e2fec`。服务 `active/running`（`2026-11-23 09:12:13 CST`）、MainPID `3600316`、NRestarts `0`；产品更新 **184/1.30.106/PUBLISHED**，真实教师 `/business/platform-update/list` 接口实测可见。check 时近 5 分钟 `answer5=248`（`checkin10=0, judging=0, ai=0`），按用户“现在发布替换”明确指令使用 `--allow-activity` 切换；切换窗口与切换后 Nginx 5xx 为 `0`、后端 journal ERROR 为 `0`。

**备份与回退**：`/data/backups/xueyeceping/20261123_090932_20261123_python_practice_ux_sync_v1`，整库 `database.sql.gz` `60,455,269B` / SHA-256 `ab9dd24ede5fd187546bda9f5c662b72d2ea46ce293164ad1701aca1d2db8ada`。回退命令：`python scripts/deploy/deploy_python_practice_ux_sync_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261123_090932_20261123_python_practice_ux_sync_v1`（恢复 1.30.105 前后端并将更新 184 转 DRAFT，不整库回灌）。

**验证**：本机 `PythonPractice*Test,Programming*Test` 62/62 PASS，前端 `pythonPracticeRace.test.js` 6/6 PASS、`npm run build:prod`（入口 gzip `562,790B`）通过；线上首页/JAR SHA-256 命中、验证码 200、真实教师 `19157727791` 登录查询 `/business/platform-update/list` 可见 `184/1.30.106/PUBLISHED`、查询 `/business/python-practice/teacher/plans` 返回 200（5 份题单），进程日志 0 ERROR、Nginx 0 个 5xx。证据见 `output/release-20261123-python-practice-ux-sync-130/{manifest,remote-state,online-verification}.json`。

## 2026-11-20 · 1.30.105：文档转换自愈加固与诊断中心升级（前后端，无 DDL）

**根因与背景**：11-20 上午 08:00–10:59 期间旧 JVM 因 `jspawnhelper` 版本不匹配无法启动 `ps`/`soffice.bin`，旧版 `FileConversionUtils` 在进程探测异常时静默返回 `0`、重启后不核实真实 `soffice` 存活即标可用、把环境故障与文件损坏混同误标“不可转换”，且在队列满时不回滚重试计数、超时中断后未清理线程 `interrupted` 标志，导致当日 109 份 `CURRENT` 有效学生作品（石浦中学金姿月课 991029《云计算》1 班 42 份、丹城六小课 990885《算法的多样性》4 班 33 份含 3 份误标不可转换、丹城六小课 990934《图表呈现》3 班 30 份、文峰学校课 991022《网页表格制作》2 班 4 份）耗尽 `retry_count=3` 后被教师端与后台重试永久锁死；系统诊断中心此前仅查旧表计数，缺乏当前版本附件积压、异常班级分布与在线自检/恢复入口。

**改动**：
- **引擎层（`FileConversionUtils`）**：Linux 进程探测只查 `soffice.bin`，失败返回 `-1`、记录 `lastProcessProbeError` 并 60s 节流 `WARN`；`startOfficeManagerInternal` 启动后最多等待 10s 实证 `soffice` 进程存活，无进程即标 `serviceAvailable=false`；新增 `IsolatedFailureKind` 将 `INFRA_FAILURE` 与 `DOCUMENT_FAILURE` 隔离（环境故障不再误标不可转换）；超时中断前若有探测错误则跳过毒文件记次；转换入口 `finally` 统一清理 `Thread.interrupted()`；新增单飞守护的端到端 `runConversionSelfTest()`。
- **双通道收口与重转解锁（`BizStudentAnswerMapper`、`PracticalArtifactMapper`、`PracticalAttachmentConversionService`、`AsyncConversionWorkerService`、`PracticalArtifactService`、`TeacherGradingController`、`grading.vue`）**：旧通道仅扫 `practical_version_id IS NULL`，新附件通道仅扫 `CURRENT` 版本；队列满未入队时回滚重试计数；异常 `catch` 清理 `Thread.interrupted()` 并同步旧表预览状态；解锁 `retryCount>=3` 非不可转换作品及 `>=10min` 超时 `pending/converting`（含 `OFFICE` `previewStatus`）的人工重转；左侧学生列表状态优先取主附件实时状态。
- **系统诊断中心重做（`ConversionDiagnosisService`、`SystemDiagnosisController`、`api/monitor/diagnosis.js`、`views/monitor/diagnosis/index.vue`）**：新增 `/monitor/diagnosis/libre-office/self-test` 与 `/monitor/diagnosis/libre-office/recover`；面板展示引擎真实健康/进程探测状态、僵尸积压告警（`zombieBacklog`）、6 组核心指标卡、异常班级与课程明细表、近 7 天失败原因分布表及带健康门禁的一键恢复弹窗。无 DDL 变更。

**制品与发布**：release `20261120_libreoffice_diagnosis_v1`；JAR `108,370,999B` / SHA-256 `26eecde6ad248409c73e8e1fcd5d083140d60589851678ac805b1e53dbbfa93c`；前端 832 文件，归档 `43,427,751B` / SHA-256 `05dc6d83eb81bf76e292ac11ce0b36e5ba2069075ee404a56c8ea66e30ec3e9e`，首页 SHA-256 `9132ac9981e685d7795fc238db36b30f0017b6660de089a00f434097e77d861f`。服务 `active/running`、MainPID `3578169`、NRestarts `0`；产品更新 **183/1.30.105/PUBLISHED**，真实教师 `/business/platform-update/list` 接口实测可见。check 时近 5 分钟 `answer5=144`（`checkin10=0, judging=0, ai=0`），按用户“现在发布”明确指令使用 `--allow-activity` 切换；切换窗口 `16:28–16:29` 约 15 秒，Nginx 5xx `252` 条（最后一笔 `16:29:21`），`16:31` 后 5xx 为 `0`。

**备份与回退**：`/data/backups/xueyeceping/20261120_162700_20261120_libreoffice_diagnosis_v1`，整库 `database.sql.gz` `60,362,152B` / SHA-256 `75738f3b6b39a9d83e468f07dbbee8b39f1492fa755e290811915924e88028c1`。回退命令：`python scripts/deploy/deploy_libreoffice_diagnosis_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261120_162700_20261120_libreoffice_diagnosis_v1`（恢复 1.30.104 前后端并将更新 183 转 DRAFT，不整库回灌）。

**验证与线上恢复结果**：
- 本机验证：`ruoyi-business` 定向单测 73/73 PASS、`ruoyi-admin` `SystemDiagnosisControllerConversionTest` 3/3 PASS、`ruoyi-business` 全量 1191 项（0 失败/0 错误/4 既有跳过）PASS；前端 `gradingRefresh`+`gradingRetryPreview` 20/20 PASS、`npm run build:prod`（入口 gzip `562,827B`）通过。
- 线上自检与恢复：`POST /monitor/diagnosis/libre-office/self-test` 135ms 通过（产出 `10,465B` 有效 PDF，`healthy=true, processCount=2`）；调用 `POST /monitor/diagnosis/libre-office/recover?includeUnconvertible=true&recentHours=24` 匹配并触发 110 条任务。
- 班级恢复核验：**石浦中学金姿月课 991029《云计算》1 班 42/42 全部转换成功**（该课其余 2/3/4/5/6/7/9/10 班同样 100% 成功）；**丹城六小课 990885《算法的多样性》4 班 33/33 全部转换成功**（含此前受 `jspawnhelper` 牵连误标不可转换的 3 份）；**丹城六小课 990934《图表呈现》3 班 30/30 全部转换成功**。文峰学校课 991022《网页表格制作》2 班的 4 份 `3.5MB` `.docx`（`85823/85825/85829/85831`）实测为损坏 ZIP/排版死循环毒文件（`DocxConnectorNormalizer` 报 `IllegalArgumentException`，送入 `soffice.bin` 会触发 100% CPU 超时），已被新隔离机制自动隔离并标记“该文件无法转换为预览”，池随即恢复 `healthy=true, processCount=2, inFlight=0`。证据见 `output/release-20261120-libreoffice-diagnosis-130/{manifest,remote-state,online-verification}.json`。

## 2026-11-20 · 1.30.103/1.30.104：教研图片权限、通用资源 404 与文档转换恢复（两次后端发布，前端不变）

**根因一（图片 404）**：`ResourceAccessMapper.selectQuestionOwnerByResource` 查询了 `biz_question.dept_id`，但该列在基础表与全部迁移中都不存在；本机库原 SQL 报 `ERROR 1054 Unknown column 'question.dept_id'`。教研活动图片、头像等没有答案/题目/区域抽测/免抽测归属的通用资源都会走到该查询，异常被 `CommonController` 通用 catch 转成 404；题库文件因提前命中归属分支不受影响。登录页图片走 `LoginPreviewService`，所以仍正常。

**根因二（Word/Excel/PPT 转换）**：130 后端自 11-17 18:34 起运行在旧 JVM Java 21.0.13.0；系统 openjdk 包在 11-18/20 已升级到 21.0.13.1，旧 JVM 无法 spawn 新的 `jspawnhelper`，日志持续报 `Cannot run program "ps"/"soffice.bin": Failed to exec spawn helper` 与 `Incorrect Java version`，导致 soffice 起不来、`processCount=0`、队列积压。后端重启后新 JVM 与 jspawnhelper 对齐，未额外改系统包。

**1.30.103**：删除 `question.dept_id` 选择，新增真实 MyBatis+SQLite 的 `ResourceAccessMapperSchemaTest`；release `20261120_resource_access_fix_v1`，JAR 108,352,806B / SHA-256 `984dfaa8e247a0a7cfa29c61e69cc5c4b8c4966b3bcbea7cc43582fa0e76d51f`，首页仍 `aabc71b2d63ea8c598442d0d29d155a1014fe0c5eb80139c392e79cdff26a161`。备份 `/data/backups/xueyeceping/20261120_122044_20261120_resource_access_fix_v1`，整库 59,556,026B / SHA-256 `b59422ea12ff6bd567cd1d6a0223c909977850686cd382fc0ee86466c082f678`；产品更新 **181/1.30.103/PUBLISHED**。发布时 5 分钟内有 13 条学生提交，按用户“现在部署”指令使用 `--allow-activity` 覆盖课堂活动门禁。

**1.30.104**：补教师/教研员可读教研图片、已登录用户可读头像（学生仍不可读教研图片）；release `20261120_resource_access_role_fix_v1`，JAR 108,352,945B / SHA-256 `9262e376c26012778e238bbcd79c1ae07ba0af3d9aa47a8f931133b469b9e735`，前端沿用 1.30.102 构建；MainPID `3549207`、NRestarts 0、active/running。备份 `/data/backups/xueyeceping/20261120_123115_20261120_resource_access_role_fix_v1`，整库 59,556,803B / SHA-256 `64b05a93140cbf2fb26d08d0337a2809a7112136280eb415cc13ae71838e9d67`；产品更新 **182/1.30.104/PUBLISHED**。发布前课堂活动已归零。

**发布窗口影响（如实记录）**：1.30.103 切换时旧 JVM 因历史卡死转换线程退出慢，12:22:34–12:24:04 约 90 秒；Nginx 5xx 4,001 条（绝大多数为机房 `seat-helper/student/status` 与 `device/pair/poll` 轮询），最后一条 12:24:24，之后恢复 0。1.30.104 切换 12:33:01–12:33:16 约 15 秒，5xx 857 条，最后 12:33:21，之后 0。两次均为用户明确要求“现在部署”；未发现成绩、答案或课程数据写入异常。

**验证**：本机 `mvn -pl ruoyi-admin -am clean package -DforkCount=0` BUILD SUCCESS（业务模块 1174 项 0 失败/0 错误/4 跳过，admin 31 项 0 失败/0 错误；`ResourceAccessServiceTest` 14 项含教师/教研员/学生角色断言）。线上真实教师 681108、教研员 laoda、管理员请求教研图片/头像/题库 PDF 均 200；浏览器 1440 打开教研详情 6 张图全部 `naturalWidth>0`、0 个 `/common/resource/view` 失败（截图 `output/playwright/research-image-1.30.104.png`）。LibreOffice 重启后 `ps` 可见 2 个 `soffice.bin`，诊断 `healthy=true/process=2`；手动触发预览重试完成任务 38 个并刷新 `lastSuccessAt`。真实教师产品更新列表可见 1.30.104/1.30.103 PUBLISHED。

**回退**：1.30.104 → `python scripts/deploy/deploy_resource_access_role_fix_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261120_123115_20261120_resource_access_role_fix_v1`；再回 1.30.102 → `python scripts/deploy/deploy_resource_access_fix_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261120_122044_20261120_resource_access_fix_v1`。只恢复旧应用配置与版本，不整库回灌。

## 2026-11-17 · 1.30.102：电子教材选字、课程级打字时长、画程答案预览与拓展课座位号（前后端 + 2列DDL + 私有文字包）

**改动**：电子教材原页支持鼠标选字/Ctrl+C，新增文字侧栏和临时改字；文字页接口沿用原教材页权限，逐页旁文件绑定页图SHA与尺寸。课程选题列表展示年级/学期/课次，教师可只读预览他人公开画程答案；打字题时长覆盖只写当前课程 `biz_lesson_question.typing_duration_override`（可空INT，1–30分钟），不改题库原题。拓展班新增 `biz_extension_class_member.seat_no`（可空INT），成员按座位号显示/排序、可逐个调整，班内冲突由服务拒绝；新成员按班内最大座位号递增。旧行政班学号仍留作学籍信息，但拓展课成员/签到UI改显示座位号。

**工作簿序号复排（2026-11-17后续）**：用户指定按 `work/untrusted/python-roster/python编程-原始.xlsx` 序号排列。工作簿共30人；线上当前29名有效成员与工作簿除叶梓青外29人逐名匹配。按工作簿序号更新座位号：叶梓青为第2号并保留空位，不改签到历史快照、不改学籍。通过教师接口完成30次更新（含循环换位暂存号999并已清除）；最终核对29人座位完全对应序号、座位号唯一、无999；签到冻结名单仍有叶梓青历史记录且不分座位。更新前成员表备份 `/data/backups/xueyeceping/20261117_211631_python2026_seat_order_v1`，5,092B，SHA-256 `1d5b812a9429a6be3c4c0712490150ee72f79907b064ee15e89e7d4a240241f1`；操作报告 `output/python2026-seat-order-130/seat-order-result.json`。

**制品与发布**：release `20261117_textbook_typing_seat_v1`；JAR 108,352,732B / SHA-256 `4078de9d0669cdd70537155a5ae7a3a54411a776c71aa328120edd5273b18c17`；前端832文件，归档43,418,807B / SHA `a492e1dc225ef080cdecff6e0d2b2de1cc8869f65be21ddf38f9aec75201fdc2`，首页SHA `aabc71b2d63ea8c598442d0d29d155a1014fe0c5eb80139c392e79cdff26a161`。切换前执行 `sql/lesson_typing_duration_override_v1.sql` 与 `sql/extension_member_seat_no_v1.sql`；两列后检可空INT、打字非法值0、拓展成员座位空值0/班内重复0。`TEXTBOOK_ROOT` 在线上 env 原已指向 `/data/apps/xueyeceping/shared/textbook`，文字包只含按册 `text/*.json`，不覆盖教材页图；1840文件逐个SHA核验一致。服务 active/running、MainPID `3500980`、NRestarts 0；首页和验证码 HTTP 200；发布后 journal ERROR 0。产品更新 **180/1.30.102/PUBLISHED**，真实教师 `/business/platform-update/list` 可见。

**备份**：`/data/backups/xueyeceping/20261117_183302_20261117_textbook_typing_seat_v1`，整库 `database.sql.gz` 58,482,172B，SHA-256 `7772288d866fa676322349749403b69cfe5312146f616b9aafef061350f7df37`。回退入口：`python scripts/deploy/deploy_textbook_typing_seat_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261117_183302_20261117_textbook_typing_seat_v1`；只恢复旧应用配置与版本、不整库回灌，可保留可空DDL与教材文字旁文件。

**验证**：本机后端全量1173项0失败/0错误/4跳过，前端测试及 `npm run build:prod` 通过。线上教师页文字接口200（页1 OCR方法、8行、46字符），匿名401；教师读取课程990847详情正常（其打字题读取10分钟默认值），公开画程题991905预览含 `answerJson`、无规则字段；拓展班成员API29行座位号已按工作簿1–30序号匹配（叶梓青预留2号），座位号唯一；签到冻结名单30行，叶梓青历史快照不分座位且未更改；更新180可见。**未完成专项**：浏览器UI登录操作超时，未完成正式UI冒烟；学生端页文字、真实保存课程覆盖值未在生产执行；无生产课程覆盖值或历史快照写入。

## 2026-11-17 · 1.30.101：拓展课成员与 Python 题单修复（后端 + 前端 + 1 列 DDL）

**背景**：郑东旭老师（大目湾小学部）`python2026` 拓展班 30 名学生，出现成员看不到登录账号、原班级显示成 `2021级50班`、签到不能补人/改名/看班级、Python 题单一直为空、新建题单目标班级没有拓展班等问题。数据侧当日已先修复：6 名正式账号替换占位账号并迁移今日签到、29 个 `2021级50班` 占位账号硬删除（保留叶梓青 1 个待补学籍），见 `output/python-class-datafix-20261117/report.json` 与备份 `20261117_165501_20261117_python_class_datafix_v1`。

**改动**：后端 `ExtensionTeacherController/ExtensionClassService/BizExtensionClassMapper(.xml)` 增加成员登录账号、年级班级换算（`AcademicYearUtils`）、Excel 导入与模板、批量加人、拓展班内显示名（`renameMember`）、当前课补人（`addLessonMembers`）、签到看板 `absentMembers`；导入姓名先去掉 `^[\d\s]+` 序号前缀再按姓名+入学年份+班级匹配。`PythonPracticeService.managedClasses` 改为 `admin/teacher` 均可看到拓展班目标班级（修复 teacher+researcher 双角色被排除），`GET /teacher/plans` 支持 `extensionClassId` 过滤。前端 `ExtensionClassPanel` 成员抽屉新增登录账号/年级班级列、改名弹窗、Excel 导入与模板下载、年级/班级筛选，签到弹窗新增账号/年级班级列与「补入本课学生」。1.30.100 的验题提示修复一并保留。

**发布**：`releases/20261117_extension_fix_v1`，JAR `73be7a80…`（108,343,504B），首页 `872ef98c…`（826 文件，归档 43,415,145B / SHA `cb2ccd2f…`）；MainPID `3496661`、NRestarts 0、active/running。切换前执行 `sql/extension_member_display_name_v1.sql`（幂等加 `biz_extension_class_member.display_name VARCHAR(30) NULL`，后检 1 列、0 自定义），产品更新 **179/1.30.101/PUBLISHED**，真实教师列表可见。备份 `/data/backups/xueyeceping/20261117_172645_20261117_extension_fix_v1`，整库 58,478,637B、SHA-256 `dfaa195d43d69a6cf2ef7e045813ed7740a4cb622de478eb8ab6f4b1fffd6189`。

**验证**：本机后端全量 1170 项 0 失败/0 错误/4 跳过；前端 21 项 + `build:prod` 通过；本机真实接口冒烟（改名/清空回退、建课后补人幂等、absentMembers、导入 `02鲍泽毅` 归一化 1 成功/2 跳过/1 错误、候选 45 人四年级1班、题单目标含拓展班）；发布 jar 来自干净工作树，未夹带教材选字与打字时长在研改动。130 线上：成员 30 人全部有登录账号和年级班级，签到名单同列，题单 29（extension，PUBLISHED）可见，题单目标出现「拓展班 · python2026」，6 名昵称带序号前缀的成员已写入班内显示名（其余姓名本身无前缀）；教师端 Playwright 只读冒烟通过并截图 `output/playwright/extension-fix-130/`。

**回退**：`python scripts/deploy/deploy_extension_fix_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261117_172645_20261117_extension_fix_v1`，恢复 1.30.100 前端与 1.30.99 JAR，更新 179 转 DRAFT；`display_name` 列可保留（旧后端忽略），不整库回灌。发布脚本首次在 stage 阶段因本地包装函数自引用中断，未切换任何线上版本；修复后重跑成功，第一次备份 `20261117_172507_…` 仅作废未使用。

**遗留**：叶梓青在正式学籍中不存在，仍使用占位账号（`2021715002`，显示六年级50班），待学校提供姓名/学号/班级后补建学籍并迁移成员；未重置任何学生密码。

## 2026-11-16 · 1.30.100：Python题目验证错误提示修复（仅前端热替换）

**改动**：语法错误、运行异常、超时等优先展示中文原因与原始详情；输入不足标记转可读说明；答案错误继续显示输出差异；空输出显示“（空）”；保留换行/缩进并清除旧题验证明细。陈艳蕾老师题991887旧代码缺引号/多输出前缀已于09:40由线上新保存版本纠正，本次不改业务题目。

**发布**：前端 `releases/20261116_python_validation_hint_v1/frontend`，首页 `ecf709ba03627a62c4532b837f2afceeada1371e7aada59b38e94904552684d3`；前端归档43,392,940B、SHA `4f7ed001aa872e080a50b9acf35235be237b9bd9cc1d3b3457f4cbbf82b654af`，825文件，保留旧静态资源。后端仍为1.30.99目录及JAR `e5abdc7b946994a01aee6e52436941057ab6132d0bc0b162cb22e4aa5f59cef6`，MainPID3396873、NRestarts0不变，仅Nginx平滑reload。产品更新 **178/1.30.100/PUBLISHED**，真实教师681108列表可见；只执行 `sql/platform_update_1_30_100_20261116.sql`，无表结构/题目/成绩/权限变更。

**验证**：本机前端72项/0失败、生产构建/资源门禁、实际表格模板模拟5类错误；热替换脚本3项通过。线上首页及变更脚本逐字节匹配、真实教师登录身份与题库查询200（1504题）、更新可见。09:53–09:57后端ERROR及Nginx5xx均0；未在正式环境创建错误题重跑保存链。普通check因课堂活动停止；按用户“发布前端热替换”要求以 `--allow-activity` 继续，check时近5分钟提交308、签到/判题/AI均0；版本/基线/索引检查保持，无后端重启。

**备份与回退**：`/data/backups/xueyeceping/20261116_095359_20261116_python_validation_hint_v1/`，整库56,481,540B，SHA-256 `c11822c0105d731e1af9f7b091e6ef90f88bf5ee5adc8c66d488a2a2bb4f9e4d`；入口 `python scripts/deploy/deploy_python_validation_hint_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261116_095359_20261116_python_validation_hint_v1`，恢复1.30.99前端，更新178转DRAFT；不重启后端、不整库回灌。证据 `output/release-20261116-python-validation-hint-130/{manifest,remote-state,online-verification}.json`。

## 2026-11-13 · 1.30.99：画程提交防吞与提示修复（纯前端，后端制品与 1.30.98 一致）

130 切至 `releases/20261113_flowchart_submit_fix_v1`：JAR 与 1.30.98 完全一致（SHA-256 `e5abdc7b946994a01aee6e52436941057ab6132d0bc0b162cb22e4aa5f59cef6`，发布脚本强制校验，后端零变化）；首页 `1eba5a7dad81023ff1dc0e51a58209d40651bb070fd6e28e131da201db9217af`，`frontend.tar.gz` 43,393,957B / SHA-256 `e35a7f019d9d80698384cc20ed93f555a84a19092c3bae2578e8e90738d149d7`，825 文件；MainPID `3396873`、NRestarts 0、active/running。产品更新 **177 / 1.30.99 / PUBLISHED**，真实教师 681108 `/business/platform-update/list` 实测可见。仅执行 `sql/platform_update_1_30_99_20261113.sql`，未改表结构。

**根因**：童妮娜老师反馈学生订正画程并提交后教师仍见旧版。130 只读实证（课 990859）：屠建豪（草稿 rev16→24 无新提交）、胡沐熙、赵优懿、奚欢等学生草稿持续保存但无对应新提交，且当天后端日志零提交报错——请求未到后端。`StudentFlowchartDialog.vue` submit() 在自动保存 HTTP 在途（2 秒防抖往返窗口）或 flush 期间又有编辑时静默 `return`，无提示；「等两秒再点提交」恰撞在途窗口，故部分学生成功部分失败。教师端无缓存、答案表唯一键完好，均排除。

**改动**：仅 `RuoYi-Vue3/src/components/FlowchartEditor/StudentFlowchartDialog.vue`——新增 `waitForSaved()` 轮询等待在途/排队保存全部落地（含等待期间继续编辑，上限约 6 秒）；独立 `flushing` 防重入且不关编辑监听（submitting 会使 canEdit=false 丢编辑）；失败必弹提示不再静默；按钮 loading 含 flush 阶段。

**本机验证**：`npm run build:prod` 通过（入口 gzip 562,497B）；无头 Playwright 实测（`output/diagnosis-resubmit-20261113/`，人为延迟保存 1.5s 制造在途窗口）：保存中点提交→确认框弹出→提交成功、dirty 立即提交→确认框→成功，8 项全 PASS；两版提交落库且 answer 指针指向最新版。本机库为冒烟补 `biz_flowchart_submission` 两列（幂等 SQL，130 已有）。

**发布与线上验收**：`deploy_flowchart_submit_fix_130.py --mode deploy` 通过。check 时 5 分钟内 299 条提交（签到/判题/AI 均 0），按用户「现在发布」指令使用 `--allow-activity` 跳过课堂活动门禁，版本/基线/索引门禁仍校验；停机为 systemd 重启时长（Spring Boot 约 20 秒）。线上验收：首页 SHA 命中新制品、服务 active/running、真实教师接口见 1.30.99 PUBLISHED。

**发布前备份**：`/data/backups/xueyeceping/20261113_151522_20261113_flowchart_submit_fix_v1/`；整库 `database.sql.gz` 56,095,108B，SHA-256 `0a9dd12eeeb5eb8a608147ce6a3e8b8915d6ccb77a6b69de2d67d6ac19f48482`。

**回退**：`python scripts/deploy/deploy_flowchart_submit_fix_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261113_151522_20261113_flowchart_submit_fix_v1`，回到 1.30.98；更新 177 转 DRAFT；不整库回灌。

**遗留**：990859 等 4 名学生的订正草稿仍在平台，让学生重开画程再点一次「完成并提交」即可交上；教师端 grading.vue 正在批改学生在重交后预览钉旧版（右侧有黄条提示但预览区无标记）为既有次要问题，未在本轮处理。

## 2026-11-13 · 1.30.98：扩展服务监控 129 硬件探针稳定性修复（前后端）

130 前后端切至 `releases/20261113_extension_monitor_v1`：JAR SHA-256 `e5abdc7b946994a01aee6e52436941057ab6132d0bc0b162cb22e4aa5f59cef6`（108,323,266B）；首页 `4547eb60013fd513deed87de47495b51cbc84c0bde38da802292b895c0db74c0`，`frontend.tar.gz` 43,392,819B / SHA-256 `cad5003d33389e4fe8a5f3902d7de631c362c6bcbcc2ece8d5d51cf503354ad0`，825 文件；MainPID `3321939`、NRestarts 0、active/running。产品更新 **176 / 1.30.98 / PUBLISHED**，真实教师 681108 `/business/platform-update/list` 已见。仅执行 `sql/platform_update_1_30_98_20261113.sql`，未改表结构。

**根因**：129 探针经 130→123→129 两跳 SSH，实测 10.8–11.3 秒（130→123 约 0.28s，123→129 约 8.5s），而后端 health 只等 8 秒、探针超时 12 秒；缓存 60 秒过期后的第一轮必然返回 `available=false`/“硬件探针未在 8 秒内返回”，页面闪“129 硬件信息暂缺”；前端首轮无数据时也直接按缺失渲染。

**改动**：①后端改为成功快照优先：有快照立即返回（过期标 `stale` 并后台刷新），首次无快照才同步探测；探针超时 12s→18s、health 等待 8s→21s；同一时刻只允许一个 SSH 进程；刷新失败保留上次成功数据并 15 秒退避。②前端区分“正在探测”和“确认暂缺”，过期数据标“后台刷新中”。

**本机验证**：后端 `clean package` 全量 **1114 通过 / 0 失败 / 0 错误 / 4 跳过**；前端 `npm run build:prod` 通过（入口 gzip 562,549B）。

**发布与线上验收**：`deploy_extension_monitor_130.py --mode deploy` 通过；因 09:32 仍有 1 条 5 分钟内提交（09:28:08，判题/签到/AI 均为 0），按用户“尽快发布、停机尽量 15 秒内”指令使用 `--allow-activity` 跳过课堂活动门禁，版本/基线/索引门禁仍校验。停机 09:33:49→09:34:13（约 24 秒，Spring Boot 启动 19.5 秒，略超 15 秒目标）。线上验收：`hostHardware.available=true`；停轮询 65 秒后两次请求 29/33ms 返回 `stale=true`（旧 `fetchedAt` 09:37:23），13 秒后 34ms 返回 `stale=false`、`fetchedAt` 09:39:43；页面连续 90 秒未再出现“暂缺”。

**发布前备份**：`/data/backups/xueyeceping/20261113_093201_20261113_extension_monitor_v1/`；整库 `database.sql.gz` 55,440,416B，SHA-256 `a5ecef6bb0253617472f0e83242b63c7c46b1e173693c2215651f6a6d7247c0d`。

**回退**：`python scripts/deploy/deploy_extension_monitor_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261113_093201_20261113_extension_monitor_v1`，回到 1.30.97（JAR `9c1a9d30`、首页 `6faf1440`）；更新 176 转 DRAFT；不整库回灌。

## 2026-11-12 · 1.30.97：诊断中心升级与平台概览提速（前后端）

130 前后端切至 `releases/20261112_diagnosis_gov_v1`：JAR SHA-256 `9c1a9d30090b9c0f574c260a923c6a0b47901d6433c8653c8f1138703888313d`（108,322,607B）；首页 `6faf1440b64ce1eb174bb5b981d0f76da7d625ed413ea80384b8fb25b9e6d4a1`，`frontend.tar.gz` 43,392,861B / SHA-256 `5b703f79fe103564be1392ed6dc6f6607a73f0f36bd1b150144851e435b9568c`，825 文件；MainPID `3264464`、NRestarts 0、active/running。产品更新 **175 / 1.30.97 / PUBLISHED**，真实教师 `/business/platform-update/list` 可见（681108 实测）。仅执行 `sql/platform_update_1_30_97_20261112.sql`，未改表结构。

**改动**：①内网 HTTP 下 `navigator.clipboard` 为 undefined 导致复制按钮无反应——诊断中心、教师 Python 提交预览、协同编辑器诊断复制、教研公开分享 4 处统一改用 `utils/clipboard.js` 降级方案。②平台概览快照治理：TTL 60s→300s，预热/冷请求/过期刷新共用单线程共享构建（冷等待上限 15 秒），查询失败不再伪装零值快照、保留旧值并 30 秒退避，响应附 `generatedAt/stale/refreshing` 等状态，页面显示数据时间并在旧值期间自动补取；修复审计发现的预热与冷请求并发双构建、失败覆盖正常快照两项缺陷。③慢 SQL 来源标注：执行线程采集用户名入库（空值显示"来源未记录"，不再推断后台任务），`biz_lesson_checkin` 表名不再用作来源识别，≥3000ms 或运行中优先 critical，历史慢 SQL 建议动态重算，用户名统一截断 64 字符。④诊断中心视觉重构：仪表按原值分级、JVM 一位小数、长 SQL 全文 tooltip、阈值图例统一、时间线"来源"列、历史来源说明；JSON_CONTAINS 两参化并清除已否决多值索引注释。

**本机验证**：后端全量 **1114 通过 / 0 失败 / 0 错误 / 4 跳过**（1.30.96 基线 1074，净增 40：缓存并发/失败退避 12 项 + 诊断规则 14 项等）；前端 `build:prod` 通过、67 项门禁全过；本机冒烟：教研员登录，概览页「数据时间 · 已更新」状态行正常、8 项指标与图表就绪，诊断页历史无用户名慢 SQL 正确显示"来源未记录"、复制报告 toast 正常。

**发布与线上验收**：`deploy_diagnosis_gov_130.py --mode deploy` 全流程一次通过（对比 1.30.96 的登记阶段 SSH 重置），inspect/check 基线门禁全过、发布窗口无课堂活动（作答/签到/判题/AI 均 0）。线上只读验收：首页 SHA 命中新制品、验证码 200、概览接口真实数据量下 52ms/24ms 且带 `generatedAt`、诊断汇总 200/1335ms、真实教师更新列表可见 1.30.97 PUBLISHED。验证脚本 `output/release-20261112-diagnosis-gov-130/verify_online.py`。

**发布前备份**：`/data/backups/xueyeceping/20261112_204125_20261112_diagnosis_gov_v1/`；整库 `database.sql.gz` 55,381,091B，SHA-256 `3077d91738d8f38671935d49b73551c14eeebde060cbce9ce6c98075d5b9dca2`；含 `service.before`、`nginx.before`、`env.before`、`jar.before`、`index.before.html` 与 `release.before.json`。

**回退**：`python scripts/deploy/deploy_diagnosis_gov_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261112_204125_20261112_diagnosis_gov_v1`（校验备份归属后恢复 unit/站点配置、daemon-reload、重启后端、`nginx -t && reload`），回到 1.30.96（JAR `2cb253df`、首页 `1fde9972`）；更新 175 转 DRAFT；不整库回灌。

**生产 SWR 实测**（`observe_swr.py`）：TTL 内 26–46ms；过期后首请求 26ms 返回旧值（`stale:true, refreshing:true`）并触发后台刷新，约 9 秒新快照发布、`generatedAt` 前进——真实数据量下用户路径不再有 9–10 秒同步聚合。**待观察**：机房高峰概览过期首访体验、诊断页在更多真实事件下的来源展示。

## 2026-11-11 · 1.30.96：Python 运行与批改等 22 项缺陷修复（前后端）

130 前后端切至 `releases/20261111_bugfix_v1`：JAR SHA-256 `2cb253df9e7f703f429d6994317a36a5111309003715e87e4ab0042311928be5`（108,317,622B）；首页 `1fde9972c70b5a14698d734a9855bf2cfd867693ede974c264b10a34be6ab562`，`frontend.tar.gz` 43,392,889B / SHA-256 `15c1a391f1382c240912f14df1483353358d00510462c87cf74a8c903b682ff2`，825 文件；MainPID `3162268`、NRestarts 0、active/running，首页与验证码 200。产品更新 **174 / 1.30.96 / PUBLISHED**，真实教师 `/business/platform-update/list` 可见。仅执行 `sql/platform_update_1_30_96_20261111.sql`，未改表结构、未批量改成绩。

**修复清单（F01–F22）**：区域抽测超时上传先提交自动交卷再提示；自动推进跳过归档课；刷题轮询未完成不写分和进度；生成输出遇输入不足返回中文错误且无 NUL；等待输入信号不再被业务 `except Exception` 吞掉；旧浏览器 stdin 空回车可推进；切题后迟到运行响应作废；附件转换队列拒绝可退回重试；AI 批改暂停/取消终态不被覆盖、迟到结果丢弃；教师给最后一名学生打分不锁按钮并接受服务端快照；批改用真实答题行、拒绝过期快照、两事务 READ_COMMITTED；判题入队失败退槽位和分钟额度且不标课堂已提交；历史拓展班题单可查学情；免抽测排除拓展班载体班并只看常规课；协作健康检查限管理员/教师；区域抽测首次进入先锁后建卷；上传归属覆盖 24 小时；切题/离开前补存草稿；PDF 失败清理临时文件；课例投票理由五种组合语义统一；AI 任务 resume 回收超时处理中结果；监管学生明细补学期时间窗。

**本机验证**：后端全量 **1074 通过 / 0 失败 / 0 错误 / 3 跳过**（基线 1040，净增 34）；前端构建门禁 login 9、seat-helper 9、question-workbench 26、python-runner 23 全过，另批改刷新 14、草稿补存 3，共 84；`npm run build:prod` 通过。F06/F07/F10 另用真实 Vue 组件 + 隔离模拟 API 做浏览器验收，F15 用本机学生账号实测 403。真实 Judge0/Redis 故障、真实 legacy/拓展班样本、真实 MySQL 并发改分仍未专项实测。

**发布异常与处置（如实记录）**：`deploy_bugfix_130.py --mode deploy` 在登记产品更新阶段 SSH 连接被重置；脚本尝试自动回滚时同样无法建立连接，未写 `remote-state.json`。现场只读复核确认新 release 已完整切换且健康（JAR/首页哈希、active/running、NRestarts 0），随后单独执行同一产品更新 SQL，复核 **174 / 1.30.96 / PUBLISHED**。未宣称“脚本全流程一次通过”。

**发布前备份**：`/data/backups/xueyeceping/20261111_195021_20261111_bugfix_v1/`；整库 `database.sql.gz` 54,586,308B，SHA-256 `d9190f0b2a9220299321bb5176b8e68144b5daafd4919a7e23fc65a072f6acf7`；`service.before` `0ac50da9…`、`nginx.before` `d1d7f552…`、`env.before` `ca11cd4f…`、`jar.before` `741b5959…`、`index.before.html` `4239bdf9…`，归属与文件哈希见同目录 `release.before.json`。

**线上验收**：真实教师登录及 `/business/platform-update/list` 通过；`generate-outputs` 对题目 3337 返回 2 个测试点、无 NUL、未落库；匿名协作健康接口业务码 401 且无数据，正式学生凭据未能登录（`acc26_s001` 返回用户不存在/密码错误），线上学生 403 未实测，本机学生 403 已验证；真实教师批改页课程 990847/6班（38/44 已交、0/38 已批）1440 截图 `output/playwright/bugfix-1.30.96/online-grading-1440.png`，页面资源 0 个 5xx、无横向溢出；Nginx 5xx 仅出现在重启窗口 19:52:57–58，19:53 后计数 0。

**回退**：确认仍指向 `20261111_bugfix_v1` 后，用备份 `service.before` 恢复 `/etc/systemd/system/xueyeceping-130.service`、`nginx.before` 恢复站点、`env.before` 核对未漂移，`systemctl daemon-reload`、重启 `xueyeceping-130`、`nginx -t && systemctl reload nginx`，回到发布前基线（后端 1.30.95、前端 1.30.94）；更新 174 转 DRAFT；不整库回灌。

## 2026-11-11 · 1.30.95：打字题英文引号自动纠正（后端，随附判题限流缺陷修复）

130 后端切至 `releases/20261111_typing_quote_v1`：JAR SHA-256 `741b595902488bd6446c74a5a8fbae1828694e4f49e22fa4cad538034f5d58b8`（108,315,711B）；前端未动，继续 1.30.94 的 `20261111_python_interactive_v1/frontend`。MainPID `3160006`、NRestarts 0、active、首页/验证码 200（第 4 次 5 秒探活通过）。产品更新 **173 / 1.30.95 / PUBLISHED**，仅执行 `sql/platform_update_1_30_95_20261111.sql`。

**起因**：吴琴琴老师反馈打字课文里放的是英文单引号，学生打字时显示中文单引号且该字符标红。实证根因是 `ry-vue.biz_question` 库存内容本身就是中文弯单引号 U+2019（屏幕上与英文撇肉眼几乎无法分辨），学生键盘敲不出、逐字比对必然判错；管理端详情、学生端渲染、后端透传全链路无任何引号转换。全库 665 道打字题扫描：弯单引号仅 3 条（其中 714 为故意的中文标点符号练习题，保留），弯双引号 191 条均为中文课文合法标点，未动。

**修复**：①数据——`991848`（三年级英文题 It's）、`990812`（七年级 I'can）两题 `REPLACE(U+2019→U+0027)`，更新 2 行，复核弯引号 0、直引号 1；两题分别挂课 `990995`、`990609`，学生重开课程即正常。②代码——新增 `TypingContentNormalizer`（仅替换前后均为英文字母的 U+2018/U+2019），接入 `QuestionSaveService.save`（手工新增/编辑）与 `QuestionWorkbookReader`（Excel 导入打字题）；中文课文引号与符号练习题不受影响。后端全量单测 **1040 通过 / 0 失败 / 3 跳过**（含新增归一化 4 项）。

**线上验收**：真实教师 681108 经 API 新建打字题（内容三个撇全部故意提交 U+2019），入库 991851 后弯引号 0、直引号 1（`It's…can't…it's`），验证后已删除，残余 0 行。

**随附上线（用户知情后确认保留）**：本 JAR 同时包含本机已验证的判题限流缺陷修复（`RedisCache` 原子计数封装、班级并发上限负值自愈、交互锁 TTL 120s 认主释放、槽位归还、`assertStudentQuestionAccess` 去锁，详见 `contexts/PROJECT_CORE.md` 对应节与 `bug-audit-20261111/report.md` §8；本机全量 1036/0/3 含 16 线程真实 Redis 并发复核，叠加本轮 4 项共 1040）。该修复为 PROJECT_CORE 标记的最优先待发布项，130 此前运行含缺陷的 1.30.94。限流修复未做线上专项行为验证（单测与探活覆盖），保留待机房真实整班使用观察。

备份：`biz_question` 单表 `/data/backups/xueyeceping/20261111_172752_typing_quote_v1/biz_question.sql.gz`（562,440B，SHA-256 `52f07db03616993b5afffef1b5f89bdf911dd6410a67fc7bf47e3f4925628dc2`，数据修复前）；发布整库 `/data/backups/xueyeceping/20261111_173215_20261111_typing_quote_v1/database.sql.gz`（SHA-256 `a79b21b105c1f20863a5040d96310842405bace0cc1858360572efec5e5a7c19`，含 service.before）。注意：整库备份时点在数据修复之后、JAR 切换之前。

回退：确认当前仍为本 release 后，恢复 `service.before` 到 `/etc/systemd/system/xueyeceping-130.service`，`systemctl daemon-reload`、重启 `xueyeceping-130`，回到 1.30.94（限流缺陷随之回到线上）；更新 173 转 DRAFT。数据修复不随应用回滚，如需撤销按单表备份精确恢复两题两行，不整库回灌。

## 2026-11-11 · 1.30.94：Python 在线运行与判题全链路统一（前后端）

130 前后端切至 `releases/20261111_python_interactive_v1`：JAR `44b937814598ce970f47b448f28200ae5c7cc74217b6754c9a9549c54419b24d`（108,314,033B），首页 `4239bdf9fb27d1fd1c509d070653826db0bd92d09395f41541a309ff3e85cd6d`；前端制品 `frontend.tar.gz` 43,385,478B / SHA-256 `9ff7cf1d262ce1901e8437b6c35ce8de5210719971b745079a350a7a1838c2e5`，825 文件；合并 1.30.93 旧静态后线上 3,219 文件。MainPID `3136003`、NRestarts 0、active/running，首页与验证码 200。产品更新 **172 / 1.30.94 / PUBLISHED**，真实教师 `/business/platform-update/list` 可见。

教师批改页“运行查看”、学生做题与刷题、作品 `.py` 运行统一运行与判题规则：打开即运行，提示语按顺序显示，输入框紧跟提示语；课程与刷题按测试点权重计分，等待输入按运行错误处理，不再误判通过。教师建题可直接写 `input("提示文字")`，验证失败逐测试点显示期望与实际输出，并可一键按参考代码生成期望输出（只计算，需教师确认保存）；历史题目的“提示语+结果”和“仅结果”两种期望输出均兼容。高版本浏览器本机 Pyodide 运行，其他浏览器自动走服务器并保留已填输入。无表结构变更，仅执行 `sql/platform_update_1_30_94_20261111.sql` 登记产品更新。

发布前整库备份 `/data/backups/xueyeceping/20261111_085038_20261111_python_interactive_v1/database.sql.gz`，53,964,422B，SHA-256 `56412316a446a6ae80d05a7290340631ea089c5ec6b46c8732d1af074e10e344`，含 service/nginx/env/jar/index 旧版备份。验收：真实教师账号在课程 295（2021级7班蒋沂航）连续两次“等待输入”，回放 `请输入投票的总人数：1`、`输入a投票给a作品，输入b投票给b作品：a`，最终输出投票结果；0 页面脚本错误、0 个 5xx、0 横向溢出。另核验教师直接运行 `needInput=true` 后带 `stdin=17` 返回 `请输入你的年龄：17 / 购票`；`generate-outputs` 对题目 3337 返回两个测试点纯结果且未落库；学生运行接口匿名访问返回业务码 401。证据 `output/playwright/python-1.30.94-online/`、`output/release-20261111-python-interactive-130/remote-state.json`。

回退：确认当前仍指向 `20261111_python_interactive_v1` 后，恢复本备份 `service.before` 到 `/etc/systemd/system/xueyeceping-130.service`、`nginx.before` 到 `/etc/nginx/sites-available/xueyeceping-130`，`systemctl daemon-reload`、重启 `xueyeceping-130`、`nginx -t && systemctl reload nginx`，首页回到 `447e7bc5…`、JAR 回到 `a8162e41…`；更新 172 转 DRAFT。不整库回灌。

## 2026-11-11 · 1.30.93：教材资源面板可拖宽与课例标题左对齐（仅前端）

130 前端切至 `releases/20261111_case_panel_resize_v1`：首页 `447e7bc566034d7133eb4be32826989b76b6ae78c3bdcd758a007f9eb64c0396`，制品 `frontend.tar.gz` 43,377,300B / SHA-256 `09be0cdf2845e380649fbf4efbdfd3c326449879d043b71117200376e7e45fc3`，821 文件；合并旧静态后线上 2,821 文件。后端继续 `20261110_python_manual_confirm_v1`，MainPID `3107625`、NRestarts 0、三服务 active，未重启后端。

教材阅读页右侧教学资源面板增加左侧拖拽条，支持鼠标和键盘调宽，宽度限制 290 至 720 像素并按浏览器记住；优秀课例与教研活动课例标题统一左对齐；手机和窄屏保持浮层布局并隐藏拖拽条，页面不横向溢出。

发布前只备份产品更新表 `/data/backups/xueyeceping/20261111_082806_20261111_case_panel_resize_v1/platform_update.before.sql`（75,987B，SHA-256 `6db6f4c6a330b41a19a31d6249b9fccde0ca77733fc4082f5a34a062161ff540`）及 unit/nginx/index；仅执行 `sql/platform_update_1_30_93_20261111.sql` 登记产品更新 **171 / 1.30.93 / PUBLISHED**。本轮只改前端，不动课程、题库、成绩、权限和表结构。

验收：真实教研员账号 1440×900 拖拽 360→500px、宽度记忆 500、课例标题与面板内容左边界同为 1092px、无横向溢出；390×844 面板 380px、拖拽条不可见、无横向溢出；0 页面异常、0 个 5xx。证据 `output/playwright/case-panel-1.30.93-online-1440.png`、`case-panel-1.30.93-online-390.png`、`output/release-20261111-case-panel-resize/`。

回退：确认 Nginx root 仍为 `20261111_case_panel_resize_v1/frontend` 后，恢复备份 `nginx.before` 到站点配置，`nginx -t && systemctl reload nginx`，更新 171 转 DRAFT；不重启后端、不整库回灌。

## 2026-11-10 · 1.30.92：Python 批改教师确认制与运行查看

130 前后端为 `releases/20261110_python_manual_confirm_v1`：JAR SHA-256 `a8162e4135b5ca9d153f190c6245e064b67e6481c166538e27793f237b9e0a8e`（108,301,913B），首页 `d86ee446906b62db309733b9406fb420a1182cc78800052ab9f7ff5a3f49c45e`，前端制品821文件，MainPID `3107625`、NRestarts 0，首页/验证码200、启动错误0。产品更新 **170 / 1.30.92 / PUBLISHED**，真实教师可见。

教师批改页新增“运行查看”：按当前最高分提交运行 Python，可输入测试数据并查看输出；运行不写判题、成绩或任务状态。Python 开放五星/数字切换，五星按满分比例换算。系统判题分改为参考，不再自动写正式成绩；教师评分或批量采用后才写 `biz_student_answer.score`。教师评分后的代码版本不被后续重交悄悄替换。

发布前整库备份 `/data/backups/xueyeceping/20261110_124146_20261110_python_manual_confirm_v1/database.sql.gz`，53,410,495B，SHA-256 `0178408250904a8d6aaab98f9bc576b754246042eec5b58283f3623754562cc3`。发布后按教师反馈精准恢复两门课被系统0分误写的记录：`lesson 990607/question 4506` 43条、`lesson 662/question 4268` 74条，均转回待批；教师已评分记录未动。真实教师1440/390验收：运行查看输出“三角形的周长是12厘米”，0横向溢出、0页面脚本异常、0个5xx。证据 `output/playwright/python-manual-confirm-1.30.92-20261110/`、`output/release-20261110-python-manual-confirm/remote-state.json`。

回退：确认当前仍为 `20261110_python_manual_confirm_v1` 后，恢复备份的 `service.before`/`nginx.before`，daemon-reload、重启后端并 reload Nginx，退回1.30.91制品；更新170转DRAFT。数据修复不随应用回滚，如需撤销可用该备份精确恢复两门课相关行，不整库回灌。历史系统0分脚本保留为 `sql/python_grading_manual_confirm_20261110.sql`，后续必须先候选核对再执行。

## 2026-11-10 · 1.30.91：课例配套材料包说明精简

顾意丽《返回成语现场》配套材料包（`resource_id=2314`）的教师“使用说明”由1045字技术清单改为91字内容与操作说明。原说明包含压缩包字节数、SHA-256、完整目录、内部程序、未上架文件和来源程序明细；现只说明包内是成语连环画课堂工具、双击`启动课堂工具.bat`启动、教师端地址见启动窗口、需联网使用AI出图，并指引教学设计、课件从资源列表打开。

同时修正教研导入的说明生成规则：`.agents/skills/research-to-textbook-cases/scripts/build_archive_summary.py`只生成简短教师说明，技术检查仍保留在`archive-inspection.json`和manifest；新增说明回归测试4项，教研脚本测试24项通过。本次为数据修正，不重启后端、不换前端、不改表结构。

整库备份 `/data/backups/xueyeceping/20261110_060850_20261110_case_summary_v1/database.sql.gz`，53,147,066B，SHA-256 `4ff6cf0ed05e74c85c8a908a429df5e6aa0fbaf9a2e3658a7a3ab79d58928d4c`；仅更新资源2314并登记产品更新 **169 / 1.30.91 / PUBLISHED**，真实教师可见。正式库327课例/1,050资源前后不变。真实教师API与页面均返回91字说明，1440/390无横向溢出、0页面脚本异常、0个5xx。证据 `output/playwright/case-summary-1.30.91-20261110/`、`output/release-20261110-case-summary/remote-state.json`；未Git提交/推送。

## 2026-11-10 · 1.30.90：Python 批量采用页面快照保护

130 前后端切换至 `releases/20261110_python_grading_snapshot_v1`：JAR SHA-256 `ec36df3f9118e5b711c6cb44e445b8d64bae303ccd495cf9df7b60bfb07fd440`，108,301,513B；首页 `f66da562736e9c1faf6c920a9629f7c980ab2433856bf2f3eb073a7f52a084c0`，820 文件；MainPID `3097248`、NRestarts 0、首页/验证码 200、启动错误 0。制品 `frontend.tar.gz` 43,377,956B、SHA-256 `c3c9c75b8167a9d3d2cbaa7b590ca7604219381620ff7b1cee643a169467417a`；合并 1.30.89 旧静态后线上 2,043 文件。

功能：批改页批量采用系统分时提交当前页面学生快照，后端逐人比对 `answerId`、分数、答案内容、作品版本、系统提交 ID 和系统分。页面加载后学生重交或另一教师改分，该学生跳过并计入 `skippedCount`，不再用过期列表覆盖新成绩。叠加在 1.30.88 行锁与最高分复核之上；本次不改课程、题库、既有成绩、权限和表结构。

验证：后端业务全量 969 项通过、0 失败、3 跳过；批量采用新增 4 项通过，其中页面快照变更跳过用例通过；前端生产构建及门禁通过。130 真实教师 1440/390 只读验收：45 人名单、Python 代码与系统分 40/40、判题时间和窄屏布局正常，0 横向溢出、0 页面脚本异常、0 个 5xx；未点击批量采用、未写正式成绩。产品更新 **168 / 1.30.90 / PUBLISHED**，真实教师接口可见。证据 `output/playwright/python-grading-1.30.90-20261110/`、`output/release-20261110-python-grading-snapshot/remote-state.json`。

整库备份 `/data/backups/xueyeceping/20261110_000343_20261110_python_grading_snapshot_v1/database.sql.gz`，53,200,609B，SHA-256 `2de6cf0240fbf731bc5626672cb59f3db09f20d5d8c0259f5f0d909f7b20d6cf`；含 `service.before`、`nginx.before`、`env.before`、`jar.before`、`index.before.html`、`release.before.json`。回退：恢复 `service.before`/`nginx.before`，`systemctl daemon-reload`、重启 `xueyeceping-130`、`nginx -t && systemctl reload nginx`，更新168转 DRAFT；不整库回灌。未 Git 提交/推送。

## 2026-11-09 · 1.30.89：Python 批改页窄屏适配（仅前端）

130 Nginx 前端切换至 `releases/20261109_grading_mobile_v1/frontend`，首页 SHA-256 `db0e4c385b8172d5d7ab2b1f75223255bd04f1b188022150053053bd59214212`；后端继续 `releases/20261109_python_grading_fix_v1`（JAR `0cfb023c`）未重启，MainPID `3093098`、NRestarts 0，三服务 active，首页/验证码 200。制品 `frontend.tar.gz` 43,441,015B、SHA-256 `3e4c9d4efcf899e4255e5748589a9904f7df9c97fb52ca2276c120088ed6fb84`、820 文件；合并 1.30.88 旧静态后线上 1,660 文件。

功能：手机 390px 打开操作题批改页时，不再把学生名单、代码预览和打分区压成三栏窄条；窄屏改为“选学生 → 看作品 → 打分”纵向布局，筛选和批改期限整行显示，Python 系统判题栏上下排列。桌面 1440px 三栏保持不变。只改 `grading.vue`、`TeacherPythonSubmissionPreview/index.vue` 和测试桩，不改后端、数据库结构、权限或成绩规则。

验证：前端生产构建通过（登录 9、机位 9、题库工作台 25 项门禁及发布检查）；`gradingRefresh` 12 项通过；本地构建接正式 API 预检桌面/390 均 0 横向溢出。130 真实教师 1440/390 只读验收：45 人名单、代码、系统判题 40/40、判题时间和批量按钮正常，0 页面脚本异常、0 个 5xx；历史课程已逾期，批量按钮按规则禁用，未点击、未写正式成绩。课例来源空值模拟显示“来源未标注”，无“优秀课例”、无评价投票。证据 `output/playwright/python-grading-1.30.89-20261109/`。

发布前整库备份 `/data/backups/xueyeceping/20261109_234706_20261109_grading_mobile_v1/database.sql.gz`，53,200,867B，SHA-256 `095b6398fb338bb8ea59d00b25fc2f89c6eedc38c61c6e3f2afcb8f3a47347e5`；含 `service.before`、`nginx.before`、`env.before`、`jar.before`、`index.before.html`、`release.before.json`。仅执行 `sql/platform_update_1_30_89_20261109.sql` 登记更新 **167 / 1.30.89 / PUBLISHED**，真实教师 `/business/platform-update/list` 可见。回退：恢复备份 `nginx.before`、`nginx -t && systemctl reload nginx`，更新167转DRAFT；不重启后端、不整库回灌。未 Git 提交/推送。

## 2026-11-09 · 1.30.88：Python 操作题批改稳定化与课例来源修复

130 前后端切换至 `releases/20261109_python_grading_fix_v1`：JAR SHA-256 `0cfb023c559ec7e4c6b5490b90405240ccd6aba8dee62e437b4edeccbbcd5c13`，108,299,981B；首页 `27d47323c3216af7a45235a64000c1c55a8823d0d067c793293e00dd3bf623d7`，820 文件；MainPID `3093098`、NRestarts 0、三服务 active、首页/验证码 200、启动错误 0。

修复：Python 批改的代码、分数、判题时间、用时、内存和通过用例统一来自最高分正式提交；同分重交采用最新代码。无答题行但已有正式提交时，可预览、人工评分和批量补建。批量采用增加行锁、最高分提交复核、退回检查；学生档案缺失、分数缺失/越界、满分配置 NULL/负数时跳过并计数，不再整班回滚。页面列表快照比对在 1.30.90 补齐。最高分提交状态改白名单；新增 `idx_programming_submission_best`。课例来源为空/未知不再显示“优秀课例”或开放评价。教研导入脚本增加路径穿越/软链接防护和 SQL 失败回退；高中教材脚本改为文件先就绪、数据库后提交并支持幂等重试。

验证：后端业务全量 968 项通过、0 失败、3 跳过；Python 定向 3 项通过；前端生产构建通过。130 MySQL 8.0.46 `EXPLAIN` 命中新索引且 `using_filesort=false`。真实教师接口 Python 批改范围 45 人，40 人有系统判题；最高分代码、分数和 submissionId 40/40 与数据库一致。证据 `output/release-20261109-python-grading-fix/acceptance-result.json`、`remote-state.json`、`explain-best-index.txt`。

整库备份 `/data/backups/xueyeceping/20261109_232033_20261109_python_grading_fix_v1/database.sql.gz`，53,200,539B，SHA-256 `f1f6d2609f4424df4468cf1849babd13774372db518b953d05d910d0ff5d51e9`；执行 `sql/python_grading_stability_20261109.sql`，登记更新 **166 / 1.30.88 / PUBLISHED**，真实教师可见。未在生产真实写分，因此无答题行补建未在生产成绩链触发；未做两名教师并发改分、学生并发重交和整班 Judge0 压测。未 Git 提交/推送。专题见[需求](python-grading/requirements.md)、[设计](python-grading/design.md)、[验收](python-grading/release-1.30.88.md)。

## 2026-11-09 · 1.30.87：高中教材与课程标准上线

130 后端切换至 `releases/20261109_high_school_textbooks_v1`，Nginx 前端切换至 `releases/20261109_high_school_overview_guard_v1/frontend`：JAR `cbd0042c56b217662229e570192a58e6f94afe5e6e551e344bda72db6d41f1b8`（108,296,532B），首页 `246b85165a8273239073759646b92e7bab8548197551faed9b1d025edb82a458`（820文件）；MainPID `3089590`、NRestarts 0、三服务 active，首页/验证码 200。前端热修只替换 Nginx 根，未重启后端、未改数据库。release 基于 `20261109_research_python_grading_v1` 增量构建，保留其他 AI 已上线的教研课例与 Python 批改能力，旧 release 和共享资源未覆盖。

同一 release 基线已包含此前上线的3节教研活动课例（`research-post-15/60/70`），本次未改写其课例、资源或评价；正式库仍为327课例/1,050资源，三节均为PUBLISHED。产品更新165只登记本轮高中教材与课程标准，未冒用或覆盖其他 AI 的后续版本号。

功能：电子教材新增“高中”分组，上架必修1《数据与计算》193页、必修2《信息系统与社会》161页、选择性必修1《数据与数据结构》185页，共539页；新增独立“课程标准”资料区，提供义务教育信息科技课程标准（2022年版）74页和普通高中信息科技课程标准（2017年版2025年修订）64页的在线逐页预览与PDF下载。教师、教研员、管理员可用，学生拒绝；原有小学、初中13册1301页和327课例/1050资源保持不变。

迁移：正式库执行幂等 `sql/high_school_textbooks_20261109.sql`，新增 `biz_textbook_standard`，高中 `book_id=14/15/16`，15单元/82目录条目、重复页0，教材总数16册1840页。发布前整库备份 `/data/backups/xueyeceping/20261109_203740_20261109_high_school_textbooks_v1/database.sql.gz`，53,167,168B，SHA-256 `42ea3ea4b702d9850efa86ffc75afa875a74a1e54ca293ad0d3b09fc24263e99`；含旧 unit/site/env/JAR/index 与 SHA256SUMS。仅执行 `sql/platform_update_1_30_87_20261109.sql` 登记更新 **165 / 1.30.87 / PUBLISHED**，真实教师 `/business/platform-update/list` 可见。

正式验收：API 19项通过（教师书架16册/高中3册、三册目录与页图、2份课标预览/下载、整册PDF 44,409,670B、学生查看/下载拒绝、匿名401、教研课例未中断）；热修后真实教师浏览器连续两次完整复跑通过，1440/390/320无横向溢出、0个5xx、0页面脚本异常。首次运行的 `TypeError: Cannot read properties of null (reading 'getAttribute')` 已定位到平台总览接口迟到竞态：页面卸载后仍对空图表容器初始化 ECharts；已在 `platform/overview/index.vue` 增加卸载保护和容器空值判断，并通过独立前端 release 平滑修复。证据见 `output/playwright/high-school-textbook-online-20261109/` 与[1.30.87验收](textbook-module/release-1.30.87.md)。

制品：首发前端 `frontend.tar.gz` 43,529,068B/SHA-256 `ba96d17cf80e1da066ceb07e56e7089e68841d26cb72e98f417e80cce6de66c6`；平台总览竞态热修包 `output/release-20261109-high-school-overview-guard/frontend.tar.gz` 43,339,772B/SHA-256 `acf9c8b812f4b3fbf777cdf97465397877d286b07908e0a7f1ee500f303ac87d`，820文件，热修 Nginx 切换前备份在 `/data/backups/xueyeceping/20261109_210407_20261109_high_school_overview_guard_v1/`。`textbook-resources.tar.gz` 119,362,836B/544文件/SHA-256 `2d9bc3bf0ac3ff790cba50d1a4826b46d273bebddf7fc1d21c2b3ae678d8d6e4`。页图在 `shared/textbook/xxkj-hs-*-2019`，课标在 `shared/textbook/cases/standards`，封面 `covers/14-16.jpg`；`shared/textbook/cases` 仍指向 `releases/20261107_teaching_resources_v1/resources/cases`，不得删除该旧 release 或替换链接。

回退：只撤销总览页热修时，将 Nginx 根切回 `releases/20261109_high_school_textbooks_v1/frontend` 并 reload，不重启后端、不动数据库；回退整轮高中功能时，再恢复原始备份 `service.before`/`nginx.before`、`daemon-reload`、重启后端，退回 `20261109_research_python_grading_v1`。如需暂时下线内容，可执行 `UPDATE biz_textbook_book SET status='1' WHERE book_code LIKE 'xxkj-hs-%'; UPDATE biz_textbook_standard SET status='1';` 并将更新165转DRAFT。新增表/页图/课标/封面为增量，优先保留，不整库回灌、不递归删除共享教材目录。

## 2026-11-09 · 1.30.86：首页品牌停留节奏微调

130 仅前端切换至 `releases/20261109_brand_logo_hold12_v1/frontend`，首页 SHA-256 `be732a834ec7e589cc1cb9102e753e899d777079e5c9dd654efc2d501d6df30e`。后端保持 `releases/20261109_choice_media_v1`（JAR `2b9c65e9`）未重启，MainPID `3019157`、NRestarts 0，三服务 active；1.30.85 release 保留。

功能：品牌 Logo 桌面 `220px`、手机 `128px` 和全屏遮罩隐藏内容保持不变，只把居中停留由约 2 秒缩短为约 1.2 秒。计时器从 `2200ms` 调整为 `1400ms`；Logo 入场淡入约占 0.2 秒，因此肉眼可见的居中停留约为 1.2 秒。仅修改 `RuoYi-Vue3/src/components/BrandLogoLanding/index.vue`，不修改后端、数据库结构、权限或业务数据。

制品 `frontend.tar.gz` 43,340,491B、SHA-256 `66220d2c200367f4fba4c53e2bebbe3cfae134c14369be1370ca090e54f64a8d`、820 文件；合并旧 static 后线上 3,137 文件。发布前整库备份 `/data/backups/xueyeceping/20261109_120529_20261109_brand_logo_hold12_v1/database.sql.gz`，70,925,485B，SHA-256 `9f307d75ccef89b4dcf5755673f47251672c363bd4327874d7bb5ef7c7a6d64a`。无业务 SQL，仅执行 `sql/platform_update_1_30_86_20261109.sql`；更新 164/1.30.86/PUBLISHED，真实教师 `/business/platform-update/list` 可见。

正式浏览器验收（真实教师，1440×900 / 390×844）：桌面 Logo 220px、居中停留 `1240ms`，手机 128px、停留 `1260ms`；两端停留时遮罩不透明度均为 1，移动中连续渐隐；标题、透明 Logo 大图、刷新不重播通过，0 页面脚本异常、0 个 5xx。截图及机读结果见 `output/playwright/brand-logo-hold-12-20261109/`。

回退：确认当前仍为 `hold12_v1` 后，将 Nginx root 切回 `releases/20261109_brand_logo_entry_v2/frontend`，更新 164 转 DRAFT；`1.30.85` 的 2 秒版本仍保留。无需重启后端、不整库回灌。

## 2026-11-09 · 1.30.85：首页品牌入场体验优化

130 仅前端切换至 `releases/20261109_brand_logo_entry_v2/frontend`，首页 SHA-256 `0e252cb6d8e319829173ea1c0fcc4f8aab274304c71ee54922c564982e7f7f52`。后端保持 `releases/20261109_choice_media_v1`（JAR `2b9c65e9273a324ba42d5aec0f97f942aa81ada3f5bb0dd5ce9c3e1fa7d5161d`）未重启，MainPID `3019157`、NRestarts 0，三服务 active；1.30.84 与误发候选目录均保留。

功能：实际登录成功首次进入首页时，桌面 Logo 放大至 `220px`、手机 `128px`，居中停留约 2 秒；停留期间全屏浅色遮罩完全隐藏首页内容，Logo 向左上角目标移动时遮罩用 780ms 渐隐，页面内容随之逐渐出现。刷新、站内跳转不会重复播放，系统开启“减少动态效果”时跳过动画。只修改 `RuoYi-Vue3/src/components/BrandLogoLanding/index.vue`，不修改后端、数据库结构、权限或业务数据。

制品 `frontend.tar.gz` 43,342,265B、SHA-256 `369c4dd07780196bfa16f90e8f77dc2d56cde12ed3723cfa2c9cc6a98c67c98a`、820 文件；合并旧 static 后线上 2,754 文件。发布前整库备份 `/data/backups/xueyeceping/20261109_111458_20261109_brand_logo_entry_v2/database.sql.gz`，70,878,487B，SHA-256 `30aea88da7e349d9fdb71a7d4ed46b0670203e52ded79d1b3122787e224548e2`。无业务 SQL，仅执行 `sql/platform_update_1_30_85_20261109.sql`；更新 163/1.30.85/PUBLISHED，真实教师 `/business/platform-update/list` 可见。

正式浏览器验收（真实教师，1440×900 / 390×844）：桌面 Logo `220px`、居中停留 `2020ms`，手机 `128px`、停留 `2060ms`；两端停留时遮罩不透明度均为 1，移动中连续下降、结束接近 0；标题为“信息科技学业测评平台”，登录页与教师首页 Logo 可点击查看透明底大图，刷新动画计数 0，0 页面脚本异常、0 个 5xx。截图及机读结果见 `output/playwright/brand-logo-entry-20261109/`。

发布过程需如实记录：第一次 `20261109_brand_logo_entry_v1` 的 staged 首页仍为 `6b1912ebad1a0cfc35c755fc7a4aae02b63da282c870f5886577a9446d4fcf8d`，实际是旧 1.30.84 包，只完成目录切换和更新 163 登记，不能作为本轮动画效果上线证据；随后创建 `20261109_brand_logo_entry_v2` 并切换到 `0e252cb6…` 首页，正式浏览器验收通过后，才确认 1.30.85 上线。回退到 1.30.84 时，将 Nginx root 指向 `releases/20261109_brand_logo_v1/frontend` 并将更新 163 转 DRAFT；如需回到 1.30.83，则指向 `releases/20261109_lesson_designer_layout_v2/frontend`，更新 162、163 均转 DRAFT。无需重启后端或整库回灌。

## 2026-11-09 · 1.30.84：品牌标题、透明 Logo 大图与首次登录动画

130 仅前端切换至 `releases/20261109_brand_logo_v1/frontend`，首页 SHA-256 `6b1912ebad1a0cfc35c755fc7a4aae02b63da282c870f5886577a9446d4fcf8d`；后端保持 `releases/20261109_choice_media_v1`（JAR `2b9c65e9`）未重启。制品 `frontend.tar.gz` 43,339,532B、SHA-256 `5afa0828fb738eed592a75e61a41459a90e99c7972deec0b4a85c67ff1d30f43`、820 文件。

功能：浏览器标题统一为“信息科技学业测评平台”；登录页、教师首页和学生首页 Logo 可点击查看透明底大图；实际登录成功首次进入首页时，Logo 居中约 1 秒后缩小至左上角。正式教师桌面/手机实测居中停留分别为 `1020ms`、`1059ms`，刷新不重播，0 页面脚本异常、0 个 5xx；更新 162/1.30.84/PUBLISHED 真实教师可见。该版本已被 1.30.85 的“更大、停留 2 秒、内容完全隐藏后渐显”体验接续。

## 2026-11-09 · 1.30.83：课程设计页上下布局与教师工具样式修复

130 仅前端切换至 `releases/20261109_lesson_designer_layout_v2/frontend`，首页 SHA-256 `0d2aa2343758c62bf3c4d3db67331bb0a04ae2b26226de8d897122566c6246bc`。后端保持 `releases/20261109_choice_media_v1`（JAR `2b9c65e9273a324ba42d5aec0f97f942aa81ada3f5bb0dd5ce9c3e1fa7d5161d`）未重启，MainPID 3019157、NRestarts 0，三服务 active；旧 1.30.82 release 保留。

功能：教师从首页“添加课程”进入课程设计页后，课程内容设计在上、教学资源库在下，宽屏不再左右并排，手机端保持同一顺序；帮助教程文案同步由“左侧/右侧”改为上下顺序。课程布局改两个前端文件；同一前端包还包含教师工具动态卡片样式修复，合计三个前端文件，不修改后端、数据库结构或业务数据。

教师工具修复：`ToolCard`、`ToolIcon` 由 render 函数动态创建，原 scoped 卡片样式没有作用到内部元素；改为 `.teacher-tools-page` 限定的非 scoped 样式后，恢复图标色块、标签底色、色调和分区渐变。真实教师正式页 11/11 通过：65 张工具卡、图标 44px、6 组色调，1440/390/320 无横向溢出，0 脚本异常、0 控制台错误、0 个 5xx。教师工具样式本身未单独占用版本号，已包含在 1.30.83 前端包；之后 1.30.84 用于品牌标识发布，与本样式修复无关。证据见 [教师工具样式验收](teacher-tools/release-20261109-style.md)。

制品 `frontend.tar.gz` 43,334,389B、SHA-256 `8141371efa0321ff57aee52fb3403ffdd94c780e2664f1a74752a4949132f71f`、820 文件；合并 1.30.82 旧 static 后线上 1,981 文件。发布前整库备份 `/data/backups/xueyeceping/20261109_091504_20261109_lesson_designer_layout_v2/database.sql.gz`，70,575,490B，SHA-256 `ec91a843c9840435ca5165be3c76ed123a285ddfb4d63d34bf585499e142900f`。本次无业务 SQL，仅执行 `sql/platform_update_1_30_83_20261109.sql`；更新 161/1.30.83/PUBLISHED 真实教师接口可见。

正式验收：首页与验证码接口均 200；真实教师 1440/390 浏览器实测课程内容设计在上、教学资源库在下，两栏整行宽度，0 横向溢出、0 页面脚本异常、0 个 5xx；未点击保存、未创建课程。截图见 `output/playwright/lesson-layout-20261109/`。回退时切回 1.30.82 前端根并将更新 161 转 DRAFT，不重启后端、不回灌数据库。帮助页旧截图仍为左右布局，列为后续可选补充。未 Git 提交/推送。

## 2026-11-09 · 1.30.82：选择题图片与 Excel 图文导入

130 前后端切换至 `releases/20261109_choice_media_v1`：JAR SHA-256 `2b9c65e9273a324ba42d5aec0f97f942aa81ada3f5bb0dd5ce9c3e1fa7d5161d`，首页 SHA-256 `8e2d045be4427cc598acca22d5214bfe8f0e67c6487a7c92d7e641788bce0cf3`。后端 PID 3019157，三服务 active、NRestarts 0、启动 0 ERROR；旧 1.30.81 release 保留。

功能：题干最多 3 图、每个选项 1 图，支持上传/粘贴/拖拽截图；题库“含图”标记、教师详情放大、学生作答展示。Excel 原模板内嵌图识别、预览修正、复核与整批原子确认；已引用含图题实质修改自动另存，保存回执可找回真实题目；个人抽测透传媒体。图片仅存私有目录 `/data/upload-question-images`（`admin2:admin2 750`），读取校验登录身份与题目/课程凭证，不通过 Nginx 静态根公开。

发布前整库备份 `/data/backups/xueyeceping/20261109_071529_20261109_choice_media_v1/database.sql.gz`，70,566,942B，SHA-256 `464ac8a37b0c4edc4886af96d730c4e64c0ab7b327f5ff0415afe00e9cd34966`。执行 `sql/choice_question_media_v1.sql`：两可空 TEXT 列、四张新表及唯一索引；迁移前后题库 4792、抽测 4187 不变，四表 0 行。上传/粘贴、保存/回执、匿名与错课拒绝、学生答题、Excel 图文预览/确认共正式 API 9 项通过；教师题库/详情/上传/Excel 和学生页浏览器 9 组通过，0 页面异常、0 个 5xx，1440/390/320 无横向溢出。

发布前后端全量 951 项通过（0 失败、3 跳过），前端图片专项 5 项及构建门禁 41 项通过。验收后按清单精确删除测试题 991673/991674、课程关联 14696、答案 823815、4 个导入批次和 10 张图片，题库/抽测/课程关联/答案回基线，四表 0 行、图片目录为空。产品更新 160/1.30.82/PUBLISHED 真实教师接口可见；`sql/platform_update_1_30_82_20261109.sql` 幂等。应用回退可保留空列/空表并切回 1.30.81；若已产生正式含图题，不得在未保留媒体和原图时回退旧程序，也不整库回灌备份。未实测真实 WPS/Excel 变体、整班并发、七天 TEMP 清理、老旧浏览器和区域抽测图片页面；未 Git 提交/推送。详细证据见[1.30.82 验收](choice-question-media/release-1.30.82.md)。

## 2026-11-08 · 1.30.81：答案泄露、教材越权与课堂并发修复

130后端`releases/20261108_review_fixes_v1/ruoyi-admin.jar`，SHA-256 `653e603497cde1852fe52a971e52a5459036bdf1ff14836cf2d65ce8666dc906`；前端`releases/20261108_review_fixes_v1/frontend`，首页SHA-256 `05d698804d74016551eedee63ec7ecc0f865e70cbbb54ccbd2e9d482f7f2e94c`。隔离制品发布并重启后端，旧静态资源合并后线上1,213文件，避免已上线懒加载分块404；首页200，MainPID 3012796、NRestarts 0，三服务active。

修复：①题库列表/详情对非创建者、非管理员的Python操作题裁剪`answer`/`analysis`；②学生教材`toc/pages/cover/page`只允许当前班级课程绑定教材，校验学校与`bookId`；③教师操作题运行并发2→8并增加3秒排队，失败不误释放；④一年级指南空态、操作题单项计数重试、汇编页码记忆、教师工具320px收藏按钮、成绩页import顺序。

发布前真实复现与发布后对比：普通教师题目991538详情答案长度333→0，管理员仍333；绑定学生教材1成功、教材7拒绝，无绑定学生教材1拒绝，教师教材1/7成功。浏览器7/7通过（答案隐藏、指南空态、成绩页、教师工具1440/390/320、操作题计数中断重试、学生页、51页汇编页码记忆），0页面JS异常、0 5xx。后端定向18项、主工作区业务模块全量955项（3跳过）、前端登录7/机位9/题库25项、Vite生产构建及发布门禁通过；1.30.81业务JAR`media_json`扫描0。

更新159/1.30.81/PUBLISHED，真实教师`/business/platform-update/list`可见；`sql/platform_update_1_30_81_20261108.sql`幂等复跑仍一条。整库备份`/data/backups/xueyeceping/20261108_232251_20261108_review_fixes_v1/database.sql.gz`，70,854,452B，SHA-256 `774464dcd89a91881a581ece8d0d6281359fa11af7383fc08b271a43d7be6e90`。未混入未上线选择题图片/Excel图文导入；`media_json`仍未迁移130。未做整班45人并发压测和老旧浏览器实机验证；越权拒绝沿用业务码500。未Git提交/推送。详细证据见[1.30.81验收](review-fixes-1.30.81.md)。

## 2026-11-08 · 1.30.80：教师工具查找、筛选与精选排序修复

130后端`releases/20261108_teacher_tools_v1/ruoyi-admin.jar`，SHA-256 `ca13521278d3516a099073b9db5dcc3b11739ccae475b14c9e735ec84c105d41`；前端`releases/20261108_teacher_tools_frontend_v1/frontend`，首页SHA-256 `0a2702000274026d4a0f82f7b6cd6fcf9b986f3642912c7a67514450d87c71e5`。隔离制品发布，后端重启及Nginx切换完成，探活200。修复精选排序、来源重名、管理别名、任务/状态/分类校验、弹窗记录、键盘收藏、筛选重复与未加载身份假成功；统一直接打开与词条排序、恢复图标色调、容忍Redis失效失败。

已执行任务/词条两表两列迁移及别名回填，正式83工具/12分类/14精选/5任务/51词条，39工具有别名；禁止重复执行数据回填。后端TeacherTool21项、前端19项通过；正式角色接口及浏览器24/24通过（1440/390/320、0页面JS异常）。更新158/1.30.80/PUBLISHED纯教师列表可见，登记SQL幂等复跑仍一条。

迁移前整库备份`/data/backups/xueyeceping/20261108_132415_20261108_teacher_tools_v1/database.sql.gz`，70,841,443B，SHA-256 `fd0537caca65530a9bf7a96cfa738ba4ddee4c565c0ff0869447777c07286df2`；133127发布备份已含新增结构，不作为迁移前备份。应用回退至旧后端`20261107_teaching_resources_v1`、旧前端`20261108_teaching_label_v1/frontend`，更新158转DRAFT；应用回滚可保留新表新列。跨设备收藏和脏数据未改，真实管理写操作未实测。[详细证据与回滚](teacher-tools/release-20261108.md)。未Git提交/推送。

## 2026-11-08 · 1.30.79：移除汇编数量说明

130前端`20261108_teaching_label_v1/frontend`，首页SHA-256 `3c464a7bf982b8ae7dd828a67b09da8e3405b0f41731eb81055344753342bc17`。按用户要求移除书架与汇编预览中的覆盖数量，预览保留2026版标记。40项构建门禁、本机制品及正式真实教师1440/390/320预览/真实PDF下载/关闭及关联资源、指南回归通过，0页面JS异常；首页/验证码200。更新157/PUBLISHED真实教师可见。

仅前端隔离构建与Nginx reload，后端PID2984156/NRestarts0保持；无业务SQL/DDL/依赖变化。备份`/data/backups/xueyeceping/20261108_teaching_label_v1/nginx.conf` SHA-256 `d1224892dee60714f9e5ee01eba59e420af2e4f6208d1ec70371f10f00c71284`。回退恢复配置并reload，前端回1.30.78，更新157转DRAFT，无业务回灌。详见[验收](textbook-teaching-resources-20261107/ui-1.30.79.md)；未Git提交/推送。

## 2026-11-08 · 1.30.78：教材资源页面精简

130前端`20261108_teaching_ui_v1/frontend`，首页SHA-256 `8c5c328c9e242899769e69cf64c47861004f82943b4b01a496c179c835b9a49e`。去掉书架/指南/弹窗重复说明、原始路径，合并重复课名与2023参考标记；保留简短覆盖、缺课及运行条件展开。40项构建门禁通过；本机制品及正式真实教师1440/390/320汇编预览/真实PDF下载/关闭/参考预览/去重/指南状态通过，0页面JS异常。首页/验证码200；更新156/PUBLISHED真实教师可见。

仅前端隔离构建与Nginx reload，后端PID2984156/NRestarts0保持，无业务SQL/DDL/依赖/后端配置变更。备份`/data/backups/xueyeceping/20261108_teaching_ui_v1/nginx.conf` SHA-256 `c8ef47d3fe1b26fd40b0b87f57d65104c57550b2d2680eef037be5739e3e85db`；回退恢复配置、`nginx -t`+reload，前端回1.30.77并将更新156转DRAFT，无业务库回灌。详见[页面精简验收](textbook-teaching-resources-20261107/ui-1.30.78.md)。学生有效身份/机房整班未重验；未Git提交/推送。

## 2026-11-08 · 1.30.77：教学资源补全、汇编预览与配套包整理

130前端切换`20261108_teaching_hotfix_v1/frontend`，首页SHA-256 `9aa4508979fcef5a175cb5508aa5b4e8445410fd5d5ff7e5509a3e579f4feb28`；后端保持1.30.76/PID2984156/NRestarts0，未重启，仅Nginx reload。13册汇编在线预览并标明真实覆盖，补16课2023参考、恢复2原件、净化10个配套包755项，指南显示179可用课件。合并来源八上19/20、八下11/20、九年级1/18；正式324课例/1,033资源/2评价。

真实教师1440/390/320预览、下载、关闭、指南及无溢出/0脚本异常通过，13汇编页图与16参考预览通过，匿名401；学生本轮未成功登录，403未重验。备份与当前逐行核对、热修精确回退独立副本实测通过，发现并修复回退快照换行转义错误。更新155/1.30.77/PUBLISHED真实教师列表可见。未混入其他未上线功能，无DDL、无后端配置或新依赖，无Git提交/推送。

备份`/data/backups/xueyeceping/20261108_teaching_hotfix_v1/database.sql`，SHA-256 `e8483c66e99f9a9032c6dc3623907c62b4c7b7348d8dfc62cb345a028b69d1a0`。回退：前端恢复`20261107_teaching_resources_v1/frontend`，`nginx -t`后reload；按需执行`sql/teaching_resources_20261108_hotfix_rollback.sql`，不回灌整库、不重启后端。详细证据和剩余边界见[热修验收](textbook-teaching-resources-20261107/hotfix-1.30.77.md)。

## 2026-11-07 · 1.30.75：课堂 Python 示例展示与旧浏览器服务端运行

130 后端+前端 `20261107_python_server_run_v3`：JAR SHA-256 `e6e349d383d4280d6efaa8cf12edc06efca42445fbe116995604e4a78ce58357`，首页 `bc81d43141c1cce7b2f2ced5c9721f3d56a8b4c86b24923e8be5f43cac1f1111`；PID 2977794，NRestarts 0，外置 env 未变，三服务 active，启动 0 ERROR。整库备份 `/data/backups/xueyeceping/20261107_python_server_run_v3/database.sql.gz`（54,947,634B，SHA-256 `d04b0d2bc0fdef85a67f6adf62d610fadf20d291d0cee2f028c811d741b3a088`）。

功能：课堂 Python 题在代码框上方恢复“示例（输入/预期输出）”；支持 JSPI 的浏览器保持本机交互运行，不支持的浏览器自动改调 `POST /business/student-home/programming/server-run`（只跑公开样例，不写提交/草稿/成绩）并显示一行弱化提示。无 SQL 结构变更、无配置变更。

事故与纠正：首次 `20261107_python_server_run_v1` 用整份工作区快照打包，带入其他会话未提交的 `media_json` 查询，130 库无该列，学生学习页 500；已立即回滚并恢复。v2 改为 HEAD `9d920c4` + 仅本功能文件重建，核对业务 JAR 内 `media_json` 为 0 后才切换。随后发现 v2 前端只基于 HEAD，会丢掉已上线的 1.30.74 题库预览；v3 按 1.30.74 发布清单补齐 5 个源码文件并逐一用清单 SHA-256 校验一致，保留 Python/流程图预览与教师姓名。

生产实测：学生 2025300101 的 `python6`/lesson 990787 正常加载；公开样例显示“输入 15 / 预期输出 是”；真实 Judge0 `server-run` 正确代码 0.58s `ACCEPTED`；Playwright 新版浏览器本机运行无提示，模拟无 JSPI 旧浏览器服务端运行 200、提示 12px `#98a2b3`、390px 无横向溢出、0 JS 错误；教师题库页 26 张卡片、显示“出题教师”、0 JS 错误。更新 `update_id=153` 1.30.75/PUBLISHED 可见。制品与回滚脚本在 `output/release-20261107-python-run-v3/`，浏览器证据 `output/playwright/python-server-run-20261107/prod-result.json`。

## 2026-11-06 1.30.74：题库教师姓名与预览优化

已发布130前端 `20261106_question_preview_v1`，首页9fb8ec9d；教师姓名、打字正文去重、Python详情/起始代码/参考答案/测试输入输出弹窗、流程图双版本只读预览。仅Nginx平滑reload，后端1.30.73/PID2940410未重启，旧763资源保留；真实师生桌面/窄屏通过。更新152/PUBLISHED教师可见。整库备份SHA-256 `c5708e1fbb4da05e875e7fe01793bec03dc387fb07ad67520a268332d2e05110`；[证据与回退](question-workbench/release-20261106.md)。

## 2026-11-05 · 1.30.73 · 修复Python判题跨推进状态

130后端20261105_python_completion_v1，仅替换ProgrammingSubmissionService.class；外层JAR SHA-256 1f0e7735f2d69b34dd80b5efbb09e491b4608264d5aad9e55ff65dc965e7995f。前端保持1.30.72首页06837bea，外置env和Nginx不变。新进程2940410，三服务active/NRestarts0。判题完成正常落终态，已结束课不回写成绩。

四项新增回归、业务901项（3跳过）/Quartz19项、前端219项通过；正式真实师生API/浏览器、42人成绩/导出、43人名单/35份作品及390px验收通过。执行sql/python_completion_release_20261105.sql，1.30.73/PUBLISHED真实教师可见。无结构迁移或成绩修改。

整库备份/data/backups/xueyeceping/20261105_python_completion_v1/database.sql.gz，54,365,823B，SHA-256 edef929d7ede0518c82e2e1fdbfd0fc3f23fae79bd775081fe4267a6224f5267，含unit/site/env/JAR/config。回退调用python output/class-readiness-20261105/release.py rollback，恢复1.30.72并将1.30.73更新撤为DRAFT，不回灌业务库。详情与剩余未验边界见[class-readiness-20261105.md](class-readiness-20261105.md)。

## 2026-11-05 · 1.30.72 · 审查修复 + 题库工作台 + 操作题 PY 运行（后端整包 + 前端全量）

130 release `20261105_review_py_workbench_v2`：后端本机 `mvn -pl ruoyi-admin -am clean package` 的全新业务 JAR 嵌入线上外层（外层 292+ 条目逐字节一致，仅 `BOOT-INF/lib/ruoyi-business-3.9.0.jar` 变化；外层 JAR `f072a021d8ea9ab3185e9a7955be7f536fc76521593dd475a9040549def0d533`，108,204,442B），前端首页 `06837bea879a93c33e3e663b6d0ddc12f331b918858d131057cb05a8e4e1c859`，三服务 active、PID 2938625、NRestarts 0、启动期 0 ERROR、env 29 项未变。更新 `150	1.30.72	PUBLISHED`，真实教师 `/business/platform-update/list` 可见。

本版内容：①按 bug-review 审查修 4 处 + 第二轮 3 处（异步判题回写前复核当前课；导出等级比例同源透传；单题删除本人/管理员校验；学生首页不返回他校课程；打字时长同步仅创建者/管理员；AI 建议二次采用跳过；附件兜底按题目归属校验）；②成绩导出/名单 `selectScoreStudents` 排除停用与软删账号；③批改页名单加载失败保留已填分数并可重试；④题库工作台按题型分区、批量动作分名鉴权；⑤操作题 PY 上传与批改时 Judge0 运行（不写成绩）；⑥学生打字拼音字号调大；⑦概览/登录慢查询与跨校展厅修正。

**首发 v1 曾回退**：`20261105_review_py_workbench_v1`（首页 `537208e7`）上线后线上逐人比对发现页面仍按均分排名、导出按合计，2020级1班 42 人中 8 人等级不同、33 人赋分不同；未登记平台更新即恢复 unit/site 回退至 1.30.71（哈希核对一致、0 ERROR）。按用户确认"页面也改成合计排名"修改 `score/index.vue`：多课 `filteredTotal`/`finalTotal` 取合计，列名改为"作业分/课程总分"，平均分单列；导出逻辑不变。

验证：前端 `npm run build:prod` 通过（登录 7、机位 9、工作台 24、gradeRanking 4 项，发布门禁"入口 gzip 560855B"）；构建产物核对不含多课分支；线上 2020级1班页面与导出 Excel 逐人 0 差异（优秀 11/良好 17/及格 13，1 人 0 分不评级）；接口 11 项通过；教师成绩页、题库工作台、学生首页浏览器冒烟 0 JS 错误。真实 PY 上传→Judge0 运行链、批改页真实填分保存未实测。

备份 `/data/backups/xueyeceping/20261105_review_py_workbench_v2`：整库 gzip 54,363,821 字节，SHA-256 `0350dfda788208a86aa6afb83c2c97248c2f59b7dc04bb38a9da39f03fb4e306`，含 unit/site/env/JAR/index/config 与 SHA256SUMS；v1 备份 `7bc84a0cc643efe1cc2b620f4b1104218e1cad9d0ad1d05fc2d0376c738a453a` 与两个 release 目录均保留。

无结构 SQL，仅执行 `sql/review_workbench_release_20261105.sql` 登记更新。回退：`python output/release-20261105/rollback.py`（确认当前仍为 v2 后恢复 service.before/nginx.before、daemon-reload、重启后端、nginx -t + reload，更新 150 转 DRAFT），无需回灌整库。

证据：`output/release-20261105/`（probe.json、precheck、prepare.py、deploy.py、backup/stage/switch/rollback/final、manifest、api-verification.json、publish_update.py、published-1.30.72.json）；浏览器产物 `output/playwright/release-20261105/`（score-with-grade.png、score-page-rows.json、score-export.xlsx、score-compare-result.json、teacher-question.png、student-home.png）。

## 2026-11-04 · 1.30.71 · 2025 宁波优秀课例 90 份（后端课例模块 + 前端 + 资源）

130 release `20261104_ningbo2025_cases_v1`：后端 JAR `18d735a19dfb17407db5ae53b8b79f89035b3a76dee5ab50bb2133fa1eff0bb3`（以 1.30.70 生产 JAR 为基线，只替换业务 jar 内 `TextbookCaseController`/`TextbookCaseMapper` 两个 class，其余 291 条目逐字节一致），前端首页 `f9347b300db4cc7859f9b9b3efc976c4913734146bbbdfe07e355980bbecec20`。资源软链切到新 release，旧 307 文件硬链接复用，新增 823 文件逐个 SHA256 核对。更新 `149	1.30.71	PUBLISHED	2026-11-04 03:28:53`，真实教师 `/business/platform-update/list` 可见。

本批上架 90 课例 / 497 资源（355 文档、59 视频、19 独立网页、64 配套材料包），覆盖三上至八下 12 册；3 份「人工智能中的算法」因现行八下无对应课次保留 PENDING，1 份王蕙兰八下目录与三上目录同内容按重复处理。视频统一上限 100,000,000 字节，课堂实录一律不收录（排出 6 个录课、3 个超限、5 个实名学生视频）；2 个 WMV 只提供下载，未转码。

新增能力：作者独立网页可「打开网页」在线预览，后端 `/business/textbook/cases/html/{id}` 以 `CSP sandbox allow-scripts`（无 allow-same-origin）+ `no-referrer` + 教师 Cookie 鉴权返回，作者页读不到平台 Cookie；资源列表新增 `htmlPreview` 计算列，不影响 PDF 预览链路。

验证：后端 `TextbookCaseControllerTest` 11 项；本机接口 25 项、浏览器 13 项（桌面/390/320、PDF 连续页图、视频播放拖动、HTML 沙箱、材料包）；130 线上 18 项（首页哈希、教师登录、三册抽样、PDF/页图、视频 206、HTML 沙箱与匿名 401、Cookie 下载字节、旧课例仍可读），启动期无 ERROR。本机与 130 均为 142 课例 / 693 资源，孤儿 0、重复 0，旧 52/196 与 2 条评价未变。

备份 `/data/backups/xueyeceping/20261104_ningbo2025_cases_v1`：整库 gzip 597,425,809 字节，SHA-256 `9defe7afbcbaee1ff1787d7e36cdbc63a1af960c49e430b7e0d92bb4bb1ecb00`；含 unit/site/env/jar/index、课例元数据、旧软链目标与 SHA256SUMS。回退：`python output/textbook-cases-2025/release-130/deploy.py rollback`，恢复旧 unit/site/软链并重启，更新 149 转 DRAFT，不回灌整库。

证据：`output/textbook-cases-2025/`（清单、决定、catalog、manifest、release-130 的 baseline/backup/upload/stage/migrate/switch/production-verification/published）；浏览器产物 `output/playwright/textbook-cases-2025/`；专题 `contexts/textbook-cases-2025/`。

## 2026-11-03 · 1.30.70 · 优秀课例上下连续滚动预览（仅前端）

130前端切换至`20261103_case_scroll_v1/frontend`，首页SHA256 `7d8e056a9e32112307841d17b8799298d79c67100de4b20053889711348331d7`。后端仍为`20261103_case_feedback_v2`、PID `2885391`，unit/env/JAR未变，三服务active，无后端重启。更新`148	1.30.70	PUBLISHED	2026-11-03 22:37:23`，真实教师更新列表可见。

课件、教学设计及其他PDF页图预览改为连续上下阅读，鼠标滚轮/手机触摸自然衔接下一页；当前页码和缩略图高亮同步，保留前后页、输入页码跳转与缩放。只渲染可见窗口及邻近页，退出窗口撤销图片URL；缩略图缓存最多24项，正文优先串行调度。横竖页按实际图片尺寸校准，缩放/尺寸变化保留阅读锚点，避免长文档全量加载及跳页中间态错误请求。单页失败就地重试，加载/失败状态继续与评价邀请计时联动。

涉及源码：`RuoYi-Vue3/src/views/business/textbook/components/CasePreview.vue`、`src/utils/casePreviewScroll.js`及4项数学/窗口测试。未增加依赖，不改业务接口/评价/权限/成绩/资源材料，不混入概览/登录等后端本机未发布改动。

验证：连续布局/跳页/混合横竖尺寸/空文档4项通过；前端生产构建含7+9项既有测试及发布门禁通过。本机真实滚轮/触摸与正式1500×900、1366×600、390×844、320×568通过，页码/缩略图/跳页正确且无页面JS错误。本机另用200页模拟数据验证直接跳到150页、混合方向、失败重试与缩放保位，未加载全部页面；实测正文图片常驻约3–5张（随视口/缩放变化，不是固定页数限制）。学校旧浏览器和低配机房未实测。

备份`/data/backups/xueyeceping/20261103_case_scroll_v1`：整库gzip 52900220字节，SHA256 `ef07bc1d3ff3d014ad74f8fab8ef51b53ae85060e00ba4eb26f91f4dff95cdc2`，gzip和完成标记已核；含旧Nginx、unit/env/JAR/config、首页及SHA256SUMS。旧static/assets并入新前端，旧release保留。

无业务结构SQL。仅验收后执行`sql/textbook_case_scroll_release_20261103.sql`登记产品更新。回退先确认活动前端仍为本release，再执行`python output/release-20261103-case-scroll/scroll_release.py rollback`：恢复旧Nginx根至1.30.69、nginx -t/reload，更新1.30.70转DRAFT；无需后端重启或业务库回灌。

证据：`output/release-20261103-case-scroll/`中的baseline/manifest/backup/switch/publish及verification.log；`output/playwright/textbook-case-scroll/`中的local-result.json、production-result.json和各尺寸截图；本机scroll-unit.log、scroll-ui.log、scroll-build.log。

## 2026-11-03 · 1.30.69 · 课例评价、材料合包与响应式修复（已正式上线）

130后端`20261103_case_feedback_v2`、前端`20261103_case_feedback_menu_v4`，JAR`755207824e4cb788fb1004909858921c48748a7b597f4d9a3613ab2e8b591603`、首页`e29d4d2c54514bd8dba064fa9e3f8715cede24d1a5b15115a4f03c2bcc8a4e4a`。52课例196资源（44份配套材料包），307个资源文件逐一哈希通过。更新`147	1.30.69	PUBLISHED	2026-11-03 21:55:22`，真实教师更新列表可见。

完成推荐/不推荐、改票/撤销、匿名文字理由与低频自愿邀请；教师兼教研员按teacher角色放行。修复多人踩票返回0、撤销后理由复活、理由不能清空、失败预览仍邀请、联网条件漏报、保存失败丢草稿、手机偏移。真实并发发现的共享锁升级死锁和旧快照返回旧票一并修复：教师行排他锁、评价/邀请事务使用READ_COMMITTED、本人状态用当前读。

菜单数据库与前端角色排序同时调整；排除同名隐藏阅读器/成绩详情路由，实际侧边栏验证教材紧随题库、成绩紧随导学单、教研活动紧靠学生管理之前。手机390/320宽预览均x/y=0、视口全高。

验证：Java定向20项；真实MySQL Mapper回归；真实本机API 12次并发成功且单行、清空/撤销/501字拒绝通过，测试状态已恢复；联网识别3项；前端生产构建含7+9项既有测试和发布门禁，额外菜单6项；本机异常UI与正式1500×900/1366×600/390×844/320×568通过。正式师生基础页、匿名401/学生403、设计/课件首末页、最小包下载、52/196及44包通过；正式未生成测试评价。

后端PID2885391、NRestarts=0，三服务active，env未变，非预期ERROR为0。真实验收教师roles为teacher+researcher，双角色登录、教材、菜单及写入口角色准入已验；没有代写生产有效评价。正式确有3个双角色账号，其余账号未逐人操作；学校机房工具/共享Key有效性未逐一验证。

SQL：已执行`sql/textbook_case_feedback_v1.sql`、`sql/menu_order_textbook_v1.sql`、本轮审核清单生成的事务导入SQL，以及验收后的`sql/textbook_feedback_release_20261103.sql`。新增评价/邀请表，不改成绩/权限分配；材料仍离线维护。后端基于实际1.30.68定向替换4个课例class，未带入概览/登录慢查询等无关修改。

备份：`/data/backups/xueyeceping/20261103_case_feedback_v2`，整库gzip SHA256 `0b4091f264fbe7d5fced78776bcf0a7aa1c9d5609cbf719a0662af434b5a9f25`，gzip与完成标记已核验；同时保存旧unit/site/env/JAR/config、两课例表元数据、菜单顺序、资源软链目标和SHA256SUMS。

回退：确认当前仍为本次后端后执行`output/release-20261103-feedback/release.py rollback`。恢复旧程序至1.30.68、旧课例元数据/菜单及资源软链，更新1.30.69转DRAFT；保留新评价表与评价，不回灌整库，不覆盖新学生成绩。旧release与备份均保留。

详细证据：`output/release-20261103-feedback/`的manifest、backup、stage、migration、switch、backend-refresh、frontend-menu-switch、production-verification、published及正式截图；本机日志`output/textbook-cases/fix-*.log`。最初线上验收脚本误用了本机bookId及未展开路由，后已按正式summary动态取课并验证；菜单隐藏路由定位问题已真实修正，未将初次失败当成功。

## 2026-11-03 · 1.30.68 · 电子教材优秀课例（已正式上线）

130前后端已切至`20261103_teacher_cases_v1`；后端18:02:31启动，PID2882774、NRestarts0，xueyeceping-130/nginx/aiot-lamp均active，启动后ERROR为0，env保持。新增52课例201资源、目录常驻图标、分作者资源面板、预览/下载及实验包用途与运行条件说明。原作者自愿共享Key按用户要求保留，未调用核验有效性。

后端以1.30.66正式JAR为基线，只加TextbookCaseController/TextbookCaseMapper两个class，其他条目保持；概览/登录查询等本机改动未发布。JAR SHA256 `4fffdfb64b1fad16b54360f48da1b4a6668a2d4988dfeeb14c5a92e448faaf86`，business `e9471726`，首页 `194b1af1a78c35f6ac054c4fd0924243f3b52b518c0d7b7e87fd7261a25d93f4`；旧static/assets保留，原1.30.67拼音功能保持。

晚间追加整库备份`/data/backups/xueyeceping/20261103_teacher_cases_v1/cutover-1800`：63,698,678字节，SHA256 `b39f8d6ef2f08867a35c28723c02e6e678e5aa133f77db110b6aac94bc065cac`，gzip与Dump completed通过。下午备份含旧JAR/unit/site/env/config，保持不动。执行`sql/textbook_cases_v1.sql`和审核生成的事务导入SQL，52/201、孤儿及重复0；312资源文件逐一哈希通过。TEXTBOOK_ROOT/cases链接至新release/resources/cases，Nginx没有公开映射资源目录。

正式验收：201资源首末页/媒体接口最终失败0；首次并行全量检查与浏览器检查叠加触发预览并发保护，1资源单独重查通过，浏览器独立重验通过，保留初始失败和重试证据。真实教师书架、目录资源图标、课次面板、设计预览/原件下载、桌面/390px弹窗反馈及学生基础页通过，0页面JS错误；学生读教师资源403、匿名401。未代交学生作业或修改成绩。更新146/1.30.68/PUBLISHED（18:05:39），真实教师更新列表可见。

证据`output/release-20261103-cases/`的evening-*.json、migration-verification.json、catalog-api-verification.json、live-verification.json、final-inspect.json、published.json及生产截图。完整步骤见[专题发布](textbook-cases/release-20261103.md)。学校机房全部工具与共享Key有效性仍未逐一实测。

回退：核对当前仍为本release后运行`output/release-20261103-cases/deploy_evening.py rollback`，使用下午备份service.before/nginx.before恢复后端1.30.66/前端1.30.67并探活，将更新146改DRAFT。保留新增课例表/资源，不回灌整库或覆盖发布期间学生数据。

## 2026-11-02 · 1.30.67 · 学生打字拼音提示（仅前端）

130 前端切至 `/data/apps/xueyeceping/releases/20261102_typing_pinyin_v1/frontend`，首页 SHA-256 `95566dea3378776549920c19f47924b4a56b1ea08c6f8a00e2c50065058bad5d`；后端保持 1.30.66 JAR `a149fefa`、PID 2853051 未重启，助手、unit、env 均保持。

制品：`output/release-20261102-typing-pinyin/frontend.tar.gz` 43,241,613B / SHA-256 `a40deb88e2196c167b379de2a6a011bf773a4d3e493d739a833393afbf99f9a4`。源码相对 1.30.66 发布清单只有 `RuoYi-Vue3/src/views/student/index.vue` 修改，并新增 `typingPinyin.js` 与其单测，未混入其他工作区改动。新 release 解包后合并 1.30.66、1.30.64/62 的旧 static/assets，`static` 2,505 个文件；旧入口 `index-BAwu_HtX.js`、新入口 `index-DBzNsTji.js`、拼音分包 `index-BRsF_ncs.js` 均 HTTP 200，拼音分包未被 `index.html` 预加载，`/prod-api/captchaImage` 200，三服务 active。

备份 `/data/backups/xueyeceping/20261102_typing_pinyin_v1`：整库 `database.sql.gz` 52,109,426B / SHA-256 `c0b3a0c3ec1378f142c6b4c3ecb874c95223a71fab24719ce9f35ade4f4188c9`，Dump completed/gzip 通过，含 `nginx.before`、`service.before`、`index.before.html`、`env.sha256`、`SHA256SUMS`。

验证：本机 Node 打字回归 10 项通过（新增拼音 7 项 + 原最高分 3 项）；Vue3 生产构建与前端发布检查通过；本机真实学生页完成桌面/390px、多题状态、切换不误提交、粘贴拦截、失败重试截图验收。130 正式学生首页浏览器冒烟通过（`2020710101`，0 pageerror、新学生分包 200 且含“显示拼音”）；真实教师平台概览页也 0 pageerror。该学生账号当前课只有选择题，**未在生产点开拼音**。更新 **145 / 1.30.67 / PUBLISHED（20:13:41）**，真实教师 `platform-update/list` 可见。

完整证据：`output/release-20261102-typing-pinyin/`（backup/stage/switch/final/published JSON 与生产学生截图）、`output/playwright/typing-pinyin-20261102/`（本机功能截图）。

回退：恢复备份 `nginx.before` 到站点配置，`nginx -t && systemctl reload nginx`，前端回 1.30.66 首页 `4ede5fc0`；无需重启后端、无需回灌数据库；更新 145 转 DRAFT。旧 release 与旧 static 保留。

## 2026-11-02 · 1.30.66 · 今日改动集中发布与正式师生验收

130 release `20261102_all_updates_v1` 已上线：课堂Python交互终端、跨校同届同班号课堂监控消歧、双角色教师拓展课前端入口/收起、13册360px教材封面、公开开课概览缓存优化；中午1.30.64/65的拓展双空间、教材绑定和PDF修复保持。未混入较早待发布的课堂推进/题库切页后端，未造生产成员、签到、作业或成绩。

制品：后端108,185,635B / SHA-256 `a149fefa5ec1f7e35d55ac90de49e065e2e8c4f662eeac520a93a11c0adf5e8f`，business `94bcddeb`（只更新5个class）；前端首页 `4ede5fc096f93a4475b102ed747d73106a5d875166a217c3d6c331e1cb89d3cc`。备份 `/data/backups/xueyeceping/20261102_all_updates_v1`：整库52,104,859B / `118839d5d4622a62464e371962fd6b372276157d3670ee43c54833ed58cad4ef`，Dump completed/gzip通过，含旧unit/site/env/config/JAR/index。

验证：Java865项（0失败、3跳过）、分组10项、Python控制6项/真实运行10项、Vue3生产构建通过。正式学生2022130113桌面输入8→请买票、390px输入3→免票；双角色教师新建表单/拓展页签/收起可用；书架13图宽360px、封面304、整册PDF16.8MB/1.44秒、本课767KB/0.08秒，学生PDF403；教师桌面43人。师生0 JS错误，后端18:23:58启动/PID2853051/NRestarts0、三服务active、启动期0 ERROR。更新 **144 / 1.30.66 / PUBLISHED（18:29:59）**，真实教师更新列表可见。

首次切换因Nginx平滑重载窗口首页哈希未立即命中新版本而自动回退；等待新连接生效后第二次成功。回退恢复本次service.before/nginx.before至0644，daemon-reload+重启、nginx -t+reload，退后端1.30.65/前端1.30.64，更新144转DRAFT；无结构SQL/业务回灌，封面可保留。651666专属账号逐校实操、生产拓展写链、旧浏览器/低配整班压力未做。完整哈希、证据与边界见[集中发布验收](release-20261102-all.md)。

## 2026-11-02 · 1.30.65 · 拓展课管理权限调整（仅后端热更）

背景：1.30.64 上线后实测发现生产教师号 `19157727791`（teacher+researcher 双角色）被拓展班管理拒绝，无法建班。按用户决定：双角色教师放行管理，负责人候选仍排除教研员身份用户。

制品：release `/data/apps/xueyeceping/releases/20261102_extension_dual_role_v1`，仅后端。外层 JAR 以 1.30.64 线上 JAR（108,186,803B / `ed569f17`）复制件替换内嵌 business（新 `ae22d29715c59d859dda19371ab33b174660aa5f3fa998d45980d8d5595091e0`，1,555,335B），新 JAR 108,186,848B / `4bbf46e0a0209c057aaecef1e43d5d6fe4543eeec228d68a1729cdbd0b562b92`，条目 291 项与替换前一致、`unzip -t` 通过。业务 JAR 与 1.30.64 逐条目比对仅 2 项变化：`ExtensionClassService.class`、`mapper/business/BizExtensionClassMapper.xml`。前端不变。

改动：`requireTeacher()` 只看 `teacher` 角色（兼任教研员不再拒绝）；`create()` 允许双角色教师本人建班（负责人下拉仍只列纯教师，管理员从下拉选人时双角色不可选）；`teacher/teachers` 查询仍排除 researcher。

验证：单元测试 `ExtensionClassServiceTest` **23 项通过**（新增双角色可管理、双角色本人建班、管理员不能选双角色 3 项）。130 切换后 3009 200、PID 2835826、NRestarts 0、启动日志 0 条 ERROR；双角色教师 `classes/teachers/candidates` 均 **200**（候选 200 人触发截断提示）；负责人候选 3 人（1586/1588/1589）不含双角色账号（104/554）；学生调用仍 403；纯教研员账号 `release1003_research` 无已知密码，未做线上登录，由控制器 `hasAnyRoles('admin,teacher')` 与单测覆盖。更新 **143 / 1.30.65 / PUBLISHED**（12:35:48），真实教师 list 可见。

回退：把 unit 中 `20261102_extension_dual_role_v1` 改回 `20261102_extension_textbook_v1` → `daemon-reload` + `restart` 即可回到 1.30.64 行为；更新 143 转 DRAFT。无库表与数据变更。

## 2026-11-02 · 1.30.64 · 拓展课双空间上线与课程教材绑定（前后端 + 库表增量）

背景：本机已完成的拓展课双空间、课程教材绑定与 PDF 增强，以及独立审核后的 P0/P1/P2 修复，需成套上 130。上线窗口为无课堂活动时段（提交 5 分钟 0、签到 10 分钟 0、AI 任务 0）。

制品：release `/data/apps/xueyeceping/releases/20261102_extension_textbook_v1`。后端以线上外层 JAR（`20261029_textbook_seat_v1/backend/ruoyi-admin.jar`，108,153,336B / `40a6e682`）复制件替换内嵌 `BOOT-INF/lib/ruoyi-business-3.9.0.jar`（本地构建 1,555,290B / `7dafe4289d2c9ef906de6c645586ce25aa886a1837e930a362d5ba84253334ce`，stored 压缩方式与条目集合 291 项均与原 JAR 一致），新 JAR 108,186,803B / `ed569f17af59efb4baeace530d73f5e6c103509247816868dbf4175c0dc628e8`，`unzip -t` 无错误。前端 `frontend.tar.gz` 43,229,312B / `217f80d5…`，首页 `3e6ea82814d908cf3809e70dc9f599e970d919a27c2bfdd115065dbaf9c4a0f6`。

备份 `/data/backups/xueyeceping/20261102_extension_textbook_v1`：整库 `database.sql.gz` 51,278,014B / `83881da2a0020032ecd097849ee7a281d44472f916a69c2dcae6ec7265f0b411`（Dump completed），含 `service.before`、`nginx.before`、`env.before`、`jar.before`、`index.before.html`、`config.before.tar.gz` 与 `SHA256SUMS`。

增量 SQL（129 前置检查：目标库原本无任何拓展列/表）：`sql/extension_class_v1.sql`（4 表 7 列）→ `sql/lesson_textbook_binding_v1.sql`（2 列，可空）→ `sql/extension_legacy_snapshot_v1.sql`（旧 50 班回填，当前 0 行空操作）。执行后复核：999 课 / 9 题单 / 27,897 学生全部默认 `regular`、`space_selected` 0，4 张拓展表与绑定行均 0，无重复与孤儿。

切换：systemd unit 的 `WorkingDirectory`/`ExecStart` 指向新 release（替换 2 处），`daemon-reload` + `restart`；3009 `/captchaImage` 200，PID 2834269、NRestarts 0，启动日志 0 条 ERROR/Exception。Nginx root 指向 `20261102_extension_textbook_v1/frontend`，`nginx -t` 通过后 `systemctl reload nginx`；首页磁盘与 HTTP 哈希一致，`/prod-api/captchaImage` 200。

验证：真实库复现并验证 P0——原字符串 JOIN `ERROR 1267 (Illegal mix of collations …0900_ai_ci…general_ci)`，`CAST(... AS BINARY)` 版返回 85 行。接口冒烟：教师 `/business/teacher/dashboard-data` 200、`/business/textbook/books` 13 册 200；学生 `/business/extension/student/context` 200 且返回 `space_pref/space_selected`；学生与教研员调拓展教师接口均 403。生产教师号 `19157727791` 具 `teacher`+`researcher` 双角色，按既定规则被拓展班管理拒绝（403「仅教师和管理员可以管理拓展班」），建班需纯教师或管理员。更新 **142 / 1.30.64 / PUBLISHED**（12:18:12），真实教师 `/business/platform-update/list` 可见。

过程说明：首次切换脚本因本机 JSON 解析 bug 在探活成功后误触发自动回滚，已修复脚本并重跑；最终状态为 1.30.64 后端 + 1.30.64 前端，旧 release 与备份均保留。

回退：`install` 备份 `service.before` 回 unit → `daemon-reload` + `restart`（回 1.30.61 后端 `20261029_textbook_seat_v1`）；`nginx.before` 回站点配置 → `nginx -t` + `reload`（回 1.30.62 前端 `7d3730f4`）；更新 142 转 DRAFT。新增 4 表 9 列均为新增、带默认值或可空，旧版本可继续运行，无需业务数据回滚；如需彻底清理再单独评估。

## 2026-10-30 · 1.30.63 · 机位助手 0.2.6（默认安装到 C 盘，客户端热替换）

背景：1.30.61 前端已能识别 0.2.5，但下载包仍是 0.2.5，默认安装到 `D:\SchoolSeatHelper`；0.2.6 的 C 盘默认与旧目录迁移早前已构建但未上线。本次只替换 130 的下载文件，不改后端、前端、env 或库表，不重启服务。

制品：0.2.6 `SeatHelper.exe` 794,112B / SHA-256 `91EAC1198CDBEA7286B0C16CE875DBC25CB93024B906458C71F4C19E49034C5E`；新 release `/data/apps/xueyeceping/releases/20261030_seat_helper_026_v1/seat-helper/`；活动下载路径 `.../20261028_fullstack_v1/seat-helper/SeatHelper.exe` 原子替换为 0.2.6，manifest 与 sha 同步。客户端源码/exe 时间一致，回归 **53/53** 通过。

备份 `/data/backups/xueyeceping/20261030_seat_helper_026_v1`：0.2.5 `SeatHelper.exe.before` 792,576B / SHA-256 `2ddc1d55bfff9d686cf1384ed79b00b6883f494b067b4bba3f13764f3a7f8aec`，含旧 manifest/sha 与 env.before。

验证：真实学生 `2020710101` 调 `/business/seat-helper/student/download` HTTP 200，总 794,236B（含尾部站点块）；去掉站点块后 EXE 794,112B / 同 manifest 哈希，二进制含 `0.2.6` 与 `C:\SchoolSeatHelper`；站点块 platformUrl `http://10.52.1.130`、allowedOrigins 正确。后端 PID 2784023 未变，前端 1.30.62 与教材数据不变。更新 **141 / 1.30.63 / PUBLISHED**（08:56:16），真实教师 list 可见。

使用说明：已装 0.2.5 的电脑不会自动换目录，需要退出助手后重新下载安装一次 0.2.6；0.2.6 首次启动会把 `D:\SchoolSeatHelper` 中的配置和平台地址迁到 `C:\SchoolSeatHelper`，旧目录保留便于回退。网页端仍兼容 0.2.3+，无需再次更新网页。

回退：把备份中的 `SeatHelper.exe.before`、`manifest.before.json`、`SeatHelper.exe.sha256.before` 安装回活动路径即可，无需重启或业务 SQL；更新 141 转 DRAFT。旧 0.2.5 安装不受影响。

## 2026-10-30 · 1.30.62 · 电子教材阅读缩放（仅前端）

阅读器新增缩放：默认“适应整页”，打开时一屏可看完整一页；可切“适应宽度”或 50%–200% 固定比例，选择写入 localStorage 记忆。手机/窄屏默认收起目录，展开时目录改为浮层，不再挤占正文；“打印本课”仍按整页输出，不受阅读缩放影响。

制品：release `20261030_textbook_zoom_v1` 仅含前端，首页 `7d3730f481767333ef390e4d85a62d3faf0210517b6cce16243643537912c057`，`frontend.tar.gz` 43,341,838B / SHA-256 `19221634c496ee9a99f4237e4642e6e8ad38542f5b3a52118e31658f78a4e889`；后端保持 1.30.61 JAR `40a6e682`、PID 2784023，未重启。构建后仅阅读器 chunk/CSS 与入口变化，未相关模块（如课程推进、导学单、学生首页）归一化内容一致。

备份 `/data/backups/xueyeceping/20261030_textbook_zoom_v1`：整库 `database.sql.gz` 50,210,080B / SHA-256 `833fbaa9ac420043fe02c92c1d359811404327160002d0a106d18c1d64b12c29`（Dump completed），含 `nginx.before` 与 `index.before.html`（`cbefc947`）。

切换：上传解包到新 release，Nginx root 指向 `20261030_textbook_zoom_v1/frontend`，`nginx -t` 通过后平滑 reload；首页磁盘与 HTTP 哈希一致，`/prod-api/captchaImage` 200。未改后端、库表、教材图片、env 或助手。

验证：130 Playwright **12/12 PASS**——默认整页 465×679 完整落入 729px 视口；适应宽度 900px；125% 为 1125px；刷新后记住 110%；缩放后打印仍 4 页；390px 页面 359×529 不横向溢出；0 pageerror / 0 4xx5xx。线上 `reader-h-ol0cHo.js` 已含「适应整页/适应宽度」；更新 **140 / 1.30.62 / PUBLISHED**（08:33:24），真实教师 list 可见。

回退：恢复备份 `nginx.before` 到 `/etc/nginx/sites-available/xueyeceping-130`，`nginx -t && systemctl reload nginx`，前端退 1.30.61（`cbefc947`）；更新 140 转 DRAFT。数据库仅新增一条更新记录，无业务回滚 SQL；后端与助手不受影响。

## 2026-10-29 · 1.30.61 · 电子教材上线与机位助手识别修复（前后端 + 教材图片/库）

本轮新增教师端电子教材（13 册 1301 页）并修复已安装机位助手 0.2.5 却仍显示“机位未关联”的前端版本识别问题；**机位助手包仍为 0.2.5，未更换、无需学生重装**。

制品：后端基于线上 1.30.60 JAR（`05c966cd`，108,142,372B）仅替换 `ruoyi-business-3.9.0.jar` 与 `application.yml`，新 JAR 108,153,336B / SHA-256 `40a6e682c6c99baace799e40247bd43e47789af5b30c864d7d958c50aa69a912`；业务 JAR 相对基线仅新增 9 个教材条目、修改 `LessonInfoVo` 与 `BizLessonMapper.xml`。前端在 1.30.60 后仅叠加 10-29 教材/机位/请求改动（mtime 核对；其余未提交改动已在 1.30.60 包内），`npm run build:prod` EXIT=0，首页 `cbefc947fd66df27275b42da5e26058613ecd9249f0385d5f7f9dfaf4badc7cb`，静态文件 753；同源码重复构建哈希一致。教材图片 1301 张 / 255,685,333B，远端 `sha256sum -c` 1301 项全 OK。

备份 `/data/backups/xueyeceping/20261029_textbook_seat_v1`：整库 `database.sql.gz` 50,054,633B / SHA-256 `796d1117bcf8e48dfb628412c911549386adff8298cf28f24d2d036853e715d3`（Dump completed），含 service.before / nginx.before / env.before / config.before / jar.before / index.before。

切换：执行 `sql/textbook_v1.sql` + `sql/textbook_seed_20261029.sql`，复核 13 册 / 50 单元 / 334 条目 / 1301 页、`bad_range=0`、每册页号 1..N 连续、菜单 26100 授予 `admin/teacher/researcher` 3 行；shared env 增 `TEXTBOOK_ROOT=/data/apps/xueyeceping/shared/textbook`（28→29 项，root:root 600）；systemd 指向 `/data/apps/xueyeceping/releases/20261029_textbook_seat_v1/backend`，17:46:10 重启，MainPID 2784023 / NRestarts=0；Nginx root 指向同 release 前端，`nginx -t` 后 reload，首页哈希与磁盘一致。验收后执行 `sql/textbook_release_20261029.sql`，更新 **139 / 1.30.61 / PUBLISHED**（17:54:54），真实教师 `/business/platform-update/list` 可见。

验证：130 API 教师 13 册、`toc/1` 88 页、`page/1/1` 149,159B `image/jpeg` + `private, no-cache` + `Vary: Authorization` + ETag、条件请求 304、`page/1/89` 业务 500；学生 403；教研员 13 册。Playwright 教师端 9 项全 PASS（菜单、13 册、封面 blob、七上 125 页、不预选课次、第 1 课第 11 页、打印 4 页、滚动第 60 页、0 pageerror / 0 4xx5xx）；课程卡教材胶囊 21 个，点击直达五上阅读器 `read/5`（84 页）；学生 390px 无教材入口、无 JS 异常；线上 `StudentLayout` chunk 已含新提示且无 `0.2.4` 白名单。三服务 active，日志无 textbook/ERROR/Exception 命中。

回退：确认当前 release 后恢复备份 `service.before`/`nginx.before`/`env.before`，`daemon-reload`、重启后端、`nginx -t && systemctl reload nginx`，退 1.30.60（`05c966cd` / `3b1ecb12`）；更新 139 转 DRAFT。教材 4 表、菜单 26100 与图片为纯增量，可保留；如需下线入口将菜单 `status=1`。助手路径未改，无需回退助手。

**未验证**：真实学生电脑 + 实际助手 0.2.5 的认领复验（本次只验证网页识别资源与接口）；0.2.6 助手包未发布；同传克隆共用指纹（B-1）仍为既有边界。

## 2026-10-28 · 1.30.60 · 导学单作答与机位登录顺序修复（全量前后端 + 机位助手 0.2.5）

本轮为多模块合并发布，双端同 release `20261028_fullstack_v1`，机位助手升 0.2.5。四块内容：①电子导学单（模板库预览改走脱敏接口、防抖自动保存与失败本机暂存、必答题定位跳页、评分改“已得 X / Y 分”与待批中性色、看板正确率按满分计算、窄屏操作条置顶、上传上限统一 50MB）；②机位登录顺序（新增 `latest:{studentId}` 最新登录优先，旧登录只返回 superseded 不续期不消费票据，最新登录未认领设备即清旧卡片，前端无内网 IP 时整块不渲染）；③诊断与性能（修复 `SlowSqlInterceptor` 只声明 4 参数签名导致 PageHelper 分页查询绕过落库、资源鉴权拆索引查询、班级状态加 45 秒缓存、导入错误逐行返回）；④索引脚本 `sql/diagnosis_perf_indexes_20261028.sql`。

制品：后端 JAR 108,142,372B / SHA-256 `05c966cd4c7c27a656d666ac8d3b940230bfa20f79ac90854318f49ab481cba4`；前端包 `b292f9e6…`、线上 `index.html` `3b1ecb12…`；助手 `SeatHelper.exe` 792,576B / `2ddc1d55bfff9d686cf1384ed79b00b6883f494b067b4bba3f13764f3a7f8aec`（0.2.5）。后端在**隔离副本** `tmp/build-backend` 构建（工作区另有 200+ 未提交改动，未混入发布目录）；前端 `npm run build:prod` 含登录测试与资源检查通过；导学单定向单测 80 项、机位 40 项、业务全量 819 项通过。

切换：经 123 跳板（Windows OpenSSH）到 130。备份 `/data/backups/xueyeceping_20261028_pre_fullstack/20261028_122512`（整库 60MB gzip SHA `6983854a…`、service `be2a7b9a…`、nginx site `46c0724d…`、env `0539becb…`）。后端 systemd `WorkingDirectory`/`ExecStart` 指向新 release 后重启，MainPID 2678698→2746422、ActiveEnterTimestamp 2026-10-28 12:32:44、NRestarts=0；前端 Nginx root 指向新 release，`nginx -t` 通过后 reload，首页 200 且 `index.html` 哈希与本地一致；env 的 `SEAT_HELPER_CLIENT_PATH` 改指新 exe 并重启生效。索引 5 条在线 DDL（`ALGORITHM=INPLACE, LOCK=NONE`）执行 43s，`biz_student_answer` 60.4 万行 / `biz_practical_attachment` 6 万行，执行后全部存在。

验证：教师端导学单管理（2 份）与看板、学生端首页（390px）均无 pageerror 与 4xx/5xx；学生账号实测下载机位助手，去掉尾部站点引导块后 SHA-256 与新客户端完全一致，尾部 bootstrap 正确返回 `http://10.52.1.130` 与两个允许来源；`/grading/recore-all` 已 404，`/progress` 返回 `maxTotalScore`；教师 `/business/platform-update/list` 可见更新 138/1.30.60/PUBLISHED。登记 SQL `sql/fullstack_release_20261028.sql` 幂等（重复执行后 `version_no='1.30.60'` 仍为 1 条）。

回退：恢复备份中的 `xueyeceping-130.service` 与 nginx site 到原位后 `daemon-reload`、重启后端、`nginx -t && reload`；env 的 `SEAT_HELPER_CLIENT_PATH` 改回 `20261017_seat_score_v1/clients/SeatHelper.exe` 并重启；撤更新 138 为 DRAFT。旧 release 与旧助手包均保留，未删；索引向后兼容，回退代码时可不删。**未验证**：机房已装 0.2.4 的电脑需重新下载安装 0.2.5 才能获得机位修复；同传克隆导致两台电脑共用一个设备号时 IP 仍可能被另一台心跳覆盖（需在服务器只读核对 `biz_seat_helper_device` 同指纹多行与 `192.168.1.252` 历史绑定）。

## 2026-10-25 · 1.30.59 · 流程图判断分支左右端口优化

继续按线上反馈（判断框“是/否”从同一底部端口分出）：判断框的多条正向分支改为按目标位置分别使用左右锚点（最左走 left、最右走 right，从侧边先水平伸出再纵向汇入），不再共用底部中点；非判断节点仍走底部锚点，回边逻辑不变。

后端仅替换 `FlowchartLayoutService` 及内部类（基于线上 1.30.58 JAR `ff8a29a7…`，新 JAR `be2233aa…`），其余逐字节不变；前端不变（`ee215ccc`）。排版 8 项定向测试（新增判断框左右锚点断言）通过。

整库备份 488,160,073B，SHA `4bd3de44b25e6412c7fa92b7de2d002742a2b956bda061fe91a6ca8a827b9dd1`；systemd 切换 COMPLETED、MainPID2678698/NRestarts=0、三服务 active、接口 200、前端首页不变。线上端到端：7 节点/7 连线，7/7 带正交折线，判断框两条分支分别用 `_left`/`_right` 锚点。更新137/1.30.59/PUBLISHED 且教师可见，登记 SQL `sql/flowchart_ai_answer_branch_anchor_release_20261025.sql` 幂等。

回退：恢复 `service.before`、daemon-reload、重启，退回 1.30.58（`ff8a29a7`），前端不变；撤更新137为DRAFT。

## 2026-10-25 · 1.30.58 · 流程图 AI 生成连线布线优化

继续处理线上反馈的“连线交叉、穿越节点”：原实现只给节点坐标，连线交给 LogicFlow 自动直连，分支/汇合/回边多时大量穿插。后端改为显式输出节点宽高 + 每条边的正交折线与固定锚点：相邻层走“下→横→下”Z 形、同层绕下方、向上回边走图形左侧通道（判断框用左锚点），并按文字给出统一节点宽高以减少长公式换行。

后端仅替换 `FlowchartLayoutService` 及其内部类（基于线上 1.30.57 JAR `a18fc935…`，新 JAR `ff8a29a7…`），其余逐字节不变；前端不变（首页 `ee215ccc`）。Java 排版 8 项定向测试通过（含教材循环图的正交折线/锚点断言）。

整库备份 487,693,925B，SHA `178043900c96929f1a46a3e76a331f47dfe8e0b72432d19bf9ffc50b018bcfe0`；systemd 切换 COMPLETED、MainPID2671130/NRestarts=0、三服务 active、接口 200、前端首页不变。线上端到端复验：7 节点/7 连线，7/7 带正交折线与进出锚点，6 层、每层最多 2 节点。更新136/1.30.58/PUBLISHED 且教师可见，登记 SQL `sql/flowchart_ai_answer_orthogonal_release_20261025.sql` 幂等。

回退：恢复 `service.before`、daemon-reload、重启，退回 1.30.57（`a18fc935`），前端不变；撤更新136为DRAFT。执行入口 `output/flowchart-ai-answer-release-20261023/`（package_backend_v3/hotfix_v3_apply/status-v3/e2e-v3/published-v3）。

## 2026-10-25 · 1.30.57 · 流程图标准答案 AI 排版修复

线上真实反馈（郑东旭账号、教材二分查找照片）：含循环回边的算法流程图生成后被挤成一行、连线混乱。根因是排版按拓扑排序分层，环下游节点无法收敛被统一塞入同一层。改为从“开始”节点 BFS 分层（回边只保留连线不改层级）、出度为 0 的终点沉底、孤立分支兜底，并加大层间距。

后端仅替换 `FlowchartLayoutService.class`（基于线上 1.30.56 JAR `458e94f…`，新 JAR `a18fc935…`），外层其余逐字节不变；前端不变（首页仍 `ee215ccc`）。Java 排版 8 项定向测试（新增教材循环图回归）通过。

整库备份 487,682,454B，SHA `51b688481d90d58cf518026e83496d265985e65e76bfd6d72923085208246c41`；systemd 切换 COMPLETED、MainPID2669334/NRestarts=0、三服务 active、`:3009`/`/prod-api` 200、前端首页 SHA 不变。同一教材照片线上端到端复验：11 节点/13 连线、纵向 8 层、每层最多 2 节点、无告警，结构对应原图。更新135/1.30.57/PUBLISHED 且教师可见，登记 SQL `sql/flowchart_ai_answer_hotfix_release_20261025.sql` 幂等。

回退：恢复备份 `service.before` 到 systemd、daemon-reload、重启，退回 1.30.56（`458e94f`），前端不变；撤更新135为DRAFT，不整库回灌。执行入口 `output/flowchart-ai-answer-release-20261023/`（package_backend_v2/hotfix_v2_apply/status-v2/e2e-v2/published-v2）。

## 2026-10-25 · 1.30.56 · 题库画流程图题拍照 + AI 生成标准答案

130双端`20261025_flowchart_ai_answer_v1`已上线，助手0.2.4及共享env保持。教师在题库“操作题→画流程图”标准答案页签上传一张流程图照片，后端复用操作题视觉模型（教师多厂商 Key、端点白名单、`chatJson`）连同本题已填名称/年级/学期/第几课生成拓扑，平台按最长路径自动排版坐标，经 `normalizeDocument` 校验后只回填画布供老师核对，保存仍走现有 `saveFlowchartQuestion`+`config_revision`；AI 结果不直接写库、不改成绩、不改表结构。

后端基于线上 1.30.55 JAR（`08dce49…`）仅替换 `FlowchartController` 并新增 3 类（含内部类共 7 条目）重打为 `458e94f…`，外层其余逐字节不变；前端基于 research-copy 基线源码仅叠加 `flowchart.js`/`FlowchartQuestionDesigner.vue`/`question/index.vue` 重建（首页 `ee215ccc…`，frontend.zip `18806e65…`），不含工作区约166项未验收改动。business 编译、排版 7 项定向单测、隔离前端生产构建与发布门禁通过。

整库备份 487,661,077B，SHA-256 `1d0013cfcedf6fda6f97f76e511d23a07f7474b9d548d02c7562758ce764d586`，目录 `/data/backups/xueyeceping/20261025_flowchart_ai_answer_v1`（含 service/nginx/env/config.before）；systemd 独立任务 COMPLETED，MainPID2666913/NRestarts=0，三服务 active，`:3009` 与 `/prod-api` 均 200，启动日志无类加载异常。真实照片端到端：经 130 本机以郑东旭账号（百炼 qwen3.7-plus）调用，识别出 7 节点（开始/输入长和宽/面积=长×宽/面积>20?/输出大/输出小/结束）与 7 连线，类型全对、无告警。更新134/1.30.56/PUBLISHED 且教师 `/business/platform-update/list` 可见，登记 SQL `sql/flowchart_ai_answer_release_20261025.sql` 复跑唯一；无结构迁移、无业务数据修改、未测试写分。手写/复杂照片识别效果仍需抽样，登记以打印体样例为准。

回退：恢复本次备份 `service.before`/`nginx.before`/`env.before`，daemon-reload、重启后端、`nginx -t`/reload，退回后端 1.30.55（`08dce49`）与前端 research-copy（`6233b36`）；撤更新134为DRAFT，不整库回灌。执行入口 `output/flowchart-ai-answer-release-20261023/`（probe/baseline/manifest/backup/prepared/status/online-verify/e2e-verify/published.json）。

## 2026-10-25 · 1.30.55 · 学生作品网页/文本预览与下载权限修复

130正式后端`20261025_practical_preview_perm_v1`已上线，前端仍`20261021_research_copy_fix_v1`、助手0.2.4及共享env保持。修复历史导入学生账号未绑定`student`角色时，本人HTML/TXT作品预览/下载被`/business/practical-attachment/**`严格角色判断拒绝的问题；线上2026-10-23 16:32日志中u=5594/5603/5611/5612/5622/5638（dept=169）均在该接口`text`/`download`报AccessDenied，且这些账号无任何角色。附件读取改用与其它学生端接口一致的`@studentSs.isStudent()`兜底，教师/管理员保留；作品归属与班级范围仍由`ResourceAccessService`校验。全库27898名学生中6839名无学生角色，本次不改账号数据。

后端只替换`ruoyi-business-3.9.0.jar`内`PracticalAttachmentController.class`1个条目，外层JAR仅嵌套业务JAR1个条目不同；JAR 108,119,085B，SHA-256 `08DCE49FEEF2BB39BDCB19791833BEB73BC2AD3384CE0999EA4CF08C51A028AA`。业务模块全量811项及新增2项定向权限测试通过，完整clean package通过。

整库备份487,635,797B，SHA-256 `30ae9c022b45b3ae9e39ffc88dffb9cd15a63c2b41f4d5807dc5b4ef5c645dc4`，目录`/data/backups/xueyeceping/20261025_practical_preview_perm_v1`（含service/nginx/env/config/jar.before）；12:51:41→12:52:05恢复（24秒），MainPID2664495/NRestarts=0，三服务active，API/首页200。管理员真实登录后附件61134文本接口HTTP200/业务200/HTML；真实教师681108 `/business/platform-update/list`返回109条且1.30.55/PUBLISHED可见；更新133登记唯一，登记SQL `sql/practical_preview_perm_release_20261025.sql`。无结构迁移/业务数据修改，未测试写分。无角色学生真实浏览器预览待有效账号复验。

回退：恢复备份`service.before`到systemd、daemon-reload并重启，旧release `20261021_research_copy_fix_v1`保留；前端/Nginx/env不变，撤更新133为DRAFT，不整库回灌。

## 2026-10-21 · 1.30.54 · 教研活动云盘提取码直观展示与兼容复制修复

130正式`20261021_research_copy_fix_v1`已上线，后端JAR保持1.30.53（SHA `11cfa61a110ad6363b0ebb87bf814dffe5142d2cd55c29f2bd24bdda96041fb6`），助手0.2.4及共享env保持。前端隔离构建生产包，基于1.30.53快照仅修改`src/views/business/researchActivity/components/ResourceCard.vue`1个文件，彻底解决专网/内网HTTP非安全上下文下直接调用`navigator.clipboard`抛异常失效的问题，改用`copyToClipboard`（带`document.execCommand('copy')`兜底）；并在卡片上直接呈现提取码明文徽章（支持双击全选），适配移动端响应式折行。

完整库备份452,257,230B，SHA-256 `9a3b7834e5b3bb28644d05c3426b64277c8140f0ed45e57cce763df6fb19a94c`；13:08:45→13:09:09完成（24秒），PID保持/三服务active。前端独立生产构建通过；130 IP及`xxkj.xsedu.net.cn`首页SHA匹配；真实教师与教研员登录/主题接口通过；真实教师端桌面1440px与移动390px浏览器冒烟通过，页面异常与HTTP5xx均为0，线上真实卡片提取码徽章（如赵琪老师`msYF`）正常渲染。更新132/1.30.54/PUBLISHED且真实教师`/business/platform-update/list`可见，登记SQL复跑唯一；无表结构变更或业务数据修改。

## 2026-10-20 · 1.30.53 · 学生文件作业支持自主重交

130双端`20261020_student_resubmit_v1`已上线，助手0.2.4及共享env保持。当前课文件已有0分/非零分可自主提交，成功前保留原作/原分，成功后归档旧分、新版待批；流程图等其他题型与教师退回保持。后端基于线上1.30.52仅替换作品服务2个class，前端仅学生页面1文件，不含课堂推进/题库修复。

完整库备份450,706,074B，SHA-256 `6ced8dbb50c14c8e188fb80425f606298ec08e1ba72639beb2f974d4932df75c`；17:45:43→17:46:06恢复（23秒），PID2541602/NRestarts=0，三服务active。Java15项、后端clean package、隔离前端构建及登录门禁通过；正式教师桌面/390px批改页和教研员3组无页面异常/5xx，44人名单及样本答案摘要保持，线上学生模块SHA匹配。更新131/PUBLISHED且真实教师可见，登记SQL复跑唯一；无结构/业务迁移或测试写分。真实学生重交/重新批改待有效账号。完整隔离、哈希、备份、回退及边界见[正式验收](student-file-resubmit-20261020/release-verification.md)。

## 2026-10-17 · 1.30.52 · 机位静默关联与成绩统计优化

130三端`20261017_seat_score_v1`、助手0.2.4已上线，合并“排查成绩分析与待批改显示”对话的全体图表、已有分先汇总和打字最高记录。后端只覆盖正式1.30.51的12个业务条目，前端只叠加7文件，页图v4及期限/PPTX修复保持。Java75、Node29、客户端52、模拟组件5+11组、Chrome/Edge原生及域名/IP四种组合、双端构建通过。

备份427,255,471B，SHA-256 `35dcdd97edc78918845b7b302119622c8c541c36493ffa1ed5ba575e830ca934`；09:23:22→09:23:45恢复（23秒），PID2452324/NRestarts=0、三服务active，无回滚/结构迁移/测试写分。真实教师43学生、156条有效评分、37条待批数值总分及完整成绩页/大屏、教研员首页通过，pageerror/HTTP5xx均0；更新130/1.30.52/PUBLISHED且教师list可见，SQL复跑保持唯一。学生实际认领/重打及实体机房仍待验，旧助手须退出后安装一次。隔离清单、制品哈希、路径、回退与边界见[正式验收](seat-score-release-20261017.md)。

## 2026-10-15 · 1.30.51 · 操作作品批改计时与PPT预览修复

130双端`20261015_practical_pptx_v1`上线，助手保持0.2.3。操作作品提交人数达到半班后整班计时21天，全题型参与独立展示；PPTX转换副本保留连接线路径及短单行输入输出文字。72项定向测试、完整clean package、3组MySQL构造查询、三宽度组件浏览器及5份真实PPTX副本转换通过。

首次19:23:34切换在首页哈希门禁回滚，旧服务19:24:21恢复；等待Nginx平滑生效后第二次19:25:17→19:25:40成功，PID2408758/NRestarts=0、三服务active。整库备份418,997,463B，SHA-256 `3f0a21eca73a3979399853ccc7968101a28fe83b4348dde8638957d8ca047bea`；目标40份原件/PDF/页图备份4,784,887B，SHA-256 `2a94836a1c91973f9eb2479f35108e0644015592ac342179d70836fce3d23f90`。无结构迁移，外置env及0.2.3助手路径保持。

只校正期限1233为10月15日14:18:25起算、11月5日同刻截止，更新1行+审计1行，复跑0变化；四班40份PPTX均success/page-jpeg-v4，原件哈希/答案成绩/版本指针保持，重算SQL复跑0变化。真实反馈教师登录、批改按钮、反馈PPT预览及原件/PDF鉴权下载通过，页面异常和HTTP5xx均0，未测试写分。更新129/1.30.51/PUBLISHED且该真实教师list可见。其他历史期限/课程和未知几何不自动修复；正式学生与教研员浏览器未在本轮重跑。完整制品哈希、备份、SQL与回退见[正式验收](zhu-teacher-feedback-20261015.md)。

## 2026-10-14 · 1.30.50 · 机位助手自动认领与课堂异机提醒

130双端`20261014_seat_local_v1`、助手0.2.3已上线，17:27:01→17:27:24恢复探活（23秒），三服务active/NRestarts=0。后端仅叠加6个机位class，保留线上v4渲染器；前端保留登录优化并排除未上线预览样式。一键机房保存、纯助手IP、IP快照/异机提醒及本机静默认领发布；Java29/客户端41/Node14/组件浏览器10组及独立前端构建通过。

整库备份404,586,706B、SHA-256 `064fd77565b5442727ed00f1889f205848a822dc4e5ec50f465c8368e59d1fef`；迁移两可空列并复跑通过，111设备/42旧基准保持。更新128/1.30.50/PUBLISHED且真实教师可见。真实教师API/完整大屏及教研员登录/默认首页通过，pageerror/HTTP5xx均0；正式学生凭据登录失败，已索取有效账号，真实学生下载/认领与机房现场仍待验。哈希、备份、隔离与回退见[正式验收](seat-helper-local-20261014/release-verification.md)。AOCI同步状态待后续工具结果。

## 2026-10-14 · 1.30.49 · 机位助手平台图标与操作题页图修复

130正式后端20261014_seat_logo_overflow_v2、助手0.2.2已发布，前端保持1.30.48。Logo统一与正式下载通过；页框扩展/坐标回归10项、客户端30项通过，反馈班级44份重算为v4且原件/成绩/版本保持。两次切换探活23秒、22秒；更新127 PUBLISHED且真实教师可见。**真机样本仍有固定A4内容流裁剪，不能宣称底部完全恢复**。整库备份、制品哈希、中间版本限制与完整回退见[正式验收](seat-logo-overflow-release-20261014.md)。AOCI未同步。

## 2026-10-14 · 1.30.48 · 登录输入流畅性与资源加载优化

130前端20261014_login_input_v1已上线：恢复WebP与VForm按需注册，输入时暂停轮播、延后展厅请求和迟到响应，增加构建登录回归及资源检查。19项Node、真实VForm/三角色模拟、真实教师选校/工作台通过；更新126/1.30.48 PUBLISHED且教师可见。正式CPU×15/4Mbps/60ms模拟的输入绘制等待P95 189→65.1ms、峰值1,011.7→94.3ms，真实机房仍待验。

首页SHA-256 `c59bce0b628c490c3de8f4e16de8551a3ac963f7eb13edc98ac9a4bfece50dfa`，ZIP SHA-256 `ad4f4ec1eded0f44fc65553f1d6ef5e62d7d9f50ede8df1ccf9a8e1bdf21e79a`。备份 `/data/backups/xueyeceping/20261014_login_input_v1`，整库403,011,220B、SHA-256 `cce4bc53999777fd77b7e55dfd23ee3f27d6b0675ddceb36b957be85426f5e34`。后端仍1.30.46、PID不变，无结构迁移，仅产品登记SQL。五个旧release归档后清理、两份本地旧构建可逆迁出；回滚前端保留1.30.47。详情见[验收](login-input-fix-20261014.md)。AOCI未同步。

## 2026-10-14 · 教师批改操作题长图与五星评分修复

130 正式站点发布前端 release `20261014_grading_ui_v5`。修复教师批改页预览外层高度塌缩导致操作题长图底部不可见的问题，并稳定五星评分布局，移除悬浮文案换行和星标放大造成的频闪诱因。前端 ZIP SHA-256 `376462F80CEEFCD3429979533CE0D730F1E74AE12A8FB4BA69DB33E8778A0FBC`，首页 SHA-256 `9A7FB4BCF3192196E9F5093441D9DEB9C9918C2835121701F3F7383DB561F6E6`。后端未重启；仅执行 `sql/grading_ui_release_20261014.sql` 登记 `update_id=125/1.30.47/PUBLISHED`。备份 `/data/backups/xueyeceping/20261014_1017_grading_ui_v5`，旧 release 保留可回滚。真实教师验收在 1366/1024 窗口通过，批改主区高度正常、长图内部滚动存在，页面异常 0、HTTP 5xx 为 0。详细结果 `output/online-grading-v5-result.json`。

## 2026-10-13 · 1.30.46 · Python 零基础题库与作业预览体验升级

130 前后端统一发布 release `20261013_python_v3_full_v1`。本次将此前已导入的 100 道 Python V3 题与应用功能一并上线：题单选题可按出题人筛选、知识点/验证状态查询生效、自动推荐同时纳入 V2/V3；HTML 源码区至少 320px、内部滚动并支持放大查看；当前后端完整包含 1.30.45 连线题 `page-jpeg-v3` 修复。

- 构建：连线题/Python 相关测试 62 项全过；后端 `clean package`、Vue3 `build:prod` 成功。JAR 108,089,873 bytes，SHA-256 `e13e39e6720d8e1df772e5c2584d51524522ff9f99630aa5f63eaeb217ca4825`；首页 SHA-256 `b92c0b266c231be2b48d7d3154982a43db5e3939ffe4fe422d8dcee1ca36e5aa`。
- 数据：V3 100 题、78/17/5、340 测试点（100 公开/240 隐藏）完整，正式 Judge0 沿用导入时 340/340 Accepted；当前总数 229 是 V2 120 + V3 100 + 教师自建 9，导入后的 1 道教师自建题由业务侧正常维护，不擅自恢复。V3 当前未加入正式题单，学生任务未改变。
- 验收：三服务 `xueyeceping-130`/Nginx/`aiot-lamp` active，后端 `NRestarts=0`；首页、3009 验证码和 Nginx 代理均 HTTP200。教师接口正确区分真实/不存在的出题人；正式 Chromium 题单设计页筛到“你好，Python”，页面错误与 HTTP5xx 均为 0。25 份连线题页图仍 success/page-jpeg-v3，正常样本与 4 个毒文件隔离状态保持。
- 首次切换在新进程启动第 1 秒因发布脚本 `curl` 未容忍连接未建立而误判并自动回退，新包仅运行约 1 秒，未进入 Spring 启动阶段；旧版恢复后修正脚本，第二次切换在 **22:22:18** 启动、19 秒 READY，随后 Nginx 平滑切换成功。该误判不是应用启动失败。
- 备份 `/data/backups/xueyeceping/20261013_python_v3_full_v1/`：数据库 397,887,415 bytes，SHA-256 `36f941f43c51b7312920dfbb6e5e5789f1b8b21754ff4739ffa674da52acb9fb`；旧 unit、Nginx、共享 env、Quartz env、外置 config、JAR 和首页均保留。无结构迁移，也未重复导入题包。
- 发布登记 `update_id=124/1.30.46/PUBLISHED`，2026-10-13 22:27:04；真实教师平台更新列表 HTTP200/业务200 可见。登记 SQL：`sql/python_zero_basis_v3_release_20261013.sql`。
- 回退：确认当前仍指向本 release 后，恢复备份中的 `service.before` 和 `nginx-site.before`，`systemctl daemon-reload && systemctl restart xueyeceping-130`，`nginx -t && systemctl reload nginx`；将 1.30.46 改为 DRAFT。题包数据已单独上线并通过判题，不随应用回退删除；禁止整库回灌覆盖发布后的成绩。

## 2026-10-13 · 数据维护 · Python 零基础题库 V3

130 正式库完成题库数据维护，**没有切换前后端 release、没有重启服务，也没有创建新的 `biz_platform_update` 产品版本**。应用仍为 1.30.45 后端 / 1.30.43 前端。

- 导入前 Python 题 130 道，导入后 230 道；新增 `PYV3-001`～`PYV3-100` 共 100 道，难度 78 SIMPLE / 17 MEDIUM / 5 HARD，测试点 340（公开 100、隐藏 240）。
- 正式 Judge0 340/340 Accepted；正式库后检公开启用 VALID 100、重复标题 0、题号缺失 0、异常测试点组合 0、课程元数据误填 0，创建人 100 条均归属真实教师账号。
- 整库备份 `/data/backups/xueyeceping/20261013_python_zero_basis_v3/ry-vue.before.sql`，397,735,155 bytes，SHA-256 `ECD1AC64710DFF5911845D3E82B6059AEA198A75E84260E878ECA9C9044D4E9F`；五批 SQL 与依赖保护回滚脚本同目录，上传后 SHA-256 一致。
- 真实教师题库 API 已检索到新题且创建人正确；本轮没有把题目加入正式题单，学生任务保持不变。HTML 放大、出题人筛选和 V3 自动推荐代码只在本机验收，待后续明确发布。

## 2026-10-13 · 1.30.45 · 连线题作品预览兼容修复

130 仅后端 `20261013_connector_fix_v1`，前端仍 1.30.43。用户已确认方案 A 和等待高峰结束；近 5 分钟交卷/运行中 AI 均为 0 后，**19:13:31** 重启，**19:13:52 +08:00** 探活成功，约 21 秒恢复。

- 公共转换入口仅在临时 DOCX 副本同步两分支页面横坐标，保留原件与成绩；page-jpeg-v3 版本目录更换页图地址并保留旧图。49 份候选实际 25 份/139 个连接符符合修正规则，24 份原样；无新依赖、配置或结构迁移。
- 已通过 57 项定向测试、49 份本机转换/Word 定位对照；正式精确重算 25 份全部 success/v3，PDF 横坐标核对、关键 JPEG/API HTTP200。49 原件哈希及 25 答案/分数/版本保持，正常文件和 4 条毒文件隔离状态保持，服务 active/NRestarts=0、2 个 soffice.bin；前端入口 HTTP200/哈希保持。
- 制品 108,087,498 bytes，SHA-256 `9bedc2eccce82b66d2147ec3c9cabb22c5a56fac9197dbd41e07aa2425478439`；基于正式 v4 仅替换 6 个 class，其他条目保持。
- 备份 `/data/apps/xueyeceping/backups/20261013_connector_fix_v1/`：整库 387,644,615 bytes，SHA-256 `decef7812ccb02e52cd9bb786c62bd1f26953eaf9d1d241688e06b291be12b12`；旧预览 3,650,589 bytes，SHA-256 `635c61aef069bfe8d60aeb03a55dfaf8d35a06f1790eee2a102a2b870768d3a6`；unit/25 附件状态/答案核验快照齐备。
- 发布登记 `update_id=123/1.30.45/PUBLISHED`，**19:17:48**；真实教师平台更新列表 HTTP200/业务200 可见。SQL：`connector_preview_refresh_20261013.sql`、`connector_render_release_20261013.sql`。
- 回退恢复 service.before 并重启回 v4，按原件哈希/版本核对后精确恢复 25 份旧预览及状态，撤回 update_id=123 为 DRAFT；不得回灌整库或旧答案/分数。详细步骤见 [专题验收](connector-render-fix-20261013/verification.md)。
- 剩余边界：Linux 既有字体分页及未修正连接符显示差异未解决（575947 原、新均 2 页，1 条未改线段在原正式即缺失；修正线段在第 2 页可见），不能宣称所有作品与 Word 完全一致。表格/多栏/其他形状未支持，AOCI 未同步。本地提交，不 push；删除低峰自动续办，保留聊天。

## 2026-10-13 · 1.30.44 · LibreOffice 毒文件隔离与落库修复

130 仅后端发布 release `20261013_lo_crashfix_v3`（**前端未改动**，故前端无需同步）。这是 2026-10-12 `d3b04ca` 那轮的**第二轮修复**：上一轮只在内存生效，线上毒文件仍会被反复捞回、反复打崩进程池。

- **根因一（崩溃判定失效）**：坏文档让 `soffice` SIGABRT 后，jodconverter 抛的是 `Task was cancelled`（含 `cancelled`），被 `isServiceLevelFailure` 判成**服务级异常**，导致写在「文档级失败」分支里的毒文件登记**根本不可达**；且它会**立刻补起新实例**，按进程数在同一秒内看不出异常。改为**转换前后比对 `soffice` PID 集合，旧 PID 消失即判崩溃**，与异常文案、瞬时重启均无关。
- **根因二（标记写错文件）**：实际链路是 `claimRetryAndExecute → enqueueClaimedPreview → AsyncConversionWorkerService`；上一轮的 `isUnconvertible` 判定写在 `AsyncConversionService` 同名的**私有死代码**上，故落库的始终是「PDF 文件生成失败」。现改到 **Worker** 失败分支：命中则**顶满重试计数** + 写入判定文本。**手动重转传 `ignoreRetryLimit=true` 绕过计数上限，只有这行文本能在领取前拦住它。** 区域抽测同步处理。**原始文件一律保留不删**。
- **单测**：`FileConversionUtilsHealthTest` + `OfficeLinuxProcessScopeTest` → **Tests run: 34, Failures: 0, Errors: 0, BUILD SUCCESS**（含 PID 身份丢失 5 例）。
- **产物**：`ruoyi-admin.jar` 108,078,833 B，SHA-256 `9843ed35f96d6aedf5316bd8a8948890d7e398258d877b0f1b5198ae95071aaa`；远端 `sha256sum` 一致；切换 systemd unit 指向新 release 后 `daemon-reload` + `restart`，**约 20 秒 READY**，`active`、`NRestarts=0`、恒 2 个 `soffice.bin`。
- **实测验收**：正常文件 `answer_id=101556` 由 `failed/rc=0` → **`success/rc=1`**（PDF 重新生成，日志 `【服务模式转换】成功`），**未误伤**；毒文件 `answer_id=548595` 由 `failed/rc=1` → **`failed/rc=3` + 隔离标记**，10 秒内闭环，`sys-error.log` 留有 `【隔离模式转换】失败 exitCode=1` 与 `登记不可转换文件` 两行铁证；**4 条毒文件行全部 `MARKED` + `rc=3`**（440616/514480/514546/548595）；观察期内**无重建风暴**。
- **103 号自愈任务已恢复**：`sys_job.status='0'`，重启后按分钟连续执行 01:34/01:35/01:36/01:37（41～64 ms）。注意：**直连 SQL 改状态不会让运行中的 Quartz 注册任务**（`resumeJob` 对未注册 job 是空操作），必须重启让其随启动 `createScheduleJob`。
- **发布登记**：`biz_platform_update` `update_id=122` / `1.30.44` → `PUBLISHED`，published_at 2026-10-13 01:40:47；**真实教师账号 `19157727791` 经 `/business/platform-update/list` 实测可见**（`code=200`、`total=98`、1.30.44 居首位）。登记 SQL 见 `sql/libreoffice_poison_isolation_release_20261013.sql`。
- **回滚**：unit 备份 `<BACKUP_DIR>/xueyeceping-130.service.bak_v3`（指向 v2）；登记回滚 `UPDATE \`ry-vue\`.biz_platform_update SET status='DRAFT' WHERE version_no='1.30.44';`。
- **排障经验**：`logback.xml` 用 `LevelFilter` 精确过滤——`sys-info.log` **只收 INFO**、`sys-error.log` **只收 ERROR**，**`log.warn` 两个文件里都看不到**。上一轮正是因此误判「隔离未生效」。排查警告级行为须换 ERROR 或直接查库/查接口。
- **未验证**：第 5 个异常 DOCX（`8ba91c9a…1cd2bde2.docx`）在 `biz_student_answer` 中查不到任何对应行，来源未确认但当前无影响；AOCI 未同步，相关索引需后续复核。

## 2026-10-12 · 1.30.43 · 教师端体验修复与课堂一键推进恢复

130 双端发布 release `20261012_audit_fix_v1`（**前端先切零停机，后端后切并重启一次**；后端重启完成时刻 130 本地 2026-10-12 18:57:34）。版本号顺延说明：`1.30.41` / `1.30.42` 已于 2026-10-10 被 codex 占用（`update_id` 119/120），本次登记为 **1.30.43**。

- **教师端体验（对应教师反馈 6 项）**：
  1. 操作题 HTML 源码面板只显示一截 → 面板改为撑满可用高度并在内部滚动，长文件可完整查看；
  2. 星级打分频闪 → 星级文案按题缓存复用，不再随重绘抖动；
  3. 文件操作题连线提交后不可见 → 页图渲染提升至 150 DPI / 最长边 2000 / JPEG 0.92，并在批改页新增「页图 / PDF 原图」切换；
  4. 新增题目时提交格式默认全选；课程设计器指派班级新增全选 / 反选 / 清空；
  5. 题库操作题起始文件与补充资源支持 RAR / 7Z 上传（压缩包直接标记仅下载，不再卡 pending）；
  6. Python 题模板下载报错修复（引用不存在的变量）。
- **课堂一键推进恢复（核心）**：`countScoredStudentsByLessonAndClass` 此前忽略「只提交操作题作品、无文本答案」的学生，班级长期达不到推进门槛，自动与手动推进均被拒绝；现按唯一键 `uk_student_lesson_question` 直接统计，条件放宽为「有文本框内容、有分数或有操作题作品」任一即计入。**该改动是严格超集，只会让推进门槛更易达到**。
- **成绩页性能**：移除 `BizStudentAnswerMapper` / `StudentProfileMapper` 中成绩查询与学情画像的冗余全局派生表子查询（`SELECT MAX(answer_id) … GROUP BY student_id, lesson_id, question_id`），恢复 `WHERE lesson_id` 下推。
- **制品与验证**：前端 `index.html` SHA-256 `9cf22d85…`、入口 `index-B281qkOb.js` 3,555,615 B；后端 `ruoyi-admin.jar` 108,072,209 B、SHA-256 `761c0c82…`。切换前整库备份 387,133,113 bytes（SHA-256 `e7d64a65…`），配置与 `service.before`/`nginx-site.before` 同目录保留。`nginx -t` 通过后 `reload`（rc=0），旧 `static` 已合并保留，已打开页面仍可解析旧 chunk；后端切 unit 后 `daemon-reload` + `restart`，**20 秒 READY**，日志 `Started RuoYiApplication in 17.878 seconds`，`Invalid bound statement` / `APPLICATION FAILED TO START` / `Error parsing Mapper` 等危险模式计数全 0，新 mapper 条件命中 16 处，部署包内确认 `page-jpeg-v2`。重启后慢 SQL 由当日累计 2232 条降至 1 条。
- **发布登记**：`biz_platform_update` 新增 `update_id=121` / `1.30.43` 已置 `PUBLISHED`（published_at 2026-10-12 19:11:17），**真实教师账号 `19157727791` 调 `/business/platform-update/list` 实测第 1 条可见**（`code=200`，`total=97`）。
- **回滚**：Nginx root 与 systemd unit 均保留 `.before` 备份，整库 dump 可秒级恢复；登记回滚执行 `UPDATE biz_platform_update SET status='DRAFT' WHERE version_no='1.30.43';`。
- **补充（2026-10-12 20:16:53，同一 release 内收口）**：130 的 `SPRING_QUARTZ_AUTO_STARTUP` 已由 `false` 改为 `true` 并重启验证（文件 SHA-256 `b72c39e4…` → `8e8928f1…`，改前备份 `migration-isolation.env.20261012_201649.before_quartz_on`）。此前该开关自 2026-09-09 起被关闭，`sys_job` 100–105 全部 `status=0` 但 `sys_job_log` 停在 2026-09-09 18:05:01——这是「自动推进失效」的**第二个独立原因**。启用后 `/proc/<MainPID>/environ` 确认开关生效，日志出现 `[quartzScheduler_Worker-N]`，`sys_job_log` 新增 24 行（20:18–20:35）全部 `status=0`、`exception_info` 空，`SCHEDULER_EXCEPTION=0`。**回滚**：将该行改回 `false` 并用 `migration-isolation.env.20261012_201649.before_quartz_on` 覆盖，再 `daemon-reload` + `restart`。**该开关仅存在于服务器 env 文件，仓库内无模板设置它，后续发布必须核对。**
- **未验证**：文件操作题连线的**肉眼最终效果**未做浏览器实测（仅提升渲染保真度并增加原图切换）；LibreOffice PDF 导出滤镜参数未改。AOCI 未同步，相关索引需后续复核。

## 2026-10-10 · 1.30.42 · 登录页视觉渲染降级与云机房防卡死优化

130 前端 release `20261010_login_render_fix_v1` 已发布（**仅切前端，未重启后端，零停机**；发布时间 130 本地 2026-10-10 17:43）。针对实验小学等云机房（无独立显卡，依赖 CPU 软件渲染）由于大面积实时模糊滤镜造成浏览器合成管线阻塞、输入严重卡死的问题，进行纯静态视觉降级。

- **视觉降级（本次核心）**：
  1. 移除 `login.vue` 模板中 3 个全屏动态高模糊光晕 DOM（`blob-1/2/3`），CSS `.login-bg-mesh` 设为 `display: none !important;`，彻底剔除 `filter: blur(80px)` 实时计算；
  2. 移除 4 个大模块卡片 `.module-card` 的 `backdrop-filter: blur(16px)` 和 `-webkit-backdrop-filter: blur(16px)`（毛玻璃磨砂效果），卡片背景统一改为纯白 `#ffffff`，保留精致浅蓝边框与微投影；
  3. 彻底释放浏览器合成管线与 GPU/CPU 渲染负担，保留教研大图轮播、开课看板和全部登录逻辑。
- **验证（本地构建产物 + 线上 130 探活）**：
  - 本地构建 `npm run build:prod` 顺利通过；
  - 线上探活：`index.html` SHA-256 `f0361aaf045d693339fddf7339e44d438b2206079b1564c4dc54a09ad9fd116a`（与本地构建一致）；
  - 线上探活：`captchaImage` 返回 200，三服务 active；
  - 线上登录脚本中 `backdrop-filter:blur` 命中数为 0；
  - 旧入口文件访问依然 200（已通过 `cp -an` 合并旧 static 目录），彻底消除 404 隐患。
- **发布登记**：`biz_platform_update` 记录 update_id=120 / version_no=`1.30.42` 已设为 `PUBLISHED`，真实教师账号通过 `/business/platform-update/list` 接口实测完全可见。
- **备份与回滚**：站点配置备份至 `/data/backups/xueyeceping/20261010_login_render_fix_v1/xueyeceping-130.before`；回滚只需将 Nginx root 切回 `20261009_entry_split_v1/frontend` 并 `nginx -t && systemctl reload nginx`。前端 zip SHA-256 `5f7de34deb3cfcb5c432fbc18a55e6b02df1f93ef53d143e6fa703a628abb0b7`。

## 2026-10-10 · 1.30.41 · 首页入口拆包与表单设计器按需加载

130 前端 release `20261009_entry_split_v1` 已发布（**仅切前端，未重启后端，零停机**；发布时间 130 本地 2026-10-10 00:15）。承接 1.30.40 之后的独立只读诊断（`output/130verify-diag-20261009/`），处理「入口 chunk 过大」这一客户端卡顿主因。

- **入口拆包（本次核心）**：`vform3-builds`（自包含 UMD，未压缩约 1.31 MB / gzip 约 319 KB，另有 147 KB CSS）原先在 `main.js` 静态引入并 `app.use` 全局注册，使登录页首屏也必须下载并执行。现改为：`main.js` 挂载后只登记 app 实例（`setVFormApp`，**不触发加载**）；进入电子导学单等页面时由 `permission.js` 守卫调用 `ensureVForm()` 按需加载并 `await vformReady`，注册完成后才渲染。入口 chunk 3,548,025 B → 1,711,816 B（gzip 957,861 B → **558,025 B，-42%**）；`index.html` 中不再出现 `designer.umd` 预载。
- **UMD 导出解析（关键坑）**：生产构建该 chunk 的导出为 `export{designer_umd$1 as d}`（Rollup 的 CJS interop 命名空间），**`mod.default` 为 undefined**，若按 `mod.default || mod` 取用会让 `app.use` 静默失效、导学单空白。改用按结构逐层查找（是否带 `install` / 是否为函数插件）的 `resolveVFormPlugin()`；浏览器探针实测 `resolvedAs=key:d`、`pluginHasInstall=true`。
- **验证（本地构建产物 + 线上 130 直连，双份一致）**：登录页零 vform3 请求、零 pageerror、输入框可用；`/business/guide-sheet`、`/student/guide-sheet` 进入后才加载 vform3，无「组件未注册」错误；`/teacher-dashboard/index` 正常落地。线上探活：`index.html` SHA-256 `66a862cc303e2774ea4571d837a3fe6c2e065acc7538cb50979275d31bfc0656`（与本地构建一致）、入口 gzip `558,025` B、`Content-Encoding: gzip`、`Cache-Control: immutable`、旧入口 chunk 仍 `200`、三服务 active、captcha 与 `/login` 均 200。
- **兼容处理**：新旧前端 `static` 目录合并（`cp -an`），发布前已打开的页面其旧 chunk 仍可访问，不出现 404。
- **不改后端**：未改动 JAR、数据库结构、接口与权限，全程未重启后端进程。
- **备份与回滚**：站点配置 `/data/backups/xueyeceping/20261009_entry_split_v1/xueyeceping-130.before`（SHA-256 `60b15affe8aa99db577b7311992507f2e8320925a66e56dfb1e6b3eef4669754`）；回滚只需把 Nginx root 切回 `20261009_slowness_fix_v1/frontend` 并 `nginx -t && systemctl reload nginx`，无需回灌数据库。前端 zip SHA-256 `e8c17d8cb897d59d84b07574f927ebbd1d6dac2e67ff474d701c9ee93b774d1f`。
- **同步做的服务器配置修复（非发布制品）**：新增 `/etc/needrestart/conf.d/99-xueyeceping-noauto-restart.conf`，以合并写法把 `xueyeceping-130.service` 的 `override_rc` 置 0，阻止 unattended-upgrades 升级共享库后 needrestart 自动重启该服务——这是 1.30.40 遗留的「06:03:53 服务被 SIGTERM」的真实根因（详见诊断报告 F-01）。
- **顺带确认（1.30.40 遗留项闭环）**：`logrotate` 的 `su root root` 修复**已真实生效**——2026-10-10 00:00 `logrotate.service` 首次 `status=0/SUCCESS`，产生 `xueyeceping-130.stdout.log.1`（1,084,737,028 B）与 `aiot-lamp.stderr.log.1`，新日志文件从 0 重新开始；此前 10-07/08/09 连续三次均 `FAILURE`。
- **待跟进**：① 残留慢 SQL `ResourceAccessMapper.selectStudentAnswerIdByResource`（资源预览鉴权，`student_answer = ? or preview_path = ?` 两列均无索引 → 43.7 万行全表扫，今日 262 次、最大 1,608 ms）需索引类改造，前轮已试并回滚，本次未动；`StudentProfileMapper` 4 条仍用全局派生表。② needrestart 排除配置已加载生效（`needrestart -m u -b` 中该服务计数为 0），但当前 java 进程未持「已删除」库文件、触发条件不成立，**须在下次库升级时复核**。③ 导学单设计器默认进入「新手向导」，`<v-form-designer>` 仅在高级模式渲染，本次以「chunk 按需加载 + 插件解析探针」作为组件可用性证据，未做高级模式实操。④ 1.30.40 期间主要慢 SQL 家族（`selectStudentAnswerMatrix` 等 9 处）经核对**已使用按课程限定片段**，诊断中统计的 2,069 条为 13:14 换 JAR 之前的历史数据。

## 2026-10-09 · 1.30.40 · 首页加载性能与运行稳定性优化

130 前后端 release `20261009_slowness_fix_v1` 已发布（Nginx 根零停机切换，后端重启两次）。针对「机房同时开学时首页进入即卡顿、按钮无法点击、输入无响应、页面关不掉」的线上问题，全部改动如下。

- **Nginx 压缩与缓存**：`gzip on` 之外的历史注释项全部启用（`gzip_vary/proxied/comp_level 6/gzip_types`）并启用 `gzip_static`，复用构建产物已有 `.gz`；`/static/` 增加 `Cache-Control: public, max-age=31536000, immutable`。实测入口 JS 3,555,615 B → 957,772 B（-73%），CSS 527,316 B → 71,292 B（-86%）。
- **图片体积**：`logo.png` 由 704,963 B（1254×1254）改为 512×512 WebP `logo.webp` 62,730 B（-91%），6 处引用同步；登录兜底轮播 `slide-1/2/3` 由 831/826/903 KB 改为 WebP 124/118/142 KB（-85%）。
- **登录厅延迟加载（补齐 1.30.39 漏发的前端）**：首图优先渲染，其余 4 张约 15 秒后进入 DOM；浏览器实测轮播项 1 → 5。1.30.39 的 release 目录原先只有 backend/config，无任何 frontend。
- **遮罩兜底**：`permission.js` 为 `route-pending` 增加 10 秒兜底解除，网络异常时不再出现整页按钮永久不可点击。
- **退出拦截**：学生首页 `beforeunload` 只在「确实会丢失的未提交作答」时拦截（已提交/已批阅不再拦截），并在退出前写 `sessionStorage` 本地快照，重进时按课程号恢复未提交内容。
- **MQTT 频繁断线**：130 与 123 复用默认 `dazi-platform-iot` 客户端 ID 互相踢线（约 1.3 秒一轮、日均 33,846 行）。130 shared env 新增 `IOT_MQTT_CLIENT_ID=dazi-platform-iot-130`；123 旧 MQTT 按用户决定停用。重启后 `connectionLost` 计数为 0。
- **日志与轮转**：shared env 新增 `LOG_PATH=/data/logs/app` 并建目录，消除 logback `./logs` 权限导致的启动失败隐患；`/etc/logrotate.d/xueyeceping` 由 `su admin2 admin2` 改为 `su root root`，修复自 09-16 起持续失败、日志涨到 1.06 GB 不轮转的问题。
- **慢 SQL**：批改/课堂类查询普遍内联「全表物化派生表」`SELECT MAX(answer_id) … GROUP BY student_id, lesson_id, question_id`（43.7 万行）。jar 内 `BizStudentAnswerMapper.xml` 新增按课程限定的同名片段，替换 9 处外层已限定 `lesson_id` 的语句（仅 1 个嵌套条目变化，其余 290 个外层条目字节不变）。与 `latestAnswerIdSubquery` 语义等价：真实数据对拍结果完全一致（184 行/194 行、校验和相同），`EXPLAIN ANALYZE` 由 1,578 ms → 17 ms、2,036 ms → 15 ms。切换前后同口径统计：业务慢 SQL 由 11.1 条/分钟降至 2.2 条/分钟。
- **数据清洗**：2 条停滞 3 个半月的 `preview_status='converting'` 脏状态（answer_id 150004、184413）置为 `failed` 并写明原因，保留作品与版本引用；当前无残留 `converting`。
- **验证**：Vite 生产构建通过；旧浏览器兼容性回归对比——`??=`/`||=`/`&&=`/`structuredClone`/`findLast`/`.at(` 等风险语法命中数与现网构建完全一致（0/0/0/0/0/4），未为优化牺牲 Chrome 83/86 与 Win7。Playwright 实测登录页零 pageerror、零 5xx、无横向溢出，账号/密码可正常输入；管理员（105 菜单）、教师（70 菜单）登录并由选校弹窗进入 `teacher-dashboard`。真实教师接口核对更新 118/1.30.40 可见。
- **已知代价（务必记录）**：本次共重启后端 **5 次**（12:41 env 变更；13:14 切换 jar；13:26、13:30 尝试恢复 MQTT 未果；13:38 修正目录属主后成功）。今日 5xx 统计：06 时 20 次（历史遗留）、12 时 128 次、13 时 8,273 次，全部集中在重启的那一分钟，均为轮询客户端重试；**13:39 起状态码恢复正常**，未观察到数据丢失。教训：课堂高峰在线连接可达 576，重启 21 秒即造成该分钟约 2,300 次 502，**后端重启必须避开课堂时段**。
- **事故与修复（13:14–13:38）**：切换 jar 后 MQTT 一直连接失败（`MqttPersistenceException` at `MqttDefaultFilePersistence.open`）。根因是**新 release 的 `backend` 目录由 sudo 创建、属主为 root**，而服务以 admin2 运行，Paho 无法在工作目录写持久化文件；`chown -R admin2:admin2` 后 13:38:15 立即显示 `物联网 MQTT 接收器已连接`，`connectionLost` 为 0、`java→1883` 连接数为 1。同一类问题正是历史 logback `./logs` 权限启动失败的成因，**今后任何新 release 目录在切换 unit 前必须先 chown admin2:admin2**。
- **备份与回滚**：整库 `/data/backups/xueyeceping/20261009_slowness_fix_v1/database.sql` 362,841,290 bytes，SHA-256 `3086521a0eb1f9aab487193d5349737da5643a4e53be1b2eeed2bc3f7d16ef82`；同目录 `nginx.conf.before`(`b659a333…`)、`nginx-site.before`(`102e94ad…`)、`logrotate.before`(`8fbd96b7…`)、`env.before`(`36530188…`)、`service.before.newbackend`。回滚：恢复以上配置 → `daemon-reload` + `restart xueyeceping-130` + `nginx -t && reload nginx`；慢 SQL 与数据清洗均为可精确回退的 SQL（见 `sql/biz_student_answer_latest_index_20261009.sql` 与本文），不需整库回灌。
- **未解决/待跟进**：① 06:03:53 服务被 SIGTERM 停止的发起者仍未查明（无 JVM 崩溃、无 OOM、无 SSH/sudo、无 cron/timer，与 unattended-upgrades 时段重合）；② 入口 chunk 3.55 MB 中的 `vform3-builds`（仅 UMD default 导出、ref 语义敏感）未做懒加载拆分，列入后续专项；③ `StudentProfileMapper` 4 条与 `BizStudentAnswerMapper` 的 `selectScoreSummaryByStudents`、`selectRecoverablePracticalAnswersForRetry` 仍用全局派生表；④ 315 条 `preview_status='failed'` 历史积压未清理；⑤ 学生首页本地草稿快照为静态验证，未用真实学生账号做浏览器端到端验证。

## 2026-10-08 · 1.30.37 · 课堂机位显示与助手安装体验优化

130 release `20261008_seat_install_v1`已发布。课堂优先内网IP、姓名分行、隐藏自动电脑编号；助手0.2.1增加D盘安装结果、自启独立核验及还原基线提示。后端JAR不变，仅下载路径更新并重启。客户端30项、Node3项和独立前端构建通过；正式三角色只读接口、教师课堂/学生首页/两尺寸登录页及实际EXE下载主体和运行自检通过。三服务active，更新115 PUBLISHED且教师可见。整库备份339961705 bytes，SHA-256 `1b38f378afc3a0aaf729b2ea319985b6fb04b4ce4e270cfffd428b3e73489018`。无结构迁移；学生机安装/重启还原待现场验收。回滚与完整证据见 [正式验收](seat-install-release-verification-20261008.md)。

## 2026-10-07 · 1.30.36 · 并发操作与页面状态同步修复

130 前后端 release `20261007_bug_race_v1` 已发布。修复区域抽测筛选、答卷和学生明细迟到请求覆盖，成绩查询切换条件后旧状态残留，Python 题单切题、草稿和判题结果错位；整班 PDF 同原件串行、不同原件可并行。隔离候选 Node 7 项、Java 4 项和双端构建通过；正式三服务 active，真实教师/学生/教研员只读接口及桌面/手机登录页通过。整库备份 336221627 bytes，SHA-256 `004200d0125434d0c756f3b910a958d4a5df3517caba14937e4335fccc5fedb1`。更新 114 为 PUBLISHED，真实教师接口可见。正式答卷写入和整班 PDF 并发未压测；详见 [正式验收](bug-race-release-verification-20261007.md)。

## 2026-10-07 · 1.30.35 · 三份 AI 报告复核后的登录、课堂与机位修复

130前后端 release `20261007_bug_review_v1` 已发布。修复登录图片、选校与状态；退回作品重交、空作品成绩人数、流程图版本/冲突；机位轮询、异常提示和重复注册保护；并收紧区域抽测格式、修复7Z下载和HTML预览。Java 180项（178通过、2跳过）、Node32项、Vue3构建、模拟浏览器5项；正式教师/学生只读接口、教研员新凭据登录及角色/路由接口、桌面/手机登录页通过，三服务active。整库备份335681178 bytes，SHA-256 `5c97bfb58775924afb98a911e3f77ec94bb2aa7c5ea76c7eed44f4b28b7107c6`。更新113为PUBLISHED，真实教师接口可见。正式作品/设备写入和实体机房未验；详见[正式验收](bug-review-release-verification-20261007.md)。

## 2026-10-07 · 1.30.34 · 登录页流式自适应、开课监管看板与教研预览位置优化及Logo放大升级

130正式环境前端全面部署上线。
- **开课监管看板与教研预览位置对换**：将「区域学校开课动态与监管看板」移至左下，享有 60% 充裕的横向宽屏空间，7 列表格数据舒展展示、无需横向滚动条；将「最新教研活动预览」移至右下，与右上登录卡片垂直对齐，彻底消除右下角局促偏长、左下角空旷的失衡问题。
- **Flex 流式布局与视口自适应**：容器最大宽度扩增至 `min(1560px, 94vw)`，行高采用视口弹性伸缩 `minmax(330px, 39vh)`，内部全 Flex 自适应撑满，焦点大图轮播与监管表格随视口高度自然展开。
- **Logo 尺寸放大与视觉层次优化**：顶部导航 Logo 放大至 58px×58px，主标题升至 24px，副标题升至 12px，品牌视觉层次与辨识度显著提升；浏览器 Tab 栏 Favicon 引入追加版本防缓存机制，确保即刻呈现高清帆船图标。
- **验证与凭证**：前端 Vite 构建退出码 0，打包生成 `frontend_flow_v1.tar.gz`（SHA-256 `89d5f611d8f5251621d33bb7327ed92edeec0bacdb44c1ee7ad8d13332265d38`），远程覆盖备份至 `frontend.before_flow_v1` 并 reload Nginx。远程 index.html 哈希（`3f565a1be5c0fe3d78f4d5edf94c86ba7bbdd7f0832071e176c3d08e6e3f10f1`）与本地完全一致；`favicon.ico`（200）、`captchaImage`（200）探活通过。Playwright 1440×900 实景截图留存。平台更新记录 update_id=112 标记为 PUBLISHED，并通过真实教师账号（19157727791）在 `/business/platform-update/list` 接口中实测可见。

## 2026-10-07 · 1.30.33 · 全站统一全新高清Logo与Favicon焕新升级

130正式环境前端全面部署上线。
- **全站深度统一全新Logo**：将全平台统一替换为用户指定课题申报专属徽标（帆船海浪造型的高清透明背景矢量级 PNG，分辨率 1254×1254），涵盖登录页顶部导航、管理与教师后台侧边栏、学生端三大核心模块（日常课程题目、电子导学单、区县测评）等所有 Logo 展现位。
- **浏览器 Favicon 同步升级**：使用专业图像算法将全新 Logo 生成包含 16×16、32×32、48×48、64×64 四层级高清 ICO 文件（`public/favicon.ico`），彻底替代旧版 Favicon 图标。
- **登录页视觉微调优化**：登录页 Header 处的 Logo 去除生硬的方形阴影与边框，采用与透明图形完美契合的 `filter: drop-shadow(0 4px 10px rgba(22, 119, 255, 0.22))` 柔和微光发散滤镜，与整体温润轻拟物背景浑然一体。
- **验证与凭证**：前端 Vite 生产环境构建退出码 0，远程解压部署覆盖并 reload Nginx，远程 index.html 哈希（`38f5b165bd485b432374d07489d6e8397e90ff635bfddab2d99a5fd51d9aa938`）、`favicon.ico`（200）、`logo-Q7XUGtGO.png`（200）探活通过。Playwright 登录实景截图与教师端侧边栏截图留证完备。平台更新记录 update_id=111 标记为 PUBLISHED，并通过真实教师账号（19157727791）在 `/business/platform-update/list` 接口中实测可见。

## 2026-10-07 · 1.30.32 · 登录页面网格对齐、真实课堂大图展示与密码输入优化

130双端release `20261007_login_align_v1` 正式上线。
- **四个模块严格等高对齐**：采用 2×2 扁平 CSS Grid 架构，行高设置为 350px 与 320px，实现左上教研焦点大卡片与右上登录框、左下教研预览与右下开课监管看板在水平基准线与垂直边线上严丝合缝齐平，登录框宽度填满右列栅格，告别不对齐错位。
- **活动焦点图展示真实大图**：后端新增 `/business/login-preview/focus-slides` 与 `/post-image` 安全流式接口，自动从 `biz_research_post` 提取最新包含实拍照片的互动纪实，轮播象山二中潘桑柔老师上课现场高清实拍大图（黑板书写《2.2 算法的控制结构》），图文结合展现课堂实况，并包含加载异常自动降级保护。
- **去除记住密码**：彻底删除“记住密码”复选框并清理历史残留密码 Cookie，提升系统合规性与安全性。
- **方案一落地（密码体验优化）**：密码框配置 `show-password` 明密文切换、实时过滤中文字符防误输入、大写锁定（Caps Lock）状态轻量侦测提示，完全不影响正常英文字符与账号密码输入。
- **验证与凭证**：全量单元测试 12 项全绿，Vite 与 Maven 打包通过，整库热备份大小 332,129,129 bytes（SHA-256 `608c6cc32504bc2f675b31a1984e61eaeeab8a54213e90c4bb1a42b82bf11b51`），三服务 active，HTTP 200 探活通过。平台更新记录 update_id=110 标记为 PUBLISHED，并通过真实教师账号（19157727791）在 `/business/platform-update/list` 接口中实测可见。

## 2026-10-06 · 1.30.31 · 登录页面全新四模块升级与统一Logo


130双端release 20261006_login_redesign_v1 正式上线。
- 登录页结构全面重构为四模块（2x2左右双栏）布局：左上角独立Header设置统一Logo与优雅偏距，彻底删除原深色板块与旧文案；左上最新教研活动5图焦点图走马灯轮播，左下教研活动预览列表，右上用户登录框靠右放置，右下区域学校开课动态与监管看板。
- 背景配色全面改为温润柔和的天霁晨曦浅蓝微渐变，卡片采用晶莹白磨砂微阴影；全平台统一替换为高清Logo占位图。
- 后端活动查询扩容为5项并支持首图提取与流式代理输出，单测11项通过，前端Vite打包通过。
- 完整备份SHA-256 9e9038ed7faae3e81ad691c0ec941ad1ca2d7d900e26b4f98fcdbcf098176a5d，无表结构迁移，产品更新记录update_id=109为PUBLISHED且真实教师更新列表可见，双服务active，探活200。

## 2026-10-06 · 1.30.30 · 登录学校动态加载提速

130后台`20261006_login_preview_fast_v1`上线，前端保持1.30.28；仅查询聚合、独立有效快照及后台预热/提前刷新。Java11项/隔离clean package通过，旧新SQL同快照6行一致，冷查询1.3～1.4秒，17次跨80秒最大49ms、12并发最大29ms；白名单及详情401保持，页面异常/HTTP500为0。完整备份SHA-256 `9f9f1c0060db6cb43241872051bea701a595898b307c061d40aa3b54d66c83bd`；无结构迁移，只产品登记SQL。更新108 PUBLISHED且真实教师可见。Nginx/首页/env保持，回退只恢复后台1.30.28，不回灌数据库。见[性能正式验收](login-showrooms-20261005/performance-verification-20261006.md)。

## 2026-10-05 · 1.30.29 · 登录页教研活动展示升级、课堂监控大屏卡片精简与双端机位常驻优化

123 `20261005_ui_redesign_v1` 前后端正式上线。登录页左侧引入 Element Plus 走马灯轮播 5 张真实教研活动风采图，右侧登录表单重构为深色微磨砂质感；课堂监控大屏学生卡片大幅轻量化，4 项成绩微指标与 3 个快捷操作收纳至 Hover 浮层，学生备注与请假常驻展示；双端（学生端与教师大屏）统一常驻显示机房、机位与内网 IP，学生离线后保留最近已知机位记忆；大屏顶部操作栏去除 AI 常识小字并收纳控制菜单。前后端编译构建通过，门禁检查通过，双服务（3009/3010）探活 200。整库备份路径 `D:\program\3009dazipingtai\backups\20261005_190416_deploy_20261005_ui_redesign_v1`。平台更新记录 update_id=92 为 PUBLISHED，真实教师账号已验证列表第一项可见。

## 2026-10-05 · 1.30.28 · 全景登录页与教研开课概览

130 `20261005_login_showrooms_v1`双端已上线，以1.30.27隔离源码只加入7个登录专题文件。主框水平居中、精简登录、原三图与素养标签保留，匿名真实3活动/6开课摘要，详情继续鉴权。Java6项、双端构建、正式白名单/详情401、五尺寸及教师/学生登录通过，异常/HTTP500为0；教研员正式凭据不匹配未验。完整备份SHA-256 `1bec3cab2e18adb41ef73ff711c9475b51ba7f4229c09d7b0e7b0c6e3489429e`。更新107 PUBLISHED且真实教师可见，仅产品登记SQL、无结构迁移；共享env及助手0.2.0保持。冷查询约5.2秒、缓存14毫秒；回退1.30.27不整库回灌。见 [正式验收](login-showrooms-20261005/release-verification.md)。

## 2026-10-05 · 1.30.27 · 机位助手直接运行与自动关联

130 `20261005_seat_helper_auto_v2`已上线，客户端0.2.0学生直接运行、自动IP/网页登录关联，教师命名和显式确认，重复复用和撤销保护。Java708（3跳过）、客户端18、Node1及构建通过；正式API4组/浏览器7组、98秒Python续期和无助手提交通过，页面异常/HTTP500为0；现有教师42/42保留。完整备份、临时学校/账号停用、更新106 PUBLISHED且真实教师list可见。无结构迁移，工作区登录展厅排除；机房自启/还原待现场。回退用v1初始备份恢复1.30.26并撤更新，不整库回灌。详见 [正式验收](classroom-experience-20261002/seat-helper-auto-verification-20261005.md)。

## 2026-10-03 · 1.30.26 · 机位助手正式启用与内网HTTP支持

- 130前后端release `20261003_seat_helper_http_v1` 已上线，全局及61校开启，客户端0.1.2下载路径配置；无HTTPS也可使用，未安装、离线或撤销不阻断正常上课。1.30.25课堂成绩人数修复保留。
- Java3/客户端15/Node1及三端构建，正式API7组、浏览器6组、实际EXE降级及现有教师检查通过。超过98秒Python续期正常，无助手正式提交成功，pageerror/HTTP500为0；临时验收停用，机房分发仍由管理员逐机完成。
- 完整备份SHA-256 `9ed2bbdeac148985b54e85835df3f812f73f5273a5c5f7d4d8071c0d7e772f84`，无结构迁移；仅助手启用及更新SQL。更新105 PUBLISHED且真实教师list可见。回退恢复旧unit/Nginx/env并撤更新，无整库回灌；详见 [助手正式验收](classroom-experience-20261002/seat-helper-release-verification-20261003.md)。

## 2026-10-03：1.30.25

130前端 `20261003_classroom_score_count_v1` 上线：教师首页“课堂”班级弹窗与成绩查询显示相同成绩人数和配色，批改提交与期限提示保留。真实教师课程629/12班42/42有成绩，两个入口一致、课堂跳转正常，页面异常/HTTP500为0；更新104 PUBLISHED，真实教师list可见。后台继续1.30.24且未重启，无业务迁移、未修改真实学生成绩/作品。整库备份313974965 bytes，SHA-256 `26c5d6fe242de018ecba5fe44d529cf8cdc6b386b58050d182aca42da40e83eb`；回退仅恢复本次nginx.before并reload，不回灌数据库。制品/验收证据 `output/class-selection-release-20261003/`，详见DEPLOYMENT_RUNBOOK和PROJECT_CORE v4.04。

## 2026-10-03：1.30.24

130 `20261003_classroom_experience_repair_v1` 前后端上线：未批作品更新/0分锁定/退回保分重交清分、新格式人工批改、本人反馈、可选机位助手与R1～R12修复。备份后执行四份课堂SQL并补齐厂商密钥依赖，5份原密文和主密钥保持；Java676（3跳过）、Node26、正式API13组/浏览器9组通过，页面异常及HTTP500为0。更新103 PUBLISHED，现有真实教师接口可见。备份SHA-256 `e9c3e1b809cf20d8126c59fc261dd2decd820af91e20f184f7b3038a0ad3d247`。验收写入只在专用学校，验后停用并清除指派；118条历史状态未批量治理，正式助手关闭、机房待验。回退1.30.23保留新增数据，见 [正式验收](classroom-experience-20261002/release-verification-20261003.md) 和DEPLOYMENT_RUNBOOK。

## 2026-09-22：1.30.23

130全量`20260921_full_datalab_classroom_v1`已上线：DATA_LAB、连续加分、题单并发与历史快照、协作/流程图六项修复及导学单图片，保留1.30.22监控。完整备份后迁移data_lab_v1/v2；Pyodide本站化并修正Nginx mjs类型。Java654通过/2跳过、前端构建、隔离师生与并发、正式教师页面及线上Excel/中文图/死循环恢复通过。更新102为PUBLISHED，真实教师接口可见；未改正式学生成绩或作品。备份SHA-256 `46068ca2a4fc7fb3c08790e86f6a9785a206d8c7d9d43dcbdf8a39fcf745a7c9`，回退1.30.22保留新增数据，详见DEPLOYMENT_RUNBOOK及PROJECT_CORE v3.96。

## 2026-09-21：1.30.21

130前后端20260921_share_grading_v1已上线：分享链接加密回显、提交并下一位刷新修复，保留AI失败显示优化。备份后完成密文列迁移；54项后端/9项前端测试和生产构建通过，正式页面模拟批改及真实教师页面通过，真实成绩写入0。update_id=100，PUBLISHED，真实教师接口可见。分享跨设备真实操作待教研员凭据补验；备份及回滚见DEPLOYMENT_RUNBOOK。


> 规则（AGENTS.md 硬性要求）：**任何正式部署到130（含123历史发布），验收成功后必须登记本表，并自动发布对应平台更新记录（biz_platform_update.status=PUBLISHED）。**
> 验收必须使用真实教师的 `/business/platform-update/list` 确认版本可见；只写草稿不算完成，已授权部署无需再次询问发布记录。仅用户明确要求暂不公开时允许DRAFT。失败/回滚候选不得记为已上线，本机网络维护不生成产品版本。

| 日期 | 版本号 | release 目录 / 描述 | 本次改动摘要 | 平台更新已写入 |
| 2026-10-08 | 1.30.38 | 130前端 `20261008_login_input_latency_v1` | 登录页展厅请求延迟并移至空闲时启动；轮播图片懒加载和异步解码；页面卸载清理待处理工作。线上首页哈希一致，三服务active，验证码200，Chromium输入及错误/溢出检查通过。整库备份343779698 bytes，SHA-256 `2036e6999113a8d7d6e2c6d6af2dcfebeccf62940379c7ab8c175c6999262dd8`。无后端及表结构变更；回滚恢复旧Nginx配置并reload。 | 是（PUBLISHED，update_id=116，真实教师已验） |
| 2026-10-07 | 1.30.32 | 130双端 `20261007_login_align_v1` | 登录页面2×2对称Grid四模块严格等高对齐；活动焦点图直连真实教研实况轮播象山二中潘老师上课现场高清大图；移除记住密码；密码框明密文切换、自动过滤中文防误触及Caps Lock大写提示 | 是（PUBLISHED，update_id=110，真实教师已验） |
| 2026-10-06 | 1.30.31 | 130双端 20261006_login_redesign_v1 | 登录页面全新四模块重构（左上5图走马灯、左下教研预览、右上登录框、右下开课看板）；全平台统一Logo占位图与优雅偏距；柔和浅色天霁晨曦主题；首图安全联动；真实教师更新已发布可见 | 是（PUBLISHED，update_id=109） |

| 2026-10-05 | 1.30.29 | 123前后端 `20261005_ui_redesign_v1` | 登录页教研活动展示升级（走马灯5图轮播、深色磨砂微质感表单）；课堂监控大屏卡片轻量化重构（微指标与快捷操作移入Hover，常驻显示备注与请假）；双端机位与内网IP常驻展示（离线保留记忆）；顶部操作栏精简收纳。JAR与前端哈希已全核验，服务探活200 | 是（PUBLISHED，update_id=92，已验证真实教师可见） |
| 2026-09-21 | 1.30.22 | 130 `20260921_monitor129_v1` | 平台概览菜单与系统诊断中心；扩展服务监控经123跳板访问129硬件探针，展示真实CPU/内存/磁盘/JVM信息；正式库执行幂等菜单SQL并授权教研员。备份SHA-256 `c86ed549…2406cc`，JAR SHA-256 `2bafac2c…752aa3`，130/Nginx探活通过。 | 是（PUBLISHED，待真实教师接口复核） |
| 2026-09-21 | 1.30.20 | 130前后端 `20260921_research_ai_full_v1` | 教研三类帖子统一多附件、Word/PDF预览、分享正文留言；AI部分失败/全失败数量显示与批改页布局修复。Java635项（633通过、2项真实模型测试跳过）、Vue3构建及真实教师上传编辑/预览/匿名拦截验收通过；无业务SQL | 是（PUBLISHED，update_id=99，真实教师接口可见） |
| 2026-09-20部署，09-21验收 | 1.30.19 | 130前后端 `20260920_insight_batch_pdf_v2` | 整班PDF页段确认拆分；学情复用原答、共享试卷一次映射、文本分批、局部隔离、显式参考状态、常驻进度及轮询死锁修复。真实36份完整715秒、0失败、覆盖85.71%，成绩不变；PARTIAL保留局部核对。Java49项含1跳过，72页拆36份、18次读取及桌面/手机证据通过，无业务迁移 | 是（PUBLISHED，update_id=98，岳玲教师接口可见） |
| 2026-09-20 | 1.30.18 | 123前后端 `20260920_ui_fixes_v1` | 课堂监控大屏与成绩查询双向镜像按钮直达；成绩汇总区全班重做理论/打字交互优化；题目开放状态与交互优化；7项后端核心稳定性修复（防补零、对账修复、未批改状态对齐、并发保护）；592项单测全数通过。JAR与前端哈希全验证，双服务探活200 | 是（PUBLISHED，update_id=91，已验证真实教师可见） |
| 2026-09-20 | 1.30.17 | 130前后端 `20260920_redo_export_fixes_v1` | 理论与打字重做全量上线（大屏与成绩表入口、轮次管控、两表迁移）；成绩汇总与导出口径修复（未批改操作题不补零、不拉低均分、明确标记待批改；打字均速加权统计）；题目开放与成绩查询切班竞态防护；390px移动端布局优化。JAR与前端哈希已核验，服务探活200 | 是（PUBLISHED，update_id=97，已验证真实教师可见） |
| 2026-09-19 | 1.30.16 | 130前后端 `20260919_full_insight_fixes_v1` | 全量课堂五项修复及学情V3.3.1；三表/打字权限迁移、学情开关启用、原密钥不变；Java591项含1跳过、前端73项及三角色正式冒烟通过；真实学情1份完成，正式成绩不变 | 是（PUBLISHED，update_id=96，09-20补发布并验证教师可见） |
| 2026-09-18 | 1.30.15 | 130前端 `20260918_classroom_gate_fix_v1`，后端保持1.30.14 | 修复全教师课堂大屏误读顶层开关、定时刷新误显示关闭及旧查询覆盖新保存；郑老师和郑东旭真实账号各3次读取通过；确认正式推进原已双开，无业务迁移、后端未重启 | 是（PUBLISHED，update_id=95，09-20补发布并验证教师可见） |
| 2026-09-17 | 1.30.14 | 130 `20260917_ai_apply_home_fix_v1` | 修复线上旧class跳过待核对建议、0写入误报成功、批改返回教师首页白屏；任务28真实采用1份52分，总分/分项/审计已核验；无业务表迁移 | 是（PUBLISHED，update_id=94，09-20补发布并验证教师可见） |
| 2026-09-17 | 1.30.13 | 130 `20260917_paper_ai_v2` | 纸质PDF本班导入、逐空识别及空白满分拦截、待核对可确认批量采用、AI任务创建修复、原Key切模型、3.8/0902及费用元单位；无业务表迁移，正式成绩未代采用 | 是（PUBLISHED，update_id=93，09-20补发布并验证教师可见） |
| 2026-09-16 | 1.30.12 | 130 `20260916_iot_subscribe_fix_v1` | 修复云控板原主题订阅权限；真实班级原Topic订阅成功，跨班仍拒绝 | 是（PUBLISHED，update_id=92，09-20补发布并验证教师可见） |
| 2026-09-10 | 菜单 | 130 前端 `20260910_teacher_help_menu_v1` + SQL `teacher_tools_help_menu_v1.sql` | 教师工具二级改名为「教师教学优质资源」；帮助中心并入教师工具分组。旧 `/help-center` 仍可用。需重新登录。未重启后端 | 否 |
| 2026-09-10 | 130 全量 | `releases/20260910_full_local_v1`（130） | 本机工作区前后端全量（含今日其他 AI 未提交改动）：统一删除、课程工具、教研通知/公开留言、班级管理、课堂表现分、上传 50MB 等。无 SQL。回滚 `20260910_research_class_v1`。JAR `f79e3917…310f` | 否（未写平台更新弹窗） |
| 2026-09-10 | 130 热修 | `releases/20260910_research_class_v1`（130） | 教研活动修改通知+公开分享留言；班级管理年级括号标注；课堂监控表现分正负分；课件上传按 50MB 生效并给出超限提示。未混入统一删除。无 SQL。回滚 v2。JAR `537eee58…7681` | 否（未写平台更新弹窗） |
| 2026-09-09 | 入口切换 | `nav-3010-20260909`（123 Nginx 3010 静态页） | 停止 123 学业测评后端 3009；3010 改为单按钮导航，点击新开标签到 `http://10.52.1.130`，小字「0909日更新最新版」。旧 release 与 Nginx 备份保留可回滚。未切 `xxkj` 域名 | 否（123 后端已停，非功能版本） |
|（示例）2026-08-22 | 1.25.0 | releases/20260822_xxx_v1 | 学生实验工具上线 | 是 |
| 2026-08-23 | 1.25.0 | releases/20260823_student_tool_v1 | 学生实验工具、题目开放开关、129监控增强、帮助中心推荐环境、版权精简、Agent词典（正式发布+SQL执行） | 是（正式库 PUBLISHED） |
| 2026-08-23 | 1.25.1 | releases/20260823_student_tool_hotfix_v1 | 热修 4 个线上缺陷：课程设计器保存失败（iot_enabled 插入列值不匹配）、成绩查询点课报错（历史课优雅降级）、教师成绩页题目开放开关卡片、学生端静默轮询不打断打字（正式发布，前端+后端） | 是（正式库 PUBLISHED，update_id=48） |
| 2026-08-23 | 1.25.2 | releases/20260823_iot_frontend_v1 | 物联网修复与重构：消息表外键移除+接收异常隔离与断线重连（教师端收不到数据根因修复）、教师端页面重构为小组数据总览大表+小组历史明细、学生端新增本组历史数据列表、学生端样式美化与复制按钮修复（正式发布，前端+后端，无增量SQL——外键删除已直接在正式库执行） | 是（正式库 PUBLISHED，update_id=49） |
| 2026-08-23 | 1.26.0 | releases/20260823_iot_frontend_v1（后端已合入判题扩容）+ 129 `/srv/judge0-python` | Python 判题方案 A：400 份同时提交排队、10 路真实判题；123 执行器 10/10/1000、课程并发 60，129 worker 10/队列 512；50/100/200/400 正式阶梯压测全部通过，验收数据清零 | 是（正式库 PUBLISHED，update_id=50） |
| 2026-08-24 | 1.26.1 | releases/20260824_python_iot_ux_v1 | Python 刷题县级机构降级、OJ 切题与判题状态、课程题型初始开放、首次保存在线协作、物联班级入口与数据弹窗、帮助和监控文案、隐藏若依官网菜单 | 是（正式库已发布，update_id=51） |
| 2026-08-24 | 1.26.2 | releases/20260824_course_designer_python_input_v1 | 课程设计器紧凑布局、导学单与说明精简、固定已选题操作列、协作文件题前置提示、课程 Python stdin 自定义运行 | 是（正式库已发布，update_id=52） |
| 2026-08-26 | 1.26.3 | releases/20260826_operation_ai_usage_archive_v1 | 修复课程旧题答案污染“已批改”统计；删题前事务归档；AI 模型参考价、任务 token/理论费用与百炼错误中文提示 | 是（正式库已发布，update_id=53） |
| 2026-08-27 | 1.26.4 | releases/20260827_162145_1247099_shared_course_sticky_v1 | 教师首页标识共享课程与创建教师，服务端下发设计/删除能力并修正删除校验顺序；学生端顶部导航滚动吸顶 | 是（正式库已发布，update_id=54） |
| 2026-08-29 | 1.26.5 | releases/20260829_course_designer_default_open_v1（前端） | 课程设计器现有“学生开放”理论题、操作题双开关默认开启；不覆盖存量班级状态，不改成绩查询与课程推进 | 是（正式库已发布，update_id=55） |
| 2026-08-31 | 1.27.0 | releases/20260831_084148_c0aa4f8_flowchart_v1 | 画程流程图操作题首期正式上线：教师标准答案/基础图、学生受限编辑与草稿提交、结构检查建议与教师确认；补齐节点单击/拖拽、节点/连线删除、开始/结束独立、输入输出文字与四边中点连接点 | 是（正式库 PUBLISHED，update_id=56） |
| 2026-08-31 | 1.27.1 | 服务器配置批次 `20260831_094758_teacher_tool_gateway_v1` | 教师工具统一改为 D 盘 Nginx 80 端口路径；3006 注册 NSSM 自动服务并配置异常重启；停用 C 盘 OpenResty 与旧 Nginx 计划任务，确保 80/3010/3012 只有 UnifiedNginx 进程树 | 是（正式库 PUBLISHED，update_id=57） |
| 2026-08-31 | 1.27.2 | releases/20260831_primary_iot_v1 | 小学实验板标准 MQTT 正式接入：8 个班级账号与精确 Topic ACL 同步、同步状态与失败重试、教师/学生 Python 代码入口；删除 class_* 宽权限与临时探针账号，完成本班允许/跨班拒绝/订阅拒绝验收 | 是（正式库 PUBLISHED，update_id=58） |
| 2026-08-31 | 1.27.3 | releases/20260831_primary_iot_student_python_v2（仅前端） | 学生物联页面默认打开小学实验板 Python 页签，将一键复制本人小组 Python 代码置于首要入口；初中 Mind+ 页签继续保留，后端和数据库不变；Nginx 精确重启后生效 | 是（正式库 PUBLISHED，update_id=59） |
| 2026-08-31 | 1.27.4 | releases/20260831_primary_iot_python_template_v1（仅前端） | 小学一键复制代码改为 N17 示例格式，补齐 utf_8 文件头、npython 导入说明和 oled.print 屏幕状态显示；MQTT 参数与初中 Mind+ 不变 | 是（正式库 PUBLISHED，update_id=60） |
| 2026-08-31 | 1.27.5 | releases/20260831_student_class_99_v1 | 学生新增、Excel 导入及上传前校验统一允许班级号 01～99，支持 11 班及以上；00、100、601/602 等非法格式继续拦截；前后端发布并完成正式探活 | 是（正式库 PUBLISHED，update_id=61） |
| 2026-09-01 | 1.27.6 | releases/20260901_student_add_validation_hotfix_v4/frontend（仅前端） | 修复单个新增学生时 `10～99` 学号被错误前端正则拦截的问题；后端、数据库结构不变，Nginx 重启后 3009/3010/验证码/静态脚本均 200 | 是（正式库 PUBLISHED，update_id=62） |
| 2026-09-01 | 1.27.7 | releases/20260901_operation_attachment_preview_cache_hotfix_v2（后端） | 修复操作题 Office 命中页图缓存时漏写当前附件 PDF 预览状态；启动对账已有 PDF、无 PDF 重新入队，消除 pending/队列为 0 的状态误报；正式库无结构 SQL | 是（正式库 PUBLISHED，update_id=63） |
| 2026-09-01 | 1.27.8 | releases/20260901_172047_teacher_feedback_governance_v1/frontend_v4（前端；后端沿用 1.27.7 已合入制品） | 修复课堂表现按列导出，课程选题显示出题人，教师课程增删即时反馈，批改未交提示，题库操作列固定和学生导出；学生导入改批量事务、同校锁和结构化耗时，诊断区分业务提示/慢接口/系统异常；正式库新增账号查重联合索引 | 是（正式库 PUBLISHED，update_id=64） |
| 2026-09-01 | 1.28.0 | releases/20260901_scheme2_score_numeric_v1 | 方案二安全处理正式发布：课程归档字段、学生停用/纠错与删除保护；成绩查询及班级/导学单/Python 列表改自然数值排序；后端与 Vue3 前端同步切换 | 是（正式库 PUBLISHED，update_id=65） |
| 2026-09-01 | 1.28.1 | releases/20260901_score_numeric_sort_hotfix_v1（仅前端） | 修复 Element Plus `sort-method` 参数误用导致的学号字典序；成绩主表、课堂表现、排行榜、理论详情改为正确自然数值排序回调，课程成绩列改用 `sort-by` | 是（正式库 PUBLISHED，update_id=66） |
| 2026-09-02 | 1.28.2 | releases/20260902_student_correction_upload_hotfix_v1（仅前端） | 修复学生管理批量纠错上传 Excel 未按 multipart/form-data 发送、后端收到空文件并提示系统繁忙；保留旧前端 release，未修改后端、业务数据或上传大小限制 | 是（正式库 PUBLISHED，update_id=67） |
| 2026-09-02 | 1.28.3 | releases/20260902_student_entry_year_grade_v1（仅前端） | 学生管理按当前校区学部自动在入学年份后显示当前年级：小学 x年级、初中 初x、高中 高x；筛选和保存仍提交纯年份 | 是（正式库 PUBLISHED，update_id=68） |
| 2026-09-02 | 1.28.4 | releases/20260902_research_public_notice_share_v1 | 教研活动 NOTICE 通知支持随机令牌公开分享，匿名查看正文及受控图片；支持 7 天、30 天、永久有效期与撤销；后端+Vue3+增量 SQL | 是（正式库 PUBLISHED，update_id=69） |
| 2026-09-02 | 1.28.5 | releases/20260902_research_public_notice_share_hotfix_v1/frontend（仅前端） | 修复公开分享链接页面空白（匿名接口返回对象直接赋值），并为 HTTP 正式地址增加 `document.execCommand('copy')` 复制降级；后端、数据库结构不变 | 是（正式库 PUBLISHED，update_id=70） |
| 2026-09-02 | 1.28.6 | releases/20260902_flowchart_frontend_restore_v1/frontend（仅前端） | 修复 1.28.5 前端热修覆盖画程流程图资源的问题，恢复题库流程图操作题新增、编辑和学生作答入口；后端、数据库结构和题目数据不变 | 是（正式库 PUBLISHED） |
| 2026-09-02 | 1.29.0 | releases/20260902_135546_full_restore_v1 | 紧急全量恢复：后端+前端同步部署，修复今天多次热修导致线上后端 JAR 缺失 FlowchartController（流程图 404）和 TeacherGradingController（批改 404）；从包含所有最新代码的本地源码重新编译；外置 config/ 从 scheme2_v1 复制，nginx root 已切换；无增量 SQL | 是（正式库 PUBLISHED，update_id=71） |
| 2026-09-04 | 1.29.2 | releases/20260904_codex_perf_release | 上线前审查修复发布：Presence `SCAN` 聚合与退避重连、课堂大屏查询索引/课程内聚合、协作轨迹限流和心跳降写、教师页面后台暂停轮询、物联刷新合并、课程保存防重、流程图安全校验及课程权限边界；执行分组、协作、任务状态和课堂索引四份增量 SQL | 是（正式库 PUBLISHED，update_id=73） |
| 2026-09-05 | 1.29.3 | releases/20260905_034500_answer_integrity_v1 | 修复学生答案 `student_id` 被错误按 `user_id` JOIN 导致的批改/学情/画像归属错配或隐藏；选择/判断题终态提交原子幂等，拒绝覆盖已判分成绩；跨模块路由加载遮罩。无业务结构 SQL | 是（正式库 PUBLISHED，update_id=74） |
| 2026-09-05 | 1.29.4 | releases/20260905_python_keepbest_v1 | 课程编程题与打字题一致保留历史最高分（首次部署后发现协作时间线 SQL 列名错误致 500，已同版修复重发）；批改页双口径加注；设计器指派切换确认；学生端计分说明；协作时间线显示编号+姓名；新建常驻回归验收课 373（未指派）。无增量 SQL | 是（正式库 PUBLISHED，update_id=75） |
| 2026-09-05 | 1.29.5 | releases/20260905_flowchart_ai_v1 | 修复流程图 AI 批改无法发起：就绪判定误要求文件版本，流程图提交以提交版本为锚点；同步修复判题与采用链路的版本比对空指针/误判。无增量 SQL | 是（正式库 PUBLISHED，update_id=76） |
| 2026-09-05 | 1.29.6 | releases/20260905_flowchart_create_fix_v1 | 修复流程图 AI 创建任务 500：任务标记 `FLOWCHART` 纯文本违反 JSON 列约束，改存合法 JSON 并集中判断；线上 362 课实测建任务成功，32 份中 30 成功、2 失败可重试。无增量 SQL | 是（正式库 PUBLISHED，update_id=77） |
| 2026-09-05 | 1.29.7 | releases/20260905_teacher_ux_enhancement_v1/frontend（仅前端） | 教师端五项体验轻量增强：教师首页课堂推进向导化与防误触确认开关；课堂监控大屏常驻题目发令闸；课程设计器分值仪表盘与历史题目分值锁定保护；批改工作台翻页快捷键现代化（Alt+↑/↓ 与 J/K）及防跳滚与常驻指引；成绩查询页仅冻结学号姓名两列，并构建请假/未交/正常/满分/人工修正状态色相体系。无增量 SQL | 是（正式库 PUBLISHED，update_id=78） |
| 2026-09-05 | 1.29.8 | releases/20260905_triage_fixes_v1 | 分诊四项修复：批改页整课口径与当前操作题口径分离加注、未提交标未进入；课堂未指派班级返回历史只读（线上实测 historical:true）；课程设计器缺失引用致空白已修复；协作页三步向导。部署教训：新发布目录必须复制外置 config，否则后端用包内默认配置无法起 3009；nginx 用 restart 服务而非 reload 发信号。后端 448 单测通过，无增量 SQL | 是（正式库 PUBLISHED，update_id=79） |
| 2026-09-05 | 1.30.0 | releases/20260905_collab_overhaul_v1 | 在线协作大改：一课一道操作题前后端校验（316存量2道保留冻结，368/373已精简至1道，有备份）；协作开关独立、起始文件只来自题库（公开/本人）；协作页按学号自动分组冻结；教师房间列表显示组名人数成员与进入按钮；学生单房间自动进入本组。线上实测：加第二道操作题被拦且数据无损，题库材料接口200。后端453单测通过，无增量SQL | 是（正式库PUBLISHED，update_id=80） |
| 2026-09-05 | 1.30.1 | releases/20260905_ux_p0_v1/frontend（仅前端） | P0体验修复：平台概览趋势图纵轴万位数截断改用万单位（线上截图验证1万正常）；批改页数字/五星二选一可切换（偏好localStorage记忆，默认数字），去掉五星辅助评分文案与title悬浮跳动。构建产物确认旧文案消失。后端、数据库不变，无增量SQL | 是（正式库PUBLISHED，update_id=81） |
| 2026-09-05 | 配置优化 | nginx.conf（备份见 backups/20250905_gzip_on）+ scripts/prod-deploy.ps1 | 开 gzip（含 gzip_static 复用构建产物 .gz）：3.5MB 主包降至 0.95MB（-73%），接口 JSON 动态压缩同步生效；新增一键发布脚本（dry-run 默认，config 复制/NSSM 切换/nginx 切换/探活/回滚指引，服务器已试运行通过）。后端、前端制品、数据库均不动 | —（ infra，无产品更新） |
| 2026-09-05 | 1.30.2 | releases/20260905_efficiency_v1 | 教师效率小包：毕业年级默认折叠（真机确认2020级折叠）；学生协作卡区分本组/全班（后端groupRoom标记）；编辑器在线成员可点开展示权限状态。首次由一键脚本独立完成发布（含后端探活）。后端453单测通过，无增量SQL | 是（正式库PUBLISHED，update_id=82） |
| 2026-09-06 | 1.30.3 | releases/20260906_collab_score_unlock_v1 | 课程调分解锁与协作极简重构：设计器去仪表盘、分值彻底解锁（后端删答题拦截，历史成绩不回溯）；协作开关对齐物联样式并联动文件作品多选池；协作页瘦身为单课即时分组（后端快照regroup）；123新增/cryptpad/反代至129:80，服务环境变量改相对路径，编辑器秒开。发布前整库备份backups/20260906_collab_unlock_before（131,424,519字节，SHA-256 9c680c7f…37b5fe），JAR 1de39e8e…、index.html c1599ed3…两端一致；后端453单测通过，无增量SQL | 是（正式库PUBLISHED，update_id=83） |
| 2026-09-06 | 1.30.4 | releases/20260906_probe_fixes_v2（后端；前端沿用 v1 已发制品） | 第三方探针四缺陷修复：打字统计服务端重算+500封顶（课程/县抽测双链路）；流程图学生工作台与提交返回脱敏（教师链不变）；无效提交明确拒绝；缺考显式标记且跳过汇总/排名/导出/前端均分（分母不变）。v1 已验证后追加缺考口径收紧（仅标全班有记录的课）重发 v2。JAR SHA-256 9105f10e…cb8631（线上一致）；后端461单测通过；前端构建通过；无增量SQL。另清理探针伪造满分行 answer_id 314495（有行级备份，SHA-256 7ec686e3…1db414） | 是（正式库PUBLISHED，update_id=84） |
| 2026-09-06 | 1.30.5 | releases/20260906_collab_workspace_v3（后端+前端；前端 v3b 热换 index a07e4202，旧包留 frontend.prev） | 在线协作工作台上线：同页完成选文档/选班级/自动均分/手动调人/组文档分配/保存进入；协作按文档数分组、固定组默认四人并按班跨课共用、两者隔离；开始前调整直接替换、开始后新建轮次保留历史；旧全班设置不再关闭或换钥小组房间；设计器只留入口；固定组自动生成先预览后保存。附带 1.30.3 更正（见平台更新）。发布前整库备份 backups/20260906_collab_workspace_v3/ry-vue.sql（131,772,566 字节，SHA-256 44E1BE92…90081A4）；JAR 6550c403…78759、index.html a07e4202…2800532e3 两端一致；后端 471 单测通过；增量 SQL collaboration_workspace_v2.sql 已执行（快照 round_no、活动请求去重、方案 scheme_scope，旧协作方案标 COLLAB_LEGACY，数据零删）。发布中曾因 NSSM 环境变量误压单行致集成配置短暂失效，已逐项重建并验证 ready，旧 release 与备份保留可回滚 | 是（正式库 PUBLISHED，update_id=85） |
| 2026-09-06 | 1.30.6 | releases/20260906_collab_ux_v1（后端+前端） | 协作UX重构：教师首页课堂按钮弹窗恢复；选题弹窗（年级/学期/课次/关键词+每页10条+预览+真实大小）；班级多选批量建组（单班微调）；编辑器在线成员改右侧抽屉（花名册+实时状态+刷新）；删旧全班房间卡，历史轮次收纳为往期回顾抽屉；新增roster与bank-materials/search接口。发布前整库备份 backups/20260906_collab_ux_v1/ry-vue.sql（131,818,340 字节，SHA-256 6002AA86…B883B8A1）；JAR 03828d47…727734、index.html d89c21bb…3b8730a 两端一致；后端471单测通过；正式库免迁移（resource_path/preview_path列已存在）；环境变量保持20项未动 | 是（正式库PUBLISHED，update_id=86） |
| 2026-09-07 | 1.30.8 | releases/20260907_kb_quickfix_v1（后端+前端） | 课堂表现分加扣分允许不填原因（成绩查询页+课堂监控大屏，后端去掉 /save 与 /batch-save 两处"原因必填"校验）；修复学生登录后被自动跳转到在线协作页、出现 roomId=undefined 接口报错（移除"仅一个房间即自动进入"逻辑，进入房间前对 roomId 判空）。发布前备份 nginx.conf（backups/20260907_kb_quickfix_v1_before/nginx.conf.before），NSSM AppDirectory 原值记录于 nssm-appdir.txt；JAR SHA-256 6CAC481F…A770、index.html 6B627FC5…4E39F 两端一致；3009/3010 探活通过，nginx root 已切新目录；无增量 SQL；旧 release 20260907_flowchart_ai_fix_v1 / 20260907_flowchart_ai_ui_v2 保留可回滚 | 是（正式库PUBLISHED，update_id=88） |
| 2026-09-07 | 1.30.9 | releases/20260907_online_recovery_v1（后端候选+完整前端） | 在线恢复上线：近5分钟活跃账号去重、部门含下级筛选、后端分页、诊断统一口径；登录防重入、502不退出、同浏览器同账号复用会话；保留课堂表现空原因与学生默认首页。JAR `af14241e…34457`、index.html `a4b7eab6…91bba51` 两端一致；NSSM 已切新目录、3010 root 已切新前端，双服务 Running，3009/3010 均 200；16:00:32 重启窗口 502 后 16:01 起 error.log 新增 0；无增量 SQL；旧 release 保留可回滚 | 是（正式库 DRAFT，update_id=89，待管理员审核） |
| 2026-09-07 | 1.30.10 | releases/20260907_blankfix_v1（后端+前端） | 白卷批改与评分展示修复：有答题行的白卷可进入批改；徽章与页眉统一 TRIM 口径；导出恢复请假分支；流程图版本标签按题型；AI 分项非整数严格失败。前后端均已完成制品范围校验、正式整库/Nginx/NSSM 备份、切换与健康检查；JAR `6b5409ac…c756`、index `a432c441…ba51`；无业务结构 SQL；旧 release 保留可回滚 | 是（正式库 DRAFT，update_id=90，待管理员审核） |
| 2026-09-14 | 1.30.11 | releases/20260914_lesson_fixes_v1（后端+前端） | 修复普通课程随机抽题按实际题量校验100分；自动/手动推进下一课默认开放理论题与操作题；学生端滚动条和打字按钮布局调整。后端 PID 174367，前端与后端均已切换；无业务 SQL；整库备份见 `backups/20260914_lesson_fixes_v1`，平台更新已登记 PUBLISHED。 | 是（正式库 PUBLISHED） |
| 2026-09-16 | 1.30.12 | `releases/20260914_lesson_fixes_v1` 就地换后端 JAR（仅新增 2 类）+ 130 nginx 新增 `/aiot-lamp/`；另部署独立服务 `releases/20260916_aiot_lamp_v1`（不属本平台制品） | AIoT 语音控制灯课堂工具接入与课堂接口补丁：① 把 `AiotClassroomController`/`AiotClassroomService` 两个类补回线上 JAR，修复 `/prod-api/aiot-classroom/*` 长期 404（补丁 base f42701b8…fed8eb 与线上一致，新 JAR b5efdf26…25d9eb）；② nginx 80 站点新增 `/aiot-lamp/` 反代到独立 systemd 服务 `aiot-lamp`（127.0.0.1:3014，用户 admin2，数据在 `/data/apps/aiot-lamp/shared`）。无业务 SQL、无表结构变更。备份 `backups/xueyeceping/20260916_aiot_context/ruoyi-admin.jar.bak`、`backups/nginx/20260916_aiot_lamp/xueyeceping-130.conf.bak`；重启 `xueyeceping-130` 后 502→200，`/prod-api/captchaImage` 200、平台首页 200、`/aiot-lamp/` 200。回滚：拷回 jar 重启后端 + 拷回 nginx conf reload。 | 否（未写平台更新弹窗） |

| 2026-09-16 | 1.30.12 | 130 releases/20260916_iot_subscribe_fix_v1 | 原data主题订阅权限修复，移除平台自动判定/关键词兜底及指定命令界面；真实班级账号128→0，跨班仍拒绝；真机待复验 | 是（DRAFT，update_id=92） |

| 2026-11-07 | 1.30.76 | 130 `releases/20261107_teaching_resources_v1`（后端+前端+资源批次） | 电子教材更名“电子教材与教学资源”，新增宁波2026教学设计166课例/322资源、48旧课例补同课版本50资源、13册整册教学设计汇编、3–8年级课程指南6组180课件（五年级第28课暂未提供）；旧课例身份/作者/评价与693条旧资源逐字段不变。正式142→308课例、693→1,015资源；资源包992文件哈希通过。备份整库570MB/SHA-256 `f03b611c…`；JAR `2abe3223…`、首页 `8f092e5d…`、资源包 `3c2cc2a5…`；教师端预览下载200、匿名401、学生403，390/320无横向溢出。更新154/PUBLISHED，真实教师接口可见；回滚SQL在副本库实测回到142/693/2评价。 | 是（正式库 PUBLISHED，update_id=154） |
