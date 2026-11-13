-- 仅登记 1.30.99 产品更新，不修改课程、成绩、权限或表结构。
-- 同版本同标题幂等更新；不同标题保留，发布脚本将拒绝冲突。
INSERT INTO biz_platform_update
    (version_no, title, content, published_at, status, create_by, create_time, update_by, update_time)
SELECT
    '1.30.99',
    '画程提交防吞与提示修复',
    '修复画程流程图作业“学生订正后点提交没反应”的问题：此前自动保存正在上传时点击“完成并提交”会被无声忽略，学生以为已交、老师却只看到旧版本。现在提交会自动等待保存完成后再继续，等待期间按钮显示加载状态；确实无法保存时会明确提示，不再静默失败。未保存的订正内容一直保留在平台草稿中，重新打开画程再点一次提交即可交上。',
    NOW(), 'PUBLISHED', 'admin', NOW(), 'admin', NOW()
FROM DUAL
WHERE NOT EXISTS (
    SELECT 1
    FROM (SELECT version_no FROM biz_platform_update WHERE version_no = '1.30.99') existing_version
);

UPDATE biz_platform_update
SET content = '修复画程流程图作业“学生订正后点提交没反应”的问题：此前自动保存正在上传时点击“完成并提交”会被无声忽略，学生以为已交、老师却只看到旧版本。现在提交会自动等待保存完成后再继续，等待期间按钮显示加载状态；确实无法保存时会明确提示，不再静默失败。未保存的订正内容一直保留在平台草稿中，重新打开画程再点一次提交即可交上。',
    status = 'PUBLISHED',
    published_at = COALESCE(published_at, NOW()),
    update_by = 'admin', update_time = NOW()
WHERE version_no = '1.30.99'
  AND title = '画程提交防吞与提示修复';

SELECT update_id, version_no, title, status, published_at
FROM biz_platform_update WHERE version_no = '1.30.99';
