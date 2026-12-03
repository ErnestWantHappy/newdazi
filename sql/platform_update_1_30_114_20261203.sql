INSERT INTO biz_platform_update
    (version_no, title, content, published_at, status, create_by, create_time, update_by, update_time)
SELECT '1.30.114', '课堂学号、Python学情、题库引用与成绩分母优化',
    '课堂监控：普通视图和分组视图的学生卡片左上角统一显示学号，不再带#号；机位名和内网 IP 移到第二行小字，没有学号时显示“学号未登记”。拓展课：成员管理操作行新增“Python 学情”，可直接查看该拓展班已发布题单的学情，包含登录账号、真实年级班级、当前座位号、学生×题目矩阵、每题通过率、完成分布、知识点通过率与近 14 天趋势；薄弱题目会显示常见未通过原因。题库：Python 在线编程题和画程流程图题新增“引用”，生成自己名下的新题后再修改，他人公开的 Python 题不会复制隐藏测试点和参考代码。学生成绩：历史成绩的总分满分与各分项满分统一按课程全部题目计算，漏做的题目会显示 0/满分，不再出现分项相加对不上总分的情况；已有成绩数据不变。',
    NOW(), 'PUBLISHED', 'admin', NOW(), 'admin', NOW()
WHERE NOT EXISTS (SELECT 1 FROM biz_platform_update WHERE version_no = '1.30.114');
