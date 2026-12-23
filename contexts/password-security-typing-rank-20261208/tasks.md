# 教师端密码安全、自由分组与课堂打字榜：任务与验证

> 2026-12-08。状态：**已发布 130（1.30.124），产品更新 202/PUBLISHED；本机与生产主体验收完成，真实学生打字榜等场景待补验；未提交 Git、未推送。**

## 生产发布与验收

- 130 前后端已切至 `/data/apps/xueyeceping/releases/20261208_password_typing_rank_v1`，JAR SHA-256 `0b6103d883e7a83f327dfaaf199b2538d2040af83b17781210a3f63d3a5df912`，首页 SHA-256 `142bb12bf3342f290384ff770c75c54b78305e3cc85bb36a2d6cb9c30a5d7fd7`，服务 active/running、NRestarts 0。
- 正式库已执行 `student_password_security_v1.sql` 与 `typing_rank_history_v1.sql` 并回读：四张密码安全表、`biz_typing_submit_record`、`biz_lesson_assignment.typing_rank_enabled` 均存在；产品更新 202 为 PUBLISHED。
- 生产 Nginx 已配置 `X-Real-IP $remote_addr` 与 `X-Forwarded-For $remote_addr`；真实机房 NAT、多级代理和机位助手来源仍未现场验证。
- 真实教师浏览器冒烟：11 个任教班级锁默认全部未锁；拓展班 30 名成员显示 30 个重置按钮，确认框有初始密码与强制下线提示，实际未重置真实学生；教研 10 条置顶优先且组内创建时间降序；课堂分组 8→9→8 组增删；HTTP 500 0、页面脚本异常 0、控制台异常 0。
- 真实学生答题场景的打字历史对比和实时榜学生端未安全验证；没有重置真实学生密码，也没有伪造学生登录。
- 教师直接访问 `/platform-update` 显示 404 是菜单未授权；教师登录态 `/prod-api/business/platform-update/list` 返回 200 且可见 1.30.124/PUBLISHED，不据此判定发布失败。
- 生产备份 `/data/backups/xueyeceping/20261208_201612_20261208_password_typing_rank_v1`，整库 70,125,990 B、SHA-256 `807ed858f173b69df99de36cb46b571b8b887aecbf15510fe82ecf4e77744e72`；回退命令见[发布日志](../../contexts/RELEASE_LOG.md)和[部署手册](../../docs/architecture/DEPLOYMENT_RUNBOOK.md)。

## 已完成

- 拓展班成员单人重置密码，统一重置为 `123456`、清失败次数、踢旧会话并写审计。
- 行政班自助改密锁，默认不锁；前端隐藏入口，后端强制拒绝；教师重置不受锁影响。
- 四级密码审计：自助改密、教师重置、拓展班重置、锁开关。
- 请求 IP、直连 IP、可信代理标记、设备/机房/机位/内网 IP、浏览器标识留痕。
- 同校 10 分钟、同一设备或可信 IP 影响至少 2 名学生时生成风险事件。
- 教师首页风险提示，班级管理密码安全面板、事件已读/处理与审计明细。
- 教研主题与课程资源改为置顶优先、创建时间降序，回复/下载/最后活动不再压过新内容。
- 课堂分组支持按人数或组数生成、空组、新增组、删除组；保存仍要求全员不重不漏。
- 打字正式提交历史表与同题同题面历史最高速度对比。
- Redis 实时打字榜、前三与附近名次、教师开关、正式成绩覆盖预估值。

## 关键文件

后端新增：

- `PasswordSecurityController.java`
- `PasswordSecurityService.java`
- `PasswordSecurityMapper.java/.xml`
- `TypingHistoryService.java`
- `TypingHistoryMapper.java/.xml`
- `TypingRankService.java`
- `TypingRankStudentController.java`
- `TypingRankTeacherController.java`
- `TypingRankEntry.java`

后端修改：

