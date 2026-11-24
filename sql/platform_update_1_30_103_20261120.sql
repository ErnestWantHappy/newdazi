-- 仅登记产品更新，不修改题目、成绩、权限或表结构。
INSERT INTO biz_platform_update
    (version_no,title,content,published_at,status,create_by,create_time,update_by,update_time)
SELECT '1.30.103','教研图片预览与文档转换恢复',
    '修复教研活动图片、用户头像等没有业务归属的通用文件在预览/下载时返回 404 的问题：权限查询不再访问不存在的题目学校字段，图片和头像恢复正常显示。同时恢复 Word、Excel、PPT 文档转换：服务器 Java 运行环境升级后旧进程无法启动子进程，服务重启后与新运行环境对齐，新的文档预览可以正常生成。题库文件、区域抽测文件和已有预览不受影响。',
    NOW(),'PUBLISHED','admin',NOW(),'admin',NOW()
FROM DUAL WHERE NOT EXISTS (
    SELECT 1 FROM (SELECT version_no FROM biz_platform_update WHERE version_no='1.30.103') existing_version
);
UPDATE biz_platform_update
SET content='修复教研活动图片、用户头像等没有业务归属的通用文件在预览/下载时返回 404 的问题：权限查询不再访问不存在的题目学校字段，图片和头像恢复正常显示。同时恢复 Word、Excel、PPT 文档转换：服务器 Java 运行环境升级后旧进程无法启动子进程，服务重启后与新运行环境对齐，新的文档预览可以正常生成。题库文件、区域抽测文件和已有预览不受影响。',
    status='PUBLISHED',published_at=COALESCE(published_at,NOW()),update_by='admin',update_time=NOW()
WHERE version_no='1.30.103' AND title='教研图片预览与文档转换恢复';
SELECT update_id,version_no,title,status,published_at FROM biz_platform_update WHERE version_no='1.30.103';
