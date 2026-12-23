# 课程班级题目绑定：任务与验证

> 状态：本机修复完成，尚未正式迁移，尚未正式发布（2026-12-23）。

## 阶段收口（6 项）

- **已完成内容**：修复换题后历史班作业不可见，并补齐读取、写入、权限、并发、删题保护和存量迁移。
- **已修改文件**：新增班级绑定领域/Mapper/服务与迁移 SQL；调整后端读写链路、Mapper XML 和受影响测试；同步专题、核心上下文及数据/业务/部署/索引文档。
- **技术决策**：课程关系继续作模板，班级按稳定键保存题集；有证据即锁定，未开始班跟随模板，当前有作答班禁止直接换题。
- **测试结果**：`ruoyi-business` 全量 1333 项（0 失败、0 错误、4 跳过）、`ruoyi-admin` 53 项（0 失败、0 错误、2 跳过）、复核后定向回归 168 项、隔离库迁移与回滚演练、前端 14 项、前后端构建和课程 236 页面验收通过。
- **未解决问题**：同题内容后续修改未版本化、题先创建后加入课程的存量时间难精确还原、转班历史归属受现有答案字段限制；正式迁移和发布未做。
- **下一阶段任务**：用户确认发布窗口后隔离制品，备份并前检 130，执行迁移、后检、切换和线上验收；失败按发布前备份与应用回退边界收口。

## 已完成

- 新增 `biz_lesson_class_question`、`biz_lesson_class_question_migration` 和幂等迁移脚本 `sql/lesson_class_question_binding_v1.sql`。
- 实现班级稳定绑定服务：模板复制、证据锁定、历史班保留、未开始班跟随、当前已作答班换题拦截。
- 课程保存、学生取题与交卷、文件作品、画程、Python、理论/打字、任务状态、批改、AI、期限、成绩历史、导出、分组和重做链路接入班级绑定。
- 题目删除保护增加班级绑定引用检查，模板移除题目不再删除历史班绑定或在线答案。
- 教师批改页对已从当前模板移除、但仍属于班级绑定的题目标注“（历史题）”。
- 独立复核后补齐 P0/P1/P2 收口修复：
  - `LessonClassQuestionBindingService.ensureBinding` 增加已锁定无锁快路径与只读事务保护，避免学情只读事务触发 Error 1792 与上课并发单行锁阻塞；`countClassEvidence` 补充画程与 Python 草稿证据；`prepareQuestionChange` 统一 `effectiveEvidence` 判断、保护历史旧题集不被元信息误改、无证据解除班只清不插。
  - `sql/lesson_class_question_binding_v1.sql` 增加 `EXIT HANDLER` 异常回滚、修正 `biz_lesson_assignment` 唯一索引查重维度、过滤已删题、保留指派后新建且已有作答的模板题、隔离归档冲突行并补充草稿锁定证据，在隔离临时库完成两次幂等执行与冲突回滚演练。
  - 修复 `selectPracticalQuestionForStudent` 遗漏 `question_type = 'practical'` 过滤及空分值归档兼容快照、`QuestionImageService`/`ResourceAccessMapper` 历史绑定资源鉴权、`BizLessonServiceImpl.saveLessonDetails` 管理员/调岗创建者沿用课程原 `deptId`、以及 `TeachingSupervisionMapper`/`LoginPreviewMapper`/控制器 `classCode` 规范化/画程删题依赖保护。
- 本机数据库完成连续两次迁移并复核计数稳定。

## 本机迁移与备份

