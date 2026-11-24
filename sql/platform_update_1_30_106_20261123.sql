-- 仅登记产品更新，不修改题目、成绩、权限或表结构。
INSERT INTO biz_platform_update
    (version_no,title,content,published_at,status,create_by,create_time,update_by,update_time)
SELECT '1.30.106','Python 刷题判题悬浮提示与题单实时同步',
    '优化 Python 刷题与题单管理体验：学生在 Python 刷题页点击「运行样例」或「提交」完成判题后，页面顶部中央弹出醒目的动态图标悬浮提醒卡（区分全部通过、部分通过与具体错误原因，带倒计时进度条自动消失，正式提交通过支持一键跳往下一题）；教师在题库修改已加入题单的 Python 题（标题、题干、输入输出说明或测试点）并保存后，系统自动原地同步至所有关联题单快照，无需删除题单重建，且完整保留学生草稿、历史提交与刷题进度。',
    NOW(),'PUBLISHED','admin',NOW(),'admin',NOW()
FROM DUAL WHERE NOT EXISTS (
    SELECT 1 FROM (SELECT version_no FROM biz_platform_update WHERE version_no='1.30.106') existing_version
);
UPDATE biz_platform_update
SET content='优化 Python 刷题与题单管理体验：学生在 Python 刷题页点击「运行样例」或「提交」完成判题后，页面顶部中央弹出醒目的动态图标悬浮提醒卡（区分全部通过、部分通过与具体错误原因，带倒计时进度条自动消失，正式提交通过支持一键跳往下一题）；教师在题库修改已加入题单的 Python 题（标题、题干、输入输出说明或测试点）并保存后，系统自动原地同步至所有关联题单快照，无需删除题单重建，且完整保留学生草稿、历史提交与刷题进度。',
    status='PUBLISHED',published_at=COALESCE(published_at,NOW()),update_by='admin',update_time=NOW()
WHERE version_no='1.30.106' AND title='Python 刷题判题悬浮提示与题单实时同步';
SELECT update_id,version_no,title,status,published_at FROM biz_platform_update WHERE version_no='1.30.106';
