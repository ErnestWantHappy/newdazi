-- 仅登记产品更新。
INSERT INTO biz_platform_update
    (version_no,title,content,published_at,status,create_by,create_time,update_by,update_time)
SELECT '1.30.107','Excel 作业批改预览适应页宽',
    '优化 .xls 和 .xlsx 作业的在线批改预览。预览按一页宽缩放，长表格可继续向下翻页，减少图表被横向拆开的情况。教师仍可下载学生提交的 Excel 原文件。',
    NOW(),'PUBLISHED','admin',NOW(),'admin',NOW()
WHERE NOT EXISTS (SELECT 1 FROM biz_platform_update WHERE version_no='1.30.107');
UPDATE biz_platform_update
SET status='PUBLISHED',published_at=COALESCE(published_at,NOW()),update_by='admin',update_time=NOW()
WHERE version_no='1.30.107' AND title='Excel 作业批改预览适应页宽';