- `StudentHomeController.java`
- `ExtensionClassService.java`
- `ExtensionTeacherController.java`
- `ClassGroupingService.java`
- `ResearchActivityMapper.xml`
- `IpUtils.java`
- `TokenService.java`
- `BizStudentAnswer.java`
- `BizLessonAssignment.java`
- `BizLessonAssignmentMapper.java/.xml`

前端新增：

- `api/business/passwordSecurity.js`
- `api/business/typingRank.js`
- `components/PasswordSecurityAlert/`
- `components/PasswordSecurityPanel/`
- `components/TypingRankBoard/`

前端修改：

- `views/business/teacher/index.vue`
- `views/business/teacherClass/index.vue`
- `views/business/classroomDesktop/index.vue`
- `views/student/index.vue`
- `components/ExtensionClassPanel/MemberManagerDrawer.vue`
- `store/modules/user.js`

迁移：

- `sql/student_password_security_v1.sql`
- `sql/typing_rank_history_v1.sql`

## 本机数据库

- 2026-12-08 已备份本机库到：
  `D:\dmwprogram\newdazipingtai\backups\20261208_184037_before_password_typing_rank\xueyeceping_server_20260729_before_password_typing_rank.sql`
- 备份大小 `108,108,109` 字节。
- SHA-256：`D632FBD01B59CBE8986E3EED9D55E65FD7B1404EB341211FE176DA96396D3508`。
- 已在 `xueyeceping_server_20260729` 执行两份迁移并回读：四张密码安全表、`biz_typing_submit_record`、`biz_lesson_assignment.typing_rank_enabled` 均存在。
- 正式库已于 2026-12-08 执行并回读，详见“生产发布与验收”。

## 验证证据

- 后端定向测试 **32 项 / 0 失败 / 0 错误 / 0 跳过**，`BUILD SUCCESS`：
  - `ExtensionTeacherControllerTest` 6 项
  - `ClassGroupingServiceTest` 14 项
  - `PasswordSecurityServiceTest` 2 项
  - `TypingHistoryServiceTest` 5 项
  - `TypingRankServiceTest` 2 项
  - `IpUtilsTest` 3 项
- 后端完整打包成功。
- 前端 `npm run build:prod` 成功，Vite `built in 1m 8s`，发布检查通过。
- 字节证据：`.local/tmp/backend-targeted-tests-after-fix.out.log`、`.local/tmp/final-frontend-build.log`。

## 真实浏览器与接口验收

- 教研页面实际顺序为“新零互动 → 中间一般 → 旧高互动”，确认创建时间优先。
- 42 人班级自动分成 9 组并保存、刷新；增加空组、删除空组通过。
- 拓展班重置密码成功，目标学生旧 Token 返回 401；`123456` 可登录。
- 锁开启后学生菜单无“修改密码”，解锁后恢复；直接接口也被后端拒绝。
- 班级锁审计新记录包含操作人、目标学生、请求 IP、直连 IP 和可信代理标记。
- 同一可信来源连续修改两名学生密码后，教师首页提示、班级管理风险事件和审计明细均正确显示。
- 打字首轮显示个人基准，次轮显示历史最高和快慢差。
- 实时榜前三、自己附近名次、附近对手和预估标记通过。
- 页面脚本错误为 0。
- 截图证据位于 `.local/tmp/`：`teacher-home.png`、`password-lock-on.png`、`student-dropdown-locked.png`、`group-9-final.png`、`extension-reset-password.png`、`typing-history-baseline.png`、`typing-history-compare.png`、`typing-rank-board.png`、`typing-rank-nearby.png`、`classroom-typing-rank.png`。

## 测试数据清理

已清理并回读计数为 0：

