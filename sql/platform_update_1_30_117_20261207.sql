INSERT INTO biz_platform_update
    (version_no, title, content, published_at, status, create_by, create_time, update_by, update_time)
SELECT '1.30.117', '区域抽测网页作品与小数评分',
    '区域抽测学生可下载本人试卷中的素材并提交 HTML 或 HTM 网页作品。评卷老师可下载分配给自己的原始文件，按评分项给小数分，答卷与汇总同步保留一位小数。',
    NOW(), 'PUBLISHED', 'admin', NOW(), 'admin', NOW()
WHERE NOT EXISTS (SELECT 1 FROM biz_platform_update WHERE version_no = '1.30.117');
