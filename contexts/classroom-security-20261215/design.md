# 设计与当前边界

## Python 题目与改密审计

- 题库共享沿用 `biz_question.is_public`，规范为 `Y` 或 `N`。单题新增默认公开，编辑旧题不覆盖原值；导入按表格、整批公开或整批私有选择，预检统计公开/私有数量，预检内容变更后需重新确认。课程和练习题单新增引用按数据库题目校验，既有引用保留；题库共享与学生可见题面、隐藏测试点互相独立。
- Python 题单选题目列表查询一并返回 `inputDescription`、`outputDescription`；参考答案对所有 teacher/researcher/admin 角色开放，学生等非教学角色仍被裁剪。隐藏测试点仍只对题目创建者或管理员开放，预览接口只返回公开样例。
- `PythonQuestionPreviewDialog` 统一用于题库工作台、Python 题单选题和课程设计器：显示题干、输入输出说明、学生起始代码、正确答案/参考代码和测试样例。题单选题表格内直接显示正确答案与输入输出摘要，点击“查看答案/样例”打开完整预览。
- 自助改密以本次请求的登录会话、设备和学生关联为证据，再按学校、班级、机房、设备反查唯一常用机位，核对说明写入原审计 `reason`。教师重置只记教师请求来源。风险提醒只按核验后的机位聚合成功自助改密，共用出口 IP 仅保留排障明细；旧 IP 事件不删除，界面标为“仅供参考”。

## B 本节机位保护

- 新增 `ClassroomSecurityMapper`、`ClassroomGuardService`、`ClassroomGuardController` 和教师/学生界面。授权只来自教师对当前普通课显式确认的冻结名单，不使用最近登录、在线状态或长期常用机位自动放行。
- 教师确认时必须与机位助手实时名单逐项匹配学生、设备、机房和内网 IPv4；同一设备或内网 IP 只能授权一名学生。授权按 `(lesson, dept, entryYear, classCode)` 隔离，课程不再是本班当前课或保护关闭时自动失效，不拦截后续学习。
- 确认、关闭、总览、申请、日志和相同文件核实统一通过 `requireManageableLessonClassDept` 校验：只允许管理员或 `biz_teacher_class` 中的本班管理教师操作，课程创建者不能仅凭创建关系代管其他班级。
- 保护有效性必须同时满足教师已确认且 `confirmedAt` 不早于当前指派的 `assignTime`；缺 `confirmedAt` 的异常历史数据按未开启处理，课次推进或重新指派后旧确认自动失效。审批换机时先锁当前指派、再锁申请行，并在批准前复核实时机位助手名单、设备、机房和内网 IP，拒绝同设备或同内网 IP 重复授权。
- 新表尚未迁移时按“保护未开启”降级：学生入口和待处理申请查询不阻断正常教学，总览授权、申请、日志列表按空列表返回；教师主动确认、关闭、提交申请遇到缺表返回可读的迁移提示，拦截日志写入失败只记告警、不影响业务判断。
- 学生换机申请保存申请时设备快照；教师只可处理当前课的本班申请。批准后把该生授权设备更新为申请设备，旧设备立即失效；已授权给其他学生的设备不能重复批准。被拦截只抛业务码 423 并记录，不修改答案和成绩。
- 统一校验入口为 `assertAllowed(student, lessonId, action, resourceHint)`。首期已接入：理论交卷、普通操作题作品上传/提交/删除及通过 `ResourceAccessService` 的读取预览/下载、Python 编程题作答与提交、画程题草稿/提交、电子导学单与附件、历史成绩、错题、学生自助改密。
- **2026-12-17 全链路锁死补强（本机已完成、待发布）**：
  - 后端：`ClassroomGuardService.stateForCurrentLesson` 与 `GET /business/classroom-guard/student/status`（`lessonId` 可选）统一服务路由级锁定检查；`SysProfileController` 为学生修改个人资料、上传头像接入 `assertCurrentLessonAllowed(..., "PROFILE", ...)`，且学生自助改密被机位保护拒绝时保留 `423` 业务码（不再吞为 `500`）；新增 `ClassroomSeatGuardInterceptor`（`ClassroomSeatGuardWebConfig`）在不改原 Service 构造签名下拦截学生访问独立 Python 练习、拓展课（`space`/`home`，放行登录选空间 `context`）、数据分析实验、物联实验、在线协作、电子教材、智能学伴、打字实时榜与学生实验工具；明确放行区域抽测、机位助手认领/状态/下载、机位保护状态/换机申请及退出登录。
  - 前端：`student/index.vue` 在 `seatGuardBlocked` 或 `accessCheckFailed` 状态下隐藏顶部业务按钮、空间切换、导学单切换和含「修改密码」的下拉菜单，改为只读学生姓名 + 独立「退出登录」按钮并保留只读 `<student-seat-helper />`；进入锁定态立即关闭所有业务弹窗与导学单，移除 `fetchData` 请求前的提前解锁重置以消除闪烁，并监听机位助手认领签名变化自动静默重检以消除首页与顶部机位不一致竞态；新增 `studentSeatGuard` Pinia store / 纯工具、`permission.js` 拦截直接跳转非抽测 `/student/*` 子路由，`StudentLayout.vue` 全局监听 `seat-guard-blocked` 事件立即标记锁定并跳回 `/student/index`（始终豁免 `/student/county-exam*`）。
