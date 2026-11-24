-- 仅登记产品更新，不修改题目、成绩、权限或表结构。
INSERT INTO biz_platform_update
    (version_no,title,content,published_at,status,create_by,create_time,update_by,update_time)
SELECT '1.30.105','文档转换自愈加固与诊断中心升级',
    '加固操作题 Word/Excel/PPT 预览转换全链路：LibreOffice 进程池重启后增加真实存活确认，区分环境异常与文件损坏避免误标“不可转换”，队列满时回滚重试计数防止空耗；教师端「重新转换本班异常文件」支持重新触发重试已满 3 次或超时卡住的作品；管理员「系统诊断中心」新增在线转换自检、异常班级与课程明细、失败原因分布及一键安全恢复卡死任务。',
    NOW(),'PUBLISHED','admin',NOW(),'admin',NOW()
FROM DUAL WHERE NOT EXISTS (
    SELECT 1 FROM (SELECT version_no FROM biz_platform_update WHERE version_no='1.30.105') existing_version
);
UPDATE biz_platform_update
SET content='加固操作题 Word/Excel/PPT 预览转换全链路：LibreOffice 进程池重启后增加真实存活确认，区分环境异常与文件损坏避免误标“不可转换”，队列满时回滚重试计数防止空耗；教师端「重新转换本班异常文件」支持重新触发重试已满 3 次或超时卡住的作品；管理员「系统诊断中心」新增在线转换自检、异常班级与课程明细、失败原因分布及一键安全恢复卡死任务。',
    status='PUBLISHED',published_at=COALESCE(published_at,NOW()),update_by='admin',update_time=NOW()
WHERE version_no='1.30.105' AND title='文档转换自愈加固与诊断中心升级';
SELECT update_id,version_no,title,status,published_at FROM biz_platform_update WHERE version_no='1.30.105';