- 分组方案 `验收-自由分组-20261208`（scheme ID 6、7）。
- 拓展班 `验收-拓展课-20261208`（ID 11）。
- 教研主题 5237、5238、5239。
- 答卷 229542、229544。
- `biz_typing_submit_record` 中答卷 10561、10567 对应记录。
- 本轮密码审计、风险事件、已读记录和班级锁策略。
- Redis `typing-rank:*381*`。
- 两名测试学生密码已恢复为 `123456`。
- 三个含 Token 的浏览器 storage state 已删除。

## 未覆盖与风险

- 只跑本轮定向 32 项，不是后端全量回归。
- 已发布 130；未提交 Git、未推送。生产库、生产 Nginx 和生产服务已按发布记录切换。
- 真实机房机位助手、跨校 NAT、反向代理链和正式学生整班并发未验证。
- 若后续 Nginx 配置漂移、漏掉 `X-Real-IP` / `X-Forwarded-For`，来源会退化为 127.0.0.1，风险归因不可用。
- 历史打字只从上线后的正式提交开始积累，不回填旧答卷。
- 风险规则当前是启发式：同一设备或同一可信 IP 在 10 分钟内影响 2 名学生。机房共用 NAT 可能产生需要人工核实的告警。

## 下一步

1. 选一个真实班级补验学生端打字历史对比、实时榜刷新和服务端轮询负载；不要为测试重置真实学生密码。
2. 在真实机房网络验证 `request_ip/direct_ip/proxy_trusted`、机位助手和设备归因，确认风险告警噪声可接受。
3. 如需教师直接看到平台更新页，另行处理菜单授权；本轮不改权限。
4. 观察 Redis 实时榜 TTL、断线重连和正式交卷覆盖逻辑，确认辅助链路异常不影响成绩。
5. 需要纳入版本库时，按文件白名单单独提交；不要 `git add -A`。

## 2026-12-09 学生端实时榜遮挡体验修复（已发布 1.30.126，仅前端）

- **问题**：原榜为 `position: fixed` 右上方悬浮面板（310px 宽、最多 10 行、z-index 2600），在 1366×768 和小屏上遮挡流程图工具栏、`完成并提交` 按钮及其他页面。
- **位置调整过程**：初版先内嵌到本道打字题输入框下方；用户反馈希望利用左侧「提交打字成绩」按钮下方的空位，最终改为放进左侧 `.typing-stats` 统计栏内、`.action-buttons` 按钮正下方，`position: static` 普通文档流。仅在本道打字题卡片内渲染，其他题型和页面不会出现。
- **最终尺寸**：桌面左栏内容宽 159px（200px 栏宽减 20px 内边距），手机窄屏统计栏变整行时宽 311px；展开高度分别为 314 / 272 / 194 / 245px（1920×1080 / 1366×768 / 1024×600 / 390×844），折叠后 26px；基础字号 10px、内部 8–12px。高度用 `clamp(150px, 32vh, 300px)` 封顶，矮屏降至 28vh、窄屏降至 26vh；“我附近的对手”最多 5 行，本人必在列。
- **交互**：点击「开始练习」自动展开；手动提交成功、自动交卷或时间到导致 `submitted=true` 后自动折叠；点击榜头可手动展开/收起，状态切换后以新的打字状态为准。
- **验证**：最终 `npm run build:prod` 退出码 0，末行显示 `前端发布检查通过：入口 gzip 563033B，登录图片引用正确`。本机真实学生页（`2020710101`，临时把打字题 1030 关联到当前课 252）用 Playwright 模拟满榜（班级前三 3 行 + 我附近的对手 5 行），测 1920×1080 / 1366×768 / 1024×600 / 390×844 四档：均在统计栏内、提交按钮下方、`position=static`；打字中展开、手动收起、交卷后自动折叠均通过；与按钮/输入框/原文区重叠 0、横向溢出 0、页面脚本异常 0、5xx 0。截图在 `.local/tmp/typing-rank-real/`。
- **正式发布**：2026-12-09 已发布 130 前端 `releases/20261209_typing_rank_board_layout_v1/frontend`，前端归档 43,491,086 B / 841 文件 / SHA-256 `0146f53d3833c72aaa023ab8e62e0b5ada59662712ca9aea72414c2f0ef97e00`，首页 `d79076fe7140741963131d04210b647dc17bd1ef8005607a0d9eaabd76d5d501`；后端仍为 `20261208_password_lock_label_v1/ruoyi-admin.jar`（`e38cb0…`），MainPID 3927356、NRestarts 0。产品更新 **204 / 1.30.126 / PUBLISHED**。130 首页/验证码 HTTP 200，真实教师首页无脚本异常和 5xx，教师接口可见新版本；journal ERROR 无条目。
- **清理**：临时题关联行 `biz_lesson_question.id=4378`、状态行 `biz_student_task_state.state_id=196788` 和 `196790` 已删除并回读为 0；Redis `typing-rank:*` 键计数为 0；5175/8081 进程已停止；`RuoYi-Vue3/vite.preview.config.js` 已删除。发布备份 `/data/backups/xueyeceping/20261209_121243_20261209_typing_rank_board_layout_v1`，整库 70,446,402 B、SHA-256 `c1b04683219a0f719fa9589c0430b52380aff9fab571f88f8535acdcd67e0662`；回退命令见发布日志。未提交 Git。
- **仍待验证**：真实教室整班同时打字的观感、投影 1280×720 和不同浏览器字体缩放；未用真实学生账号在 130 学生页做交卷实测，避免干扰课堂数据。

