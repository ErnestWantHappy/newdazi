-- 仅登记产品更新，不修改题目、成绩、权限或表结构。
INSERT INTO biz_platform_update
    (version_no,title,content,published_at,status,create_by,create_time,update_by,update_time)
SELECT '1.30.104','教研图片教师权限修复',
    '补全 1.30.103 的教研图片预览权限：教师和教研员查看教研活动照片、用户头像时不再返回 403，与教研活动模块的可读角色保持一致；学生仍不能通过通用资源接口读取教研图片。题库文件、区域抽测文件和已恢复的文档转换不受影响。',
    NOW(),'PUBLISHED','admin',NOW(),'admin',NOW()
FROM DUAL WHERE NOT EXISTS (
    SELECT 1 FROM (SELECT version_no FROM biz_platform_update WHERE version_no='1.30.104') existing_version
);
UPDATE biz_platform_update
SET content='补全 1.30.103 的教研图片预览权限：教师和教研员查看教研活动照片、用户头像时不再返回 403，与教研活动模块的可读角色保持一致；学生仍不能通过通用资源接口读取教研图片。题库文件、区域抽测文件和已恢复的文档转换不受影响。',
    status='PUBLISHED',published_at=COALESCE(published_at,NOW()),update_by='admin',update_time=NOW()
WHERE version_no='1.30.104' AND title='教研图片教师权限修复';
SELECT update_id,version_no,title,status,published_at FROM biz_platform_update WHERE version_no='1.30.104';
