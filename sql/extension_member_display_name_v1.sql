-- 拓展班成员显示名（2026-11-17）
-- 只增加可空列，不回填、不改 sys_user.nick_name；空值表示继续使用全局昵称。
-- 幂等：先查 information_schema，再 PREPARE 执行，重复运行不报错。
SELECT DATABASE() AS target_database;
SELECT column_name, column_type, is_nullable
FROM information_schema.columns
WHERE table_schema=DATABASE() AND table_name='biz_extension_class_member'
  AND column_name='display_name';

SET @extension_display_name_ddl=IF((SELECT COUNT(*) FROM information_schema.columns
    WHERE table_schema=DATABASE() AND table_name='biz_extension_class_member'
      AND column_name='display_name')=0,
    'ALTER TABLE biz_extension_class_member ADD COLUMN display_name VARCHAR(30) NULL DEFAULT NULL COMMENT ''拓展班内显示名，空值沿用全局昵称''',
    'SELECT 1');
PREPARE extension_display_name_stmt FROM @extension_display_name_ddl;
EXECUTE extension_display_name_stmt;
DEALLOCATE PREPARE extension_display_name_stmt;

-- 后检：列存在、可空且长度 30；已有自定义显示名数量。
SELECT column_name, column_type, is_nullable
FROM information_schema.columns
WHERE table_schema=DATABASE() AND table_name='biz_extension_class_member'
  AND column_name='display_name';
SELECT COUNT(*) AS customized_members
FROM biz_extension_class_member WHERE display_name IS NOT NULL;

-- 回退：旧后端忽略该列，可保留；如需物理回退，先备份显示名数据再执行：
-- ALTER TABLE biz_extension_class_member DROP COLUMN display_name;
