INSERT INTO biz_platform_update
    (version_no, title, content, published_at, status, create_by, create_time, update_by, update_time)
SELECT '1.30.113', '教研活动发布入口优化',
    '教研活动详情页的「发布留言」拆成三个独立入口：发课堂反思、发活动纪实、发课程资源，鼠标悬浮可查看各自的用途。一次保存只发布一种类型，弹窗内不再切换类型，保存成功后会明确提示发布的是哪一类。课程资源的学段、年级、学期、课次、课程标题和课后反思未填全时，会直接定位到第一处提示，不再出现附件传不上去的误解。附件合计超过 50 MB 时提示会写明当前已选和合计大小；RAR 压缩包在更多浏览器下可以直接上传。',
    NOW(), 'PUBLISHED', 'admin', NOW(), 'admin', NOW()
WHERE NOT EXISTS (SELECT 1 FROM biz_platform_update WHERE version_no = '1.30.113');
