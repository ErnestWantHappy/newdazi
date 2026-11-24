-- 课程打字时长覆盖（2026-11-16）
-- 发布前对目标库备份，再执行本脚本；先迁移后更新并重启后端。
-- 历史关联保持 NULL，继续沿用题库时长；不回填、不更新 biz_question 或既有答案/成绩。
-- 前检：确认已选目标业务库，关联表存在；检查同名列（若已有，应为可空 INT）。
SELECT DATABASE() AS target_database;
SELECT column_name, column_type, is_nullable
FROM information_schema.columns
WHERE table_schema=DATABASE() AND table_name='biz_lesson_question'
  AND column_name='typing_duration_override';

SET @lesson_typing_ddl=IF((SELECT COUNT(*) FROM information_schema.columns
    WHERE table_schema=DATABASE() AND table_name='biz_lesson_question'
      AND column_name='typing_duration_override')=0,
    'ALTER TABLE biz_lesson_question ADD COLUMN typing_duration_override INT NULL DEFAULT NULL COMMENT ''本课程打字时长覆盖（分钟），空值沿用题库''',
    'SELECT 1');
PREPARE lesson_typing_stmt FROM @lesson_typing_ddl;
EXECUTE lesson_typing_stmt;
DEALLOCATE PREPARE lesson_typing_stmt;

-- 后检：列存在且可空；首次迁移覆盖数为 0，重复执行应保留已有覆盖值。
SELECT column_name, column_type, is_nullable
FROM information_schema.columns
WHERE table_schema=DATABASE() AND table_name='biz_lesson_question'
  AND column_name='typing_duration_override';
SELECT COUNT(*) AS overridden_relations,
       IFNULL(SUM(CASE WHEN typing_duration_override < 1 OR typing_duration_override > 30 THEN 1 ELSE 0 END), 0) AS invalid_overrides
FROM biz_lesson_question WHERE typing_duration_override IS NOT NULL;

-- 回退后端可保留此可空列，不回灌题库或答案；旧后端仍有保存课程修改原题的旧行为，回退后应暂停调整时长。
-- 如需物理回退，先备份课程覆盖数据、切回旧后端，再人工执行：
-- ALTER TABLE biz_lesson_question DROP COLUMN typing_duration_override;
