INSERT INTO biz_platform_update
    (version_no, title, content, published_at, status, create_by, create_time, update_by, update_time)
SELECT '1.30.115', 'Python运行结果空白修复',
    '修复批改页、学生做题页和 Python 刷题页在本机运行 Python 时，程序末尾使用 print(..., end=" ") 等不带换行的输出会导致“运行结束”但结果区空白的问题。现在程序结束时会自动刷新标准输出和错误输出，完整显示运行结果。该修复只影响调试运行，不改变判题、提交记录、成绩和已交作品。',
    NOW(), 'PUBLISHED', 'admin', NOW(), 'admin', NOW()
WHERE NOT EXISTS (SELECT 1 FROM biz_platform_update WHERE version_no = '1.30.115');
