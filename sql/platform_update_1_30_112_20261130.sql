INSERT INTO biz_platform_update
    (version_no, title, content, published_at, status, create_by, create_time, update_by, update_time)
SELECT '1.30.112', '成绩查询班级均分对比优化',
    '成绩查询的年级视图统一按百分制对比班级。选一门课时显示班级均分，选多门课或全部课程时显示班级课均分。悬浮可查看计入人数、人均有效课次和操作待批情况。多课红榜、潜力榜继续按累计作业分排序。',
    NOW(), 'PUBLISHED', 'admin', NOW(), 'admin', NOW()
WHERE NOT EXISTS (SELECT 1 FROM biz_platform_update WHERE version_no = '1.30.112');
