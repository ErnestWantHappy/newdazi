INSERT INTO biz_platform_update
    (version_no, title, content, published_at, status, create_by, create_time, update_by, update_time)
SELECT '1.30.127', '区域抽测评卷支持网页作品在线预览',
    '区域抽测匿名评卷页新增 HTML/HTM 网页作品安全沙箱在线预览，支持「网页效果」与「源码」一键切换及放大查看，兼容 UTF-8 与 GBK 编码，同时保留原文件下载兜底。',
    NOW(), 'PUBLISHED', 'admin', NOW(), 'admin', NOW()
WHERE NOT EXISTS (SELECT 1 FROM biz_platform_update WHERE version_no = '1.30.127');
