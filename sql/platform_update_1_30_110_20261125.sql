-- 仅登记产品更新（1.30.110：题库评分项空名称保存失败修复，无业务表结构变更）。
INSERT INTO biz_platform_update
    (version_no,title,content,published_at,status,create_by,create_time,update_by,update_time)
SELECT '1.30.110','题库评分项保存提示修复',
    '保存文件操作题时，如果某个评分项忘了填名称，现在会明确提示是第几项没填、补全后即可保存；之前这种情况会直接提示保存失败，看不出原因。',
    NOW(),'PUBLISHED','admin',NOW(),'admin',NOW()
WHERE NOT EXISTS (SELECT 1 FROM biz_platform_update WHERE version_no='1.30.110');
UPDATE biz_platform_update
SET status='PUBLISHED',published_at=COALESCE(published_at,NOW()),update_by='admin',update_time=NOW()
WHERE version_no='1.30.110' AND title='题库评分项保存提示修复';
