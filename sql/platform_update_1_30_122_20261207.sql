INSERT INTO biz_platform_update
    (version_no, title, content, published_at, status, create_by, create_time, update_by, update_time)
SELECT '1.30.122', '智能学伴试点启用与入口修正',
    '智能学伴进入第一批试点：仅大目湾学校2022级6班（平台班号506，44名在用学生）可见，当前绑定五年级上册第14课；教师可从书架、阅读器和课堂监控进入备课预览、本册导航与学伴看板。同步修正未映射教材册误显示学伴入口的问题，以及部分理论答案已保存到服务器时被旧本地草稿覆盖的问题。平台仍只跳转独立学伴实例，不共享登录、不并库，也不自动开关课堂。',
    NOW(), 'PUBLISHED', 'admin', NOW(), 'admin', NOW()
WHERE NOT EXISTS (SELECT 1 FROM biz_platform_update WHERE version_no = '1.30.122');