- 初始整库备份：`backups/20261223_102513_local_before_lesson_class_binding_v1/xueyeceping_server_20260729_before.sql`，108,245,984 字节，SHA-256 `2A942DA9CFB587F804035FC4D467F0FB1757E980EDA750F0080E754EBCC0FF74`。
- 加固重跑前备份：`backups/20261223_103931_local_before_lesson_binding_harden/xueyeceping_server_20260729_before.sql`，109,113,567 字节，SHA-256 `5F46BA644DCCF8F5196E38AF388CE0B3EA23921FA4540F9FC96CB1FBD9723265`。
- 第 1 次执行：绑定 5483 行，覆盖 225 课，锁定 5146 行，可跟随 337 行。
- 第 2 次执行：绑定 5483 行，覆盖 225 课，锁定 5146 行，可跟随 337 行；完成标记 891 条，未重复追加。
- 班号一致性与并发/删除保护加固后再次执行：退出码 0，绑定 5483 行、覆盖 225 课、锁定 5146 行、可跟随 337 行；结果稳定，日志 `.local/tmp/lesson-binding-migration-harden.log`。
- 最终迁移补充源表班号规范与重复前检：本机统一 126 名学生、3 条教师班级记录，四张源表非规范班号均为 0；再次执行退出码 0、全部计数稳定，日志 `.local/tmp/lesson-binding-migration-normalized.log`。
- 迁移只恢复 `lesson_question_removed` 归档并保留原归档；合并 scope 与遗留 assignment，统一班号。

## 自动化验证

- 后端受影响回归 185 项：0 失败、0 错误、0 跳过，日志 `.local/tmp/binding-final-regression-2.log`。
- 复核后定向回归 168 项：0 失败、0 错误、0 跳过，日志 `.local/tmp/binding-audit-fix-targeted.log`。
- 最终 `ruoyi-business` 全量 1333 项（0 失败、0 错误、4 跳过）、`ruoyi-admin` 53 项（0 失败、0 错误、2 跳过），`mvn -pl ruoyi-admin -am clean package` 通过，日志 `.local/tmp/binding-audit-fix-package.log`；本机制品 `ruoyi-admin.jar` 108,534,362 字节，SHA-256 `4BC3322DBDF883EE722846AAE7E8F747C5F435E7B97A3954563F314D5A7BCB37`。
- 教师批改前端 14/14 通过，日志 `.local/tmp/grading-refresh-test.log`；`npm run build:prod` 通过，日志 `.local/tmp/frontend-build-binding.log`。
- `mvn -pl ruoyi-admin -am clean package` 通过，日志 `.local/tmp/binding-package-clean.log`。

## 浏览器验收

环境：本机前端 `18081`、后端 `18080`；路由 `/business/teacher/grading?lessonId=236&classCode=4`。

- 操作题接口仍返回历史题 1280，`historical=true`。
- 页面题目标识显示“六年级期末考试（历史题）”。
- 已交 40/44，未交 4；已批 40/40；名单 44 人；“暂无提交”文案 0 处。
- JavaScript 错误 0，失败请求 0。
- 证据：`output/playwright/lesson-class-binding-20261223/result.json`、`historical-class-grading.png`。

## 风险与未完成

- 尚未在正式库执行迁移，未发布 130，未做线上教师、学生和真实课堂验收。
- 迁移对“题先创建、后加入课程”只能按创建时间和首次指派时间保守还原。
- 同一题后续修改题干、选项、答案、评分项或 Python 测试点不受本专题保护。
- 转班学生因答案缺少提交时班级字段，旧班归属仍受现有模型限制。
- 本机工作区混有其它功能改动；正式发布必须隔离本专题前后端制品、SQL 和配置，不能整包带走无关修改。

## 下一步

1. 由用户确认正式发布窗口与范围，核对工作区差异并生成隔离制品。
2. 对 130 只读前检：结构与涉及课程、班级、归档、锁定证据数量。
3. 完成正式整库备份、SHA-256 核验，执行 `sql/lesson_class_question_binding_v1.sql` 并复跑核验稳定。
4. 迁移后切换配套后端与前端，按换题历史班、未开始班、当前已作答班阻断和权限边界验收。
5. 成功后登记发布日志和 `PUBLISHED` 产品更新；失败时按保留新表数据、恢复旧版应用的方式评估回退。

