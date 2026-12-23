# 数据模型与迁移约定

2026-12-23 班级题集绑定（本机完成，未正式发布）：`sql/lesson_class_question_binding_v1.sql` 新增 `biz_lesson_class_question`，按 `(lesson_id, dept_id, entry_year, class_code, question_id)` 唯一保存班级题目、课程分值、顺序、打字时长覆盖、锁定时间与来源；`biz_lesson_class_question_migration` 按同班级键记录存量回填完成标记，模板后续变化时重跑脚本不追加新题。迁移同时把学生、教师班级、指派和班级范围的历史班号规范为同一键值，规范化后若出现重复关系就回滚。`biz_lesson_question` 继续表示课程设计模板，不再单独作为已有作答班级的在线资格边界。迁移只恢复 `lesson_question_removed` 归档；原归档及批次元数据保留，并补记恢复时间和批次。两张表均须先迁移并回读，再切换后端。详见[班级题集绑定设计](../../contexts/lesson-class-question-binding-20261223/design.md)。

2026-12-16 [教师安全手机号迁移](../../sql/teacher_security_mobile_v1.sql) 为 sys_user 增加可空的 security_mobile、security_mobile_verified_at 和单列唯一索引 uk_user_security_mobile。普通 phonenumber 不参与找回。安全字段仅专用查询访问，解绑清空两列，不回填历史数据。130 已于 1.30.130 执行并回读列与索引一致。

2026-12-15 正式 1.30.129 复用 `biz_question.is_public`、现有密码表和 `biz_programming_question_config`；迁移 `sql/classroom_seat_guard_duplicates_v1.sql` 仅新增 5 张独立表：`biz_lesson_seat_guard`（本节开关与名单确认）、`biz_lesson_seat_authorization`（冻结授权与换机结果）、`biz_lesson_seat_request`（换机申请）、`biz_lesson_seat_access_log`（拦截记录）、`biz_practical_duplicate_ack`（同文件提示已核实）。不修改既有课程、答卷、成绩、密码和机位绑定，不创建学生凭证状态表。Python 题列表只新增读取配置表中的输入/输出说明字段，无表结构变更。**130 正式库已于 2026-12-15 备份后执行该迁移并回读 5 张表、主键、唯一索引和查询索引**；改密审计 reason 可含当时常用机位核对说明，旧 IP 风险事件不删除，退出未读数。[设计](../../contexts/classroom-security-20261215/design.md)

## 2026-12-08 密码安全、打字历史与实时榜（正式 1.30.124）

`sql/student_password_security_v1.sql` 新增四张独立表，不改历史账号密码：

- `biz_class_password_policy`：以 `(dept_id, entry_year, class_code)` 唯一保存行政班学生自助改密锁，默认无记录即不锁。
- `biz_password_change_audit`：保存自助改密、教师重置、拓展班重置和锁开关审计；含 `request_ip/direct_ip/proxy_trusted`、机位快照和 `risk_event_id`，不保存密码或 Token。
- `biz_password_risk_event`：同一学校同一设备或可信 IP 在 10 分钟内影响至少 2 名学生时生成；同一来源的未处理事件更新目标数和快照。
- `biz_password_risk_read`：按 `(event_id, user_id)` 保存教师已读状态，风险事件生成时按涉及学生的行政班任教关系插入未读记录。

审计每日 03:25 清理 180 天前数据。风险事件清理 SQL 只删除 180 天前且没有任何关联记录的事件；存在教师已读关联的事件不会自动删除。130 正式库已于 2026-12-08 执行并回读四表。

`sql/typing_rank_history_v1.sql` 新增 `biz_typing_submit_record`，只在打字正式交卷成功后追加；`content_hash` 是对规范化题面计算的 SHA-256，历史查询按 `(student_id, question_id, content_hash)` 取最高 `typing_speed`。旧答卷不回填。同脚本给 `biz_lesson_assignment` 增加 `typing_rank_enabled TINYINT NOT NULL DEFAULT 1`，按一课一班控制实时榜，Redis 实时键不属于数据库真源。

本机库 `xueyeceping_server_20260729` 已于 2026-12-08 执行并回读。迁移前备份
`backups/20261208_184037_before_password_typing_rank/xueyeceping_server_20260729_before_password_typing_rank.sql`，
108,108,109 B，SHA-256 `D632FBD01B59CBE8986E3EED9D55E65FD7B1404EB341211FE176DA96396D3508`。

130 正式库已执行两份脚本，执行前整库备份为 `/data/backups/xueyeceping/20261208_201612_20261208_password_typing_rank_v1`，70,125,990 B，SHA-256 `807ed858f173b69df99de36cb46b571b8b887aecbf15510fe82ecf4e77744e72`；四张密码安全表、`biz_typing_submit_record` 和 `biz_lesson_assignment.typing_rank_enabled` 均已回读存在。回退不整库回灌，新增表结构保留。

## 2026-11-10 Python 批改最高分提交、页面快照与教师确认制（130正式1.30.92）

Python 课程成绩继续保留历史最高分，但判题事实统一取 `biz_programming_submission` 的正式 `SUBMIT`：`score IS NOT NULL`，`status_code` 只允许 `ACCEPTED/PARTIAL/WRONG_ANSWER/SYNTAX_ERROR/RUNTIME_ERROR/TIME_LIMIT/MEMORY_LIMIT`，按 `score DESC, judged_at DESC, submission_id DESC` 取一条。不得用 `NOT IN` 排除，否则 NULL 或未来未知状态会被误当最高分。

`biz_student_answer` 仍是课程成绩、任务状态和人工评分的写入点，但教师预览代码优先读取最高分提交的 `source_code`。1.30.92 起为教师确认制：学生正式提交只同步待批阶段代码与时间，`score` 保持 NULL；教师评分后不再为学生重交悄悄替换被评分版本。系统分保存在判题记录中，批量采用或人工打分才写 `biz_student_answer.score`。该策略只用于 Python，打字仍沿用各自最高分规则，理论题仍锁定首次提交。

无答题行但已有正式提交时，批改列表仍标记已提交；教师人工评分或批量采用可在事务内 `INSERT IGNORE` 补建答题行，再按 `(student_id, lesson_id, question_id)` 加锁读取。批量采用必须复核当前最高分提交、退回状态和任务状态；1.30.90 起前端额外提交页面学生快照，后端逐人比对 `answerId`、分数、答案、作品版本、系统提交 ID 和系统分。个案脏数据或过期快照跳过并计入 `skippedCount`，不抛异常导致整班回滚。

