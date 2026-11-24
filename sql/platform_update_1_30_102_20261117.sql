-- 仅登记产品更新，不修改题目、成绩、权限或表结构。
INSERT INTO biz_platform_update
    (version_no,title,content,published_at,status,create_by,create_time,update_by,update_time)
SELECT '1.30.102','电子教材选字、课程时长与拓展课座位号',
    '电子教材阅读器支持在原页拖选文字并用 Ctrl+C 复制，新增“提取本页文字”侧栏，可临时改字后复制；文字仅教师和当前课绑定学生可读。教师课程设计选题时可预览他人公开画程题的参考答案，教学资源库列表显示年级、学期和课次；可在课程内单独调整打字题时长（1–30 分钟），只影响本课程，不改题库原题。拓展课成员新增座位号，支持逐个设置并拒绝班内重复，新成员自动编号，签到名单按座位号排序，拓展班界面不再显示无意义的行政班学号。',
    NOW(),'PUBLISHED','admin',NOW(),'admin',NOW()
FROM DUAL WHERE NOT EXISTS (
    SELECT 1 FROM (SELECT version_no FROM biz_platform_update WHERE version_no='1.30.102') existing_version
);
UPDATE biz_platform_update
SET content='电子教材阅读器支持在原页拖选文字并用 Ctrl+C 复制，新增“提取本页文字”侧栏，可临时改字后复制；文字仅教师和当前课绑定学生可读。教师课程设计选题时可预览他人公开画程题的参考答案，教学资源库列表显示年级、学期和课次；可在课程内单独调整打字题时长（1–30 分钟），只影响本课程，不改题库原题。拓展课成员新增座位号，支持逐个设置并拒绝班内重复，新成员自动编号，签到名单按座位号排序，拓展班界面不再显示无意义的行政班学号。',
    status='PUBLISHED',published_at=COALESCE(published_at,NOW()),update_by='admin',update_time=NOW()
WHERE version_no='1.30.102' AND title='电子教材选字、课程时长与拓展课座位号';
SELECT update_id,version_no,title,status,published_at FROM biz_platform_update WHERE version_no='1.30.102';
