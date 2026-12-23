-- 班级题目版本绑定 v1。
-- 目标：
-- 1. 已产生作答的班级锁定当时题集，后续换题只供尚未开始的班级使用；
-- 2. 将“换题时被归档”的历史答案恢复为可查看、可批改的数据，原归档继续保留作审计。
-- 执行前必须完成目标库备份；脚本可重复执行。

CREATE TABLE IF NOT EXISTS biz_lesson_class_question
(
    id                        BIGINT       NOT NULL AUTO_INCREMENT,
    lesson_id                 BIGINT       NOT NULL,
    dept_id                   BIGINT       NOT NULL,
    entry_year                VARCHAR(20)  NOT NULL,
    class_code                VARCHAR(64)  NOT NULL,
    question_id               BIGINT       NOT NULL,
    question_score            BIGINT       NULL COMMENT '历史分值无法可靠还原时允许为空',
    order_num                 BIGINT       NOT NULL DEFAULT 1000,
    typing_duration_override  INT          NULL,
    locked_at                 DATETIME     NULL COMMENT '为空表示班级尚未产生作答，可跟随新模板',
    source                    VARCHAR(32)  NOT NULL,
    create_by                 VARCHAR(64)  NULL,
    create_time               DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    update_time               DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    UNIQUE KEY uk_lesson_class_question (lesson_id, dept_id, entry_year, class_code, question_id),
    KEY idx_lesson_class_question_class (dept_id, entry_year, class_code, lesson_id),
    KEY idx_lesson_class_question_lesson (lesson_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='班级锁定的课程题目快照';

-- 旧业务表使用 utf8mb4_general_ci；重复执行时也校正早期候选表的排序规则。
ALTER TABLE biz_lesson_class_question
    CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;

-- 记录已经完成存量回填的班级，保证模板以后再次变化时重跑脚本也不会追加绑定。
CREATE TABLE IF NOT EXISTS biz_lesson_class_question_migration
(
    lesson_id     BIGINT       NOT NULL,
    dept_id       BIGINT       NOT NULL,
    entry_year    VARCHAR(20)  NOT NULL,
    class_code    VARCHAR(64)  NOT NULL,
    batch         VARCHAR(64)  NOT NULL,
    completed_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (lesson_id, dept_id, entry_year, class_code),
    KEY idx_lesson_class_question_migration_batch (batch)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='班级题目绑定存量迁移完成标记';

ALTER TABLE biz_lesson_class_question_migration
    CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;

DROP PROCEDURE IF EXISTS migrate_lesson_class_question_binding_v1;
DELIMITER $$
CREATE PROCEDURE migrate_lesson_class_question_binding_v1()
BEGIN
    DECLARE archived_target_count INT DEFAULT 0;
    DECLARE archived_restored_count INT DEFAULT 0;
    DECLARE normalized_student_rows INT DEFAULT 0;
    DECLARE normalized_teacher_rows INT DEFAULT 0;
    DECLARE normalized_assignment_rows INT DEFAULT 0;
    DECLARE normalized_scope_rows INT DEFAULT 0;
    DECLARE duplicate_teacher_class_rows INT DEFAULT 0;
    DECLARE duplicate_assignment_rows INT DEFAULT 0;
    DECLARE duplicate_scope_rows INT DEFAULT 0;

    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        DROP TEMPORARY TABLE IF EXISTS tmp_lesson_class_scope_v1;
        DROP TEMPORARY TABLE IF EXISTS tmp_restorable_archive_v1;
        RESIGNAL;
    END;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'biz_student_answer_orphan_archive'
          AND column_name = 'practical_artifact_id'
    ) THEN
        ALTER TABLE biz_student_answer_orphan_archive
            ADD COLUMN practical_artifact_id BIGINT NULL COMMENT '逻辑作品ID';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'biz_student_answer_orphan_archive'
          AND column_name = 'practical_version_id'
    ) THEN
        ALTER TABLE biz_student_answer_orphan_archive
            ADD COLUMN practical_version_id BIGINT NULL COMMENT '当前提交版本ID';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'biz_student_answer_orphan_archive_meta'
          AND column_name = 'restored_at'
    ) THEN
        ALTER TABLE biz_student_answer_orphan_archive_meta
            ADD COLUMN restored_at DATETIME NULL COMMENT '恢复到在线答案表的时间';
    END IF;
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.columns
        WHERE table_schema = DATABASE()
          AND table_name = 'biz_student_answer_orphan_archive_meta'
          AND column_name = 'restore_batch'
    ) THEN
        ALTER TABLE biz_student_answer_orphan_archive_meta
            ADD COLUMN restore_batch VARCHAR(64) NULL COMMENT '恢复批次';
    END IF;

    START TRANSACTION;

    -- 历史班号可能仍带前导零（如 04）；先排除合并后冲突，再统一成与运行时一致的规范键。
    SELECT COUNT(*) INTO duplicate_teacher_class_rows
    FROM (
        SELECT 1
        FROM biz_teacher_class
        GROUP BY user_id, dept_id, entry_year,
                 CASE
                     WHEN REPLACE(TRIM(class_code), '班', '') REGEXP '^[0-9]{1,2}$'
                     THEN CAST(CAST(REPLACE(TRIM(class_code), '班', '') AS UNSIGNED) AS CHAR)
                     ELSE REPLACE(TRIM(class_code), '班', '')
                 END COLLATE utf8mb4_general_ci
        HAVING COUNT(*) > 1
    ) duplicate_rows;
    SELECT COUNT(*) INTO duplicate_assignment_rows
    FROM (
        SELECT 1
        FROM biz_lesson_assignment
        GROUP BY dept_id, entry_year,
                 CASE
                     WHEN REPLACE(TRIM(class_code), '班', '') REGEXP '^[0-9]{1,2}$'
                     THEN CAST(CAST(REPLACE(TRIM(class_code), '班', '') AS UNSIGNED) AS CHAR)
                     ELSE REPLACE(TRIM(class_code), '班', '')
                 END COLLATE utf8mb4_general_ci
        HAVING COUNT(*) > 1
    ) duplicate_rows;
    SELECT COUNT(*) INTO duplicate_scope_rows
    FROM (
        SELECT 1
        FROM biz_lesson_class_scope
        GROUP BY lesson_id, dept_id, entry_year,
                 CASE
                     WHEN REPLACE(TRIM(class_code), '班', '') REGEXP '^[0-9]{1,2}$'
                     THEN CAST(CAST(REPLACE(TRIM(class_code), '班', '') AS UNSIGNED) AS CHAR)
                     ELSE REPLACE(TRIM(class_code), '班', '')
                 END COLLATE utf8mb4_general_ci
        HAVING COUNT(*) > 1
    ) duplicate_rows;
    IF duplicate_teacher_class_rows > 0 OR duplicate_assignment_rows > 0
            OR duplicate_scope_rows > 0 THEN
        ROLLBACK;
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = '班号规范化后存在重复关系，请先核对教师班级、指派或班级范围数据';
    END IF;

    UPDATE biz_student
    SET class_code = CASE
        WHEN REPLACE(TRIM(class_code), '班', '') REGEXP '^[0-9]{1,2}$'
        THEN CAST(CAST(REPLACE(TRIM(class_code), '班', '') AS UNSIGNED) AS CHAR)
        ELSE REPLACE(TRIM(class_code), '班', '')
    END
    WHERE class_code IS NOT NULL
      AND class_code <> CASE
          WHEN REPLACE(TRIM(class_code), '班', '') REGEXP '^[0-9]{1,2}$'
          THEN CAST(CAST(REPLACE(TRIM(class_code), '班', '') AS UNSIGNED) AS CHAR)
          ELSE REPLACE(TRIM(class_code), '班', '')
      END COLLATE utf8mb4_general_ci;
    SET normalized_student_rows = ROW_COUNT();

    UPDATE biz_teacher_class
    SET class_code = CASE
        WHEN REPLACE(TRIM(class_code), '班', '') REGEXP '^[0-9]{1,2}$'
        THEN CAST(CAST(REPLACE(TRIM(class_code), '班', '') AS UNSIGNED) AS CHAR)
        ELSE REPLACE(TRIM(class_code), '班', '')
    END
    WHERE class_code <> CASE
        WHEN REPLACE(TRIM(class_code), '班', '') REGEXP '^[0-9]{1,2}$'
        THEN CAST(CAST(REPLACE(TRIM(class_code), '班', '') AS UNSIGNED) AS CHAR)
        ELSE REPLACE(TRIM(class_code), '班', '')
    END COLLATE utf8mb4_general_ci;
    SET normalized_teacher_rows = ROW_COUNT();

    UPDATE biz_lesson_assignment
    SET class_code = CASE
        WHEN REPLACE(TRIM(class_code), '班', '') REGEXP '^[0-9]{1,2}$'
        THEN CAST(CAST(REPLACE(TRIM(class_code), '班', '') AS UNSIGNED) AS CHAR)
        ELSE REPLACE(TRIM(class_code), '班', '')
    END
    WHERE class_code <> CASE
        WHEN REPLACE(TRIM(class_code), '班', '') REGEXP '^[0-9]{1,2}$'
        THEN CAST(CAST(REPLACE(TRIM(class_code), '班', '') AS UNSIGNED) AS CHAR)
        ELSE REPLACE(TRIM(class_code), '班', '')
    END COLLATE utf8mb4_general_ci;
    SET normalized_assignment_rows = ROW_COUNT();

    UPDATE biz_lesson_class_scope
    SET class_code = CASE
        WHEN REPLACE(TRIM(class_code), '班', '') REGEXP '^[0-9]{1,2}$'
        THEN CAST(CAST(REPLACE(TRIM(class_code), '班', '') AS UNSIGNED) AS CHAR)
        ELSE REPLACE(TRIM(class_code), '班', '')
    END
    WHERE class_code <> CASE
        WHEN REPLACE(TRIM(class_code), '班', '') REGEXP '^[0-9]{1,2}$'
        THEN CAST(CAST(REPLACE(TRIM(class_code), '班', '') AS UNSIGNED) AS CHAR)
        ELSE REPLACE(TRIM(class_code), '班', '')
    END COLLATE utf8mb4_general_ci;
    SET normalized_scope_rows = ROW_COUNT();

    -- 稳定班级表同时并入新 scope 与遗留 assignment 行，避免旧班只恢复答案却没有题目绑定。
    DROP TEMPORARY TABLE IF EXISTS tmp_lesson_class_scope_v1;
    CREATE TEMPORARY TABLE tmp_lesson_class_scope_v1
    (
        lesson_id           BIGINT       NOT NULL,
        dept_id             BIGINT       NOT NULL,
        entry_year          VARCHAR(20)  NOT NULL,
        class_code          VARCHAR(64)  NOT NULL,
        current_assigned    TINYINT      NOT NULL,
        first_assigned_time DATETIME     NULL,
        PRIMARY KEY (lesson_id, dept_id, entry_year, class_code)
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

    INSERT INTO tmp_lesson_class_scope_v1
        (lesson_id, dept_id, entry_year, class_code, current_assigned, first_assigned_time)
    SELECT
        scope_row.lesson_id,
        scope_row.dept_id,
        scope_row.entry_year,
        CASE
            WHEN REPLACE(TRIM(scope_row.class_code), '班', '') REGEXP '^[0-9]{1,2}$'
            THEN CAST(CAST(REPLACE(TRIM(scope_row.class_code), '班', '') AS UNSIGNED) AS CHAR)
            ELSE REPLACE(TRIM(scope_row.class_code), '班', '')
        END,
        scope_row.current_assigned,
        scope_row.first_assigned_time
    FROM biz_lesson_class_scope scope_row;

    INSERT INTO tmp_lesson_class_scope_v1
        (lesson_id, dept_id, entry_year, class_code, current_assigned, first_assigned_time)
    SELECT
        assignment.lesson_id,
        assignment.dept_id,
        assignment.entry_year,
        CASE
            WHEN REPLACE(TRIM(assignment.class_code), '班', '') REGEXP '^[0-9]{1,2}$'
            THEN CAST(CAST(REPLACE(TRIM(assignment.class_code), '班', '') AS UNSIGNED) AS CHAR)
            ELSE REPLACE(TRIM(assignment.class_code), '班', '')
        END,
        1,
        MIN(assignment.assign_time)
    FROM biz_lesson_assignment assignment
    GROUP BY assignment.lesson_id, assignment.dept_id, assignment.entry_year,
             CASE
                 WHEN REPLACE(TRIM(assignment.class_code), '班', '') REGEXP '^[0-9]{1,2}$'
                 THEN CAST(CAST(REPLACE(TRIM(assignment.class_code), '班', '') AS UNSIGNED) AS CHAR)
                 ELSE REPLACE(TRIM(assignment.class_code), '班', '')
             END
    ON DUPLICATE KEY UPDATE
        current_assigned = GREATEST(current_assigned, VALUES(current_assigned)),
        first_assigned_time = CASE
            WHEN first_assigned_time IS NULL THEN VALUES(first_assigned_time)
            WHEN VALUES(first_assigned_time) IS NULL THEN first_assigned_time
            ELSE LEAST(first_assigned_time, VALUES(first_assigned_time))
        END;

    -- 先按历史答案所属学生还原被换掉的原题；分值优先取同课同题最新评分快照。
    INSERT IGNORE INTO biz_lesson_class_question
        (lesson_id, dept_id, entry_year, class_code, question_id, question_score,
         order_num, typing_duration_override, locked_at, source, create_by, create_time, update_time)
    SELECT
        archived.lesson_id,
        user_row.dept_id,
        student.entry_year,
        scope_row.class_code,
        archived.question_id,
        COALESCE(
            (
                SELECT rubric.question_score
                FROM biz_practical_rubric_snapshot rubric
                WHERE rubric.lesson_id = archived.lesson_id
                  AND rubric.question_id = archived.question_id
                ORDER BY rubric.snapshot_version DESC, rubric.snapshot_id DESC
                LIMIT 1
            ),
            current_relation.question_score
        ),
        COALESCE(current_relation.order_num, 1000),
        current_relation.typing_duration_override,
        MIN(meta.archived_at),
        'ARCHIVE_BACKFILL',
        'lesson_class_question_binding_v1',
        NOW(),
        NOW()
    FROM biz_student_answer_orphan_archive archived
    INNER JOIN biz_student_answer_orphan_archive_meta meta
        ON meta.answer_id = archived.answer_id
    INNER JOIN biz_question question_row
        ON question_row.question_id = archived.question_id
    INNER JOIN biz_student student
        ON student.student_id = archived.student_id
    INNER JOIN sys_user user_row
        ON user_row.user_id = student.user_id
    INNER JOIN tmp_lesson_class_scope_v1 scope_row
        ON scope_row.lesson_id = archived.lesson_id
       AND scope_row.dept_id = user_row.dept_id
       AND scope_row.entry_year = student.entry_year
       AND scope_row.class_code = CASE
           WHEN REPLACE(TRIM(student.class_code), '班', '') REGEXP '^[0-9]{1,2}$'
           THEN CAST(CAST(REPLACE(TRIM(student.class_code), '班', '') AS UNSIGNED) AS CHAR)
           ELSE REPLACE(TRIM(student.class_code), '班', '')
       END COLLATE utf8mb4_general_ci
    LEFT JOIN biz_lesson_question current_relation
        ON current_relation.lesson_id = archived.lesson_id
       AND current_relation.question_id = archived.question_id
    WHERE meta.orphan_reason = 'lesson_question_removed'
      AND NOT EXISTS (
          SELECT 1
          FROM biz_lesson_class_question_migration migration
          WHERE migration.lesson_id = scope_row.lesson_id
            AND migration.dept_id = scope_row.dept_id
            AND migration.entry_year = scope_row.entry_year
            AND migration.class_code = scope_row.class_code
      )
    GROUP BY archived.lesson_id, user_row.dept_id, student.entry_year, scope_row.class_code,
             archived.question_id, current_relation.question_score, current_relation.order_num,
             current_relation.typing_duration_override;

    -- 没有归档答案的当前班直接复制模板；有换题记录的班只补入首次指派的当天以前已存在的题，
    -- 避免把换题后新建的题错误塞回历史班。
    INSERT IGNORE INTO biz_lesson_class_question
        (lesson_id, dept_id, entry_year, class_code, question_id, question_score,
         order_num, typing_duration_override, locked_at, source, create_by, create_time, update_time)
    SELECT
        lesson_question.lesson_id,
        scope_row.dept_id,
        scope_row.entry_year,
        scope_row.class_code,
        lesson_question.question_id,
        lesson_question.question_score,
        lesson_question.order_num,
        lesson_question.typing_duration_override,
        NULL,
        'CURRENT_COPY',
        'lesson_class_question_binding_v1',
        NOW(),
        NOW()
    FROM tmp_lesson_class_scope_v1 scope_row
    INNER JOIN biz_lesson_question lesson_question
        ON lesson_question.lesson_id = scope_row.lesson_id
    INNER JOIN biz_question question_row
        ON question_row.question_id = lesson_question.question_id
    WHERE NOT EXISTS (
              SELECT 1
              FROM biz_lesson_class_question_migration migration
              WHERE migration.lesson_id = scope_row.lesson_id
                AND migration.dept_id = scope_row.dept_id
                AND migration.entry_year = scope_row.entry_year
                AND migration.class_code = scope_row.class_code
          )
      AND (
          NOT EXISTS (
              SELECT 1
              FROM biz_lesson_class_question archived_binding
              WHERE archived_binding.lesson_id = scope_row.lesson_id
                AND archived_binding.dept_id = scope_row.dept_id
                AND archived_binding.entry_year = scope_row.entry_year
                AND archived_binding.class_code = scope_row.class_code
                AND archived_binding.source = 'ARCHIVE_BACKFILL'
          )
          OR question_row.create_time IS NULL
          OR question_row.create_time <= COALESCE(
                 scope_row.first_assigned_time,
                 (
                     SELECT MIN(archived_meta.archived_at)
                     FROM biz_student_answer_orphan_archive archived_answer
                     INNER JOIN biz_student_answer_orphan_archive_meta archived_meta
                         ON archived_meta.answer_id = archived_answer.answer_id
                     INNER JOIN biz_student archived_student
                         ON archived_student.student_id = archived_answer.student_id
                     INNER JOIN sys_user archived_user
                         ON archived_user.user_id = archived_student.user_id
                     WHERE archived_meta.orphan_reason = 'lesson_question_removed'
                       AND archived_answer.lesson_id = scope_row.lesson_id
                       AND archived_user.dept_id = scope_row.dept_id
                       AND archived_student.entry_year = scope_row.entry_year
                       AND CASE
                           WHEN REPLACE(TRIM(archived_student.class_code), '班', '') REGEXP '^[0-9]{1,2}$'
                           THEN CAST(CAST(REPLACE(TRIM(archived_student.class_code), '班', '') AS UNSIGNED) AS CHAR)
                           ELSE REPLACE(TRIM(archived_student.class_code), '班', '')
                       END COLLATE utf8mb4_general_ci = scope_row.class_code
                 ),
                 NOW()
             )
          OR EXISTS (
              SELECT 1
              FROM biz_student_answer answer
              INNER JOIN biz_student student ON student.student_id = answer.student_id
              INNER JOIN sys_user user_row ON user_row.user_id = student.user_id
              WHERE answer.lesson_id = scope_row.lesson_id
                AND answer.question_id = lesson_question.question_id
                AND user_row.dept_id = scope_row.dept_id
                AND student.entry_year = scope_row.entry_year
                AND CASE
                    WHEN REPLACE(TRIM(student.class_code), '班', '') REGEXP '^[0-9]{1,2}$'
                    THEN CAST(CAST(REPLACE(TRIM(student.class_code), '班', '') AS UNSIGNED) AS CHAR)
                    ELSE REPLACE(TRIM(student.class_code), '班', '')
                END COLLATE utf8mb4_general_ci = scope_row.class_code
          )
          OR EXISTS (
              SELECT 1
              FROM biz_student_task_state task_state
              INNER JOIN biz_student student ON student.student_id = task_state.student_id
              INNER JOIN sys_user user_row ON user_row.user_id = student.user_id
              WHERE task_state.lesson_id = scope_row.lesson_id
                AND task_state.question_id = lesson_question.question_id
                AND task_state.task_state <> 'NOT_ENTERED'
                AND user_row.dept_id = scope_row.dept_id
                AND student.entry_year = scope_row.entry_year
                AND CASE
                    WHEN REPLACE(TRIM(student.class_code), '班', '') REGEXP '^[0-9]{1,2}$'
                    THEN CAST(CAST(REPLACE(TRIM(student.class_code), '班', '') AS UNSIGNED) AS CHAR)
                    ELSE REPLACE(TRIM(student.class_code), '班', '')
                END COLLATE utf8mb4_general_ci = scope_row.class_code
          )
          OR EXISTS (
              SELECT 1
              FROM biz_practical_artifact artifact
              INNER JOIN biz_student student ON student.student_id = artifact.student_id
              INNER JOIN sys_user user_row ON user_row.user_id = student.user_id
              WHERE artifact.context_type = 'LESSON'
                AND artifact.context_id = scope_row.lesson_id
                AND artifact.question_id = lesson_question.question_id
                AND user_row.dept_id = scope_row.dept_id
                AND student.entry_year = scope_row.entry_year
                AND CASE
                    WHEN REPLACE(TRIM(student.class_code), '班', '') REGEXP '^[0-9]{1,2}$'
                    THEN CAST(CAST(REPLACE(TRIM(student.class_code), '班', '') AS UNSIGNED) AS CHAR)
                    ELSE REPLACE(TRIM(student.class_code), '班', '')
                END COLLATE utf8mb4_general_ci = scope_row.class_code
          )
          OR EXISTS (
              SELECT 1
              FROM biz_programming_submission submission
              INNER JOIN biz_student student ON student.student_id = submission.student_id
              INNER JOIN sys_user user_row ON user_row.user_id = student.user_id
              WHERE submission.lesson_id = scope_row.lesson_id
                AND submission.question_id = lesson_question.question_id
                AND user_row.dept_id = scope_row.dept_id
                AND student.entry_year = scope_row.entry_year
                AND CASE
                    WHEN REPLACE(TRIM(student.class_code), '班', '') REGEXP '^[0-9]{1,2}$'
                    THEN CAST(CAST(REPLACE(TRIM(student.class_code), '班', '') AS UNSIGNED) AS CHAR)
                    ELSE REPLACE(TRIM(student.class_code), '班', '')
                END COLLATE utf8mb4_general_ci = scope_row.class_code
          )
      );

    -- 已归档的旧答案恢复回在线答案表；仅恢复课程/题目/学生/班级仍有效且不与在线表冲突的行。
    DROP TEMPORARY TABLE IF EXISTS tmp_restorable_archive_v1;
    CREATE TEMPORARY TABLE tmp_restorable_archive_v1
    (
        answer_id BIGINT NOT NULL PRIMARY KEY
    ) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci;

    INSERT INTO tmp_restorable_archive_v1 (answer_id)
    SELECT MAX(archived.answer_id)
    FROM biz_student_answer_orphan_archive archived
    INNER JOIN biz_student_answer_orphan_archive_meta meta
        ON meta.answer_id = archived.answer_id
    INNER JOIN biz_lesson lesson_row
        ON lesson_row.lesson_id = archived.lesson_id
    INNER JOIN biz_question question_row
        ON question_row.question_id = archived.question_id
    INNER JOIN biz_student student
        ON student.student_id = archived.student_id
    INNER JOIN sys_user user_row
        ON user_row.user_id = student.user_id
    INNER JOIN tmp_lesson_class_scope_v1 scope_row
        ON scope_row.lesson_id = archived.lesson_id
       AND scope_row.dept_id = user_row.dept_id
       AND scope_row.entry_year = student.entry_year
       AND scope_row.class_code = CASE
           WHEN REPLACE(TRIM(student.class_code), '班', '') REGEXP '^[0-9]{1,2}$'
           THEN CAST(CAST(REPLACE(TRIM(student.class_code), '班', '') AS UNSIGNED) AS CHAR)
           ELSE REPLACE(TRIM(student.class_code), '班', '')
       END COLLATE utf8mb4_general_ci
    WHERE meta.orphan_reason = 'lesson_question_removed'
      AND NOT EXISTS (
          SELECT 1
          FROM biz_student_answer existing_live
          WHERE existing_live.student_id = archived.student_id
            AND existing_live.lesson_id = archived.lesson_id
            AND existing_live.question_id = archived.question_id
            AND existing_live.answer_id <> archived.answer_id
      )
    GROUP BY archived.student_id, archived.lesson_id, archived.question_id;

    SELECT COUNT(*) INTO archived_target_count
    FROM tmp_restorable_archive_v1;

    INSERT IGNORE INTO biz_student_answer
        (answer_id, student_id, lesson_id, question_id, student_answer, is_correct, score,
         answer_time, submit_time, typing_speed, accuracy_rate, completion_rate,
         preview_status, preview_path, preview_retry_count, preview_last_retry_time,
         preview_error_message, practical_artifact_id, practical_version_id)
    SELECT
        archived.answer_id, archived.student_id, archived.lesson_id, archived.question_id,
        archived.student_answer, archived.is_correct, archived.score,
        archived.answer_time, archived.submit_time, archived.typing_speed,
        archived.accuracy_rate, archived.completion_rate,
        archived.preview_status, archived.preview_path, archived.preview_retry_count,
        archived.preview_last_retry_time, archived.preview_error_message,
        archived.practical_artifact_id, archived.practical_version_id
    FROM biz_student_answer_orphan_archive archived
    INNER JOIN tmp_restorable_archive_v1 target
        ON target.answer_id = archived.answer_id;

    SELECT COUNT(*) INTO archived_restored_count
    FROM tmp_restorable_archive_v1 target
    INNER JOIN biz_student_answer_orphan_archive archived
        ON archived.answer_id = target.answer_id
    INNER JOIN biz_student_answer live_answer
        ON live_answer.answer_id = archived.answer_id
       AND live_answer.student_id = archived.student_id
       AND live_answer.lesson_id = archived.lesson_id
       AND live_answer.question_id = archived.question_id;
    IF archived_restored_count <> archived_target_count THEN
        ROLLBACK;
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = '历史答案恢复数量不一致，班级题目绑定迁移已回滚';
    END IF;

    UPDATE biz_student_answer_orphan_archive_meta meta
    INNER JOIN tmp_restorable_archive_v1 target
        ON target.answer_id = meta.answer_id
    INNER JOIN biz_student_answer live_answer
        ON live_answer.answer_id = meta.answer_id
    SET meta.restored_at = COALESCE(meta.restored_at, NOW()),
        meta.restore_batch = COALESCE(meta.restore_batch, 'lesson_class_question_binding_v1')
    WHERE meta.orphan_reason = 'lesson_question_removed';

    -- 已经产生答案、任务状态或作品的班级一律锁定题集；未开始的班仍可跟随新版。
    UPDATE biz_lesson_class_question binding_row
    INNER JOIN tmp_lesson_class_scope_v1 scope_row
        ON scope_row.lesson_id = binding_row.lesson_id
       AND scope_row.dept_id = binding_row.dept_id
       AND scope_row.entry_year = binding_row.entry_year
       AND scope_row.class_code = binding_row.class_code
    SET binding_row.locked_at = COALESCE(binding_row.locked_at, NOW()),
        binding_row.update_time = NOW()
    WHERE binding_row.locked_at IS NULL
      AND (
          EXISTS (
              SELECT 1
              FROM biz_student_answer answer
              INNER JOIN biz_student student ON student.student_id = answer.student_id
              INNER JOIN sys_user user_row ON user_row.user_id = student.user_id
              WHERE answer.lesson_id = binding_row.lesson_id
                AND user_row.dept_id = binding_row.dept_id
                AND student.entry_year = binding_row.entry_year
                AND CASE
                    WHEN REPLACE(TRIM(student.class_code), '班', '') REGEXP '^[0-9]{1,2}$'
                    THEN CAST(CAST(REPLACE(TRIM(student.class_code), '班', '') AS UNSIGNED) AS CHAR)
                    ELSE REPLACE(TRIM(student.class_code), '班', '')
                END COLLATE utf8mb4_general_ci = binding_row.class_code
          )
          OR EXISTS (
              SELECT 1
              FROM biz_student_task_state task_state
              INNER JOIN biz_student student ON student.student_id = task_state.student_id
              INNER JOIN sys_user user_row ON user_row.user_id = student.user_id
              WHERE task_state.lesson_id = binding_row.lesson_id
                AND task_state.task_state <> 'NOT_ENTERED'
                AND user_row.dept_id = binding_row.dept_id
                AND student.entry_year = binding_row.entry_year
                AND CASE
                    WHEN REPLACE(TRIM(student.class_code), '班', '') REGEXP '^[0-9]{1,2}$'
                    THEN CAST(CAST(REPLACE(TRIM(student.class_code), '班', '') AS UNSIGNED) AS CHAR)
                    ELSE REPLACE(TRIM(student.class_code), '班', '')
                END COLLATE utf8mb4_general_ci = binding_row.class_code
          )
          OR EXISTS (
              SELECT 1
              FROM biz_practical_artifact artifact
              INNER JOIN biz_student student ON student.student_id = artifact.student_id
              INNER JOIN sys_user user_row ON user_row.user_id = student.user_id
              WHERE artifact.context_type = 'LESSON'
                AND artifact.context_id = binding_row.lesson_id
                AND user_row.dept_id = binding_row.dept_id
                AND student.entry_year = binding_row.entry_year
                AND CASE
                    WHEN REPLACE(TRIM(student.class_code), '班', '') REGEXP '^[0-9]{1,2}$'
                    THEN CAST(CAST(REPLACE(TRIM(student.class_code), '班', '') AS UNSIGNED) AS CHAR)
                    ELSE REPLACE(TRIM(student.class_code), '班', '')
                END COLLATE utf8mb4_general_ci = binding_row.class_code
          )
          OR EXISTS (
              SELECT 1
              FROM biz_programming_submission submission
              INNER JOIN biz_student student ON student.student_id = submission.student_id
              INNER JOIN sys_user user_row ON user_row.user_id = student.user_id
              WHERE submission.lesson_id = binding_row.lesson_id
                AND user_row.dept_id = binding_row.dept_id
                AND student.entry_year = binding_row.entry_year
                AND CASE
                    WHEN REPLACE(TRIM(student.class_code), '班', '') REGEXP '^[0-9]{1,2}$'
                    THEN CAST(CAST(REPLACE(TRIM(student.class_code), '班', '') AS UNSIGNED) AS CHAR)
                    ELSE REPLACE(TRIM(student.class_code), '班', '')
                END COLLATE utf8mb4_general_ci = binding_row.class_code
          )
          OR EXISTS (
              SELECT 1
              FROM biz_flowchart_draft draft
              INNER JOIN biz_student student ON student.student_id = draft.student_id
              INNER JOIN sys_user user_row ON user_row.user_id = student.user_id
              WHERE draft.lesson_id = binding_row.lesson_id
                AND user_row.dept_id = binding_row.dept_id
                AND student.entry_year = binding_row.entry_year
                AND CASE
                    WHEN REPLACE(TRIM(student.class_code), '班', '') REGEXP '^[0-9]{1,2}$'
                    THEN CAST(CAST(REPLACE(TRIM(student.class_code), '班', '') AS UNSIGNED) AS CHAR)
                    ELSE REPLACE(TRIM(student.class_code), '班', '')
                END COLLATE utf8mb4_general_ci = binding_row.class_code
          )
          OR EXISTS (
              SELECT 1
              FROM biz_programming_draft draft
              INNER JOIN biz_student student ON student.student_id = draft.student_id
              INNER JOIN sys_user user_row ON user_row.user_id = student.user_id
              WHERE draft.lesson_id = binding_row.lesson_id
                AND user_row.dept_id = binding_row.dept_id
                AND student.entry_year = binding_row.entry_year
                AND CASE
                    WHEN REPLACE(TRIM(student.class_code), '班', '') REGEXP '^[0-9]{1,2}$'
                    THEN CAST(CAST(REPLACE(TRIM(student.class_code), '班', '') AS UNSIGNED) AS CHAR)
                    ELSE REPLACE(TRIM(student.class_code), '班', '')
                END COLLATE utf8mb4_general_ci = binding_row.class_code
          )
      );

    INSERT IGNORE INTO biz_lesson_class_question_migration
        (lesson_id, dept_id, entry_year, class_code, batch, completed_at)
    SELECT scope_row.lesson_id, scope_row.dept_id, scope_row.entry_year, scope_row.class_code,
           'lesson_class_question_binding_v1', NOW()
    FROM tmp_lesson_class_scope_v1 scope_row;

    COMMIT;
    DROP TEMPORARY TABLE IF EXISTS tmp_restorable_archive_v1;
    DROP TEMPORARY TABLE IF EXISTS tmp_lesson_class_scope_v1;
END$$
DELIMITER ;

CALL migrate_lesson_class_question_binding_v1();
DROP PROCEDURE migrate_lesson_class_question_binding_v1;

SELECT
    COUNT(*) AS binding_rows,
    COUNT(DISTINCT lesson_id) AS bound_lessons,
    SUM(locked_at IS NOT NULL) AS locked_rows,
    SUM(locked_at IS NULL) AS editable_rows,
    SUM(source = 'ARCHIVE_BACKFILL') AS archived_question_rows,
    SUM(question_score IS NULL) AS null_score_binding_rows
FROM biz_lesson_class_question;

SELECT
    COUNT(*) AS archived_answer_rows,
    SUM(restored_at IS NOT NULL) AS restored_answer_rows,
    SUM(restored_at IS NULL) AS unrestored_archived_answer_rows
FROM biz_student_answer_orphan_archive_meta
WHERE orphan_reason = 'lesson_question_removed';

SELECT
    (SELECT COUNT(*) FROM biz_student WHERE class_code IS NOT NULL
      AND class_code <> CASE
          WHEN REPLACE(TRIM(class_code), '班', '') REGEXP '^[0-9]{1,2}$'
          THEN CAST(CAST(REPLACE(TRIM(class_code), '班', '') AS UNSIGNED) AS CHAR)
          ELSE REPLACE(TRIM(class_code), '班', '')
      END COLLATE utf8mb4_general_ci) AS remaining_student_noncanonical,
    (SELECT COUNT(*) FROM biz_teacher_class
      WHERE class_code <> CASE
          WHEN REPLACE(TRIM(class_code), '班', '') REGEXP '^[0-9]{1,2}$'
          THEN CAST(CAST(REPLACE(TRIM(class_code), '班', '') AS UNSIGNED) AS CHAR)
          ELSE REPLACE(TRIM(class_code), '班', '')
      END COLLATE utf8mb4_general_ci) AS remaining_teacher_noncanonical,
    (SELECT COUNT(*) FROM biz_lesson_assignment
      WHERE class_code <> CASE
          WHEN REPLACE(TRIM(class_code), '班', '') REGEXP '^[0-9]{1,2}$'
          THEN CAST(CAST(REPLACE(TRIM(class_code), '班', '') AS UNSIGNED) AS CHAR)
          ELSE REPLACE(TRIM(class_code), '班', '')
      END COLLATE utf8mb4_general_ci) AS remaining_assignment_noncanonical,
    (SELECT COUNT(*) FROM biz_lesson_class_scope
      WHERE class_code <> CASE
          WHEN REPLACE(TRIM(class_code), '班', '') REGEXP '^[0-9]{1,2}$'
          THEN CAST(CAST(REPLACE(TRIM(class_code), '班', '') AS UNSIGNED) AS CHAR)
          ELSE REPLACE(TRIM(class_code), '班', '')
      END COLLATE utf8mb4_general_ci) AS remaining_scope_noncanonical;