新增索引：`KEY idx_programming_submission_best (student_id, lesson_id, question_id, submission_kind, score, judged_at, submission_id)`，脚本 `sql/python_grading_stability_20261109.sql`。130 MySQL 8.0.46 实测命中该索引、反向扫描且 `using_filesort=false`。索引仅增量添加，不重算历史成绩；回退后端可保留索引，已补建正式答题行不回删。[需求](../../contexts/python-grading/requirements.md)、[设计](../../contexts/python-grading/design.md)、[ADR-020](ADR/ADR-020-python-grading-best-submission-source.md)。

## 2026-11-09 高中教材与课程标准（130正式1.30.87）

高中3册沿用 `biz_textbook_book/unit/section/page` 四表，不新增教材结构表：`xxkj-hs-b1-2019`（必修1《数据与计算》，193页）、`xxkj-hs-b2-2019`（必修2《信息系统与社会》，161页）、`xxkj-hs-e1-2019`（选择性必修1《数据与数据结构》，185页），正式库ID为14/15/16，共539页、15单元、82目录条目、重复页0。年级用10–12表达高中学段，`TextbookCatalogService.stageOf` 推导 `senior`，不参与中小学课程绑定；页图存`TEXTBOOK_ROOT/xxkj-hs-*-2019`，封面`covers/14-16.jpg`。

新增独立表 `biz_textbook_standard`，以 `standard_key` 唯一保存课程标准：`it-2022`（义务教育2022版，74页，15,793,942B）、`hs-it-2025`（普通高中2017版2025修订，64页，1,658,192B）。课程标准和教材课次分离，不伪造课次；资源在 `TEXTBOOK_ROOT/cases/standards`，通过教师侧鉴权接口预览/下载，学生拒绝。DDL与种子为 `sql/high_school_textbooks_20261109.sql`，幂等；正式库已执行，教材总数16册/1840页。历史13册1301页事实保留在各历史验收中，不再作为当前总数。

## 教研活动课例来源字段（2026-11-09，130已执行）

`biz_textbook_case`新增可空`research_topic_id BIGINT`、非空默认空串的`research_topic_title VARCHAR(255)`与可空`research_post_id BIGINT`，并在`research_post_id`上建立允许多个NULL的唯一索引。旧课例三列保持空值，`case_id`、`origin`、资源和评价不变。新来源`origin='RESEARCH_ACTIVITY'`，`source_key='research-post-<post_id>'`；资源仍按`case_id+resource_key`归属，文件按SHA-256前缀落在课例私有资源根，不进入`/profile`。活动标题保存导入时快照，避免未来改名破坏历史展示。正式库现有327课例/1,050资源，`research-post-15/60/70`均为PUBLISHED；DDL见`sql/research_to_textbook_cases_v1.sql`，执行前检查见`.agents/skills/research-to-textbook-cases/references/quality-gates.md`。

## 2026-11-09 选择题图片与图文导入（130正式1.30.82）

`sql/choice_question_media_v1.sql`：`biz_question`、`biz_county_exam_paper_question`各增加nullable `media_json TEXT`，旧NULL不回填；独立四表为`biz_question_image`、`biz_question_save_receipt`、`biz_question_import_batch`、`biz_question_import_item`。媒体schemaVersion=1，stem最多3图、A—D各1图，引用数字imageId字符串；原文字、student_answer和A—D答案评分不变。

图片元数据保存相对路径/哈希/尺寸/上传者与TEMP/RETAINED状态，130原图位于独立私有目录`/data/upload-question-images`（`admin2:admin2 750`），不在Nginx公开根。保存回执唯一(owner_id,request_id)与新题写入同事务；导入批次唯一(owner_id,request_id)，预览revision更新与正式题/图片绑定/COMMITTED/结果ID映射同事务。含图题实质修改自动另存，普通课仍引用旧题，个人抽测复制媒体字段。

```mermaid
flowchart LR
  Teacher[教师录题或Excel图文预览] --> Temp[私有暂存图片 TEMP]
  Teacher --> Save{安全保存或批次确认事务}
  Save --> Question[题库 media_json]
  Save --> Receipt[保存回执或导入结果]
  Temp --> Retained[已绑定图片 RETAINED]
  Question --> Lesson[课程引用旧questionId]
  Question --> Paper[个人抽测媒体与文字快照]
  Lesson --> Read[按身份与课程范围读取Blob]
  Paper --> Read
  Retained --> Read
```

130于2026-11-09整库备份后执行迁移，备份`/data/backups/xueyeceping/20261109_071529_20261109_choice_media_v1/database.sql.gz`，70,566,942B，SHA-256`464ac8a37b0c4edc4886af96d730c4e64c0ab7b327f5ff0415afe00e9cd34966`。迁移前后题库4792、抽测4187不变；正式验收数据按清单清理后，题库/抽测/课程关联/答案回基线，四表0行，图片目录为空。含图业务存在时不删表/列/RETAINED原图，不整库回灌备份；若已有正式媒体，不得回退到不识图旧程序。[正式验收与回滚](../../contexts/choice-question-media/release-1.30.82.md)

## 2026-11-07 电子教材与教学资源（130正式1.30.76）

`biz_textbook_case` 新增 `origin`（默认 `LEGACY`，本批 `NINGBO2026`）；`biz_textbook_case_resource` 新增 `extra_filename/extra_path/extra_bytes`，保存同一教学设计合并后的另一格式原件，原资源键仍唯一。新增 `biz_textbook_book_resource`（册级整册教学设计汇编，`book_id+resource_key` 唯一）、`biz_guide_grade`（3–8 年级指南，`grade` 唯一，含指南 PDF/使用说明路径与哈希）、`biz_guide_lesson`（指南配套课件，`guide_id+lesson_no` 唯一，`available=0` 表示来源缺课件）。课例与资源一律按稳定 `source_key` 解析目标课例，禁止写死本机 `case_id`；`book_id` 仍按 `book_code + section_key + kind='LESSON'` 解析。SQL `sql/teaching_resources_20261107_v1.sql`、`teaching_resources_20261107_data.sql`（修正版）、`teaching_resources_20261107_fix_legacy_placement.sql`、`teaching_resources_20261107_rollback.sql` 幂等；正式执行后 308 课例/1,015 资源，旧 142 课例/693 资源/2 评价逐字段不变。[验证与回滚](../../contexts/textbook-teaching-resources-20261107/verification.md)。

