INSERT INTO biz_platform_update
    (version_no, title, content, published_at, status, create_by, create_time, update_by, update_time)
SELECT '1.30.126', '打字实时排行榜遮挡与布局优化',
    '打字实时排行榜不再悬浮遮挡按钮和其他页面，改为嵌入打字题左侧统计栏、提交打字成绩按钮下方；排行榜整体高度、宽度和字号缩小，适配不同浏览器宽高比例；打字过程中默认展开，交卷或时间到后自动折叠，也可手动收起。',
    NOW(), 'PUBLISHED', 'admin', NOW(), 'admin', NOW()
WHERE NOT EXISTS (SELECT 1 FROM biz_platform_update WHERE version_no = '1.30.126');
