INSERT INTO biz_platform_update
    (version_no, title, content, published_at, status, create_by, create_time, update_by, update_time)
SELECT '1.30.123', '小学信息智能学伴全校全8册同源反代上线',
    '小学信息智能学伴正式切换为平台同源反代访问（/zhinengxueban/），面向全平台小学教师与学生开放三至六年级全8册全部课次。电子教材与教学资源页小学分区新增同级“小学信息智能学伴”总导航卡片；电子教材阅读器顶部提供“打开本课智能学伴”直达按钮；教师首页小学课程卡片在“教材”下方新增“学伴”按钮，未绑定教材课次时可一键跳转课程设计绑定；学生端课程绑有小学教材课次时顶部直接显示“打开智能学伴”。',
    NOW(), 'PUBLISHED', 'admin', NOW(), 'admin', NOW()
WHERE NOT EXISTS (SELECT 1 FROM biz_platform_update WHERE version_no = '1.30.123');