## 2026-11-04 2025宁波课例批次（130正式1.30.71）

无表结构变更。课例/资源仍用 `biz_textbook_case`、`biz_textbook_case_resource`：本批 `source_key = sha256("ningbo-2025:"+来源相对路径)[:32]`，资源键 `sha256("ningbo-2025:<课例来源>::<课例内路径>")`，与旧批次命名空间隔离。`book_id` 由 `book_code + section_key + kind='LESSON'` 解析（本机与130 book_id 不同，不得混用）。SQL `sql/textbook_cases_ningbo2025_v1.sql` 仅 `INSERT … ON DUPLICATE KEY UPDATE`，无 DELETE；导入后本机与130均 142 课例/693 资源，孤儿0、重复0，旧52条`case_id`/196资源/2条评价未变。`resources()` 查询新增计算列 `htmlPreview`（按 `original_path` 后缀），不落库、不影响PDF预览。[迁移与回退](../../contexts/textbook-cases-2025/migration-report.md)。

## 2026-11-03 课例评价（130正式1.30.69）

新增biz_textbook_case_feedback：主键(case_id,user_id)，vote取1/-1/0，reason可空varchar(500)、last_invited_at、updated_at；未评价/撤销/邀请占位行不计赞踩，汇总本人态度的CASE非本人分支用NULL。biz_textbook_case_invitation按user_id主键保存抽样尝试/邀请时间。写入先以upsert取得教师行排他锁，事务READ_COMMITTED，避免锁升级和无变化更新读取旧快照；邀请读取本人记录用FOR UPDATE。省略/null理由保留、空串清空、撤销清空。已在130迁移，课例元数据52/196，菜单SQL及审核清单导入已执行；不修改成绩/账号角色。[发布与回退](../../contexts/textbook-cases/release-feedback-fix-20261103.md)。

## 拓展课双空间（130 已上线；1.30.101 增成员显示名）

`sql/extension_class_v1.sql` 新增 `biz_extension_class`、活跃成员、课时名单、题单投放名单四表；学生档案不复制。载体为建班年份与同校同届未占用51–99班号，按学校锁分配，展示使用班名。学生唯一成员索引在移出/归档时释放。课时名单创建后不变；题单发布记录投放名单，新成员获得已发布题单时补记，移出/归档不删旧记录。新增lesson_scope/extension_class_id/lesson_date、plan_scope/extension_class_id、space_pref/space_selected共7列。新增表显式general_ci匹配旧业务表。1.30.101 再增 `display_name VARCHAR(30) NULL`，只覆盖拓展班显示名；1.30.102 增 `seat_no INT NULL`，班内唯一，加入时按最大号递增，服务更新时拒绝冲突；初始化按加入时间回填。两列均位于 `biz_extension_class_member`，正式库已迁移。1.30.102 座位号由发布回填后，2026-11-17再按郑东旭 `python2026` 拓展班工作簿序号通过教师接口复排；第2号给缺少有效学籍的叶梓青预留。更新前成员表备份及核验报告见[发布日志](../../contexts/RELEASE_LOG.md)。[设计与验收](../../contexts/extension-class/tasks.md)。

## 2026-10-29教师端电子教材（130正式1.30.61）

新增 4 张独立表，不改既有表：`biz_textbook_book`（册，`book_code` 唯一，`grade`+`semester`，`total_pages`/`page_offset`）、`biz_textbook_unit`（单元，`book_id+unit_no` 唯一）、`biz_textbook_section`（条目，`kind` 为 FRONT/UNIT_INTRO/LESSON/SUMMARY/APPENDIX，`section_key` 册内稳定，`lesson_no` 仅 LESSON）、`biz_textbook_page`（页，`book_id+page_no` 唯一，`image_path` 为教材根目录相对路径，`sha256` 作 ETag）。

菜单 `menu_id=26100`（`path=textbook`，`component=business/textbook/index`）授权 `admin/teacher/researcher`。DDL 与种子均在 `sql/textbook_v1.sql`、`sql/textbook_seed_20261029.sql`，幂等；2026-11-09 由 `sql/high_school_textbooks_20261109.sql` 增量扩展，130现为 **16册 / 1840页**（13册/1301页 + 高中3册/539页）及 **2份课程标准**，每册页号 1..total_pages 连续、越界页由 `requirePage` 拒绝。课程标准独立表 `biz_textbook_standard`，不建教材册次伪条目；课程↔教材绑定仍用两列，课次由教师手选。[设计](../../contexts/textbook-module/design.md)、[1.30.87验收](../../contexts/textbook-module/release-1.30.87.md)、[ADR-004](ADR/ADR-004-textbook-page-images-outside-release.md)、[ADR-019](ADR/ADR-019-curriculum-standards-as-teaching-resources.md)。

## 2026-10-20文件自主重交（130正式1.30.53）

无表结构迁移。文件作业已有正式成绩可自主提交；旧版本保留score_snapshot/scoring_details_json，新版本对应答案score=NULL、状态SUBMITTED，仅成功事务切换。暂存/取消/失败保持原数据；缺当前版本的有分记录拒绝覆盖。其他题型和删除规则保持；[设计](../../contexts/student-file-resubmit-20261020/design.md)。

## 2026-10-17机位浏览器优先（130正式1.30.52）

0.2.4无表结构迁移。设备认证open票据与Redis owner新增browserKey/preferredBrowser/browserUntil，成功消费有效票据续75秒；学校行锁串行仲裁，状态查询不回写owner，防旧快照覆盖。长期机位表/设备凭据/学生身份保持，产品发布记录SQL只在正式成功后执行。130新备份427,255,471B，124设备/42基准保持，三端已发布并重启；[正式证据与回退](../../contexts/seat-score-release-20261017.md)。

## 2026-10-17普通课成绩汇总与打字响应（130正式1.30.52）

无表结构迁移。当前题目答案的非NULL正式score累计为作业分，未批操作的NULL保持；有效作品任一未批则`practicalPending=true`，部分已批操作仍可返回数值合计。空占位不产生有效提交。`pendingGrading`保留提示事实，不再令总分为空或排除课程均分；请假/缺考/未提交继续排除。交卷新增`typingResults[questionId]`返回本人已保存最高分对应文本及三项指标，当前课程已交答案同步返回三项指标。打字独立历史表、教师轮次和原子择优SQL保持；无历史分批量回填。详细图与契约见[设计](../../contexts/score-partial-20261016/design.md)。

