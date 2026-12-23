package com.ruoyi.business.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.ruoyi.business.config.ClassroomRoomKey;
import com.ruoyi.business.domain.BizLessonAssignment;
import com.ruoyi.business.domain.BizStudent;
import com.ruoyi.business.mapper.BizLessonAssignmentMapper;
import com.ruoyi.business.mapper.ClassroomSecurityMapper;
import com.ruoyi.business.util.DatabaseErrorUtils;
import com.ruoyi.common.exception.ServiceException;
import com.ruoyi.common.utils.SecurityUtils;
import com.ruoyi.common.utils.StringUtils;

/**
 * 普通课本节机位保护。
 *
 * <p>授权只来自教师针对当前课堂显式确认的冻结名单，不使用最近登录或常用机位自动放行。
 * 保护关闭或课程已不再是当前课时，不会拦截学生后续学习。</p>
 */
@Service
public class ClassroomGuardService
{
    private static final Logger log = LoggerFactory.getLogger(ClassroomGuardService.class);
    private static final int GUARD_BLOCKED_CODE = 423;

    @Autowired private ClassroomSecurityMapper mapper;
    @Autowired private SeatHelperService seatHelperService;
    @Autowired private BizLessonAssignmentMapper assignmentMapper;
    @Autowired private GuideSheetAccessService access;
    private volatile boolean missingGuardTableLogged;

