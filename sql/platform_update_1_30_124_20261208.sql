INSERT INTO biz_platform_update
    (version_no, title, content, published_at, status, create_by, create_time, update_by, update_time)
SELECT '1.30.124', '教师端密码安全、自由分组与课堂打字榜',
    '拓展班成员可直接重置初始密码；班级管理新增学生自助改密锁，默认关闭，开启后学生端隐藏改密入口且后端强制拦截。学生改密新增来源审计与疑似批量改密预警，教师首页和班级管理可查看风险提示、处理状态及改密来源，包含可信请求 IP、机架设备与座位快照。教研主题及回复按创建时间倒序排列，置顶优先。课堂分组支持按每组人数或小组组数自动生成，并可新增、删除及保留空组。打字题提交后显示与同题历史最好成绩的对比，学生在当前课打字时可看到班级前三、自己附近名次和预估标记，教师可按班关闭实时榜。',
    NOW(), 'PUBLISHED', 'admin', NOW(), 'admin', NOW()
WHERE NOT EXISTS (SELECT 1 FROM biz_platform_update WHERE version_no = '1.30.124');
