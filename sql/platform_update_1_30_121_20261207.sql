INSERT INTO biz_platform_update
    (version_no, title, content, published_at, status, create_by, create_time, update_by, update_time)
SELECT '1.30.121', '智能学伴平台入口（默认关闭）',
    '新增智能学伴平台入口能力：教师可从书架、阅读器和课堂监控进入学伴备课预览、本册导航和教师看板，学生在有当前课与教材映射时可进入本课学伴。平台只跳转独立学伴站点，不共享会话、不并库、不传学生身份，也不自动开关课堂。该功能默认关闭，需在服务器配置试点学校、学年、班级和已验收课次并重启后端后才会显示入口；未配置时页面与原来一致。',
    NOW(), 'PUBLISHED', 'admin', NOW(), 'admin', NOW()
WHERE NOT EXISTS (SELECT 1 FROM biz_platform_update WHERE version_no = '1.30.121');