- **2026-12-18 现场问题修复（本机已改、待发布）**：大目湾 505 班实测 15 条拦截日志的 `device_id`/`local_ip` 全为空，证明学生是被“拿不到机位快照”锁死，而不是坐错了电脑；未装助手的学生没有任何自救入口（换机申请、教师确认、批准三条路都要求必须有在线设备）。
  - `ClassroomGuardService.evaluate()` 改为**只有本机助手能报出私网内网 IPv4 时才按冻结名单比对设备**；没装助手、助手离线或报不出内网 IP（网页显示“获取中”）的学生一律放行，`stateForStudent` 增加 `ipObserved` 字段供界面区分。放行不写拦截日志，教师总览仍能按 `UNIDENTIFIED` 看到未识别学生。
  - 已知代价：学生可通过退出机位助手绕过本节锁定；锁定边界由“登录会话必须绑到授权设备”放宽为“能证明内网 IP 时才锁定”。
  - `SeatHelperService` 心跳 `live:` TTL 75→180 秒、学生机位卡片 `student:` TTL 90→180 秒；`SeatHelperPairService` 领取结果 `pair-result:` TTL 120→300 秒（不短于配对有效期），修复“服务端已轮换密钥、助手没领到结果就永久失联，只能人工重新关联”。
  - 客户端 `clients/seat-helper/SeatHelper.cs` 未改：心跳先推进计时、失败不重试、与取票共用 `Busy` 锁、配对期间停发心跳等问题仍在，需重新打包分发才能根治。

## 学生密码保持原逻辑

- 学生新增、Excel 导入、教师重置、拓展班成员重置全部恢复为系统原有统一密码 `123456`。不保存首次改密状态，不生成逐生临时密码，不返回一次性密码列表。
- 不注册首次改密拦截器，不返回 `passwordResetRequired` 标记，不挂载强制改密弹窗；学生正常进入课堂，不因密码状态被拦截。保留原有班级“密码锁定”、学生自愿改密和自助改密审计。
- `sysLoginController`、`SysProfileController` 与前端用户 store 不再携带强制改密字段；数据库迁移不创建 `biz_student_credential`。

## E2 相同作业文件提醒

- `PracticalDuplicateService` 复用附件已保存的 `sha256`，只在同校、班级、课程、题目范围内聚合，至少两名不同学生命中同一摘要才形成提示组；不读取或上传新哈希，不自动扣分。
- 教师批改页仅对当前文件题展示未核实组，可打开涉及学生作品；`biz_practical_duplicate_ack` 按范围与摘要记录已核实，刷新后继续静默该组。标记已核实只允许本班管理教师或管理员，且落库前重新确认当前确实存在至少两名学生的重复组；加载失败只显示静默提示，不阻断正常批改。

## 教研活动分页

- 根因是控制器先 `PageHelper.startPage`，服务层随后的主题可读校验执行了数据库查询，分页参数被该查询消耗，第 2 页实际查询成第 2 页主题。
- 修复为控制器仅校验并传入页码/页大小，服务层在主题存在性和权限校验完成后、真正查询留言前再开启分页；公开分享分页逻辑保持原样。分页查询统一放在 `try/finally` 中调用 `PageHelper.clearPage()`，控制器其他分页入口也同样清理线程变量，避免查询异常后串污染同线程后续请求。新增回归测试覆盖第 2 页和异常清理。

## SQL 迁移与一致性

- 新增迁移 `sql/classroom_seat_guard_duplicates_v1.sql` 只创建 5 张独立表，统一 `utf8mb4_general_ci`，主键、设备唯一索引、内网 IP 唯一索引和班级查询索引与 Mapper 字段一致。
- 授权表的内网 IP 唯一索引支持幂等补建；执行前须检查已有表中是否存在重复的非空 `local_ip`。130 已于 2026-12-15 备份后执行该迁移并回读 5 张表与索引，本地开发库未另做迁移。
