# 设计方案

## 一、课堂监控身份

- 新增前端纯函数 `RuoYi-Vue3/src/views/business/classroomDesktop/studentIdentity.js`：
  - `studentNumberText()`：去空白后返回学号，空值返回“学号未登记”。
  - `studentMachineLabel()`：仅返回可展示的机位名/期望机位，不再回退成学号。
  - `studentIpText()`：只返回 IP 辅助文本，回环地址显示“本机”。
  - `studentMetaItems()`：合并机位与 IP，供卡片第二行小字渲染。
- `classroomDesktop/index.vue` 的普通视图和分组视图统一改成“第一行学号 + 姓名，第二行机位/IP”。原 `.seat-badge` 和顶部 IP 标签移除，新增 `.student-no-badge`、`.student-card-meta` 样式。
- 后端课堂桌面响应已有 `studentNo`、机位观察和 IP，未改接口。

## 二、拓展课 Python 学情

### 入口

- `ExtensionClassPanel/index.vue` 操作行新增“Python 学情”，跳转：

  `/python-practice?extensionClassId=<id>&analytics=1`

- `pythonPractice/index.vue` 加载完成后按 `analytics=1` 自动查找该拓展班已发布题单：
  - 只有一份：直接打开对应题单并加载学情。
  - 多份：弹窗选择题单。
  - 没有已发布题单：提示后清理临时查询参数。

### 接口

- 原有汇总接口：

  `GET /business/python-practice/teacher/analytics?planVersionId=&entryYear=&classCode=`

- 新增个人明细接口：

  `GET /business/python-practice/teacher/analytics/student?planVersionId=&entryYear=&classCode=&studentId=`

- 两个接口都沿用 `business:pythonPractice:analytics` 权限。汇总接口由服务端重新校验题单所属学校、班级/拓展班管理权和题单目标班级；个人接口只允许查询该题单目标班级内的学生。

### 返回字段

- 学生身份：`student_no`、`student_name`、`user_name`、真实行政班 `class_label`、题单班级 `plan_entry_year/plan_class_code`、当前拓展课 `seat_no`。
- 汇总：目标学生、已开始、当前全部完成、曾经全部完成、完成率、正式提交次数、人均通过题数。
- 题目：题号、标题、难度、知识点、`practical_mode`、尝试/通过/未通过/判题中人数、提交次数、通过率、常见未通过原因。
- 单元格：学生和题目唯一索引、最近状态、最近分数、最好分、提交次数、测试点通过数、最近提交时间、是否尝试、是否曾通过、是否最近完成。
- 个人明细：最多 5 条正式提交；数据分析实验没有 Python 提交行时，用当前实验提交时间、分数和状态补一条只读记录，不改成绩事实。

### 前端展示

`PythonAnalyticsDrawer.vue` 提供：

- 汇总卡片；
- 学生完成状态环图；
- 每题通过率、完成题数分布、知识点通过率；
- 近 14 天正式提交/通过趋势；
- 学生 × 题目矩阵（学生列固定、题目按题号排序）；
- 学生明细和薄弱题目；
- 点击学生或矩阵格进入个人明细，查看逐题状态、分数、测试点和最近提交。

## 三、题单移除题目

`PythonPracticeService.removeQuestion()` 原逻辑只删除题单关联，不删除历史数据，因此保留该服务端行为。前端增加二次确认，文案明确“当前学情不再显示该题，历史提交和进度仍保留”，避免教师误以为删除成绩。

> 2026-12-02 审查更正：移除通过 `ensureEditableVersion` 落在**草稿版本**，需重新发布才生效；学情固定查询 `published_version_id`，`publish()` 不迁移旧版进度。因此重新发布前学情仍含被移除题，重新发布后学情按新版本统计（旧版进度保留在库中但不显示）。确认文案已改为如实说明该机制。学情是否改为按 `plan_id` 聚合历史版本进度，待用户决策。

## 四、题库引用

- 新增 `QuestionReferenceService` 和：

  `POST /business/question/{questionId}/reference`

- 接口要求 `business:question:add`；服务端再次校验原题类型、可见性和归属。
- 新题通过原有 `insertBizQuestion()` 创建，创建者、题目 ID 和统计字段由当前请求重新生成，默认 `is_public='N'`。
- Python：
  - 当前用户自己的题/管理员：复制配置、参考代码和全部测试点。
  - 他人公开题：只复制公开测试点，参考代码置空；新配置状态为 `DRAFT`，提示引用者补题、补隐藏测试点并重新验题。
  - `biz_question.analysis` 与参考答案同级保护（见 `QuestionReferenceAnswerPolicy`），他人公开题同样不复制。
  - Python 引用题不带年级/学期/课次：题库更新 Python 题时强制清空这三列，带上会造成“看得到、一保存就没”。
  - 测试点重新从 1 连续编号，不沿用原题 ID。
- 画程：
  - 复制基础图和标准答案。
  - 他人公开题重新生成评分规则，编辑权限恢复默认。
  - 用现有规范化和结构检查后再写入新配置；原题配置不更新。
- 前端新增“引用”按钮，仅对可复制的 Python/画程题、有 `business:question:add` 且原题公开或归当前用户的卡片显示；成功后刷新列表并打开返回的新 `questionId`，不会误打开原题。

## 五、边界与风险

- 无 DDL；没有新增表、字段或配置。
- 不改变课程成绩、Python 课程判题、题单发布、提交或快照逻辑。
- 当前扩展班座位号只代表“现在”的成员表；学生移出拓展班后，历史题单可能没有座位号，不能伪造历史值。
- 隐藏测试点和参考代码不通过引用接口泄露给其他教师；公开预览仍沿用原有只读预览权限。
- 课堂监控、题库引用和普通题单学情可只读验证；拓展课真实入口需要已有拓展班和已发布题单数据，当前本机数据库没有可验收的拓展班数据，标为【待验证】。
