-- 仅登记产品更新，不修改题目、成绩、权限或表结构。
INSERT INTO biz_platform_update
    (version_no,title,content,published_at,status,create_by,create_time,update_by,update_time)
SELECT '1.30.101','拓展课成员与Python题单修复',
    '修复拓展课管理的一批问题：成员管理显示登录账号和换算后的年级班级，支持Excel导入名单、下载导入模板，手动添加可按年级和班级筛选；教师可在拓展班内给学生设置显示名，不改动学籍昵称；签到页显示账号与班级，并可把建课后加入的学生补进当前课。修复兼任教研员的教师看不到拓展班目标班级、Python题单列表不按拓展班过滤的问题；Excel导入兼容昵称前的序号。',
    NOW(),'PUBLISHED','admin',NOW(),'admin',NOW()
FROM DUAL WHERE NOT EXISTS (
    SELECT 1 FROM (SELECT version_no FROM biz_platform_update WHERE version_no='1.30.101') existing_version
);
UPDATE biz_platform_update
SET content='修复拓展课管理的一批问题：成员管理显示登录账号和换算后的年级班级，支持Excel导入名单、下载导入模板，手动添加可按年级和班级筛选；教师可在拓展班内给学生设置显示名，不改动学籍昵称；签到页显示账号与班级，并可把建课后加入的学生补进当前课。修复兼任教研员的教师看不到拓展班目标班级、Python题单列表不按拓展班过滤的问题；Excel导入兼容昵称前的序号。',
    status='PUBLISHED',published_at=COALESCE(published_at,NOW()),update_by='admin',update_time=NOW()
WHERE version_no='1.30.101' AND title='拓展课成员与Python题单修复';
SELECT update_id,version_no,title,status,published_at FROM biz_platform_update WHERE version_no='1.30.101';
