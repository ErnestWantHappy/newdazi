package com.ruoyi.business.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ruoyi.business.domain.BizStudent;
import com.ruoyi.business.mapper.BizStudentMapper;
import com.ruoyi.business.mapper.PasswordSecurityMapper;
import com.ruoyi.common.constant.CacheConstants;
import com.ruoyi.common.core.domain.entity.SysUser;
import com.ruoyi.common.core.domain.model.LoginUser;
import com.ruoyi.common.core.redis.RedisCache;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.ServletUtils;
import com.ruoyi.common.utils.StringUtils;
import com.ruoyi.common.utils.ip.IpUtils;
import com.ruoyi.framework.web.service.TokenService;
import com.ruoyi.system.mapper.SysUserMapper;
import com.ruoyi.system.service.ISysUserService;

/**
 * 学生密码安全服务。
 *
 * <p>教师重置和学生自助改密都写入审计；风险提示只说明“同一来源疑似改动了多个学生账号”，
 * 不推测具体操作人。审计和风险事件都不记录密码或密码哈希。</p>
 */
@Service
public class PasswordSecurityService
{
    private static final Logger log = LoggerFactory.getLogger(PasswordSecurityService.class);
    private static final long RISK_WINDOW_MILLIS = 10 * 60 * 1000L;
    private static final long RETENTION_DAYS = 180L;
    private static final String DEFAULT_STUDENT_PASSWORD = "123456";

    @Autowired private PasswordSecurityMapper mapper;
    @Autowired private BizStudentMapper studentMapper;
    @Autowired private SysUserMapper userMapper;
    @Autowired private ISysUserService userService;
    @Autowired private SeatHelperService seatHelperService;
    @Autowired private TokenService tokenService;
    @Autowired private RedisCache redisCache;
    @Autowired private ObjectMapper objectMapper;

    public boolean isClassLocked(BizStudent student)
    {
        if (student == null || student.getDeptId() == null
                || StringUtils.isBlank(student.getEntryYear()) || StringUtils.isBlank(student.getClassCode()))
        {
            return false;
        }
        Integer locked = mapper.selectClassLocked(student.getDeptId(), student.getEntryYear(), student.getClassCode());
        return locked != null && locked == 1;
    }

    public void assertSelfChangeAllowed(BizStudent student)
    {
        if (isClassLocked(student))
        {
            throw new ServiceException("当前班级已关闭学生自助修改密码，请联系任课教师重置");
        }
    }

    /**
     * 教师或拓展班负责人重置学生密码。调用方仍需完成自己的业务归属校验；
     * 这里再做一次同校校验，避免服务被其它入口误用为跨校重置。
     */
    @Transactional(rollbackFor = Exception.class)
    public boolean resetStudentPassword(Long targetUserId, String action, String reason)
    {
        SysUser existingUser = userMapper.selectUserById(targetUserId);
        if (existingUser == null)
        {
            return false;
        }
        LoginUser caller = SecurityUtils.getLoginUser();
        if (caller == null || caller.getUser() == null)
        {
            throw new ServiceException("登录状态已失效");
        }
        boolean admin = caller.getUser().isAdmin();
        Long callerDeptId = caller.getUser().getDeptId();
        if (!admin && (callerDeptId == null || !callerDeptId.equals(existingUser.getDeptId())))
        {
            throw new ServiceException("无权重置其他学校的学生密码");
        }
        BizStudent student = studentMapper.selectBizStudentByUserId(targetUserId);
        if (student == null)
        {
            throw new ServiceException("目标账号不是学生账号");
        }
        String encrypted = SecurityUtils.encryptPassword(DEFAULT_STUDENT_PASSWORD);
        SysUser update = new SysUser();
        update.setUserId(targetUserId);
        update.setPassword(encrypted);
        boolean success = userService.resetPwd(update) > 0;
        if (success)
        {
            redisCache.deleteObject(CacheConstants.PWD_ERR_CNT_KEY + existingUser.getUserName());
            tokenService.kickUserSessions(targetUserId, null);
        }
        recordAudit(student, existingUser, action, success, reason, caller, null);
        return success;
    }

    /**
     * 记录学生自助改密，并在成功后触发疑似批量改密检测。
     * @return 命中的风险事件ID，没有风险时返回 null。
     */
    @Transactional(rollbackFor = Exception.class)
    public Long recordSelfChange(BizStudent student, SysUser targetUser, boolean success, String reason)
    {
        LoginUser caller = SecurityUtils.getLoginUser();
        Long auditId = recordAudit(student, targetUser, "SELF_CHANGE", success, reason, caller, null);
        if (!success)
        {
            return null;
        }
        Long eventId = detectRisk(student, caller);
        if (eventId != null && auditId != null)
        {
            mapper.attachAuditRisk(auditId, eventId);
        }
        return eventId;
    }

