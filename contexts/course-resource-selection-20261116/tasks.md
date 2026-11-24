# 教学资源库选题与课程时长：任务与验证（2026-11-16，本机）

## 状态

本机实现与验收完成，已随**1.30.102**部署130。正式库迁移已先于后端切换；发布后的未测项记录在“线上补充”中。

## 已完成

- [x] 流程图预览接口 `preview` 增加 `answerJson`，仅教师侧身份 + 公开题/本人题可读；不返回规则、权限和修订号。
- [x] 预览弹窗移除前端 `canReadAnswer`，题库页与课程设计器统一调用只读预览接口，旧权限提示删除。
- [x] 资源库表格新增「年级/学期/课次」列，空值显示“未设置”。
- [x] 新列 `biz_lesson_question.typing_duration_override`，课程保存只写本课程覆盖，不再修改 `biz_question`。
- [x] `selectDetailsByLessonId` 以 `COALESCE` 返回有效时长，教师设计器、学生取题、交卷评分、批改共用。
- [x] 旧客户端省略时长时保留旧覆盖；与题库一致时不落覆盖；非打字题清除残留；1–30 范围校验。
- [x] 打字时长旁增加“仅本课程生效”提示。

## 验证证据

| 项目 | 结果 |
| --- | --- |
| 后端流程图专项 `FlowchartServicePreviewTest`、`FlowchartControllerTest` | 16 项通过 |
| 后端时长专项 `LessonTypingDurationOverrideServiceTest`、`LessonTypingDurationOverrideMapperTest` | 7 项通过；真实 MyBatis XML + SQLite 验证课程 100=12 分钟、课程 200=8 分钟、课程 300 回落 5 分钟，题库仍为 5，学生映射拿到 12 |
| 后端业务模块全量 `mvn -pl ruoyi-business -am test -DforkCount=0` | 1100 项，0 失败、0 错误、4 跳过，BUILD SUCCESS |
| 前端 `npm run build:prod` | 通过；登录 9、机位 9、工作台 32、Python 运行 23；新增前端门禁断言预览统一走只读接口 |
| 隔离页面真实组件验收 | 非作者教师打开公开画程题，参考答案页显示完整分支图（含“输出：闰年/平年”），无权限提示；资源库两行显示“五年级 · 上册 · 第5课”；打字时长 4→12 后保存 payload 为 `typingDuration: 12`，画程题仍在 |
| 130正式迁移 | 1.30.102发布前执行 `sql/lesson_typing_duration_override_v1.sql`；后检列可空INT、覆盖0条、非法0；服务已健康运行 |
| 本机真实接口冒烟（8080，教师 104 / 教研员 554 / 学生 2020710101） | 教师与**非作者教研员**预览公开画程题 2034 均 code 200，`answerJson` 708 字符、`configReady=true`，无 `rulesJson/permissionsJson`；学生同一接口 code 403“没有权限”；课程 381 详情 code 200、6 题、打字时长读到 3 分钟，证明新列 `COALESCE` 在真实 MySQL 可用 |

证据目录：`output/playwright/course-resource-20261116/`（参考答案截图、资源库列截图、保存审计 JSON）、`output/course-resource-backend-test-20261116.log`、`output/course-resource-backend-fulltest-20261116.log`、`output/course-resource-build-20261116.log`。

## 正式发布顺序与回退（已完成，2026-11-17）

- 1.30.102 发布前完成正式整库备份，先执行 `sql/lesson_typing_duration_override_v1.sql`，后检列存在/可空、非法值0；随后切换JAR与前端。
- 真实教师已读到公开画程答案；更新180/PUBLISHED可见；课程详情读取已有打字题的题库时长。
- 尚未在生产对课程保存覆盖值或核对学生读取覆盖后的值，以免改写真实课程；该写链由本机 MyBatis/服务专项和隔离组件payload覆盖。
- 回退后端/前端到上一版可保留新列；旧后端会恢复“课程保存写原题”的旧行为，回退后应暂停调整课程打字时长。物理回退先备份覆盖数据，再考虑SQL末尾注释的 `DROP COLUMN`。


## 剩余风险

- 本机 MySQL 已执行迁移，教师/教研员/学生接口已冒烟；但未用真实账号执行“保存课程覆盖时长”并复查数据库行（避免在本机库改真实课程），该链路由服务层测试与隔离页面 payload 覆盖。
- 正式部署后仍需观察课程保存路径；真实保存覆盖值与学生读取覆盖值未在生产执行，避免改写真实课堂课程。
- 前端隔离验收不覆盖生产 Spring Security 与真实数据库保存；权限由后端专项及线上预览接口验证，持久化保存由服务层与MyBatis隔离测试验证。
