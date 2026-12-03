# 实施与验证记录

> 状态：已随 1.30.114 于 2026-12-03 18:24 上线 130（release `20261203_classroom_analytics_score_v1`，产品更新 192/PUBLISHED）；源码未提交 Git。发布证据与回退见 `contexts/RELEASE_LOG.md`  
> 日期：2026-12-02

## 已完成

- [x] 课堂监控学号优先、去掉 `#`，机位/IP 移到第二行小字。
- [x] 拓展课操作行增加“Python 学情”入口。
- [x] Python 学情汇总、逐题矩阵、个人明细、最近正式提交和多组图表。
- [x] 拓展课学生显示登录账号、真实年级班级和当前座位号。
- [x] 题单移除题目增加历史数据保留提示；服务端仍只解除关联。
- [x] Python/画程题库“引用”服务与前端按钮。
- [x] 公开 Python 题隐藏测试点/参考代码隔离；自己的题完整复制。
- [x] 画程基础图/标准答案复制、规则重新生成和默认权限。
- [x] 引用测试题清理，原题 1882/2012 保持存在。

## 验证证据

### 后端

- 定向测试 20/20 通过：

  ```powershell
  mvn -pl ruoyi-business -am test `
    "-Dtest=PythonPracticeMapperScopeTest,QuestionReferenceServiceTest,ProgrammingSubmissionServiceTest" `
    "-Dsurefire.failIfNoSpecifiedTests=false" `
    "-DforkCount=0"
  ```

- `mvn -pl ruoyi-admin -am clean package -DskipTests` 成功；生成 `ruoyi-admin.jar`，大小 `108,391,044` 字节。
- 最新 JAR 启动于本机 `18080`（未使用生产端口），健康端点要求认证，说明应用正常启动。

### 真实本地接口

- `GET /business/python-practice/teacher/analytics?planVersionId=1&entryYear=2020&classCode=1` 返回 200：
  - 目标学生 42；
  - 已开始 1；
  - 当前全部完成 1；
  - 正式提交 1；
  - 学生陈芳怡学号 1，`latest_completed_count=1`；
  - 题 999901 `practical_mode=DATA_LAB`，单元格 `SCORED`、95 分、`completed=true`。
- `GET /business/python-practice/teacher/analytics/student?...&studentId=234` 返回 200：
  - 最近提交 1 条；
  - 分数 95；
  - 提交时间 `2026-09-21 12:28:22`。
- `POST /business/question/1882/reference` 返回 200，生成 Python 新题 `1000284`：
  - `copyMode=FULL`；
  - 创建者 104，`is_public=N`；
  - 配置状态 `DRAFT`，6 个测试点，原题 6 个测试点不变。
- `POST /business/question/2012/reference` 返回 200，生成画程新题 `1000285`：
  - `copyMode=FULL`；
  - 基础图 1174 字符、标准答案 1512 字符、规则 1861 字符；
  - 原题画程配置仍存在。
- 上述两条测试新题及其 Python/画程配置已按精确 ID 清理；复核最大题目 ID 为 `1000001`，无残留测试行。

### 前端

- `npm run test:seat-helper`：13/13 通过（课堂身份）。
- `npm run test:python-analytics`：8/8 通过。
- `npm run test:question-workbench`：34/34 通过。
- 之前的 `npm run build:prod` 成功，包含登录 9/9、课堂身份 13/13、题库工作台 34/34、Python 学情 8/8、Python 运行器 24/24、教材 12/12，前端发布检查通过。
- `git diff --check` 无空白错误。

### 浏览器验收

- 课堂监控普通视图：`/business/classroom-desktop?entryYear=2021&classCode=5` 实际加载 43 名学生；第一张卡片学号为 `1`，页面不再出现 `#`。
- 带机位/IP 的课堂卡片：用浏览器临时拦截接口注入 `A03` 和 `10.52.1.23`（不改数据库），第一行仍为“1 陈哲宇”，第二行小字为“A03 / 内网 IP：10.52.1.23”。
- 普通题单学情：本机 `planId=1` 的 2020 届班级被服务端按“当前在校班级”过滤，浏览器验收只在网络响应中补入 `2020级1班`，随后调用真实学情接口；抽屉成功显示身份、学生×题目矩阵、每题通过率和学生明细，点击陈芳怡后能看到 95 分最近提交。
- 移除题目：设计器点击“移除”后出现“历史提交、进度和测试点结果仍会保留”的确认提示；点击取消后设计器仍在，未写库。
- 题库引用：真实调用 `POST /business/question/{id}/reference` 生成新题 `1000286`，返回 `copyMode=FULL`，前端打开新题编辑器；随后按精确 ID 删除，题目、Python 配置、测试点和画程配置均为 0，最大题号回到 `1000001`。
- 浏览器控制台仅有既有头像图片 404，对应 `/dev-api/profile/avatar/...`，不是本轮接口或页面脚本错误。

