-- 课堂本节机位保护与相同作业文件提醒。
-- 仅新增独立表，不修改课程、答卷、成绩或机位常用绑定；执行后需发布配套后端并重启。

CREATE TABLE IF NOT EXISTS biz_lesson_seat_guard (
  lesson_id BIGINT NOT NULL COMMENT '课程ID',
  dept_id BIGINT NOT NULL COMMENT '学校ID',
  entry_year VARCHAR(16) NOT NULL COMMENT '入学年份',
  class_code VARCHAR(32) NOT NULL COMMENT '规范化班级编号',
  enabled TINYINT NOT NULL DEFAULT 0 COMMENT '本节保护开关，默认关闭',
  room_name VARCHAR(80) NULL COMMENT '教师确认时选择的机房',
  confirmed_by BIGINT NULL COMMENT '最近确认名单的教师用户ID',
  confirmed_at DATETIME NULL COMMENT '最近确认名单时间',
  updated_by BIGINT NULL COMMENT '最近修改开关的教师用户ID',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (lesson_id, dept_id, entry_year, class_code),
  KEY idx_seat_guard_class (dept_id, entry_year, class_code, enabled)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='普通课本节机位保护开关和冻结名单';

CREATE TABLE IF NOT EXISTS biz_lesson_seat_authorization (
  lesson_id BIGINT NOT NULL COMMENT '课程ID',
  dept_id BIGINT NOT NULL COMMENT '学校ID',
  entry_year VARCHAR(16) NOT NULL COMMENT '入学年份',
  class_code VARCHAR(32) NOT NULL COMMENT '规范化班级编号',
  student_id BIGINT NOT NULL COMMENT '学生ID',
  device_id CHAR(32) NOT NULL COMMENT '本机已认证机位设备ID',
  room_name VARCHAR(80) NULL COMMENT '确认时的机房名称快照',
  seat_name VARCHAR(40) NULL COMMENT '确认时的机位名称快照',
  local_ip VARCHAR(15) NULL COMMENT '确认时的电脑内网IP快照',
  approved_by BIGINT NOT NULL COMMENT '确认或批准换机的教师用户ID',
  approved_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (lesson_id, dept_id, entry_year, class_code, student_id),
  UNIQUE KEY uk_seat_auth_device (lesson_id, dept_id, entry_year, class_code, device_id),
  UNIQUE KEY uk_seat_auth_local_ip (lesson_id, dept_id, entry_year, class_code, local_ip)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='教师为本节课堂冻结的学生机位授权';

CREATE TABLE IF NOT EXISTS biz_lesson_seat_request (
  request_id BIGINT NOT NULL AUTO_INCREMENT,
  lesson_id BIGINT NOT NULL COMMENT '课程ID',
  dept_id BIGINT NOT NULL COMMENT '学校ID',
  entry_year VARCHAR(16) NOT NULL COMMENT '入学年份',
  class_code VARCHAR(32) NOT NULL COMMENT '规范化班级编号',
  student_id BIGINT NOT NULL COMMENT '学生ID',
  device_id CHAR(32) NOT NULL COMMENT '学生发起申请时所在设备ID',
  room_name VARCHAR(80) NULL,
  seat_name VARCHAR(40) NULL,
  local_ip VARCHAR(15) NULL,
  status VARCHAR(16) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING/APPROVED/REJECTED/CANCELLED',
  reason VARCHAR(200) NULL COMMENT '学生填写的换机原因',
  requested_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  handled_by BIGINT NULL,
  handled_at DATETIME NULL,
  handle_note VARCHAR(200) NULL,
  PRIMARY KEY (request_id),
  KEY idx_seat_request_class (lesson_id, dept_id, entry_year, class_code, status, requested_at),
  KEY idx_seat_request_student (lesson_id, dept_id, entry_year, class_code, student_id, status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='学生本节临时换机申请';

CREATE TABLE IF NOT EXISTS biz_lesson_seat_access_log (
  log_id BIGINT NOT NULL AUTO_INCREMENT,
  lesson_id BIGINT NOT NULL,
  dept_id BIGINT NOT NULL,
  entry_year VARCHAR(16) NOT NULL,
  class_code VARCHAR(32) NOT NULL,
  student_id BIGINT NOT NULL,
  device_id CHAR(32) NULL,
  room_name VARCHAR(80) NULL,
  seat_name VARCHAR(40) NULL,
  local_ip VARCHAR(15) NULL,
  action VARCHAR(32) NOT NULL COMMENT 'READ/UPLOAD/SUBMIT/DELETE/PASSWORD/SWITCH',
  resource_hint VARCHAR(200) NULL,
  allowed TINYINT NOT NULL DEFAULT 0,
  reason VARCHAR(200) NULL,
  occurred_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (log_id),
  KEY idx_seat_log_class (lesson_id, dept_id, entry_year, class_code, occurred_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='本节机位保护访问与拦截记录';

CREATE TABLE IF NOT EXISTS biz_practical_duplicate_ack (
  dept_id BIGINT NOT NULL,
  entry_year VARCHAR(16) NOT NULL,
  class_code VARCHAR(32) NOT NULL,
  lesson_id BIGINT NOT NULL,
  question_id BIGINT NOT NULL,
  sha256 CHAR(64) NOT NULL,
  acknowledged_by BIGINT NOT NULL,
  acknowledged_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (dept_id, entry_year, class_code, lesson_id, question_id, sha256)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='教师已核实的相同作业文件提示';

-- 若早期试跑已创建授权表但缺少内网 IP 唯一索引，这里补建；重复执行不会再次添加。
SET @db = DATABASE();
SET @ddl = IF(
  (SELECT COUNT(*) FROM information_schema.TABLES
   WHERE table_schema = @db AND table_name = 'biz_lesson_seat_authorization') > 0
  AND (SELECT COUNT(*) FROM information_schema.STATISTICS
       WHERE table_schema = @db AND table_name = 'biz_lesson_seat_authorization'
         AND index_name = 'uk_seat_auth_local_ip') = 0,
  'ALTER TABLE biz_lesson_seat_authorization ADD UNIQUE KEY uk_seat_auth_local_ip (lesson_id, dept_id, entry_year, class_code, local_ip)',
  'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
