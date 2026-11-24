# 教学资源库选题与课程时长：设计（2026-11-16，已随1.30.102上线）

## 1. 流程图参考答案只读预览

沿用 `GET /business/flowchart/question/{questionId}/preview`，响应增加 `answerJson`：

```json
{ "questionId": 1, "schemaVersion": "1.0", "starterJson": "...", "answerJson": "...", "configReady": true }
```

- 权限顺序：接口原有 `business:question:query/edit` → 服务端确认 `admin/teacher/researcher` 身份 → 原“公开题或本人题”校验。
- 身份采用 `PermissionService.hasAnyRoles` 正向判断，并核对传入用户与当前登录用户一致；不使用 `studentSs` 否定式判断，避免无学生角色的历史账号绕过。
- 不返回 `rulesJson`、`permissionsJson`、`configRevision`；`teacherConfig`、`saveTeacherConfig` 的创建者/管理员归属校验保持。
- 前端 `FlowchartQuestionPreviewDialog` 不再接收 `canReadAnswer`，统一调用只读预览接口；题库页与课程设计器都按服务端结果渲染。旧提示“仅题目创建者或管理员可查看参考答案图”移除，无答案时显示“尚未设置参考答案图”。

## 2. 资源库题目归属列

`lesson/designer.vue` 资源库表格新增「年级/学期/课次」列：

- 年级、学期使用页面已加载的 `biz_grade`、`biz_semester` 字典转成中文，课次显示“第N课”。
- 空值显示“年级未设置/学期未设置/课次未设置”，不写回题目。
- 列表接口本就返回 `grade/semester/lessonNum`，无后端或 SQL 改动。

## 3. 课程级打字时长覆盖

题库原表 `biz_question.typing_duration` 是题目默认值，不能由共享课程修改。新增课程关联列：

```sql
ALTER TABLE biz_lesson_question
  ADD COLUMN typing_duration_override INT NULL DEFAULT NULL
  COMMENT '本课程打字时长覆盖（分钟），空值沿用题库';
```

- 保存课程：删除原“他人题改时长报错、本人题/管理员写回原题”的分支，统一写覆盖列。
- 提交值与题库一致且无旧覆盖时不落覆盖；为空表示继续跟随题库。
- 旧客户端未提交时长时保留旧覆盖，避免全量重建关联造成静默丢失。
- 范围 1–30 分钟，与设计器输入一致；非打字题清除残留覆盖。
- 查询：`selectDetailsByLessonId` 对打字题使用 `COALESCE(lq.typing_duration_override, q.typing_duration) AS typing_duration`。教师课程设计、学生首页取题、交卷评分和批改共用该查询，因此看到并消费同一有效时长。
- 批量插入显式 `jdbcType=INTEGER`，避免空覆盖在部分 MySQL 驱动上绑定异常。

## 4. 页面文案

课程设计已选题目中，打字时长输入框旁增加“仅本课程生效”，明确不会修改题库原题。

## 5. 未改动

区域抽测仍使用自己试卷表的时长快照；Python 题单、独立刷题、学习分析与成绩查询不读取本列。