    public Map<String, Object> classPolicy(String entryYear, String classCode)
    {
        Long deptId = SecurityUtils.getDeptId();
        requireClassAccess(deptId, entryYear, classCode);
        Map<String, Object> policy = mapper.selectClassPolicy(deptId, entryYear, classCode);
        if (policy == null)
        {
            policy = new LinkedHashMap<String, Object>();
            policy.put("deptId", deptId);
            policy.put("entryYear", entryYear);
            policy.put("classCode", classCode);
            policy.put("locked", 0);
        }
        return policy;
    }

    public List<Map<String, Object>> managedClassPolicies()
    {
        return mapper.selectManagedClassPolicies(SecurityUtils.getUserId(), SecurityUtils.getDeptId());
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> setClassPolicy(String entryYear, String classCode, boolean locked)
    {
        Long deptId = SecurityUtils.getDeptId();
        requireClassAccess(deptId, entryYear, classCode);
        Integer previous = mapper.selectClassLocked(deptId, entryYear, classCode);
        mapper.upsertClassPolicy(deptId, entryYear, classCode, locked, SecurityUtils.getUserId());
        if (previous == null || previous != (locked ? 1 : 0))
        {
            LoginUser caller = SecurityUtils.getLoginUser();
            Map<String, Object> audit = baseAudit(deptId, caller,
                    "CLASS_" + (locked ? "LOCK" : "UNLOCK"), "SUCCESS",
                    locked ? "教师关闭本班学生自助改密" : "教师开放本班学生自助改密");
            audit.put("entryYear", entryYear);
            audit.put("classCode", classCode);
            applyRequestSource(audit, ServletUtils.getRequest(), null);
            mapper.insertAudit(audit);
        }
        return classPolicy(entryYear, classCode);
    }

    public Map<String, Object> summary()
    {
        Long deptId = SecurityUtils.getDeptId();
        Long userId = SecurityUtils.getUserId();
        boolean admin = SecurityUtils.isAdmin(userId);
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("unreadCount", admin ? 0 : mapper.countUnreadRiskEvents(deptId, userId));
        result.put("todayAuditCount", admin ? mapper.countTodayAuditsForAdmin(deptId)
                : mapper.countTodayAuditsForTeacher(deptId, userId));
        return result;
    }

    public List<Map<String, Object>> events(int limit)
    {
        Long deptId = SecurityUtils.getDeptId();
        Long userId = SecurityUtils.getUserId();
        int safeLimit = Math.max(1, Math.min(limit, 100));
        return SecurityUtils.isAdmin(userId)
                ? mapper.selectRiskEventsForAdmin(deptId, safeLimit)
                : mapper.selectRiskEventsForTeacher(deptId, userId, safeLimit);
    }

    public List<Map<String, Object>> audits(int limit)
    {
        Long deptId = SecurityUtils.getDeptId();
        Long userId = SecurityUtils.getUserId();
        int safeLimit = Math.max(1, Math.min(limit, 200));
        return SecurityUtils.isAdmin(userId)
                ? mapper.selectAuditsForAdmin(deptId, safeLimit)
                : mapper.selectAuditsForTeacher(deptId, userId, safeLimit);
    }

    public void markRead(Long eventId)
    {
        requireEventAccess(eventId);
        mapper.markRiskRead(eventId, SecurityUtils.getUserId());
    }

    @Transactional(rollbackFor = Exception.class)
    public void handle(Long eventId, String note)
    {
        requireEventAccess(eventId);
        String safeNote = note == null ? null : note.trim();
        if (safeNote != null && safeNote.length() > 200)
        {
            throw new ServiceException("处理说明不能超过200个字符");
        }
        LoginUser loginUser = SecurityUtils.getLoginUser();
        mapper.updateRiskEventStatus(eventId, "HANDLED", loginUser.getUserId(),
                loginUser.getUser().getNickName(), safeNote);
        mapper.markRiskRead(eventId, loginUser.getUserId());
    }

    private void requireClassAccess(Long deptId, String entryYear, String classCode)
    {
        if (SecurityUtils.isAdmin(SecurityUtils.getUserId()))
        {
            return;
        }
        if (mapper.countManagedClass(SecurityUtils.getUserId(), deptId, entryYear, classCode) == 0)
        {
            throw new ServiceException("您没有该班级的管理权限");
        }
    }

    private void requireEventAccess(Long eventId)
    {
        Map<String, Object> event = mapper.selectRiskEvent(eventId);
        if (event == null || !SecurityUtils.getDeptId().equals(asLong(event.get("deptId"))))
        {
            throw new ServiceException("风险事件不存在或不属于当前学校");
        }
        Long userId = SecurityUtils.getUserId();
        if (!SecurityUtils.isAdmin(userId) && mapper.countRiskRead(eventId, userId) == 0)
        {
            throw new ServiceException("您无权查看该风险事件");
        }
    }

    private Long recordAudit(BizStudent student, SysUser targetUser, String action, boolean success,
                             String reason, LoginUser caller, Long riskEventId)
    {
        Map<String, Object> audit = baseAudit(student.getDeptId(), caller, action,
                success ? "SUCCESS" : "FAILED", reason);
        audit.put("targetStudentId", student.getStudentId());
        audit.put("targetUserId", targetUser == null ? student.getUserId() : targetUser.getUserId());
        audit.put("targetUsername", targetUser == null ? null : targetUser.getUserName());
        audit.put("targetStudentName", student.getStudentName());
        audit.put("entryYear", student.getEntryYear());
        audit.put("classCode", student.getClassCode());
        applyRequestSource(audit, ServletUtils.getRequest(), student);
        audit.put("riskEventId", riskEventId);
        mapper.insertAudit(audit);
        return asLong(audit.get("auditId"));
    }

    /** 班级锁没有目标学生，仍必须记录是谁、从哪个可信来源发起了操作。 */
    private void applyRequestSource(Map<String, Object> audit, HttpServletRequest request, BizStudent student)
    {
        SourceSnapshot source = sourceSnapshot(request, student);
        audit.put("requestIp", source.requestIp);
        audit.put("directIp", source.directIp);
        audit.put("proxyTrusted", source.proxyTrusted ? 1 : 0);
        audit.put("seatDeviceId", source.deviceId);
        audit.put("roomName", source.roomName);
        audit.put("seatName", source.seatName);
        audit.put("seatLocalIp", source.seatLocalIp);
        audit.put("userAgent", source.userAgent);
    }

    private Map<String, Object> baseAudit(Long deptId, LoginUser caller, String action, String result, String reason)
    {
        Map<String, Object> audit = new LinkedHashMap<String, Object>();
        audit.put("deptId", deptId);
        audit.put("operatorUserId", caller == null ? null : caller.getUserId());
        audit.put("operatorUsername", caller == null ? null : caller.getUsername());
        audit.put("operatorName", caller == null || caller.getUser() == null ? null : caller.getUser().getNickName());
        audit.put("action", action);
        audit.put("result", result);
        audit.put("reason", trim(reason, 200));
        audit.put("requestIp", null);
        audit.put("directIp", null);
        audit.put("proxyTrusted", 0);
        audit.put("seatDeviceId", null);
        audit.put("roomName", null);
        audit.put("seatName", null);
        audit.put("seatLocalIp", null);
        audit.put("userAgent", null);
        audit.put("riskEventId", null);
        return audit;
    }

    private Long detectRisk(BizStudent student, LoginUser caller)
    {
        SourceSnapshot source = sourceSnapshot(ServletUtils.getRequest(), student);
        String sourceType;
        String sourceKey;
        String sourceLabel;
        if (StringUtils.isNotBlank(source.deviceId))
        {
            sourceType = "DEVICE";
            sourceKey = source.deviceId;
            sourceLabel = joinLabel(source.roomName, source.seatName, source.seatLocalIp);
        }
        else if (source.proxyTrusted && StringUtils.isNotBlank(source.requestIp)
                && !"unknown".equalsIgnoreCase(source.requestIp))
        {
            sourceType = "IP";
            sourceKey = source.requestIp;
            sourceLabel = "IP " + source.requestIp;
        }
        else
        {
            return null;
        }
        Date since = new Date(System.currentTimeMillis() - RISK_WINDOW_MILLIS);
        List<Map<String, Object>> targets = mapper.selectRecentSelfChangeTargets(
                student.getDeptId(), sourceType, sourceKey, since);
        List<Map<String, Object>> distinct = new ArrayList<Map<String, Object>>();
        java.util.Set<Long> seen = new java.util.HashSet<Long>();
        for (Map<String, Object> target : targets)
        {
            Long targetStudentId = asLong(target.get("targetStudentId"));
            if (targetStudentId != null && seen.add(targetStudentId))
            {
                distinct.add(target);
            }
        }
        if (distinct.size() < 2)
        {
            return null;
        }
        Date first = null;
        Date last = null;
        for (Map<String, Object> target : distinct)
        {
            Date firstTime = asDate(target.get("firstChangeTime"));
            Date lastTime = asDate(target.get("lastChangeTime"));
            if (firstTime != null && (first == null || firstTime.before(first))) first = firstTime;
            if (lastTime != null && (last == null || lastTime.after(last))) last = lastTime;
        }
        String json;
        try
        {
            json = objectMapper.writeValueAsString(distinct);
        }
        catch (Exception ex)
        {
            json = "[]";
            log.warn("密码风险事件学生快照序列化失败: {}", ex.getMessage());
        }
        Map<String, Object> existing = mapper.selectOpenRiskEvent(
                student.getDeptId(), sourceType, sourceKey, since);
        Map<String, Object> event = new LinkedHashMap<String, Object>();
        event.put("deptId", student.getDeptId());
        event.put("sourceType", sourceType);
        event.put("sourceKey", sourceKey);
        event.put("sourceLabel", sourceLabel);
        event.put("targetCount", distinct.size());
        event.put("targetStudentsJson", json);
        event.put("firstChangeTime", first == null ? new Date() : first);
        event.put("lastChangeTime", last == null ? new Date() : last);
        if (existing == null)
        {
            mapper.insertRiskEvent(event);
        }
        else
        {
            event.put("eventId", asLong(existing.get("eventId")));
            mapper.updateRiskEvent(event);
        }
        Long eventId = asLong(event.get("eventId"));
        for (Map<String, Object> target : distinct)
        {
            String entryYear = (String) target.get("entryYear");
            String classCode = (String) target.get("classCode");
            if (StringUtils.isNotBlank(entryYear) && StringUtils.isNotBlank(classCode))
            {
                mapper.insertRiskReadForClasses(eventId, student.getDeptId(), entryYear, classCode);
            }
        }
        return eventId;
    }

    private SourceSnapshot sourceSnapshot(HttpServletRequest request, BizStudent student)
    {
        SourceSnapshot source = new SourceSnapshot();
        if (request == null)
        {
            return source;
        }
        source.directIp = IpUtils.getDirectIp(request);
        source.proxyTrusted = IpUtils.isTrustedProxy(request);
        source.requestIp = IpUtils.getIpAddr(request);
        source.userAgent = trim(request.getHeader("User-Agent"), 500);
        try
        {
            Map<String, Object> seat = seatHelperService.seatSnapshot(student);
            if (seat != null)
            {
                source.deviceId = stringValue(seat.get("deviceId"));
                source.roomName = trim(stringValue(seat.get("roomName")), 80);
                source.seatName = trim(stringValue(seat.get("seatName")), 40);
                source.seatLocalIp = trim(stringValue(seat.get("localIp")), 64);
            }
        }
        catch (Exception ex)
        {
            // 机位助手不可用不能阻断改密，只是失去设备维度的证据。
            log.debug("读取机位快照失败: {}", ex.getMessage());
        }
        return source;
    }

    private static String joinLabel(String room, String seat, String ip)
    {
        StringBuilder label = new StringBuilder();
        if (StringUtils.isNotBlank(room)) label.append(room);
        if (StringUtils.isNotBlank(seat)) label.append(room == null ? "" : " / ").append(seat);
        if (StringUtils.isNotBlank(ip)) label.append("（").append(ip).append("）");
        return label.length() == 0 ? "同一机位设备" : label.toString();
    }

    private static String trim(String value, int max)
    {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max);
    }

