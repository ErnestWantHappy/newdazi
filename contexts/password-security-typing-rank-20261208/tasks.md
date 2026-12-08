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
