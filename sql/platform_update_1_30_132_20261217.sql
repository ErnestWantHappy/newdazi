INSERT INTO biz_platform_update
    (version_no, title, content, published_at, status, create_by, create_time, update_by, update_time)
SELECT '1.30.132', '机房会话隔离、写操作重登提醒与打字防丢草稿',
    '1. 取消按浏览器本地编号复用会话，避免同传机房他机退出导致正在上课的电脑掉线，同时将活跃会话滑动续期窗口放宽至 60 分钟并增加并发续期抑制；2. 交卷、保存及操作题文件上传遇到登录失效时不再被「留在当前页」静音，统一弹窗清晰引导重新登录；3. 常规课打字题新增按学生账号、课程、题目与重做轮次隔离的本机防丢草稿，交卷撞掉线重登后进入只读待补交态一键补交，并限制刷新宽限防止刷分。',
    NOW(), 'PUBLISHED', 'admin', NOW(), 'admin', NOW()
WHERE NOT EXISTS (SELECT 1 FROM biz_platform_update WHERE version_no = '1.30.132');
