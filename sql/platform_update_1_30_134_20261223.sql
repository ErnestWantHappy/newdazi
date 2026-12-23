INSERT INTO biz_platform_update
    (version_no, title, content, published_at, status, create_by, create_time, update_by, update_time)
SELECT '1.30.134', '班级题集稳定绑定、三表题库导入与情境选择题随机出题',
    '1. 班级题集稳定绑定：课程模板换题后，已产生作答的班级继续保留原题集和作业批改记录，未开始班级自动跟随新题；\n2. 题库导入模板升级为「选择 / 判断 / 打字 / 填写说明」分表格式并向下兼容旧模板，补齐打字时长与课次等字段，同步开放判断题题干配图；\n3. 新增情境选择题共用材料绑定，支持 Excel 同表分组导入、题库批量绑定/编辑共用情境，普通课和区域抽测随机排序不拆散且支持按情境组随机抽题。',
    NOW(), 'PUBLISHED', 'admin', NOW(), 'admin', NOW()
WHERE NOT EXISTS (SELECT 1 FROM biz_platform_update WHERE version_no = '1.30.134');
