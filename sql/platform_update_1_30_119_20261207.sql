INSERT INTO biz_platform_update
    (version_no, title, content, published_at, status, create_by, create_time, update_by, update_time)
SELECT '1.30.119', '全屏批改确认框可见性修复',
    '修复教师全屏批改时点击“退回重交”等操作，确认框的“确定”按钮在屏幕外看不到、必须退出全屏才能操作的问题。全屏时确认框现在显示在全屏区域内，按钮可直接点击。',
    NOW(), 'PUBLISHED', 'admin', NOW(), 'admin', NOW()
WHERE NOT EXISTS (SELECT 1 FROM biz_platform_update WHERE version_no = '1.30.119');