## 2026-10-15操作题期限修复（130正式1.30.51）

复用原课程班级期限和审计表，无结构迁移。状态DTO新增`practicalSubmittedStudentCount`，全题型`answeredStudentCount`语义保持；阈值时间及剩余起算人数基于当前有效操作提交。备份后已执行`sql/practical_deadline_zhu_20261015.sql`，只校正期限1233，旧值/无人工审计保护、锁行、1行更新+1条审计，复跑0变化。其他历史期限和成绩不改；四班40份PPTX仅重算派生预览，原件/成绩/版本保持，见[正式验收](../../contexts/zhu-teacher-feedback-20261015.md)。

## 2026-10-14机位确认快照（130正式1.30.50）

`sql/seat_helper_local_claim_v2.sql`在v1的`biz_seat_helper_binding`新增可空`local_ip`与`seat_name`，由教师当前课堂确认写快照，学生身份沿用原学生表，不猜填历史IP。旧空IP基准仍按device_id比较；新基准同时检查IP，设备当前命名改变不回写快照。最近confirmed_at的机房作为该学校/入学年/班号默认机房。确认锁当前指派、学校和基准，并复核最新deviceId/IP，重复IP及缺席/保留占用冲突不覆盖。设备MAC升级只修改经旧密钥认证的fingerprint，device_id与原基准保持；查询包含撤销记录，避免同指纹重配绕过撤销。

130已整库备份、迁移两列/复跑及后检，111设备/42旧基准保持，双端/0.2.3发布重启完成；教师真实接口通过，学生真实认领待有效账号，本机库未迁移。新增列与基准数据在回退时保留，不整库回灌。详见[设计](../../contexts/seat-helper-local-20261014/design.md)。

> 2026-10-03正式1.30.26无表结构变更；`seat_helper_enable_http_20261003.sql`仅启用当前61所有效学校并为新配置填写HTTP根地址，已有地址不覆盖，设备与基准不自动生成。验收数据仅独立学校，已停用/撤销，真实成绩不变；详见 [助手验收](../../contexts/classroom-experience-20261002/seat-helper-release-verification-20261003.md)。

> 2026-10-03正式1.30.24已上线（v4.02），先前本机候选描述转为历史；四份课堂SQL及厂商密钥依赖已迁移，正式API13组/浏览器9组通过。118条历史状态未治理，助手保持关闭、机房待验。见 [正式验收](../../contexts/classroom-experience-20261002/release-verification-20261003.md)。

> 2026-10-03 v4.01本机修复候选：无新增表列。clearPracticalAnswer明确写submit_time=NULL；当前作品指针与WORKING专用撤回在同事务，普通状态上报不降级SUBMITTED。成绩Mapper新增submittedAnswerCount，空文件占位不产生待批；0分是有效评分。历史旧状态未批量治理，待只读审计。 证据与限制见 [修复验收](../../contexts/classroom-experience-20261002/repair-verification-20261003.md)，未正式发布。

## 2026-10-02 作品更新、个人反馈与可选机位（本机候选）

本轮只在新隔离库迁移并重复执行验证，目标环境需另行备份、迁移全部四份 SQL、配套发布前后端并重启。明细与回退见 [专题验收](../../contexts/classroom-experience-20261002/verification.md)。

| 数据 | 真源和约束 | 脚本 |
| --- | --- | --- |
| 当前作品与正式成绩 | 复用原作品版本/答案/任务状态；score NULL 表示未批，0 分已批；退回保留旧分，成功重交后当前待批，旧版本留分。流程图提交新增 `score_snapshot INT NULL`、`scoring_details_json LONGTEXT NULL` | `classroom_experience_flowchart_history_v1.sql` |
| 附件分类 | 既有 `biz_practical_attachment` CHECK 增加 TEXT/HTML/ARCHIVE；格式白名单仍由具体题目控制，不回填旧题、不开区域抽测 | `classroom_experience_attachment_kinds_v1.sql` |
| 学生个人反馈 | `biz_student_feedback_publication`：`(report_id,content_hash)` 唯一，记录教师/学校/课/题/班；`biz_student_feedback_snapshot`：`(publication_id,student_id)` 主键，源作品版本与本人 JSON 不可变。内容指纹包括输入、报告与排序后的个人结果，同内容发布幂等，结果变化必须新发布 | `classroom_experience_feedback_v1.sql` |
| 学校/设备 | `biz_seat_helper_school`：学校双开关的学校配置；`biz_seat_helper_device`：随机 device_id、机房机位、密钥哈希、机器指纹和撤销状态。注册锁学校行并当前读取有效机位，阻止并发重复注册；同机位已撤销记录保留 | `classroom_experience_seat_helper_v1.sql` |
| 长期常用机位 | `biz_seat_helper_binding` 主键 `(dept_id,room_name,entry_year,class_code,student_id)`，记录 device_id、确认教师与时间；事务锁当前指派、学校、基准行并复核观测。整班允许已确认互换，缺席/未知/重复与链式保留冲突不覆盖 | 同上 |

注册码、单次打开凭证、设备心跳和登录后观测保存在 Redis 有限 TTL 中，不把“在线”落成长久身份事实。教师拖动大屏卡片和改变班级分组不更新机位绑定。应用回退保留新增列/表和所有新作品/反馈，不反向清分或恢复整库覆盖新数据。

## 2026-09-23 本地增量：多厂商 Key 与画程尺寸

`biz_teacher_ai_provider_key` 以 `(teacher_user_id, provider_code)` 为主键，保存 AES-GCM 密文、末四位掩码和该厂商上次模型。`sql/operation_ai_multi_provider_keys_v1.sql` 幂等建表并用 `INSERT IGNORE` 迁入旧 `biz_teacher_ai_config` 中的当前配置；旧表继续表示当前选中厂商，不能用其密文续跑其他厂商的任务。任务行原有厂商、模型、价格快照不变；续跑从新表按任务厂商取 Key，缺 Key 明确失败。只在本机开发库和隔离克隆库验证，正式环境未迁移；必须保留原主密钥，应用与 SQL 配套更新。

```mermaid
flowchart LR
  T[教师] --> C[当前厂商配置]
  T --> K[按厂商加密 Key]
  C --> N[新 AI 任务冻结厂商/模型/价格]
  N --> W[任务续跑]
  K -->|按任务厂商读取| W
  W --> R[AI 建议]
  R -->|教师确认| S[正式成绩]
```