## 2026-12-18 打字输入框被静默改回旧答案修复（已发布 1.30.133，仅前端改动）

- **现象**：教师反馈学生“打字打了一行，突然自动删了半行”，多个学生都有。
- **线上证据**（`output/typing-20261218/`）：今日打字提交 542 条 / 344 人；相邻两次提交里后一次更短占 25.76%，与前 7 天基线（27.71%~33.85%）持平，**不是 1.30.131/132 新引入**；服务端不截断答案（`student_answer` 为 `text`，入库原样）；今日有 13 行正式答案比当天某次提交更短，因为 `upsertAnswer` 对打字题按“分数>速度>正确率”择优，重打低分时保留旧答案；今日打字相关 ERROR、401、423、5xx 均为 0。
- **根因**：`initTypingStates()` 每次静默刷新（含 60 秒闸门轮询）都会对已提交题目用服务端返回的“历史最佳”答案覆盖输入框；学生重打并提交更低分后，输入框会在一分钟内被改回更短的旧答案。
- **修复**（仅前端 `RuoYi-Vue3/src/views/student/index.vue`）：
  - 已提交题目在输入框已有内容时不再被服务端答案覆盖，统计仍以服务端记录为准。
  - `handleTypingInput` 只有原文非空时才按长度达标自动交卷，避免原文取不到时把空内容或半截内容交出去。
- **验证**：`node --test src/views/student/__tests__/typingBest.test.js` 5 项通过（新增“静默刷新不把学生刚打完的内容改回服务端历史最佳旧答案”），`npm run test:typing-rank` 8 项通过，`npm run build:prod` 退出码 0（日志 `.local/tmp/frontend-build-20261218.log`）。
- **正式发布**：2026-12-18 随 1.30.133 发布至 130（`releases/20261218_seat_guard_typing_v1`），前端归档 43,520,963 B / 842 文件 / SHA-256 `922f2ce6ea16152fca2086cb19aa273c75421c09b92b00d23da55a3c3312695a`，首页 `a3a920cb6195f86484c92bfcd240965ec4df306ee87268a52ee7076fc619f31d`；线上前端已核验包含两处修复结构特征，产品更新 **211 / 1.30.133 / PUBLISHED**。备份 `/data/backups/xueyeceping/20261218_113844_20261218_seat_guard_typing_v1`；回退命令见发布日志。
- **仍待验证**：真实课堂复现与回归；未在 130 学生页实测交卷，避免干扰课堂数据；未改服务端“保留历史最佳答案”的成绩口径。
