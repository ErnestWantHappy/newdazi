-- 仅登记产品更新。
INSERT INTO biz_platform_update
    (version_no,title,content,published_at,status,create_by,create_time,update_by,update_time)
SELECT '1.30.108','修复被课堂推进过的课程无法删除',
    '修复教师在课程设置中删除课程时提示“数据处理失败”的问题。此前只要课程被课堂一键推进过（包括自动推进），删除就会失败；现在可以正常删除。删除课程仍会一并清理该课程的成绩、答卷和作品，请在删除前确认。同时优化：Excel 导入题库时，复制模板行产生的空白格式单元格不再被识别为空题目；表头含全角数字（如“题干图片１”）时图片不再丢失；教师批改时切换学生作品，上一个运行的迟到结果不再串到当前作品。',
    NOW(),'PUBLISHED','admin',NOW(),'admin',NOW()
WHERE NOT EXISTS (SELECT 1 FROM biz_platform_update WHERE version_no='1.30.108');
UPDATE biz_platform_update
SET status='PUBLISHED',published_at=COALESCE(published_at,NOW()),update_by='admin',update_time=NOW()
WHERE version_no='1.30.108' AND title='修复被课堂推进过的课程无法删除';