画程沿用版本化 JSON，不加列、不回填作品。节点 `properties.width/height` 可选，旧节点仍按文字布局；普通图旧左右锚点在前端加载时映射为上下中线，判断菱形四点不变。结构判题忽略尺寸和布局；教师评分仍绑定提交版本。打字统计的可选 `grade` 由查询学年换算 `entry_year` 并同时限制学校学段，学校汇总和班级明细复用该条件，不落表。

本机克隆库的 DATA_LAB 旧题单缺不可变快照，`data_lab_v2.sql` 前检拒绝；为入口验收仅在该隔离库创建 v1 表和上传表，不能将其视为完整 v2 迁移。正式 130 在 1.30.23 已完成 v1/v2，未在本轮重新操作。

## 2026-09-22 DATA_LAB已正式迁移

130的1.30.23已备份执行v1/v2，config/submission/snapshot/upload四表及source_id非空、revision/max_score已核验。专用隔离库迁移重复执行、旧缺快照阻断、4并发提交单行、4并发克隆唯一草稿与序号、发布快照隔离均通过。下段“未迁移”为历史；回退应用保留实验数据，不恢复整库。

## 2026-09-21 DATA_LAB（本地代码，未迁移）

- biz_data_lab_snapshot以普通题单snapshot_id为主键，固定Excel路径/名称、说明、初始代码和满分；版本克隆复制，重加复用，不动态读取题库当前配置。
- biz_data_lab_upload记录UUID文件上传user_id归属；biz_data_lab_submission.student_id使用sys_user.user_id，与普通Python的学生档案ID必须转换。
- 提交唯一键来源非空，仅BASE_VERSION；revision重交递增，评分WHERE revision匹配，max_score取版本快照。
- 迁移顺序v1/v2；历史歧义拒绝自动迁移。当前代码的题单查询依赖新增表，未迁移不可部署。未进行真实MySQL迁移/并发验收，见ADR-014。

## 2026-09-21 分享令牌密文（130已备份迁移，1.30.21）

发布证据见PROJECT_CORE v3.92及output/share-grading-release/。正式教师页面与模拟批改回归通过；分享真实跨设备操作待教研员凭据补验。以下本机验证记录保留为历史。

`biz_research_topic.public_share_token_ciphertext` 为可空varchar(512)，AES-GCM密文与哈希同次更新，撤销清空两者；普通JSON忽略密文。执行 `sql/research_activity_public_share_ciphertext_v2.sql` 前备份，旧哈希不回填伪令牌，回滚代码可保留列。复用已有AI部署主密钥，恢复数据库需同时保留对应环境密钥。

## 2026-09-21 教研多附件（本机）

复用biz_research_resource的F类型行，一帖多行适用于COMMENT/MOMENT/RESOURCE，无表结构迁移。编辑锁父帖子，保留ID必须属于本帖有效文件；软删除移除行，事务提交后删除物理文件与预览缓存，回滚清理新增文件。L类型仍仅课程资源的云盘链接。Office预览PDF位于原私有文件旁的.preview目录，不新增公开静态路由。新旧客户端并存时，旧REPLACE/REMOVE语义仍为替换/移除全部附件，新接口支持逐个保留。详见research-activity/ADR-005-unified-attachments.md。

## 2026-09-20 打字重做及状态当前读（本机）

typing_redo_v1.sql新增biz_typing_redo_history，独立留存打字原答/分数/统计及题目快照；学生/课程/前轮唯一，最大redo_id作为typingRevision，与理论轮次分开。共用重做事务只删所选类型当前答案，打字新轮重新计分，同轮保留最高分；答案与GRADED同事务。旧请求受学生/指派锁和轮次校验保护。

BizStudentTaskStateMapper写入后用FOR UPDATE当前读，修复REPEATABLE_READ下并发同状态no-op写入后读空快照的问题，表结构和全局隔离未变。本机已备份、两次执行SQL、重启验证；新环境先建理论与打字两表，配套前后端；未迁移正式环境。证据及备份见contexts/theory-redo/tasks.md。

## 2026-09-20 理论重做（仅本机）

`sql/theory_redo_v1.sql`新增biz_theory_redo_history，保留教师/班级/学生/课程、前轮revision、原理论答案与题目JSON快照；(student_id,lesson_id,previous_revision)唯一，redo_id最大值作为新轮次。当前答案表仍只有当前成绩，重做只删除该学生该课的choice/judgment；typing/practical不动。归档、删除及RETURNED在一个事务；新理论答案及GRADED同事务。历史无对外查询接口。

本机已整库备份后执行两次，应用已重启；正式未执行。新后端current-lesson读取依赖该表，须先迁移再配套应用。回退可保留新增表，不自动恢复旧分。证据与备份见`contexts/theory-redo/tasks.md`。

## 2026-09-19 流程图几何与打字权限恢复（本机）

流程图1.0 JSON新增可选edge字段startPoint/endPoint、pointsList（2至100点）、sourceAnchorId/targetAnchorId、textPosition；坐标有限且在正负10000内，保留两位小数，text仍字符串供结构检查。复用现有JSON列，无DDL、不回填历史折点。BizStudentAnswerMapper当前题名单追加sys_user有效/未删除过滤。

`sql/restore_typing_statistics_permission_20260919.sql`补菜单2046下的旧stats按钮权限，只授予原本具有2046的有效researcher，保留监管权限。仅本机库已备份sys_menu/sys_role_menu后执行，幂等复核通过（26028）；正式尚未执行。备份摘要、回退边界见`contexts/five-issues-20260919.md`，不涉及业务数据迁移。

## 2026-09-18 学情 V3 独立数据

`sql/practical_insight_v3.sql`新增report（任务/输入/结果快照、Token、run_token）、paper_map（教师及材料指纹唯一）、student_evidence（报告/学生唯一、版本证据）三表。本机已备份并迁移，正式未执行。原成绩表不写入；报告输入绑定正式确认的当前作品版本、材料哈希、名单、年级、学科、模型及提示词。报告输入发生变化标过期，跨报告只复用相同教师/学生/指纹成功证据。取消后的旧worker不能更新新执行代进度/终态；供应商已返回usage仍累计。课程删除未做三表级联，历史报告因原scope失效不可访问，保留清理策略待定。

