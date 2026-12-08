INSERT INTO biz_platform_update
    (version_no, title, content, published_at, status, create_by, create_time, update_by, update_time)
SELECT '1.30.120', '电子导学单草稿归属判断修复',
    '修复电子导学单自动保存草稿的模板归属判断：此前恢复草稿时拿不到草稿记录里的模板 ID，编辑已有模板时可能误恢复其他模板的旧草稿内容。现在按草稿记录真实结构核对模板，跨模板草稿不会再被误恢复。',
    NOW(), 'PUBLISHED', 'admin', NOW(), 'admin', NOW()
WHERE NOT EXISTS (SELECT 1 FROM biz_platform_update WHERE version_no = '1.30.120');
