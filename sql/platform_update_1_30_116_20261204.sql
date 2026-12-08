INSERT INTO biz_platform_update
    (version_no, title, content, published_at, status, create_by, create_time, update_by, update_time)
SELECT '1.30.116', '区域抽测交卷修复',
    '修复区域抽测中含选择题、判断题或打字题的场次无法保存答案、无法交卷，以及教研员无法关闭场次的问题。学生端新增：取卷失败可重试、选项刷新后恢复、打字同步失败有提示、作品未保存完不能最终提交。组卷页移除不生效的年级、学期、时长控件；关场失败会明确提示；发布前导出的成绩表带“未发布”标记。不改表结构，不改既有成绩。',
    NOW(), 'PUBLISHED', 'admin', NOW(), 'admin', NOW()
WHERE NOT EXISTS (SELECT 1 FROM biz_platform_update WHERE version_no = '1.30.116');