> 2026-09-06 中断交接：课程协作与固定组分离的 SQL 草稿为 `sql/collaboration_workspace_v2.sql`，新增快照存档版本、请求去重与分组用途字段。本机及正式库均未执行；部分本机 Mapper 已引用新列，源码未编译测试，不可直接发布到旧库。课堂固定组按班跨课程持久共用；协作按课程、班级和轮次保存，组数取所选文档数。详见核心上下文顶部和协作修复方案。

## 数据域

```mermaid
erDiagram
    SCHOOL ||--o{ CLASS : 包含
    CLASS ||--o{ STUDENT : 包含
    TEACHER ||--o{ LESSON : 创建
    LESSON }o--o{ CLASS : 指派
    LESSON ||--o{ CLASS_QUESTION_BINDING : 形成班级题集
    CLASS ||--o{ CLASS_QUESTION_BINDING : 持有
    CLASS_QUESTION_BINDING ||--o{ QUESTION : 保留题目
    LESSON ||--o{ QUESTION : 包含
    STUDENT ||--o{ STUDENT_ANSWER : 课程作答
    STUDENT ||--o{ STUDENT_TASK_STATE : 课堂任务状态
    LESSON ||--o{ STUDENT_TASK_STATE : 课程题目六态
    STUDENT_ANSWER ||--o| ORPHAN_ANSWER_ARCHIVE : 删题前审计归档
    AI_MODEL_PRICE ||--o{ AI_GRADING_JOB : 创建时冻结单价
    PYTHON_PLAN ||--o{ PYTHON_PLAN_VERSION : 版本
    PYTHON_PLAN_VERSION ||--o{ PYTHON_PLAN_CLASS : 投放班级
    PYTHON_PLAN_VERSION ||--o{ PYTHON_PLAN_QUESTION : 题目快照
    PYTHON_PLAN_VERSION ||--o{ PYTHON_SUBMISSION : 独立刷题提交
    LESSON ||--o{ COLLAB_ROOM : 按班协作
    LESSON ||--o{ IOT_EXPERIMENT : 物联网实验
    IOT_EXPERIMENT ||--o{ IOT_GROUP : 小组
    IOT_GROUP ||--o{ IOT_MESSAGE : 消息
    LESSON ||--o{ LESSON_TOOL : 本节课工具
    STUDENT_TOOL ||--o{ STUDENT_TOOL_SCOPE : 适用范围
    SCHOOL ||--o{ STUDENT_TOOL : 常驻工具(可选)
    QUESTION ||--o| FLOWCHART_QUESTION : 画程配置
    LESSON ||--o{ FLOWCHART_LESSON_SNAPSHOT : 冻结题目口径
    STUDENT ||--o{ FLOWCHART_DRAFT : 自动保存
    STUDENT ||--o{ FLOWCHART_SUBMISSION : 不可变提交
    STUDENT_ANSWER ||--o| FLOWCHART_SUBMISSION : 当前提交引用
```

## 关键约束

- 流程图 AI 结果的 `practicalVersionId` 目前承载流程图提交 ID，但学生提交列表同名字段被文件附件补全服务消费，不能直接将两者 COALESCE。应按题型匹配独立的 `flowchartSubmissionId`；当前历史提交关联风险及候选方案见 `contexts/flowchart-tool/ai-grading-investigation-20260907.md`（2026-09-07，未发布）。

