INSERT INTO biz_platform_update
    (version_no, title, content, published_at, status, create_by, create_time, update_by, update_time)
SELECT '1.30.125', '密码锁定文案与开关显示优化',
    '班级管理的自助改密开关统一更名为“密码锁定”，表头悬浮显示“教师可限制学生修改密码”。开关明确显示“开/关”，默认关闭，开启后学生不能修改密码，关闭后学生可正常修改密码；确认提示、成功提示与改密审计文案统一使用“开启密码锁定/关闭密码锁定”，避免把开启锁定误读为开放权限。',
    NOW(), 'PUBLISHED', 'admin', NOW(), 'admin', NOW()
WHERE NOT EXISTS (SELECT 1 FROM biz_platform_update WHERE version_no = '1.30.125');
