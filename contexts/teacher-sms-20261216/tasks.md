# 2026-12-16 验证与后续任务

## 已完成

- 130 仅只读，124 个启用教师的普通手机号全部为空，3 人兼任教研员。前期单次接口实发，用户确认送达。
- 本机 sys_user 迁移前备份在仓库上级 backups/teacher_sms_local_20261216，SHA-256 为 `a9d86407c4af7455b772a2c92e9db6a810943abd6ee72e831353e17f69599e71`。连续执行两次后 9709 行，两列均无回填，唯一索引已核实。
- 后端 LoginAttemptGuardTest、TeacherMobileFlowTest、TeacherSmsTest 共 9 项全通过。使用专用空 Redis 实例并传入 `-Dsms.test.port=<本机隔离端口> -Dsms.test.local=true -DforkCount=0 -Dsurefire.failIfNoSpecifiedTests=false`，数据库用本机连接内临时表，短信、用户密码写入服务和会话注销服务用测试替身。覆盖兼任教师、未登录绑定拒绝、验证码重放和限流等。后端 package 通过。
- 独立 18089 后端与专用 Redis 实测，教师、纯教研员、学生登录均成功，仅教师错密有凭证，未绑定状态返回成功，匿名绑定及发绑定码为 401。旧常规课测试账号在本机不存在，改用零题考勤账号。测试实例已退出，原 8080 验证码接口 HTTP 200。独立实例的 LibreOffice 2004 端口启动异常，与短信测试无关，未验证文档转换。
- 前端 build:prod 内 115 项测试和发布检查通过。内置浏览器加载生产构建和本机模拟接口，验证错误入口、切换账号、未绑定提示、脱敏找回、模拟提交、弱密码优先、绑定弹窗、稍后再说及刷新、个人中心绑定。未对真实账号改密。

## 正式发布状态（2026-12-16 · 1.30.130）

- 130 已备份、执行 `sql/teacher_security_mobile_v1.sql`（两列 + 唯一索引回读一致）、切换 `releases/20261216_teacher_sms_v1`，并写入 `TEACHER_SMS_ENABLED=true` 由 `/proc/4121050/environ` 核验；产品更新 **208 / 1.30.130 / PUBLISHED**。
- 线上验收通过：首页与验证码 200、首页/JAR 哈希一致、真实教师 `/getInfo`、`/teacher/security/status` 返回 enabled=true、产品更新可见、journal ERROR 0。证据 `output/release-20261216-teacher-sms-130/online-verification.json`。
- 回退：`scripts/deploy/deploy_teacher_sms_20261216_130.py --mode rollback --backup-dir /data/backups/xueyeceping/20261216_115604_20261216_teacher_sms_v1`，恢复 1.30.129 配置与 `env.before`、208 转 DRAFT，保留新增列。
- 首次发布尝试因脚本列/索引元数据校验写错在切换前中止，线上仍为 1.30.129；修正脚本后重新备份并发布成功，详见 `contexts/RELEASE_LOG.md`。
- 临时开关关闭方法：删除或改 `shared/xueyeceping-130.env` 的 `TEACHER_SMS_ENABLED=false` 后重启 `xueyeceping-130`。

## 待办和回退

1. 短信服务可通过浏览器调用并返回验证码。上线前向提供方核实调用鉴权、独立随机生成、有效期内重复调用不会返回平台已发验证码、短信限额与日志脱敏。**发布时已按用户授权开启 `TEACHER_SMS_ENABLED=true`，但上述核实仍未提供证据。**
2. 在授权测试环境完成真实短信绑定、换号、重置、旧设备失效、管理员解绑、选校及冷却时间实测。未完成全业务回归；本轮未对真实教师发送短信或改密。
3. 正式库已执行迁移并发布 1.30.130；若回退需删除环境开关并重启或执行回退脚本，保留新增列。