    private static String stringValue(Object value)
    {
        return value == null ? null : String.valueOf(value);
    }

    private static Long asLong(Object value)
    {
        if (value == null) return null;
        if (value instanceof Number) return ((Number) value).longValue();
        try { return Long.valueOf(String.valueOf(value)); }
        catch (NumberFormatException ex) { return null; }
    }

    private static Date asDate(Object value)
    {
        if (value instanceof Date) return (Date) value;
        return null;
    }

    /** 每日凌晨清理超过 180 天的审计；风险事件只在已无教师未读时删除。 */
    @Scheduled(cron = "0 25 3 * * ?")
    public void cleanExpiredData()
    {
        Date before = new Date(System.currentTimeMillis() - RETENTION_DAYS * 24L * 60L * 60L * 1000L);
        int audits = mapper.deleteAuditsBefore(before);
        int events = mapper.deleteRiskEventsBefore(before);
        if (audits > 0 || events > 0)
        {
            log.info("密码安全历史清理完成：审计 {} 条，风险事件 {} 条", audits, events);
        }
    }

    private static final class SourceSnapshot
    {
        private String requestIp;
        private String directIp;
        private boolean proxyTrusted;
        private String deviceId;
        private String roomName;
        private String seatName;
        private String seatLocalIp;
        private String userAgent;
    }
}
