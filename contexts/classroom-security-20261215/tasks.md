# 本机进度 · 2026-12-15

## 已完成

- [x] Python 新题及导入空白默认公开，允许私有、旧题保留、双表预检和选题校验。后端与前端定向测试通过。
- [x] Python 题单选题列表直接显示正确答案、输入说明、输出说明；预览弹窗展示完整题面、参考答案和样例；题库工作台、题单选题和课程设计器统一复用。
- [x] 所有教师、教研员和管理员可查看 Python 参考答案；学生不可看；隐藏测试点仍只对题目创建者或管理员开放。
- [x] 改密审计按本次登录会话核验机位；共用出口只留明细，旧 IP 事件仅供参考，教师重置不借用学生机位。
- [x] B 本节机位保护：教师冻结当前课机位名单、学生换机申请、批准后旧设备失效；覆盖理论交卷、文件作品读写/提交/删除、Python 编程题、画程题、电子导学单、历史成绩、错题和自助改密。
- [x] 学生密码恢复系统原逻辑：新增、导入、教师重置、拓展班重置统一为 `123456`；删除逐生临时密码、一次性密码列表、首次改密拦截和强制改密弹窗。
- [x] E2 相同作业文件提醒：同班同课同题按附件 SHA-256 提示，教师可标记已核实，不自动扣分。
- [x] 教研活动详情分页修复：主题校验后再开启分页；新增回归测试。
- [x] 新增迁移 `sql/classroom_seat_guard_duplicates_v1.sql`，包含本节保护、换机申请、拦截日志和重复提醒已核实共 5 张独立表。
- [x] 收口补强：机位确认/关闭/审批/日志/相同文件核实收紧到管理员或本班管理教师；缺表时只读入口降级、主动操作返回可读迁移提示；保护有效性必须满足 `confirmedAt >= assignTime`；审批换机复核实时名单并防同设备/同 IP 重复授权。
- [x] 收口补强：相同文件提醒静默失败不阻断批改，标记已核实前复核当前重复组；分页查询和控制器分页入口统一在 `finally` 清理 PageHelper 线程变量；SQL 统一排序规则并补幂等索引逻辑。

## 已验证

- [x] 修复既有 `TypingBestSubmissionTest` 缺口，补齐 `ClassroomGuardService`、`TypingHistoryService`、`TypingRankService` 测试模拟对象。
- [x] 后端 `mvn -pl ruoyi-admin -am clean package -DforkCount=0` 全量测试 **1296 项、0 失败、0 错误、4 跳过**，`ruoyi-admin` 模块 34 项通过，日志 `.local/tmp/online-full-backend-package.log`。
- [x] 前端补充 Node 测试 **52/52 通过**，`npm run build:prod` 全部门禁和发布检查通过，日志 `.local/tmp/online-frontend-build.log`。
- [x] 正式迁移：130 发布前整库备份 `/data/backups/xueyeceping/20261215_195602_20261215_classroom_security_v1`，执行 `sql/classroom_seat_guard_duplicates_v1.sql` 后回读 5 张表及主键/唯一索引/查询索引；未改动既有业务表。
- [x] 正式发布：130 前后端切至 `releases/20261215_classroom_security_v1`，产品更新 **207 / 1.30.129 / PUBLISHED**，真实教师接口可见；首页、验证码 HTTP 200，无头 Edge 冒烟无 5xx、无页面脚本异常。

## 仍待现场验证

- [ ] 未在真实机房验证机位助手在线/掉线、共用出口、多端登录、换机和跨课失效。
- [ ] 未验证真实 Excel 导入写入、真实双教师 Python 参考答案和隐藏测试点权限、真实教师处理换机与相同文件提醒完整流程。
- [ ] 区域抽测、独立 Python 练习、AIoT、数据实验室未接入本期机位保护，需后续逐模块评估。
- [ ] 本机开发库未另做迁移；本轮未提交 Git、未推送。

详细交接见[交接文档](handoff.md)。

## 2026-12-18 现场问题修复（已发布 1.30.133，前后端，无 DDL）

- [x] 线上只读排查大目湾 505 班（`dept_id=139`、2022 级 5 班、`lesson_id=991207`、机房 `505`）：本节保护开启两次并被教师手动关闭，15 条拦截日志的 `device_id`/`local_ip` 全为空，证据在 `output/seat-guard-505-20261218/`。
- [x] 后端 `ClassroomGuardService.evaluate()` 改为拿不到私网内网 IP 即放行（新增 `ipObserved`），并补 3 项定向测试；`SeatHelperService` 心跳与学生卡片 TTL 放宽到 180 秒，`SeatHelperPairService` 领取结果 TTL 改为 300 秒。
- [x] 后端定向回归 `ClassroomGuardServiceTest`、`SeatHelperPolicyTest`、`SeatHelperLocalClaimTest`、`SeatHelperPairServiceTest`、`ClassroomSeatGuardInterceptorTest` 共 **61 项、0 失败**，日志 `.local/tmp/seat-guard-test.log`。
- [x] 正式发布：130 前后端切至 `releases/20261218_seat_guard_typing_v1`，产品更新 **211 / 1.30.133 / PUBLISHED**，真实教师接口可见；首页、验证码 HTTP 200、首页/JAR 哈希一致、`journalctl` 近 5 分钟 ERROR 0，切换后机位拦截日志 0 条新增。整库备份 `/data/backups/xueyeceping/20261218_113844_20261218_seat_guard_typing_v1`（`database.sql.gz` 76,381,454 B，SHA-256 `8c8650dbb51886ab618f65d3d605702dfa95bb84ada89b9a6d16cbff5291d7a5`），无 DDL，仅执行 `sql/platform_update_1_30_133_20261218.sql`；证据见 `output/release-20261218-seat-guard-typing-130/online-verification.json`。
- [ ] 待现场验证：真实机房“助手离线/没装助手”学生不再被锁；教师总览仍能看到未识别学生。
- [ ] 未做：机位助手客户端心跳健壮性（失败不重试、与取票共用锁、配对期间停发心跳）需重新打包分发；机房改名时离线设备仍留在旧机房名下。