- 表、字段、索引和菜单的最终定义以根目录 `sql/` 以及相关 MyBatis XML 为准。
- 所有迁移优先幂等，并带前检/后检；发布前必须对目标库备份，不能用本机结果替代。
- Python 独立表以 `biz_python_practice_*` 为主；课程答案仍在既有答题域。
- Python 专用题目标题、知识点、无输入标记、内容版本和验证状态保存在 `biz_programming_question_config`，不在统一题目表增加“适用场景”；课程用途由 `biz_lesson_question` 表达，刷题用途由题单版本关联表达。该配置表的可空唯一 `external_id` 只承载系统题稳定编号（如 `PYV2-001`、`PYV3-001`），教师自建题为空。V3 继续复用现有三表，来源 `python-system-v3` 与统一题目中的真实教师署名分离，不新增结构。
- `biz_python_practice_plan_class` 以题单版本关联学校、入学年份和班级；同一范围允许多份题单。`entry_year` 的展示语义是“级”，当前自然年级由 7 月 20 日学年切换点和学校学段计算，不能直接显示成“届”。已发布题单修改时复制成新草稿版本，旧版本和快照继续服务既有学生，直到新版本发布。
- 题单删除一律物理清理完整依赖链，不保留 `ARCHIVED` 业务入口或恢复能力。旧 `biz_python_practice_extension*` 三表已退出查询链，正式库保留空表仅用于结构兼容。
- `biz_python_practice_submission_case` 保存独立刷题逐测试点结果；公开测试点可保存输出与错误摘要，隐藏测试点只保存状态、耗时、内存等脱敏字段。自定义运行的输入保存在刷题提交表 `custom_input`，不写课程答案或进度。
- 课程内 Python 自定义运行的输入保存在 `biz_programming_submission.custom_input`（仅 `submission_kind=CUSTOM_RUN` 使用）；逐点结果以测试点 ID 0 表达一次自定义执行。该记录不计分、不写 `biz_student_answer`，迁移脚本为 `sql/course_python_custom_run_v1.sql`。
- 题单快照保存题目标题、难度、知识点和无输入标记，已发布内容不因题库后续编辑而漂移。
- 普通 Python 题删除前必须检查课程、题单、快照、草稿、提交和进度依赖；无依赖时按“测试点 → 编程配置 → 统一题目”同事务删除。一次性 V1 退场使用经精确前检和整库备份的 `sql/python_practice_polish_v3.sql` 清理完整依赖链，不复用普通删除接口。
- Python 题的统一题目记录不承载年级、学期和课次，三个字段保存为空；题目创建人保存真实人员“郑东旭”，系统题来源使用编程配置记录的 `create_by=python-system-v2` 或 `python-system-v3` 标记，二者不可混用。
- IoT 以 `biz_iot_*` 保存实验、小组、设备、消息与诊断，Broker 管理凭据不入业务表。
- 协作保留既有房间/版本资料，CryptPad 迁移只扩展 Provider 能力，不删除历史 WPS 回滚材料。2026-09-06 工作台迁移（`sql/collaboration_workspace_v2.sql`，正式已执行）：快照加 `round_no` 且唯一键改为一课一班一轮次；活动加 `request_id/request_hash` 去重并发保存；方案加 `scheme_scope` 区分固定组与历史协作来源（旧协作自动方案精确标记为 `COLLAB_LEGACY`，数据零删）。小组房间用负 `question_id` 命名空间避开旧全班房间的 `(lesson,question,dept,year,class)` 唯一键。
- 学生实验工具两类：`biz_lesson_tool`（本节课工具，随 lesson 去留）与 `biz_student_tool`+`biz_student_tool_scope`（常驻工具，scope 按 入学年份+班级，class_code 空=整个年级生效，dept_id 隔离学校）。学生端匹配：lessonTools 取当前课程 + residentTools 按 学校+年级+班级 匹配启用项。
- 题目开放开关：`biz_lesson_assignment.theory_open/practical_open`（班级x当前课程）。`advanceCurrentAssignment` 推进下一课时默认开放为 1（自动和手动一致，2026-09-14）；成绩页 `/business/score/lesson-gate` 读写。课程设计器的 `initialTheoryOpen/initialPracticalOpen` 默认均为开启；课程保存采用“先读旧指派→重建→回填”策略，已有班级保留旧值，仅新指派班级使用设计器提交值，避免重存课程覆盖课堂状态。
- `biz_lesson_question.typing_duration_override`（2026-11-17随1.30.102上线，可空 INT，1–30）保存本课程打字时长覆盖；为空时沿用 `biz_question.typing_duration`。课程保存只写该列，不再修改题库原题；2026-12-23 起，已有班级读取绑定行中的覆盖快照，未绑定班才读取课程当前值。迁移 `sql/lesson_typing_duration_override_v1.sql` 已在正式后端切换前执行，历史课程不回填，初始覆盖0条。
- 课程与 Python 题仍通过 `biz_lesson_question` 多行关联，不增加“一课一道 Python 题”唯一约束；合法性由全课程题目分值合计 100、题目启用和 `VALID` 状态共同约束。
- `biz_student_answer.student_id` 严格保存 `biz_student.student_id`，批改、成绩、学情、课堂聚合和画像 JOIN 都必须使用 `a.student_id = s.student_id`，不得与 `sys_user.user_id` 或 `biz_student.user_id` 混用。已有班级优先按 `biz_lesson_class_question` 稳定绑定解析在线资格；只有尚未形成绑定的班才兼容读取当前 `biz_lesson_question(lesson_id, question_id)`。换题不移动已有作答班级的答案；无有效班级绑定可承接的异常答案才按原事务链显式复制到 `biz_student_answer_orphan_archive`、写批次元数据并核对数量，归档失败必须回滚。2026-12-23 的存量迁移会只恢复 `lesson_question_removed` 归档，不能无条件回灌。
- `biz_ai_model_price` 保存模型输入/输出单价（元/千 token）、状态和说明；`biz_practical_ai_job` 保存新任务创建时的价格快照。任务理论费用只汇总 `biz_practical_ai_result` 已持久化的 token，用 `输入 token × 输入单价/1000 + 输出 token × 输出单价/1000` 计算，不等同于供应商账单。旧任务无快照时可引用当前价格，但必须在接口和页面标明口径。
- 画程迁移 `sql/flowchart_operation_v1.sql` 只新增四表：`biz_flowchart_question` 保存教师基础图/标准答案/权限/规则和配置修订；`biz_flowchart_lesson_snapshot` 按课程题目唯一冻结口径；`biz_flowchart_draft` 按学生课程题目唯一并以 `revision` 乐观并发；`biz_flowchart_submission` 保存递增版本、来源草稿修订、图文档、规则快照、检查证据和非正式建议分。现有 `biz_student_answer.student_answer` 只保存 `FLOWCHART:<submissionId>` 受控引用，正式分仍在原 `score` 字段。
- 流程图 AI 不新增成绩表或 AI 专用流程图表：`PracticalAiJob/Result` 复用普通文档操作题任务链，`PracticalAiResult.rubric_snapshot_id` 在流程图场景保存 `submission_id` 作为非空版本锚点；学生图和课程标准答案由服务端渲染为 JPG，JSON、结构检查和规则快照只作为模型辅助上下文。
- 画程文档真实数据为 `schemaVersion=1.0` 的平台 JSON；只保留四类节点、折线箭头、文字、坐标和受控锁定属性。PNG/SVG、LogicFlow 内部状态和未来 AI 结果都不是当前作品真源。
- 学生 Excel 导入的账号查重使用 `sys_user(user_name, del_flag)` 联合索引，迁移与回滚分别为 `sql/student_import_governance_v1.sql` 和 `sql/student_import_governance_v1_rollback.sql`。索引是普通索引，兼容同名历史软删除账号；有效账号唯一性继续由同校 Redis 导入锁、批量前检和写后数量核对共同保证。正式库已于 2026-09-01 执行迁移，前检有效用户名重复组为 0，迁移后 `EXPLAIN` 命中 `idx_sys_user_name_del_flag`。
- 一次学生导入中的 `sys_user`、`sys_user_role`、`biz_student` 和新增 `biz_teacher_class` 必须处于同一事务，按最多 200 条分批写入并核对影响行数；任何一段失败都必须回滚，禁止继续返回“部分成功”。允许在写库前排除格式错误、Excel 内重复和已有有效账号，并在结构化结果中分别计数。
- 学生安全处理复用既有状态字段：`sys_user.status` 为 `0=正常、1=停用`，停用不改 `biz_student` 及历史成绩；只有经 `StudentBusinessRecordMapper` 确认无答题及其他业务记录的学生才允许硬删除。批量纠错以 `student_id` 定位并原地更新 `user_id` 对应账号和档案，禁止删除重建。
- `biz_lesson.status` 为 `0=正常、1=已归档`，归档课程仍保留指派、答案和成绩，仅从日常课程查询中过滤；恢复通过课程状态接口完成。迁移脚本为 `sql/lesson_archive_status_v1.sql`，回滚脚本为 `sql/lesson_archive_status_v1_rollback.sql`。
- `biz_lesson.textbook_book_id` / `textbook_section_key`（2026-10-30，本机及130均已执行 `sql/lesson_textbook_binding_v1.sql`）保存本课对应的一个教材课次，均可空；`textbook_section_key` 对应 `biz_textbook_section.section_key`，服务端校验册上架、课程年级/学期匹配且 `kind='LESSON'`。不建独立绑定表；旧前端不提交 `textbookBindingTouched` 时不改写绑定，专用 update 才允许置空。

