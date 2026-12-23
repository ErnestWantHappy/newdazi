-- MySQL，执行前核对目标库并备份。仅新增可空字段，历史号码不自动认证。
SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='sys_user' AND column_name='security_mobile'),
 'SELECT 1','ALTER TABLE sys_user ADD COLUMN security_mobile VARCHAR(20) NULL COMMENT ''已验证安全手机号''');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.columns WHERE table_schema=DATABASE() AND table_name='sys_user' AND column_name='security_mobile_verified_at'),
 'SELECT 1','ALTER TABLE sys_user ADD COLUMN security_mobile_verified_at DATETIME NULL COMMENT ''安全手机号验证时间''');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
SET @ddl = IF(EXISTS(SELECT 1 FROM information_schema.statistics WHERE table_schema=DATABASE() AND table_name='sys_user' AND index_name='uk_user_security_mobile'),
 'SELECT 1','ALTER TABLE sys_user ADD UNIQUE KEY uk_user_security_mobile(security_mobile)');
PREPARE stmt FROM @ddl;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