## 仍未验证

- 【待验证】本机 `biz_extension_class` 没有真实拓展班数据，无法在浏览器完成“拓展课成员管理 → Python 学情”真实入口验收。
- 【待验证】真实机位助手上报的内网 IP、分组视图和真实 45/50 人课堂尚未验收；课堂普通视图和模拟 IP 已验。
- 【待验证】引用接口的“其他教师公开题只复制公开测试点”由 `QuestionReferenceServiceTest` 覆盖；本机没有其他教师公开 Python/画程题，未做真实跨账号数据验收。
- 【待确认】2020 届普通题单在“查看学情”时没有目标班级，是服务端“只展示当前在校班级”的既有口径；本轮没有为历史届改业务规则。

## 2026-12-02 独立审查与修复

独立只读审查（两名子代理分别深挖学情后端与引用服务，主线程核验前端）发现 5 项并已修复，全部为代码证实：

| # | 问题 | 修复 | 文件 |
|---|---|---|---|
| P1 | 薄弱题“常见问题”对真实判题码一律显示“未做”，`JUDGING` 被误计为失败原因 | `statusLabel` 补齐 8 个判题码中文映射；`JUDGING` 排除出 failureCounts | `PythonPracticeService.java` |
| P2 | 移除确认文案“当前学情将不再显示该题”与版本模型不符（移除落草稿，需重发生效；重发后其他题进度也从学情消失） | 改为方案 a：文案如实说明版本机制。学情按 `plan_id` 聚合历史版本进度（方案 b）涉及业务规则，待用户决策 | `pythonPractice/index.vue` |
| P2 | 他人公开 Python 题引用时 `analysis` 被复制，与既有 `QuestionReferenceAnswerPolicy` 脱敏策略不一致 | `analysis` 随 `sensitiveCopy` 隔离 | `QuestionReferenceService.java` |
| P3 | 每题通过率用“曾通过”、知识点通过率用“最近通过”，两图数字可不一致 | 知识点图改用“曾通过” | `PythonPracticeService.java` |
| P3 | 学情 `practical_mode` 看 `dl AND dlc`，学生侧只看 `dl`，脏数据可误判 DATA_LAB | 学情统一只看 `biz_data_lab_snapshot`；顺带把题目比率分母校准为矩阵学生数 | `PythonPracticeMapper.xml`、`PythonPracticeService.java` |
| P3 | Python 引用题复制年级/学期/课次，但编辑保存即被清空 | PYTHON 模式不复制三字段，画程保留 | `QuestionReferenceService.java` |

新增 `PythonPracticeAnalyticsTest`（6 项）固定 `analyticsCell` 状态机、常见问题、知识点口径、学生越权与最近提交过滤——此前该核心函数无单测；`QuestionReferenceServiceTest` 补 `analysis`/年级学期/画程保留断言。

修复后验证：后端定向 **13/13**（学情 6 + 引用 6 + SQL 文本 1）；前端 **55/55**；`mvn -pl ruoyi-admin -am clean package -DskipTests` 成功（JAR 108,391,148 B）；`git diff --check` 无空白错误。**未重做浏览器验收**（改动仅后端口径与一处确认文案）。

审查未发现问题的点：课堂身份纯函数与两视图模板、拓展课入口三分支与权限链、学情身份对应（账号=`sys_user.user_name`、班级=`biz_student`、座位=当前成员表）、`submit_count` 只计 SUBMIT、`removeQuestion` 只删关联、引用权限三层一致与新题默认私有、参考代码（=`biz_question.answer`）隔离、画程规则重建与事务回滚。

仍待决策：学情是否按 `plan_id` 聚合所有已发布版本进度（方案 b）。

## 下一步

1. 在具备真实拓展班和已发布 Python 题单的环境做浏览器验收。
2. 在真实机位助手和分组课堂环境补验 IP、分组视图和窄屏。
3. 用户确认后，按项目发布流程做目标环境备份、发布检查、前后端发布和产品更新登记。
4. 发布前重新核对工作区只包含本轮相关文件，不要把其他会话未提交改动带入制品。
