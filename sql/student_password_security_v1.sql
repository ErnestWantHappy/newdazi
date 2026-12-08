-- 学生密码安全：班级自助改密锁、改密审计、疑似批量改密预警与教师已读状态。
-- 只新增表，不修改历史密码、不回填历史日志；上线后开始记录。

CREATE TABLE IF NOT EXISTS biz_class_password_policy (
  policy_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '策略ID',
  dept_id BIGINT NOT NULL COMMENT '学校ID',
  entry_year VARCHAR(20) NOT NULL COMMENT '入学年份',
  class_code VARCHAR(20) NOT NULL COMMENT '班级编号',
  locked TINYINT NOT NULL DEFAULT 0 COMMENT '是否锁定学生自助改密(0否 1是)',
  update_by BIGINT NULL COMMENT '最后操作教师ID',
  update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '最后更新时间',
  PRIMARY KEY (policy_id),
  UNIQUE KEY uk_class_password_policy (dept_id, entry_year, class_code),
  KEY idx_class_password_policy_dept (dept_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='行政班学生自助改密策略';

CREATE TABLE IF NOT EXISTS biz_password_change_audit (
  audit_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '审计ID',
  dept_id BIGINT NOT NULL COMMENT '学校ID',
  operator_user_id BIGINT NULL COMMENT '操作账号用户ID',
  operator_username VARCHAR(64) NULL COMMENT '操作账号',
  operator_name VARCHAR(64) NULL COMMENT '操作账号姓名',
  target_student_id BIGINT NULL COMMENT '目标学生ID',
  target_user_id BIGINT NULL COMMENT '目标账号用户ID',
  target_username VARCHAR(64) NULL COMMENT '目标账号',
  target_student_name VARCHAR(64) NULL COMMENT '目标学生姓名',
  entry_year VARCHAR(20) NULL COMMENT '目标学生入学年份',
  class_code VARCHAR(20) NULL COMMENT '目标学生行政班编号',
  action VARCHAR(32) NOT NULL COMMENT '动作：SELF_CHANGE/TEACHER_RESET/EXTENSION_RESET/CLASS_LOCK/CLASS_UNLOCK',
  result VARCHAR(16) NOT NULL COMMENT '结果：SUCCESS/FAILED',
  reason VARCHAR(200) NULL COMMENT '失败或操作原因，不含密码',
  request_ip VARCHAR(64) NULL COMMENT '可信请求来源IP',
  direct_ip VARCHAR(64) NULL COMMENT '后端直连IP',
  proxy_trusted TINYINT NOT NULL DEFAULT 0 COMMENT '请求IP是否来自可信代理',
  seat_device_id VARCHAR(64) NULL COMMENT '机位助手设备ID快照',
  room_name VARCHAR(80) NULL COMMENT '机房名称快照',
  seat_name VARCHAR(40) NULL COMMENT '机位名称快照',
  seat_local_ip VARCHAR(64) NULL COMMENT '机位助手上报的真实内网IP',
  user_agent VARCHAR(500) NULL COMMENT '浏览器标识',
  risk_event_id BIGINT NULL COMMENT '关联的疑似风险事件ID',
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '发生时间',
  PRIMARY KEY (audit_id),
  KEY idx_password_audit_target (target_user_id, create_time),
  KEY idx_password_audit_operator (operator_user_id, create_time),
  KEY idx_password_audit_dept (dept_id, create_time),
  KEY idx_password_audit_signal (dept_id, action, result, create_time),
  KEY idx_password_audit_device (seat_device_id, create_time),
  KEY idx_password_audit_ip (request_ip, create_time),
  KEY idx_password_audit_risk (risk_event_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='学生密码修改审计';

CREATE TABLE IF NOT EXISTS biz_password_risk_event (
  event_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '事件ID',
  dept_id BIGINT NOT NULL COMMENT '学校ID',
  source_type VARCHAR(16) NOT NULL COMMENT '信号类型：DEVICE/IP',
  source_key VARCHAR(191) NOT NULL COMMENT '设备ID或可信IP',
  source_label VARCHAR(200) NULL COMMENT '给教师看的来源说明',
  target_count INT NOT NULL DEFAULT 0 COMMENT '涉及不同学生账号数',
  target_students_json TEXT NULL COMMENT '涉及学生快照JSON',
  first_change_time DATETIME NOT NULL COMMENT '窗口内首次改密时间',
  last_change_time DATETIME NOT NULL COMMENT '窗口内最近改密时间',
  status VARCHAR(16) NOT NULL DEFAULT 'OPEN' COMMENT '处理状态：OPEN/HANDLED',
  handled_by BIGINT NULL COMMENT '标记已处理教师ID',
  handled_by_name VARCHAR(64) NULL COMMENT '标记已处理教师姓名',
  handled_time DATETIME NULL COMMENT '标记已处理时间',
  handle_note VARCHAR(200) NULL COMMENT '处理说明',
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (event_id),
  KEY idx_password_risk_source (dept_id, source_type, source_key, last_change_time),
  KEY idx_password_risk_status (dept_id, status, last_change_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='疑似批量改密风险事件';

CREATE TABLE IF NOT EXISTS biz_password_risk_read (
  event_id BIGINT NOT NULL COMMENT '事件ID',
  user_id BIGINT NOT NULL COMMENT '教师用户ID',
  read_flag CHAR(1) NOT NULL DEFAULT 'N' COMMENT '是否已读',
  read_time DATETIME NULL COMMENT '已读时间',
  PRIMARY KEY (event_id, user_id),
  KEY idx_password_risk_read_user (user_id, read_flag)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='密码风险事件教师已读状态';

-- 兼容早期试跑时由服务器默认字符集创建的表；与现有 utf8mb4_general_ci 业务表保持一致。
SET @db = DATABASE();
SET @ddl = IF(
  (SELECT COUNT(*) FROM information_schema.TABLES
   WHERE table_schema=@db AND table_name='biz_class_password_policy'
     AND table_collation <> 'utf8mb4_general_ci') > 0,
  'ALTER TABLE biz_class_password_policy CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci',
  'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @ddl = IF(
  (SELECT COUNT(*) FROM information_schema.TABLES
   WHERE table_schema=@db AND table_name='biz_password_change_audit'
     AND table_collation <> 'utf8mb4_general_ci') > 0,
  'ALTER TABLE biz_password_change_audit CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci',
  'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @ddl = IF(
  (SELECT COUNT(*) FROM information_schema.TABLES
   WHERE table_schema=@db AND table_name='biz_password_risk_event'
     AND table_collation <> 'utf8mb4_general_ci') > 0,
  'ALTER TABLE biz_password_risk_event CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci',
  'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

SET @ddl = IF(
  (SELECT COUNT(*) FROM information_schema.TABLES
   WHERE table_schema=@db AND table_name='biz_password_risk_read'
     AND table_collation <> 'utf8mb4_general_ci') > 0,
  'ALTER TABLE biz_password_risk_read CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci',
  'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
