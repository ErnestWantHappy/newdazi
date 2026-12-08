# 教师端密码安全、自由分组与课堂打字榜：设计

> 2026-12-08。本机候选设计，未发布。相关决策见 [ADR-001](ADR-001-password-audit-and-trusted-ip.md) 与 [ADR-002](ADR-002-typing-history-and-realtime-rank.md)。

## 1. 密码安全

### 1.1 数据

- `biz_class_password_policy`：按 `(dept_id, entry_year, class_code)` 唯一保存行政班自助改密锁。
- `biz_password_change_audit`：保存自助改密、教师重置、拓展班重置和锁开关审计。
- `biz_password_risk_event`：保存同一来源影响多个学生账号的风险事件。
- `biz_password_risk_read`：保存教师已读/未读状态。

审计中的 `request_ip` 是业务上采用的客户端来源，`direct_ip` 是后端真实连接地址，`proxy_trusted` 表示请求是否来自可信本机反代。机位助手可用时另存设备 ID、机房、机位、内网 IP 快照；不可用时不阻断改密。

### 1.2 接口

- `GET /business/password-security/summary`：风险摘要和未读数。
- `GET /business/password-security/class-policies`：教师任教行政班及锁状态。
- `GET|PUT /business/password-security/class-policy`：读取/切换指定行政班锁。
- `GET /business/password-security/events`：风险事件列表。
- `POST /business/password-security/events/{eventId}/read`：标记已读。
- `POST /business/password-security/events/{eventId}/handle`：标记已处理。
- `GET /business/password-security/audits`：审计明细。
- `PUT /business/extension/teacher/classes/{id}/members/{sid}/reset-password`：拓展班负责人重置成员密码。

所有教师管理接口都重新校验当前用户、学校和任教/拓展班归属，不能只信前端传参。

### 1.3 自助改密锁

`SysProfileController` 修改密码前读取学生档案，并由 `PasswordSecurityService.assertSelfChangeAllowed` 强制检查行政班锁。学生前端读取同一策略决定是否显示菜单与个人中心入口。锁开启时后端返回明确业务提示，教师重置接口不受影响。

### 1.4 重置与会话

教师重置和拓展班重置统一调用 `resetStudentPassword`：

1. 校验目标账号确为学生且与操作人同校。
2. 重置为初始密码 `123456`。
3. 删除密码错误计数。
4. 踢掉目标账号已有会话。
5. 写不含密码的审计。

### 1.5 IP 来源与可信代理

后端看到的直连地址是 `request.getRemoteAddr()`。生产 Nginx 与后端同机时，直连地址是 `127.0.0.1`，业务来源只能从 Nginx 写入的转发头读取。为防止学生伪造转发头，只有直连地址是 `127.0.0.1` 或 `::1` 时才信任代理头。

生产 Nginx 必须加入并在发布前备份配置：

```nginx
proxy_set_header X-Real-IP $remote_addr;
proxy_set_header X-Forwarded-For $remote_addr;
```

若缺失，所有学生可能都被归到 Nginx 本机地址；风险会误报，审计也无法定位真实来源。

### 1.6 风险规则

学生自助改密成功后，取优先来源：

1. 有机位助手设备 ID：按设备聚合。
2. 无设备但请求来自可信反代且 IP 有效：按请求 IP 聚合。
3. 两者都没有：不生成风险事件，但仍保留审计。

在同一学校、最近 10 分钟内查询不同目标学生数。达到 2 人时创建或更新一条未处理事件，并把未读记录投给这些学生所在班级的教师。审计保留 180 天。风险事件的清理 SQL 只删除超过 180 天且没有任何关联记录的事件；已有教师已读关联的事件不会自动删除，后续如需归档应另做保留策略。

## 2. 教研活动排序

`ResearchActivityMapper.xml` 中：

- 主题：`is_pinned DESC, create_time DESC, topic_id DESC`。
- 课程资源：置顶资源优先，其余 `create_time DESC, post_id DESC`。
- 回复：仍按 `create_time ASC, post_id ASC` 阅读。

回复、下载和最后活动时间仍作为展示数据保留，但不参与默认列表排序。

## 3. 自由分组

`ClassGroupingService` 支持两种自动生成输入：

- `mode=SIZE`：按每组人数向上取整得到组数。
- `mode=COUNT`：按指定组数连续切分，保留旧口径兼容。

保存时至少 1 组、最多等于学生人数；允许空组，但空组不得有组长；全部有效学生必须不重不漏，重复学生立即拒绝。前端新增删除当前组和新增空组按钮，删除非空组时先把成员退回未分配池，再要求教师重新分配后保存。

## 4. 打字历史

正式交卷成功后调用 `TypingHistoryService.append`，写 `biz_typing_submit_record`。比较键为：

`student_id + question_id + content_hash`

`content_hash` 对规范化题面做 SHA-256；题面改动后不会与旧题面混比。查询时取同一键历史最高速度与次数。历史记录写失败只记告警，不影响正式交卷。

## 5. 课堂实时榜

- `biz_lesson_assignment.typing_rank_enabled` 控制一课一班的开关，迁移默认值为 1。
- Redis 保存学生本次开始时间和课程班级榜，TTL 12 小时。
- 学生每 5 秒上报已输入正文；服务端重算正确前缀、速度和预估分。
- 返回结构只含前三、自己附近名次、本人条目和 `estimated` 标记，不含全班完整明细。
- 正式交卷后调用 `markFinal` 覆盖预估值；实时榜失败不能影响交卷。
- 教师课堂监控提供开关；关闭后学生端不再显示榜单。

## 6. 前端入口

- 教师首页：密码风险提示条。
- 班级管理：密码安全面板、班级锁开关、风险事件和审计明细。
- 拓展班成员抽屉：单人重置密码。
- 课堂监控：分组增删和打字榜开关。
- 学生首页：改密入口受班级锁控制、打字历史对比、实时榜。

## 7. 上线前置

1. 备份正式库并校验 SHA-256。
2. 执行 `sql/student_password_security_v1.sql` 与 `sql/typing_rank_history_v1.sql`。
3. 回读四张密码安全表、打字历史表和 `typing_rank_enabled` 列。
4. 备份并修改生产 Nginx 可信转发头，`nginx -t` 后 reload。
5. 发布后端 JAR 与前端 dist。
6. 用真实教师、拓展班、学生和目标班级验收后再登记产品更新。
