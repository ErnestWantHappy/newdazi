INSERT INTO biz_platform_update
    (version_no, title, content, published_at, status, create_by, create_time, update_by, update_time)
SELECT '1.30.129', '课堂本节机位保护、相同文件提醒与 Python 题库共享更新',
    '新增普通课本节机位保护：教师确认当前课冻结名单，学生可申请换机，批准后旧设备立即失效；覆盖理论交卷、文件作品、Python 编程题、画程题、导学单、历史成绩、错题和自助改密，默认关闭且区域抽测不接入。学生账号密码保持系统原逻辑，不再强制首次改密。Python 新题和导入留空默认公开、允许私有，旧题保留原设置；教师、教研员和管理员可查看参考答案，隐藏测试点仍只对创建者或管理员开放。批改页新增同班同课同题相同文件提醒并可标记已核实，不自动扣分。另完成改密风险提醒纠偏和教研活动详情第 2 页分页修复。',
    NOW(), 'PUBLISHED', 'admin', NOW(), 'admin', NOW()
WHERE NOT EXISTS (SELECT 1 FROM biz_platform_update WHERE version_no = '1.30.129');
