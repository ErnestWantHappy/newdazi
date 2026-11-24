-- 仅登记产品更新，不修改题目、成绩、权限或表结构。
INSERT INTO biz_platform_update
    (version_no,title,content,published_at,status,create_by,create_time,update_by,update_time)
SELECT '1.30.100','Python题目验证错误提示修复',
    '优化Python题目保存验证失败时的提示：语法错误、运行异常、输入不足和超时会显示具体原因；语法错误保留错误行号与代码详情，不再只显示实际输出为空。输出不一致时继续展示期望与实际的差别，便于检查多余文字和标点。切换题目或重新验证时清除旧的验证明细。',
    NOW(),'PUBLISHED','admin',NOW(),'admin',NOW()
FROM DUAL WHERE NOT EXISTS (
    SELECT 1 FROM (SELECT version_no FROM biz_platform_update WHERE version_no='1.30.100') existing_version
);
UPDATE biz_platform_update
SET content='优化Python题目保存验证失败时的提示：语法错误、运行异常、输入不足和超时会显示具体原因；语法错误保留错误行号与代码详情，不再只显示实际输出为空。输出不一致时继续展示期望与实际的差别，便于检查多余文字和标点。切换题目或重新验证时清除旧的验证明细。',
    status='PUBLISHED',published_at=COALESCE(published_at,NOW()),update_by='admin',update_time=NOW()
WHERE version_no='1.30.100' AND title='Python题目验证错误提示修复';
SELECT update_id,version_no,title,status,published_at FROM biz_platform_update WHERE version_no='1.30.100';
