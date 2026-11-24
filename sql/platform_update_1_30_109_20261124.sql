-- 仅登记产品更新。
INSERT INTO biz_platform_update
    (version_no,title,content,published_at,status,create_by,create_time,update_by,update_time)
SELECT '1.30.109','批改反馈与课堂状态修复，打字原文对齐',
    '批改 Python 操作题时点“批量采用系统分”，如有学生因刚重交、被退回或成绩刚被改动而未采用，现在会逐个列出姓名和原因，方便单独处理，不再只显示跳过人数。教师保存课程不再重置已达标班级的自动推进等待时间。课堂推进瞬间提交的 Python 作业不会再把旧课误标为“已提交”。删除课程时同时清理该课的 AI 批改记录、分组快照和重做历史，不再留下残余数据。学生端打字题的原文与输入框字体、边距、换行完全一致，长段落不再错位。',
    NOW(),'PUBLISHED','admin',NOW(),'admin',NOW()
WHERE NOT EXISTS (SELECT 1 FROM biz_platform_update WHERE version_no='1.30.109');
UPDATE biz_platform_update
SET status='PUBLISHED',published_at=COALESCE(published_at,NOW()),update_by='admin',update_time=NOW()
WHERE version_no='1.30.109' AND title='批改反馈与课堂状态修复，打字原文对齐';
