-- 打字题历史对比与课堂实时排行榜。
-- 历史记录只从上线后开始积累；实时榜按“课程-班级”默认开启，教师可关闭。

CREATE TABLE IF NOT EXISTS biz_typing_submit_record (
  record_id BIGINT NOT NULL AUTO_INCREMENT COMMENT '记录ID',
  student_id BIGINT NOT NULL COMMENT '学生ID',
  lesson_id BIGINT NOT NULL COMMENT '课程ID',
  question_id BIGINT NOT NULL COMMENT '打字题ID',
  content_hash CHAR(64) NOT NULL COMMENT '同一题面内容哈希，题面修改后不混比',
  score INT NULL COMMENT '本次得分',
  typing_speed INT NULL COMMENT '本次速度(字符/分钟)',
  accuracy_rate DECIMAL(7,4) NULL COMMENT '本次正确率(%)',
  completion_rate DECIMAL(7,4) NULL COMMENT '本次完成率(%)',
  time_spent_seconds INT NULL COMMENT '本次用时(秒)',
  completed_count INT NULL COMMENT '本次输入字数',
  correct_count INT NULL COMMENT '本次逐字正确字数',
  submit_time DATETIME NOT NULL COMMENT '正式提交时间',
  create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (record_id),
  KEY idx_typing_history_best (student_id, question_id, content_hash, typing_speed),
  KEY idx_typing_history_time (student_id, question_id, content_hash, submit_time),
  KEY idx_typing_history_lesson (lesson_id, question_id, submit_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='打字题正式提交历史';

SET @db = DATABASE();
SET @ddl = IF(
  (SELECT COUNT(*) FROM information_schema.columns
   WHERE table_schema=@db AND table_name='biz_lesson_assignment' AND column_name='typing_rank_enabled')=0,
  'ALTER TABLE biz_lesson_assignment ADD COLUMN typing_rank_enabled TINYINT NOT NULL DEFAULT 1 COMMENT ''课堂打字实时榜开关(1开 0关)''',
  'SELECT 1'
);
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
