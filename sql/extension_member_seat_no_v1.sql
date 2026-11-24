-- 拓展课座位号（2026-11-17）
-- 目的：拓展班成员跨年级混合，行政班学号在本班无意义；教师可用座位号对应机房座位。
-- 只加可空列并回填，不改学籍、不删学号；重复执行不重复编号。
SELECT DATABASE() AS target_database;

SET @extension_seat_ddl=IF((SELECT COUNT(*) FROM information_schema.columns
    WHERE table_schema=DATABASE() AND table_name='biz_extension_class_member'
      AND column_name='seat_no')=0,
    'ALTER TABLE biz_extension_class_member ADD COLUMN seat_no INT NULL DEFAULT NULL COMMENT ''拓展课座位号，班级内唯一，空值表示未设置''',
    'SELECT 1');
PREPARE extension_seat_stmt FROM @extension_seat_ddl;
EXECUTE extension_seat_stmt;
DEALLOCATE PREPARE extension_seat_stmt;

-- 只给空座位号编号：已有编号保留；编号=本班现有最大号+按加入时间排序的序号。
CREATE TEMPORARY TABLE tmp_extension_seat AS
SELECT n.extension_class_id, n.student_id,
       COALESCE((SELECT MAX(x.seat_no) FROM biz_extension_class_member x
                 WHERE x.extension_class_id=n.extension_class_id AND x.seat_no IS NOT NULL),0)
       + ROW_NUMBER() OVER (PARTITION BY n.extension_class_id ORDER BY n.join_time,n.student_id) AS seat_no
FROM biz_extension_class_member n
WHERE n.seat_no IS NULL;
UPDATE biz_extension_class_member m
JOIN tmp_extension_seat t ON t.extension_class_id=m.extension_class_id AND t.student_id=m.student_id
SET m.seat_no=t.seat_no
WHERE m.seat_no IS NULL;
DROP TEMPORARY TABLE tmp_extension_seat;

-- 后检：列存在、没有空号、没有班级内重复号。
SELECT column_name, column_type, is_nullable
FROM information_schema.columns
WHERE table_schema=DATABASE() AND table_name='biz_extension_class_member'
  AND column_name='seat_no';
SELECT COUNT(*) AS unassigned FROM biz_extension_class_member WHERE seat_no IS NULL;
SELECT COUNT(*) AS duplicate_groups FROM (
  SELECT extension_class_id,seat_no FROM biz_extension_class_member
  GROUP BY extension_class_id,seat_no HAVING COUNT(*)>1
) duplicated;

-- 回退：旧后端忽略该列，可保留；如需物理回退，先备份编号再执行：
-- ALTER TABLE biz_extension_class_member DROP COLUMN seat_no;
