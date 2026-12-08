INSERT INTO biz_platform_update
    (version_no, title, content, published_at, status, create_by, create_time, update_by, update_time)
SELECT '1.30.118', '电子导学单旧草稿保存修复',
    '修复电子导学单从旧草稿恢复后无法保存的问题：新建页不再沿用旧草稿中的模板 ID，保存会创建新模板而不是覆盖旧模板；遇到版本冲突时自动同步最新版本并保留当前编辑内容；连续点击保存只提交一次。',
    NOW(), 'PUBLISHED', 'admin', NOW(), 'admin', NOW()
WHERE NOT EXISTS (SELECT 1 FROM biz_platform_update WHERE version_no = '1.30.118');
