# 实现设计

## 数据及权限

新增 `biz_extension_class`、`biz_extension_class_member`、`biz_extension_lesson_member`、`biz_extension_plan_member`。课时冻结名单，题单记录发布及后续成员加入时的投放名单，后者补充解决“移出成员导致旧题单学情分母缩水”的要求；不是第二套行政班。

`biz_lesson` 增 `lesson_scope/extension_class_id/lesson_date`，题单增 `plan_scope/extension_class_id`；学生增 `space_pref/space_selected`，默认regular不代表已亲自选过。迁移统一 `sql/extension_class_v1.sql`，不包含任何生产数据迁移或账号冻结。

建班锁学校行串行分配载体，名称及载体唯一索引兜底；成员唯一索引保证单一活跃归属。成员修改、建签到课及签到共享班级锁，签到读当前成员及指派使用当前读；成员写入还锁学生行。移出/归档释放活跃关系，快照不动。

教师服务双重检查角色、当前学校及负责人；学生身份复用studentSs的档案兜底，按登录账号找本人学生档案。拓展题单只允许一个拓展班，创建后不跨空间/换拓展班，避免既有发布版本跟随题单主行变更而越权。

## 接口和页面

- `/business/extension/teacher`：班级、教师候选、成员、学生候选、签到课、dashboard、历史及逐课roster；所有子对象校验归属。
- `/business/extension/student`：context、space、home；签到沿用student-home/checkin。
- Python overview、question、draft、submit携带space，服务端独立验证，不把客户端传入当授权。
- Vue3复用StudentSpaceSwitch与studentSpace store。登录仅在学生跳转时请求context，首次弹窗等待选择；后续按账号偏好跳转。
- ExtensionClassPanel嵌入教师首页和班级管理拓展页签；学生独立extension页，纯Python通过query进入原练习页。
- 常规查询增加scope过滤；不向biz_teacher_class写新拓展班。普通课程设计入口拒绝专用和历史课程。

## 验证环境与回退

仅本机开发。原8080后端JAR占用时使用隔离源码目录打包并另启18080，避免中断原服务。旧本机库缺DATA_LAB快照表，真实Python集成使用隔离验证库，不伪造旧实验快照、不将隔离建表视作旧数据迁移完成。

回退应用保留新增表列及快照；不要整库回灌覆盖开发后产生的数据。本机备份与实际验证记录维护在tasks.md；130无变更。

## 2026-11-17 座位号（1.30.102）

- 数据放在 `biz_extension_class_member.seat_no INT NULL`，不改动 `biz_student.student_no`；拓展班跨年级，前端成员管理和签到只以座位号识别座位。
- `sql/extension_member_seat_no_v1.sql` 幂等增加列，仅给空值回填；按每班最大已有号加 `ROW_NUMBER(join_time, student_id)`，复跑保留现有座位号。
- 添加成员在班级锁内读取 `MAX(seat_no)+1`，已存在成员不占新号，批量按学生ID顺序连续编号。手工改号检查1–999及班内冲突，更新按班级锁序列化；座位号重复由服务校验拒绝，不依赖跨数据库唯一索引。
- 成员查询及签到 roster 均按 `seat_no` 排序；历史签到名单中的已移除/不再活跃成员保留原快照，可能无座位号，不回写历史。

## 2026-11-17 成员管理与签到补人（1.30.101）

- 成员身份展示：`members/roster/candidates` 统一返回 `user_name`（登录账号）、`student_no`、`entry_year/class_code`；服务层用 `AcademicYearUtils.resolveGradeName` 按学校学段与当前学年（7月20日切换）换算 `grade_name`，`class_label` 为“四年级1班”，解析失败回退“年份级班号”。年级换算只用于展示，不写回学籍。
- 显示名：`biz_extension_class_member.display_name` 只作用于拓展班内展示，查询用 `COALESCE(display_name, nick_name)`；`PUT /classes/{id}/members/{sid}/name` 由负责人维护，空串清除回退全局昵称。导入/成员查询同时返回 `original_name`，避免教师误以为是学籍姓名变更。
- Excel 导入：模板列为 姓名/入学年份/班级；服务端按本校+同年级同班缩小范围，再在内存归一化姓名前缀后精确分组；歧义、跨校、停用/删除、已毕业、已在其他拓展班、历史载体账号均逐行报错，不中断整批。成功行复用 `add` 的班级锁与题单投放逻辑。
- 初中/小学班级代码按字符串比较，年级下拉只列当前学段有效入学年份；候选 SQL 在 LIMIT 前应用筛选，避免“筛选后为空”。
- 签到补人：建课时仍冻结 `biz_extension_lesson_member`；`dashboard` 额外返回 `absentMembers`（本班活跃成员减去当前课名单）。`POST /classes/{id}/lessons/{lessonId}/members` 校验课属于本班、学生为本班活跃成员后用 `INSERT IGNORE` 补入，只影响当前课，重复提交返回 `added=0`；历史课不提供补人入口。
- 题单范围：拓展班作为载体参与 `managedClasses` 的目标班级列表，`class_label` 固定“拓展班 · 班名”；教师题单列表支持 `extensionClassId` 过滤，权限仍由 `extensionService.authorized` 二次校验。
