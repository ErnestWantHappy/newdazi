INSERT INTO biz_platform_update
    (version_no, title, content, published_at, status, create_by, create_time, update_by, update_time)
SELECT '1.30.128', '区域抽测下载提速与防卡顿稳定性优化',
    '优化素材下载鉴权顺序消除全表慢查询，显著提升多校并发下载速度；区域抽测页自动暂停机位助手轮询以减轻学生机负担；素材下载增加防连点与浏览器保留提示，作品上传增加超时自动解锁、格式预检与关场自动切换结束页。',
    NOW(), 'PUBLISHED', 'admin', NOW(), 'admin', NOW()
WHERE NOT EXISTS (SELECT 1 FROM biz_platform_update WHERE version_no = '1.30.128');
