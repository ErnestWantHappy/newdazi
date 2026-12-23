INSERT INTO biz_platform_update
    (version_no, title, content, published_at, status, create_by, create_time, update_by, update_time)
SELECT '1.30.131', '机位锁定收口、打字重打排行与系统诊断性能优化',
    '1. 课堂本节机位锁定状态下收口学生端顶部入口及个人资料/改密通道，防止未确认机位绕过操作；2. 修复打字题自主重打实时排行榜刷新与保底更新规则，并增强拼音模式下已打与未打字符对比度；3. 优化作品页图归属查询、批量重置密码踢出会话、超页/加密文档不可转判定、诊断业务提示分类及批改期限触发性能。',
    NOW(), 'PUBLISHED', 'admin', NOW(), 'admin', NOW()
WHERE NOT EXISTS (SELECT 1 FROM biz_platform_update WHERE version_no = '1.30.131');