    public Map<String, Object> overview(Long lessonId, String entryYear, String classCode,
                                        String roomName) throws Exception
    {
        Long deptId = access.requireManageableLessonClassDept(lessonId, entryYear, classCode);
        String year = normalizeYear(entryYear);
        String clazz = normalizeClass(classCode);
        Map<String, Object> guard = loadGuard(lessonId, deptId, year, clazz);
        BizLessonAssignment currentAssignment = assignmentMapper.selectCurrentAssignment(year, clazz, deptId);
        boolean current = currentAssignment != null && Objects.equals(currentAssignment.getLessonId(), lessonId);
        boolean guardEnabled = isGuardEnabledForCurrent(guard, currentAssignment);
        String room = StringUtils.isNotBlank(roomName) ? roomName.trim()
                : (guard == null ? null : stringValue(guard.get("roomName")));
        Map<String, Object> classroom = seatHelperService.classroom(
                lessonId, entryYear == null ? "" : entryYear.trim(),
                classCode == null ? "" : classCode.trim(), StringUtils.isBlank(room) ? null : room);
        boolean helperEnabled = isTrue(classroom.get("enabled"));
        Map<Long, Map<String, Object>> authorized = guardEnabled
                ? indexByStudent(loadAuthorizations(lessonId, deptId, year, clazz))
                : Collections.<Long, Map<String, Object>>emptyMap();
        Map<Long, Map<String, Object>> pending = new LinkedHashMap<>();
        if (guardEnabled)
        {
            for (Map<String, Object> request : loadRequests(lessonId, deptId, year, clazz))
            {
                if ("PENDING".equals(stringValue(request.get("status"))))
                {
                    Long studentId = number(request.get("studentId"));
                    if (studentId != null && !pending.containsKey(studentId)) pending.put(studentId, request);
                }
            }
        }

        List<Map<String, Object>> rows = new ArrayList<>();
        if (helperEnabled)
        {
            for (Map<String, Object> row : listValue(classroom.get("rows")))
            {
                Map<String, Object> copy = new LinkedHashMap<>(row);
                Long studentId = number(row.get("studentId"));
                Map<String, Object> authorization = authorized.get(studentId);
                Map<String, Object> request = pending.get(studentId);
                boolean matches = authorization != null
                        && Objects.equals(stringValue(authorization.get("deviceId")), stringValue(row.get("deviceId")));
                copy.put("authorized", matches);
                copy.put("authorizedDeviceId", authorization == null ? null : authorization.get("deviceId"));
                copy.put("authorizedRoomName", authorization == null ? null : authorization.get("roomName"));
                copy.put("authorizedSeatName", authorization == null ? null : authorization.get("seatName"));
                copy.put("authorizedLocalIp", authorization == null ? null : authorization.get("localIp"));
                copy.put("pendingRequestId", request == null ? null : request.get("requestId"));
                copy.put("pendingDeviceId", request == null ? null : request.get("deviceId"));
                copy.put("pendingSeatName", request == null ? null : request.get("seatName"));
                copy.put("roomMatches", Objects.equals(stringValue(classroom.get("roomName")),
                        stringValue(row.get("roomName"))));
                rows.add(copy);
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("enabled", helperEnabled);
        result.put("guardEnabled", guardEnabled);
        result.put("isCurrent", current);
        result.put("roomName", classroom.get("roomName"));
        result.put("rooms", classroom.get("rooms") == null ? Collections.emptyList() : classroom.get("rooms"));
        result.put("rows", rows);
        result.put("confirmedCount", guardEnabled ? authorized.size() : 0);
        result.put("pendingCount", guardEnabled ? pending.size() : 0);
        result.put("confirmedAt", guardEnabled && guard != null ? guard.get("confirmedAt") : null);
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> confirm(Long lessonId, String entryYear, String classCode,
                                       String roomName, List<Map<String, Object>> students) throws Exception
    {
        Long deptId = access.requireManageableLessonClassDept(lessonId, entryYear, classCode);
        if (!seatHelperService.isEnabled(deptId))
        {
            throw new ServiceException("学校尚未启用机位助手，不能开启本节机位保护");
        }
        String year = normalizeYear(entryYear);
        String clazz = normalizeClass(classCode);
        BizLessonAssignment current = assignmentMapper.selectCurrentAssignmentForUpdate(year, clazz, deptId);
        if (current == null || !Objects.equals(current.getLessonId(), lessonId))
        {
            throw new ServiceException("历史课堂不能开启或修改本节机位保护");
        }
        if (students == null || students.isEmpty() || students.size() > 200)
        {
            throw new ServiceException("请选择本节课已由机位助手识别的学生");
        }

        Map<String, Object> classroom = seatHelperService.classroom(
                lessonId, entryYear.trim(), classCode.trim(), StringUtils.isBlank(roomName) ? null : roomName.trim());
        if (!isTrue(classroom.get("enabled")))
        {
            throw new ServiceException("学校尚未启用机位助手，不能开启本节机位保护");
        }
        String selectedRoom = stringValue(classroom.get("roomName"));
        if (StringUtils.isBlank(selectedRoom))
        {
            throw new ServiceException("请先选择并识别机房，再确认本节机位");
        }

        Map<Long, Map<String, Object>> liveByStudent = new LinkedHashMap<>();
        for (Map<String, Object> row : listValue(classroom.get("rows")))
        {
            Long studentId = number(row.get("studentId"));
            if (studentId != null) liveByStudent.put(studentId, row);
        }
        List<Map<String, Object>> frozen = new ArrayList<>();
        Set<Long> studentIds = new HashSet<>();
        Set<String> deviceIds = new HashSet<>();
        Set<String> localIps = new HashSet<>();
        for (Map<String, Object> requested : students)
        {
            Long studentId = number(requested == null ? null : requested.get("studentId"));
            String deviceId = stringValue(requested == null ? null : requested.get("deviceId"));
            String localIp = stringValue(requested == null ? null : requested.get("localIp"));
            if (studentId == null || StringUtils.isBlank(deviceId))
            {
                throw new ServiceException("机位名单不完整，请刷新后重新确认");
            }
            if (!studentIds.add(studentId))
            {
                throw new ServiceException("同一学生不能重复确认机位");
            }
            Map<String, Object> live = liveByStudent.get(studentId);
            if (live == null || !Objects.equals(deviceId, stringValue(live.get("deviceId")))
                    || !Objects.equals(localIp, stringValue(live.get("localIp")))
                    || !Objects.equals(selectedRoom, stringValue(live.get("roomName")))
                    || "SHARED_DEVICE".equals(stringValue(live.get("state")))
                    || "UNIDENTIFIED".equals(stringValue(live.get("state")))
                    || !SeatHelperService.isPrivateIpv4(localIp))
            {
                throw new ServiceException("机位信息已变化或存在重复设备，请刷新后重新确认");
            }
            if (!deviceIds.add(deviceId) || !localIps.add(localIp))
            {
                throw new ServiceException("同一电脑或内网 IP 不能同时授权给多名学生");
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("studentId", studentId);
            item.put("deviceId", deviceId);
            item.put("roomName", StringUtils.isBlank(stringValue(live.get("roomName")))
                    ? selectedRoom : stringValue(live.get("roomName")));
            item.put("seatName", stringValue(live.get("seatName")));
            item.put("localIp", localIp);
            frozen.add(item);
        }

        Long teacherId = SecurityUtils.getUserId();
        try
        {
            mapper.deleteAuthorizations(lessonId, deptId, year, clazz);
            for (Map<String, Object> item : frozen)
            {
                mapper.insertAuthorization(lessonId, deptId, year, clazz,
                        number(item.get("studentId")), stringValue(item.get("deviceId")),
                        stringValue(item.get("roomName")), stringValue(item.get("seatName")),
                        stringValue(item.get("localIp")), teacherId);
            }
            mapper.confirmGuard(lessonId, deptId, year, clazz, selectedRoom, teacherId);
            mapper.cancelAllPendingRequests(lessonId, deptId, year, clazz, teacherId, "教师已重新确认本节机位");
        }
        catch (DataAccessException ex)
        {
            throw guardDataError(ex);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("confirmed", frozen.size());
        result.put("roomName", selectedRoom);
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public void disable(Long lessonId, String entryYear, String classCode)
    {
        Long deptId = access.requireManageableLessonClassDept(lessonId, entryYear, classCode);
        String year = normalizeYear(entryYear);
        String clazz = normalizeClass(classCode);
        BizLessonAssignment current = assignmentMapper.selectCurrentAssignmentForUpdate(year, clazz, deptId);
        if (current == null || !Objects.equals(current.getLessonId(), lessonId))
        {
            throw new ServiceException("历史课堂不能修改本节机位保护");
        }
        Long teacherId = SecurityUtils.getUserId();
        try
        {
            mapper.updateGuardEnabled(lessonId, deptId, year, clazz, 0, teacherId);
            mapper.deleteAuthorizations(lessonId, deptId, year, clazz);
            mapper.cancelAllPendingRequests(lessonId, deptId, year, clazz, teacherId, "教师已关闭本节机位保护");
        }
        catch (DataAccessException ex)
        {
            throw guardDataError(ex);
        }
    }

    public Map<String, Object> stateForStudent(BizStudent student, Long lessonId)
    {
        GuardState state = evaluate(student, lessonId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("active", state.active);
        result.put("allowed", state.allowed);
        if (!state.active)
        {
            return result;
        }
        result.put("ipObserved", state.ipObserved);
        result.put("currentRoomName", state.snapshot == null ? null : state.snapshot.get("roomName"));
        result.put("currentSeatName", state.snapshot == null ? null : state.snapshot.get("seatName"));
        result.put("currentLocalIp", state.snapshot == null ? null : state.snapshot.get("localIp"));
        result.put("authorizedRoomName", state.authorization == null ? null : state.authorization.get("roomName"));
        result.put("authorizedSeatName", state.authorization == null ? null : state.authorization.get("seatName"));
        result.put("message", state.allowed ? null : deniedMessage(state));
        if (state.context != null)
        {
            Map<String, Object> pending = loadLatestPendingRequest(
                    lessonId, state.context.deptId, state.context.entryYear,
                    state.context.classCode, student.getStudentId());
            result.put("pendingRequest", studentRequest(pending));
        }
        return result;
    }

    /** 查询学生当前课的机位保护状态，供子路由守卫与统一锁定跳转使用。 */
    public Map<String, Object> stateForCurrentLesson(BizStudent student)
    {
        if (student == null || student.getDeptId() == null
                || StringUtils.isBlank(student.getEntryYear())
                || StringUtils.isBlank(student.getClassCode()))
        {
            return map("active", false, "allowed", true);
        }
        BizLessonAssignment current = assignmentMapper.selectCurrentAssignment(
                normalizeYear(student.getEntryYear()), normalizeClass(student.getClassCode()),
                student.getDeptId());
        if (current == null || current.getLessonId() == null)
        {
            return map("active", false, "allowed", true);
        }
        Map<String, Object> state = stateForStudent(student, current.getLessonId());
        state.put("lessonId", current.getLessonId());
        return state;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> requestSwitch(BizStudent student, Long lessonId, String reason) throws Exception
    {
        GuardContext context = activeGuard(student, lessonId);
        if (context == null)
        {
            throw new ServiceException("本节课未开启机位保护，无需申请换机");
        }
        Map<String, Object> snapshot = currentSeatSnapshot(student);
        if (snapshot == null || StringUtils.isBlank(stringValue(snapshot.get("deviceId"))))
        {
            throw new ServiceException("请先在本机启动并关联机位助手，再提交换机申请");
        }
        String deviceId = stringValue(snapshot.get("deviceId"));
        Map<String, Object> authorization = mapper.selectAuthorization(
                lessonId, context.deptId, context.entryYear, context.classCode, student.getStudentId());
        if (authorization != null && Objects.equals(deviceId, stringValue(authorization.get("deviceId"))))
        {
            return map("requested", false, "allowed", true, "message", "当前电脑已在本节课授权名单中");
        }

        mapper.selectGuardForUpdate(lessonId, context.deptId, context.entryYear, context.classCode);
        Map<String, Object> pending = loadLatestPendingRequest(
                lessonId, context.deptId, context.entryYear, context.classCode, student.getStudentId());
        if (pending != null && Objects.equals(deviceId, stringValue(pending.get("deviceId"))))
        {
            Map<String, Object> existing = new LinkedHashMap<>();
            existing.put("requested", true);
            existing.put("pending", true);
            existing.put("request", studentRequest(pending));
            existing.put("message", "换机申请已提交，请等待任课教师确认");
            return existing;
        }
        Map<String, Object> created;
        try
        {
            mapper.cancelPendingRequests(lessonId, context.deptId, context.entryYear, context.classCode,
                    student.getStudentId(), null, "学生提交了新的换机申请");
            String localIp = blankToNull(stringValue(snapshot.get("localIp")));
            mapper.insertRequest(lessonId, context.deptId, context.entryYear, context.classCode,
                    student.getStudentId(), deviceId, stringValue(snapshot.get("roomName")),
                    stringValue(snapshot.get("seatName")), localIp,
                    cleanReason(reason));
            created = mapper.selectLatestPendingRequest(
                    lessonId, context.deptId, context.entryYear, context.classCode, student.getStudentId());
        }
        catch (DataAccessException ex)
        {
            throw guardDataError(ex);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("requested", true);
        result.put("pending", true);
        result.put("request", studentRequest(created));
        result.put("message", "换机申请已提交，请等待任课教师确认");
        return result;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> resolveRequest(Long requestId, boolean approve, String note)
    {
        if (requestId == null)
        {
            throw new ServiceException("换机申请不存在");
        }
        Map<String, Object> request;
        try
        {
            request = mapper.selectRequest(requestId);
        }
        catch (DataAccessException ex)
        {
            throw guardDataError(ex);
        }
        if (request == null)
        {
            throw new ServiceException("换机申请不存在");
        }
        Long lessonId = number(request.get("lessonId"));
        Long deptId = number(request.get("deptId"));
        String rawYear = stringValue(request.get("entryYear"));
        String rawClass = stringValue(request.get("classCode"));
        String year = normalizeYear(rawYear);
        String clazz = normalizeClass(rawClass);
        Long handledDept = access.requireManageableLessonClassDept(lessonId, rawYear, rawClass);
        if (!Objects.equals(deptId, handledDept))
        {
            throw new ServiceException("无权处理该班级的换机申请");
        }
        BizLessonAssignment current = assignmentMapper.selectCurrentAssignmentForUpdate(year, clazz, deptId);
        if (current == null || !Objects.equals(current.getLessonId(), lessonId))
        {
            throw new ServiceException("本节课已结束，不能继续处理换机申请");
        }
        // 统一锁顺序：先锁当前指派，再锁申请行，避免与确认/关闭保护形成反向加锁。
        request = mapper.selectRequestForUpdate(requestId);
        if (request == null)
        {
            throw new ServiceException("换机申请不存在");
        }
        if (!"PENDING".equals(stringValue(request.get("status"))))
        {
            throw new ServiceException("该换机申请已经处理");
        }
        Long teacherId = SecurityUtils.getUserId();
        Long studentId = number(request.get("studentId"));
        String status = approve ? "APPROVED" : "REJECTED";
        if (approve)
        {
            Map<String, Object> guard = loadGuard(lessonId, deptId, year, clazz);
            if (!isGuardEnabledForCurrent(guard, current))
            {
                throw new ServiceException("本节课机位保护已关闭，无需处理换机");
            }
            String deviceId = stringValue(request.get("deviceId"));
            String roomName = stringValue(request.get("roomName"));
            String seatName = stringValue(request.get("seatName"));
            String localIp = blankToNull(stringValue(request.get("localIp")));
            if (StringUtils.isBlank(deviceId))
            {
                throw new ServiceException("换机申请缺少有效设备信息，请让学生重新申请");
            }
            Map<String, Object> live = liveSeatRow(lessonId, year, clazz, roomName, studentId);
            if (live == null)
            {
                throw new ServiceException("学生当前未连接机位助手或不在线，请让学生重新连接后再批准换机");
            }
            if (!Objects.equals(stringValue(live.get("deviceId")), deviceId))
            {
                throw new ServiceException("学生当前机位已变化，请让学生重新提交换机申请");
            }
            String liveState = stringValue(live.get("state"));
            if ("SHARED_DEVICE".equals(liveState) || "UNIDENTIFIED".equals(liveState))
            {
                throw new ServiceException("学生当前机位存在重复设备或无法识别，不能批准换机");
            }
            String liveIp = blankToNull(stringValue(live.get("localIp")));
            if (liveIp != null) localIp = liveIp;
            if (StringUtils.isNotBlank(stringValue(live.get("roomName")))) roomName = stringValue(live.get("roomName"));
            if (StringUtils.isNotBlank(stringValue(live.get("seatName")))) seatName = stringValue(live.get("seatName"));
            Map<String, Object> occupied = mapper.selectAuthorizationByDevice(
                    lessonId, deptId, year, clazz, deviceId);
            if (occupied != null && !Objects.equals(number(occupied.get("studentId")), studentId))
            {
                throw new ServiceException("这台电脑已授权给本节课其他学生，不能重复批准");
            }
            if (localIp != null)
            {
                List<Map<String, Object>> sameIp = mapper.selectAuthorizationsByLocalIp(
                        lessonId, deptId, year, clazz, localIp);
                if (sameIp != null)
                {
                    for (Map<String, Object> row : sameIp)
                    {
                        if (row != null && !Objects.equals(number(row.get("studentId")), studentId))
                        {
                            throw new ServiceException("这个内网 IP 已授权给本节课其他学生，不能重复批准");
                        }
                    }
                }
            }
            Map<String, Object> existing = mapper.selectAuthorization(
                    lessonId, deptId, year, clazz, studentId);
            if (existing == null)
            {
                mapper.insertAuthorization(lessonId, deptId, year, clazz, studentId, deviceId,
                        roomName, seatName, localIp, teacherId);
            }
            else
            {
                mapper.updateAuthorizationDevice(lessonId, deptId, year, clazz, studentId, deviceId,
                        roomName, seatName, localIp, teacherId);
            }
        }
        String cleanNote = cleanReason(note);
        if (mapper.resolveRequest(requestId, status, teacherId, cleanNote) != 1)
        {
            throw new ServiceException("换机申请状态已变化，请刷新后重试");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("requestId", requestId);
        result.put("status", status);
        result.put("studentId", studentId);
        return result;
    }

    public List<Map<String, Object>> requests(Long lessonId, String entryYear, String classCode)
    {
        Long deptId = access.requireManageableLessonClassDept(lessonId, entryYear, classCode);
        return loadRequests(lessonId, deptId, normalizeYear(entryYear), normalizeClass(classCode));
    }

    public List<Map<String, Object>> logs(Long lessonId, String entryYear, String classCode)
    {
        Long deptId = access.requireManageableLessonClassDept(lessonId, entryYear, classCode);
        return loadLogs(lessonId, deptId, normalizeYear(entryYear), normalizeClass(classCode));
    }

    /** 在读取、下载、上传、提交、删除和改密入口统一校验。 */
    public void assertAllowed(BizStudent student, Long lessonId, String action, String resourceHint)
    {
        GuardState state = evaluate(student, lessonId);
        if (!state.active || state.allowed)
        {
            return;
        }
        recordDenied(state, action, resourceHint);
        throw new ServiceException(deniedMessage(state), GUARD_BLOCKED_CODE);
    }

    /** 密码修改等没有显式课程参数的操作，按学生当前课检查是否开启保护。 */
    public void assertCurrentLessonAllowed(BizStudent student, String action, String resourceHint)
    {
        if (student == null || student.getDeptId() == null
                || StringUtils.isBlank(student.getEntryYear())
                || StringUtils.isBlank(student.getClassCode()))
        {
            return;
        }
        BizLessonAssignment current = assignmentMapper.selectCurrentAssignment(
                normalizeYear(student.getEntryYear()), normalizeClass(student.getClassCode()),
                student.getDeptId());
        if (current != null)
        {
            assertAllowed(student, current.getLessonId(), action, resourceHint);
        }
    }

    public boolean isActiveForStudent(BizStudent student)
    {
        if (student == null || student.getDeptId() == null) return false;
        BizLessonAssignment current = assignmentMapper.selectCurrentAssignment(
                normalizeYear(student.getEntryYear()), normalizeClass(student.getClassCode()),
                student.getDeptId());
        return current != null && activeGuard(student, current.getLessonId()) != null;
    }

    private GuardState evaluate(BizStudent student, Long lessonId)
    {
        GuardState state = new GuardState();
        GuardContext context = activeGuard(student, lessonId);
        if (context == null)
        {
            state.allowed = true;
            return state;
        }
        state.active = true;
        state.context = context;
        state.studentId = student.getStudentId();
        state.snapshot = currentSeatSnapshot(student);
        state.authorization = mapper.selectAuthorization(
                lessonId, context.deptId, context.entryYear, context.classCode, student.getStudentId());
        String deviceId = state.snapshot == null ? null : stringValue(state.snapshot.get("deviceId"));
        String localIp = state.snapshot == null ? null : stringValue(state.snapshot.get("localIp"));
        // 只有本机助手能报出内网 IP 时才按冻结名单锁定：没装助手、助手离线或取不到私网地址的学生一律放行，
        // 避免正常上课的学生被永久挡在门外；能拿到内网 IP 的仍按教师确认的设备严格比对。
        state.ipObserved = SeatHelperService.isPrivateIpv4(localIp);
        state.allowed = !state.ipObserved
                || (!StringUtils.isBlank(deviceId) && state.authorization != null
                    && Objects.equals(deviceId, stringValue(state.authorization.get("deviceId"))));
        return state;
    }

    private GuardContext activeGuard(BizStudent student, Long lessonId)
    {
        if (student == null || student.getDeptId() == null || lessonId == null
                || StringUtils.isBlank(student.getEntryYear()) || StringUtils.isBlank(student.getClassCode()))
        {
            return null;
        }
        String year = normalizeYear(student.getEntryYear());
        String clazz = normalizeClass(student.getClassCode());
        BizLessonAssignment current = assignmentMapper.selectCurrentAssignment(year, clazz, student.getDeptId());
        if (current == null || !Objects.equals(current.getLessonId(), lessonId))
        {
            return null;
        }
        Map<String, Object> guard = loadGuard(lessonId, student.getDeptId(), year, clazz);
        if (!isGuardEnabledForCurrent(guard, current))
        {
            return null;
        }
        return new GuardContext(lessonId, student.getDeptId(), year, clazz, guard);
    }

    /** 新表尚未迁移时按未开启保护处理，避免学生首页等基础入口直接 500。 */
    private Map<String, Object> loadGuard(Long lessonId, Long deptId, String year, String clazz)
    {
        try
        {
            return mapper.selectGuard(lessonId, deptId, year, clazz);
        }
        catch (DataAccessException ex)
        {
            if (!DatabaseErrorUtils.isMissingTable(ex))
            {
                throw ex;
            }
            if (!missingGuardTableLogged)
            {
                missingGuardTableLogged = true;
                log.warn("本节机位保护数据表尚未迁移，当前按未开启保护处理");
            }
            return null;
        }
    }

    /**
     * 保护必须由教师在当前指派周期内确认；旧课推进或重新指派后，历史确认自动失效。
     */
    private boolean isGuardEnabledForCurrent(Map<String, Object> guard, BizLessonAssignment current)
    {
        if (guard == null || !isTrue(guard.get("enabled")) || current == null)
        {
            return false;
        }
        Date assignTime = current.getAssignTime();
        Date confirmedAt = dateValue(guard.get("confirmedAt"));
        if (confirmedAt == null)
        {
            return false;
        }
        return assignTime == null || !confirmedAt.before(assignTime);
    }

    private List<Map<String, Object>> loadAuthorizations(Long lessonId, Long deptId, String year, String clazz)
    {
        try
        {
            List<Map<String, Object>> rows = mapper.selectAuthorizations(lessonId, deptId, year, clazz);
            return rows == null ? Collections.<Map<String, Object>>emptyList() : rows;
        }
        catch (DataAccessException ex)
        {
            if (!DatabaseErrorUtils.isMissingTable(ex)) throw ex;
            return Collections.emptyList();
        }
    }

    private List<Map<String, Object>> loadRequests(Long lessonId, Long deptId, String year, String clazz)
    {
        try
        {
            List<Map<String, Object>> rows = mapper.selectRequests(lessonId, deptId, year, clazz);
            return rows == null ? Collections.<Map<String, Object>>emptyList() : rows;
        }
        catch (DataAccessException ex)
        {
            if (!DatabaseErrorUtils.isMissingTable(ex)) throw ex;
            return Collections.emptyList();
        }
    }

    private List<Map<String, Object>> loadLogs(Long lessonId, Long deptId, String year, String clazz)
    {
        try
        {
            List<Map<String, Object>> rows = mapper.selectAccessLogs(lessonId, deptId, year, clazz);
            return rows == null ? Collections.<Map<String, Object>>emptyList() : rows;
        }
        catch (DataAccessException ex)
        {
            if (!DatabaseErrorUtils.isMissingTable(ex)) throw ex;
            return Collections.emptyList();
        }
    }

    private Map<String, Object> loadLatestPendingRequest(Long lessonId, Long deptId, String year,
                                                         String clazz, Long studentId)
    {
        try
        {
            return mapper.selectLatestPendingRequest(lessonId, deptId, year, clazz, studentId);
        }
        catch (DataAccessException ex)
        {
            if (!DatabaseErrorUtils.isMissingTable(ex)) throw ex;
            return null;
        }
    }

    private ServiceException guardDataError(DataAccessException ex)
    {
        if (DatabaseErrorUtils.isMissingTable(ex))
        {
            return new ServiceException("本节机位保护数据表尚未迁移，请管理员先执行数据库迁移");
        }
        throw ex;
    }

    private Map<String, Object> liveSeatRow(Long lessonId, String year, String clazz,
                                            String roomName, Long studentId)
    {
        try
        {
            Map<String, Object> classroom = seatHelperService.classroom(lessonId, year, clazz, roomName);
            if (classroom == null || !isTrue(classroom.get("enabled")))
            {
                return null;
            }
            for (Map<String, Object> row : listValue(classroom.get("rows")))
            {
                if (Objects.equals(number(row.get("studentId")), studentId))
                {
                    return row;
                }
            }
        }
        catch (Exception ex)
        {
            log.warn("复核学生当前机位失败 lessonId={} studentId={}", lessonId, studentId, ex);
        }
        return null;
    }

    private Date dateValue(Object value)
    {
        if (value instanceof Date)
        {
            return (Date) value;
        }
        if (value instanceof java.time.LocalDateTime)
        {
            java.time.LocalDateTime time = (java.time.LocalDateTime) value;
            return Date.from(time.atZone(java.time.ZoneId.systemDefault()).toInstant());
        }
        return null;
    }

    private String blankToNull(String value)
    {
        return StringUtils.isBlank(value) ? null : value.trim();
    }

    private Map<String, Object> currentSeatSnapshot(BizStudent student)
    {
        try
        {
            return seatHelperService.seatSnapshot(student);
        }
        catch (Exception ex)
        {
            log.warn("读取当前会话机位失败，按未关联处理 studentId={}", student == null ? null : student.getStudentId());
            return null;
        }
    }

    private void recordDenied(GuardState state, String action, String resourceHint)
    {
        if (state.context == null)
        {
            return;
        }
        try
        {
            Map<String, Object> snapshot = state.snapshot;
            mapper.insertAccessLog(
                    state.context.lessonId, state.context.deptId,
                    state.context.entryYear, state.context.classCode,
                    state.studentId,
                    stringValue(snapshot == null ? null : snapshot.get("deviceId")),
                    stringValue(snapshot == null ? null : snapshot.get("roomName")),
                    stringValue(snapshot == null ? null : snapshot.get("seatName")),
                    stringValue(snapshot == null ? null : snapshot.get("localIp")),
                    safeAction(action), hint(resourceHint), 0, deniedMessage(state));
        }
        catch (RuntimeException ex)
        {
            log.warn("记录本节机位拦截日志失败", ex);
        }
    }

    private String deniedMessage(GuardState state)
    {
        if (state.snapshot == null)
        {
            return "本节课已开启机位保护，请先启动并关联机位助手，或联系任课教师确认机位";
        }
        return "当前账号与本节课确认的机位不一致，已暂停个人作品操作。如需换机，请向任课教师提交申请";
    }

    private Map<String, Object> studentRequest(Map<String, Object> request)
    {
        if (request == null) return null;
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("requestId", request.get("requestId"));
        result.put("roomName", request.get("roomName"));
        result.put("seatName", request.get("seatName"));
        result.put("localIp", request.get("localIp"));
        result.put("reason", request.get("reason"));
        result.put("requestedAt", request.get("requestedAt"));
        return result;
    }

    private Map<Long, Map<String, Object>> indexByStudent(List<Map<String, Object>> rows)
    {
        Map<Long, Map<String, Object>> result = new HashMap<>();
        if (rows != null)
        {
            for (Map<String, Object> row : rows)
            {
                Long studentId = number(row.get("studentId"));
                if (studentId != null) result.put(studentId, row);
            }
        }
        return result;
    }

    private String normalizeYear(String value)
    {
        return value == null ? "" : value.trim();
    }

    private String normalizeClass(String value)
    {
        String normalized = ClassroomRoomKey.normalizeClassCode(value);
        return normalized == null ? "" : normalized;
    }

    private String cleanReason(String value)
    {
        if (StringUtils.isBlank(value)) return "临时换机";
        String text = value.trim();
        return text.length() > 120 ? text.substring(0, 120) : text;
    }

    private String safeAction(String value)
    {
        if (StringUtils.isBlank(value)) return "READ";
        String text = value.trim().toUpperCase();
        return text.length() > 32 ? text.substring(0, 32) : text;
    }

    private String hint(String value)
    {
        if (StringUtils.isBlank(value)) return null;
        String text = value.replace('\\', '/');
        int slash = text.lastIndexOf('/');
        if (slash >= 0 && slash < text.length() - 1) text = text.substring(slash + 1);
        int query = text.indexOf('?');
        if (query >= 0) text = text.substring(0, query);
        return text.length() > 160 ? text.substring(0, 160) : text;
    }

    private boolean isTrue(Object value)
    {
        if (value instanceof Boolean) return (Boolean) value;
        if (value instanceof Number) return ((Number) value).intValue() == 1;
        return "1".equalsIgnoreCase(stringValue(value)) || "true".equalsIgnoreCase(stringValue(value));
    }

    private Long number(Object value)
    {
        if (value == null) return null;
        if (value instanceof Number) return ((Number) value).longValue();
        try { return Long.valueOf(String.valueOf(value)); }
        catch (NumberFormatException ex) { return null; }
    }

    private String stringValue(Object value)
    {
        return value == null ? null : String.valueOf(value);
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> listValue(Object value)
    {
        return value instanceof List ? (List<Map<String, Object>>) value : Collections.emptyList();
    }

    private Map<String, Object> map(Object... values)
    {
        Map<String, Object> result = new LinkedHashMap<>();
        for (int i = 0; i < values.length; i += 2) result.put((String) values[i], values[i + 1]);
        return result;
    }

    private static final class GuardContext
    {
        final Long lessonId;
        final Long deptId;
        final String entryYear;
        final String classCode;
        final Map<String, Object> guard;

        GuardContext(Long lessonId, Long deptId, String entryYear, String classCode, Map<String, Object> guard)
        {
            this.lessonId = lessonId;
            this.deptId = deptId;
            this.entryYear = entryYear;
            this.classCode = classCode;
            this.guard = guard;
        }
    }

    private static final class GuardState
    {
        boolean active;
        boolean allowed;
        /** 当前会话是否已由本机助手报出内网 IP；为 false 时不锁定。 */
        boolean ipObserved;
        GuardContext context;
        Long studentId;
        Map<String, Object> snapshot;
        Map<String, Object> authorization;
    }
}
