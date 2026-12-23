-- 轻量情境分组绑定增量脚本（幂等可重复执行）
-- 1. 新增题库情境表 biz_question_context
CREATE TABLE IF NOT EXISTS biz_question_context (
    context_id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    title VARCHAR(200) NULL COMMENT '情境短标题(可选)',
    content TEXT NULL COMMENT '情境正文',
    media_json TEXT NULL COMMENT '情境图片引用(QuestionMedia schemaVersion=1，仅stem最多3张)',
    creator_id BIGINT NOT NULL COMMENT '创建人ID',
    create_by VARCHAR(64) DEFAULT '' COMMENT '创建者',
    create_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_by VARCHAR(64) DEFAULT '' COMMENT '更新者',
    update_time DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    KEY idx_question_context_creator (creator_id, create_time)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='题库共用情境材料';

-- 2. biz_question 新增所属情境与组内序号
SET @ddl = IF((SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='biz_question' AND column_name='context_id')=0,
    'ALTER TABLE biz_question ADD COLUMN context_id BIGINT NULL COMMENT ''所属情境ID''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = IF((SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='biz_question' AND column_name='context_order')=0,
    'ALTER TABLE biz_question ADD COLUMN context_order INT NULL COMMENT ''情境组内序号(从1开始)''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = IF((SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='biz_question' AND index_name='idx_question_context')=0,
    'ALTER TABLE biz_question ADD INDEX idx_question_context (context_id, context_order)', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 3. biz_lesson 与 biz_county_exam 新增随机抽取情境组数量
SET @ddl = IF((SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='biz_lesson' AND column_name='random_context_count')=0,
    'ALTER TABLE biz_lesson ADD COLUMN random_context_count INT DEFAULT 0 COMMENT ''随机抽取情境组数量(模式2有效，0表示不随机/全部必考)''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = IF((SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='biz_county_exam' AND column_name='random_context_count')=0,
    'ALTER TABLE biz_county_exam ADD COLUMN random_context_count INT DEFAULT 0 COMMENT ''随机抽取情境组数量(模式2有效，0表示不随机/全部必考)''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

-- 4. biz_county_exam_paper_question 个人抽测卷快照新增情境字段
SET @ddl = IF((SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='biz_county_exam_paper_question' AND column_name='context_id')=0,
    'ALTER TABLE biz_county_exam_paper_question ADD COLUMN context_id BIGINT NULL COMMENT ''情境ID快照''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = IF((SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='biz_county_exam_paper_question' AND column_name='context_order')=0,
    'ALTER TABLE biz_county_exam_paper_question ADD COLUMN context_order INT NULL COMMENT ''情境组内序号快照''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = IF((SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='biz_county_exam_paper_question' AND column_name='context_content')=0,
    'ALTER TABLE biz_county_exam_paper_question ADD COLUMN context_content TEXT NULL COMMENT ''情境正文快照''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;

SET @ddl = IF((SELECT COUNT(*) FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='biz_county_exam_paper_question' AND column_name='context_media_json')=0,
    'ALTER TABLE biz_county_exam_paper_question ADD COLUMN context_media_json TEXT NULL COMMENT ''情境图片引用快照''', 'SELECT 1');
PREPARE stmt FROM @ddl; EXECUTE stmt; DEALLOCATE PREPARE stmt;
