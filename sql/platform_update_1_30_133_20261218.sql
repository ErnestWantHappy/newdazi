INSERT INTO biz_platform_update
    (version_no, title, content, published_at, status, create_by, create_time, update_by, update_time)
SELECT '1.30.133', '机位保护只锁有内网IP的电脑与打字输入防覆盖修复',
    '1. 机位保护只在学生电脑上报了内网IP时才核对是否坐在授权机位；没装机位助手、助手没启动或暂时取不到内网IP的电脑不再被锁定，可以正常上课；2. 机位助手在线心跳与学生关联有效期由75秒、90秒延长到180秒，配对领取窗口由120秒延长到300秒，减少助手被误判离线；3. 打字题：已提交且输入框里还有内容时，静默刷新不再用服务端保存的历史最佳答案覆盖；题目原文取不到时不再按长度自动交卷。',
    NOW(), 'PUBLISHED', 'admin', NOW(), 'admin', NOW()
WHERE NOT EXISTS (SELECT 1 FROM biz_platform_update WHERE version_no = '1.30.133');
