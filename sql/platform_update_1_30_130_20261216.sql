INSERT INTO biz_platform_update
    (version_no, title, content, published_at, status, create_by, create_time, update_by, update_time)
SELECT '1.30.130', '教师短信找回密码与安全手机号绑定',
    '教师账号新增安全手机号绑定与短信找回密码：登录页密码错误后可使用已绑定手机号短信验证重置密码，登录后可在个人中心绑定或更换安全手机号，管理员核实后可解绑。安全手机号单独存放并须短信验证，登录名与普通手机号不自动获得找回权限；教师角色（含兼任教研员）均可使用，学生流程不变。验证码仅后端处理并限制发送频率与连续错误次数，重置成功后旧会话失效、旧重置凭证不可再用。',
    NOW(), 'PUBLISHED', 'admin', NOW(), 'admin', NOW()
WHERE NOT EXISTS (SELECT 1 FROM biz_platform_update WHERE version_no = '1.30.130');
