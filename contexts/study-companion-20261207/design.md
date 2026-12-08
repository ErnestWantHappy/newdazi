# 智能学伴平台入口：设计

> 2026-12-07。实现位置与配置方式见下；配置默认关闭，1.30.122 已通过外置配置为大目湾 2022 级 506 班试点启用。

## 总体结构

平台只做三件事：判断“谁在什么场景下可以打开”、给出去凭据的外部地址、在需要时读取学伴当前课堂状态。学伴仍是独立应用，独立域名/端口、独立账号与数据；平台不代理其页面、不共享会话、不合并数据库。

## 后端

### 配置 `companion.*`

`StudyCompanionProperties`（`@ConfigurationProperties(prefix = "companion")`）字段：

| 字段 | 说明 |
| --- | --- |
| `enabled` | 总开关，默认 `false` |
| `deptId` | 唯一试点学校 `dept_id` |
| `previewOrigin` | 备课预览独立实例根地址，只允许 HTTP(S) 根 |
| `classroomOrigin` | 课堂/学生使用实例根地址，只允许 HTTP(S) 根 |
| `academicYear` | 试点学年（平台按 7 月 20 日切学年） |
| `entryYear` / `classCode` | 试点行政班；班号拒绝 50 与演示班 345/456/567/678 |
| `lessons[]` | 已验收映射：`bookCode`、`sectionKey`、`title`、`companionLesson` |

`previewOrigin` 与 `classroomOrigin` 规范化后必须不同。两个地址是否实际指向同一后端，只能在部署时核实。

### 当前正式部署（1.30.122）

- 试点：大目湾实验学校 2022 级 506 班，当前在用学生 44 人；绑定 `lessonId=991204`、五上第 14 课《模型的建立》。
- 教材映射：五上 5a 册已接通 18 个课次；书架只显示有完整映射的 book 5，不再出现无课次的空册。
- 预览实例：`127.0.0.1:8320`，Nginx 入口 3020，独立数据目录；不加载真实 506 学生名单。
- 课堂实例：`127.0.0.1:8321`，Nginx 入口 3021，独立数据目录；506 班 44 名学生可登录。
- 两实例均 active/running、NRestarts 0；平台只按外置配置跳转，不向页面、URL、日志传平台 Token、管理员口令、学生姓名或学号。
- 教师口令不属于架构文档内容，只保存在本机私密文件；任何日志、截图、发布说明均不得回显。

### 服务与探针

- `StudyCompanionService`：目录、预览、看板、学生、课堂五类校验。教材册码只接受小学八册 2026 教材，并校验教材年级与册码一致；映射要求平台课名与配置课名完全一致、目标课号 1–18、且唯一。
- `StudyCompanionProbe`：固定路径访问 `/api/health` 与 `/api/teach-session`；健康缓存 15 秒，课堂状态每次实时读取；拒绝重定向，连接/读取超时各 800 ms，响应体上限 16 KiB。
- 课堂占用判断：学伴返回任何活动课堂即拒绝平台课堂入口；学生入口要求学伴活动课堂的班号、册码、范围和课号与当前平台课匹配。

### 接口

| 接口 | 权限 | 说明 |
| --- | --- | --- |
| `GET /business/companion/catalog` | admin/teacher/researcher | 返回 `preview`、`dashboard`、`books` |
| `GET /business/companion/preview?bookId&sectionKey` | admin/teacher/researcher | 总览/分册/本课预览地址 |
| `GET /business/companion/dashboard` | teacher + `business:teacherClass:list` | 原版看板入口 |
| `GET /business/companion/student?lessonId&open` | `@studentSs.isStudent()` | 默认返回可用性，`open=true` 才返回地址 |
| `GET /business/companion/classroom?lessonId&entryYear&classCode&open` | teacher + 班级权限 | 默认可用性，`open=true` 返回看板地址与核对信息 |

跳转成功日志只记场景、平台用户 ID、学校 ID、班级、课 ID；不输出目标 URL 或外部响应。

## 前端

| 位置 | 组件/文件 | 行为 |
| --- | --- | --- |
| 书架 | `textbook/index.vue` | 顶部“学伴总览/学伴看板”，小学已映射册卡片“学伴” |
| 阅读器 | `textbook/reader.vue` | 教师侧“智能学伴”下拉：本课备课预览/本册导航/学伴看板；学生侧不显示不请求 |
| 学生首页 | `student/index.vue` + `ClassEntry.vue` | 电子教材旁“本课学伴”；抽测、无教材、非日常模式隐藏 |
| 课堂监控 | `classroomDesktop/index.vue` + `ClassEntry.vue` | 工具栏“学伴上课”；历史只读、加载失败隐藏 |

`useCompanionCatalog` 在用户、学校、角色或页面启用条件变化时清空旧权限并取消在途请求。`useCompanionEntry` 在点击事件内同步打开 `about:blank`，清除 `opener`、写入 `no-referrer`，异步校验成功后才导航；失败关闭标签并提示。课堂场景先显示后端核对的班级和课次，由教师确认后打开看板。

## 安全边界

- 平台生成的 URL 不含任何账号、口令、Token、学生姓名或学号。
- 学生进入学伴仍走原版正常身份流程；一期不做单点登录。
- 平台不自动开关课堂，也不存在跨系统原子锁；原版里独立发生的操作平台无法拦截。
- 原版按来源 IP 识别座位的限制未修改；NAT 或反向代理需现场核验。
- 回滚边界：代码回滚、移除外置 `companion` 配置、关闭 3020/3021 是三个独立动作。`disable-platform` 只负责第二步；它不回滚代码、不整库回灌、不关闭外部实例。

## 测试

- `StudyCompanionServiceTest` 10 项：独立预览实例、映射唯一与课名变化、默认关闭/跨校、教师任教与历史课、课堂占用、学生班课匹配、抽测与保留座位号、过期学年、非法/同源地址。
- `StudyCompanionProbeTest` 2 项：健康缓存与课堂实时读取、拒绝重定向和畸形响应。
- 后端学伴与区域抽测专项 63 项、`ruoyi-business` 全量 1238 项通过；前端生产构建通过。
- 本机夹具：四处入口、抽测/禁用/离线/占用/历史边界、1366×768 截图。
- 正式站真实浏览器：书架仅 book 5 显示 1 个学伴按钮；阅读器打开 3020 本课预览；课堂监控打开 3021 教师页并登录成功；页面脚本异常 0、5xx 0。
- 双实例隔离：预览与课堂可并行独立开课；课堂实例占用时平台拒绝重复进入，清理后活动课堂为空。