## 2026-09-03 多功能改造数据模型状态

- `biz_student_task_state` 已完成本地领域类、Mapper、服务和迁移脚本，并已在本机及正式数据库执行；正式库回填 186,541 条，重复、非法、孤儿和部门错配均为 0。唯一键为 `lesson_id + question_id + student_id`；字段保存学校、六态 `task_state`、单调递增 `state_version`、`changed_at` 和审计时间。
- `sql/student_task_state_v1.sql` 会从当前课程仍引用的历史答案回填可确定的 `SUBMITTED/GRADED`，不猜测 `ENTERED/WORKING`；全班查询对无记录学生投影为 `NOT_ENTERED`、版本 0。回滚脚本为 `sql/student_task_state_v1_rollback.sql`。
- 课堂大屏不增加汇总表：`/business/classroom-state/summary` 以班级学生为基准，关联当前课程题目和 `biz_student_task_state` 实时聚合总题数、已开始题数、各状态题数及最后变更时间；座位、分组和 Presence 仍分别从其既有事实读取。
- 星级评分不新增成绩表字段，`NUMERIC/STAR_TOTAL/STAR_ITEM` 仅为请求契约；正式成绩继续写既有整数列。
- 本机及正式库均已执行 `sql/class_grouping_v1.sql` 与 `sql/group_collaboration_v1.sql`：通用分组、课时快照、教师班级布局、独立协作活动/任务版本/小组映射、协作会话事件和 revision 差异表已存在。小组协作不写 `biz_student_answer`，不复用物联网分组事实。详见 `contexts/online-collaboration/`。
- 分组方案的同名保存以 `scheme_version` 递增保留历史版本。课时快照生成须先通过课程创建者（管理员除外）、学校与课程班级指派校验；教师个人座位布局提交须精确覆盖当前班全体学生，禁止外班、重复或遗漏学生，且校验必须先于旧布局删除。
# 课程删除与物联网外键链路（2026-09-04）

`biz_lesson` 被 `biz_iot_experiment` 引用；实验下游还包括 `biz_iot_class_config`、`biz_iot_group`、`biz_iot_group_student`、`biz_iot_device`、`biz_iot_message` 和 `biz_iot_event`。课程物理删除必须在同一事务按“消息/事件、组员、设备、小组、班级配置、实验、课程关联、课程”的顺序清理，不能依赖数据库级联。当前实现已在 `IotMapper` 与 `BizLessonServiceImpl` 接入该顺序，并随 `20260904_codex_perf_release` 正式发布；真实课程删除回归仍建议在专用验收课程上补测。
# 2026-09-17 纸质导入方案 A 数据增量

无新增业务表或数据库迁移。教师代交复用 PracticalArtifact、Version、Attachment 及原学生答案/评分明细；提交人使用已有字段，纸质来源使用服务端专用附件目录。Redis 保存 24 小时身份导入凭证和 7 天学情报告，凭证绑定教师/范围/首次确认学生；报告按正式成绩内容指纹失效。`sql/paper_scan_v1.sql` 是废弃草稿，不执行。暂存文件由专用目录清理任务回收，不清理正式作品。


## 2026-10-05 机位助手自动关联（正式1.30.27）

复用原学校/设备/基准三表，无新列或结构SQL。同校机器指纹查询及设备密钥轮换在学校行锁内；数据库成功提交才写Redis结果。配对300秒、结果120秒，随机轮询证明和设备密钥仅服务端/本机保存，浏览器不能领取。正式验收临时学校停用、作品和一条基准保留审计。 证据、限制与下一步见 [正式验收](../../contexts/classroom-experience-20261002/seat-helper-auto-verification-20261005.md) 和 [ADR-004](../../contexts/classroom-experience-20261002/adr/ADR-004-student-zero-config-seat-helper.md)。

## 2026-10-06 学校动态查询优化

只改LoginPreviewMapper聚合顺序：90天活动先按lesson_id/student_id取MAX，再以学生实际学校/年班匹配唯一scope，保持COUNT DISTINCT和使用时间排序。原非空答题及当前题目批改条件保持；无结构或索引迁移。正式同一快照旧新6行逐字段一致，证据见[性能验收](../../contexts/login-showrooms-20261005/performance-verification-20261006.md)。

## 2026-10-07 查询修复（无结构迁移）

推进和班级成绩人数对操作题复用成绩汇总事实：非空答案、已有成绩或有效版本指针；空占位不计入。理论/打字和独立课堂表现规则保留。图片SQL同时约束主题、学校、作者有效性。机位候选机房并集包含本班历史已确认基准，设备改归属不自动搬移基准；管理员注册码在学校锁内拒绝同指纹有效设备重复注册。未治理历史重复设备与空作品状态。见 [复核记录](../../contexts/bug-review-20261007.md)。

## 2026-10-28 诊断性能索引

`sql/diagnosis_perf_indexes_20261028.sql` 新增 5 条二级索引，均为幂等、可在线执行，不修改业务数据；本机 `xueyeceping_server_20260729` 与 130 均已执行（130 于 1.30.60 发布时在线建索引，43 秒）。

- `biz_student_answer.idx_answer_text_prefix (student_answer(191))`：资源鉴权按答案路径等值查询。
- `biz_student_answer.idx_answer_preview_path (preview_path(191))`：资源鉴权按预览路径等值查询。
- `biz_practical_attachment.idx_attachment_preview_path (preview_path(191))`：资源鉴权按附件预览路径等值查询；`resource_path(191)` 原已存在。
- `biz_student_answer.idx_answer_lesson_student_submit (lesson_id, student_id, submit_time)`：`selectClassMetrics` 的 `MIN(submit_time)` 分组。
- `biz_student_answer.idx_answer_lesson_student_question_answer (lesson_id, student_id, question_id, answer_id)`：`selectClassStatusByLesson` 的 `MAX(answer_id)` 分组。

前检：`information_schema.statistics` 同名索引；执行后 `EXPLAIN` 资源查询应为 `ref`，班级分组应为覆盖索引。回滚：逐条 `DROP INDEX`（在线）；索引向后兼容，回退代码时可不删。`biz_student.user_id_unique`、`biz_practical_grading_deadline.uk_practical_deadline_class` 已存在，不重复新增。
